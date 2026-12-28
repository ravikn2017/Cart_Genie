"""Call the refund MCP server after the tool list matches the pin.

`file_refund` first calls `mint_agent_token` in `refund/stand_in_token.py`.
That function reads the customer's login JWT, then the assistant signs a new
JWT with the same `JWT_SECRET` Java uses. The new token is short-lived: it
expires in 5 minutes and is not saved.

The AGENT token comprises:
- `sub`: the customer's email, copied from the customer token
- `userId`: the customer's id, copied from the customer token
- `role`: `AGENT`. This is not a stored shop role. No user row has it.
- `aud`: `refund-mcp`. Java and the MCP server refuse any other audience.
- `iat` and `exp`: issued now, expires in 300 seconds

A customer token cannot file a refund. Java accepts a refund post from an
AGENT token, a store manager, or an admin. The MCP server checks the AGENT
token, then sends it to Java as `Authorization: Bearer ...`.

`file_refund` then calls `file_refund_request` with that AGENT token. This
client starts `mcp-refund` as a child process, checks the allowlist and
`tool_pin.json`, then calls `file_refund_request`. The token stays in the
child environment. It is not sent as a tool argument.
"""

import asyncio
import hashlib
import json
import sys
from pathlib import Path
from typing import Any

from mcp import Client, StdioServerParameters

from config import java_api_base_url, jwt_secret

# The server may advertise only this tool. Any other list stops the refund.
ALLOWED_TOOL = "file_refund_request"
PIN_PATH = Path(__file__).with_name("tool_pin.json")
# This file is agent/mcp_client/refund_client.py. Two parents up is the repo root.
MCP_DIR = Path(__file__).resolve().parents[2] / "mcp-refund"
# A hung child must not hold the chat. A timeout is reported as "could not confirm".
CALL_TIMEOUT_SECONDS = 12.0


# Puts the tool into one fixed shape so the hash does not depend on SDK field names.
def canonical_tool(tool: Any) -> dict[str, Any]:
    if hasattr(tool, "model_dump"):
        raw = tool.model_dump()
    elif isinstance(tool, dict):
        raw = tool
    else:
        raw = {
            "name": getattr(tool, "name", ""),
            "description": getattr(tool, "description", ""),
            "input_schema": getattr(tool, "input_schema", getattr(tool, "inputSchema", {})),
        }
    schema = raw.get("input_schema", raw.get("inputSchema", {}))
    return {
        "name": raw.get("name") or "",
        "description": raw.get("description") or "",
        "inputSchema": schema or {},
    }


# Hash of name, description, and schema. Sorted keys keep the same tool on the same hash.
def tool_hash(tool: Any) -> str:
    payload = json.dumps(canonical_tool(tool), sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


# Reads the saved name and hash. Update that file by hand after a reviewed tool change.
def load_pin() -> dict[str, Any]:
    return json.loads(PIN_PATH.read_text(encoding="utf-8"))


# Shared failure shape. file_refund reads kind and http_status to choose the customer reply.
def _error(kind: str, message: str, http_status: int | None = None) -> dict[str, Any]:
    return {
        "ok": False,
        "kind": kind,
        "message": message,
        "http_status": http_status,
        "status": None,
        "refund_id": None,
        "amount_cents": None,
        "body": None,
    }


# Success shape. status is Java's refund status, such as AUTO_APPROVED or PENDING_APPROVAL.
def _success(http_status: int, body: dict[str, Any]) -> dict[str, Any]:
    return {
        "ok": True,
        "kind": None,
        "message": "",
        "http_status": http_status,
        "status": body.get("status"),
        "refund_id": str(body.get("id") or ""),
        "amount_cents": body.get("amountCents"),
        "body": body,
    }


# list_tools may return an object with .tools or a dict. Anything else is an empty list.
def _tools_from_list(listed: Any) -> list[Any]:
    if hasattr(listed, "tools"):
        return list(listed.tools or [])
    if isinstance(listed, dict):
        return list(listed.get("tools") or [])
    return []


# Prefer structured content. Fall back to the first JSON object in the text parts.
def _payload_from_call(result: Any) -> dict[str, Any]:
    structured = getattr(result, "structured_content", None)
    if isinstance(structured, dict):
        return structured
    content = getattr(result, "content", None) or []
    for item in content:
        text = getattr(item, "text", None)
        if isinstance(text, str) and text.strip():
            try:
                parsed = json.loads(text)
            except json.JSONDecodeError:
                continue
            if isinstance(parsed, dict):
                return parsed
    return {}


# Starts the child, checks the pin, then calls the tool. The child exits when this returns.
async def _file_refund_async(
    agent_token: str,
    order_id: str,
    reason: str,
    order_item_id: str | None,
    amount_cents: int | None,
) -> dict[str, Any]:
    params = StdioServerParameters(
        command=sys.executable,
        args=["-m", "app.server"],
        cwd=str(MCP_DIR),
        # Only the refund server's needs. OpenAI and recorder keys stay out of the child.
        # AGENT_TOKEN is the 5-minute JWT the assistant just signed for this customer.
        # JWT_SECRET lets the child verify that signature before it posts to Java.
        env={
            "AGENT_TOKEN": agent_token,
            "JWT_SECRET": jwt_secret(),
            "JAVA_API_BASE_URL": java_api_base_url(),
        },
    )
    arguments: dict[str, Any] = {"order_id": order_id, "reason": reason}
    if order_item_id:
        arguments["order_item_id"] = order_item_id
    if amount_cents is not None:
        arguments["amount_cents"] = amount_cents

    async with Client(params, read_timeout_seconds=CALL_TIMEOUT_SECONDS) as client:
        listed = await client.list_tools()
        tools = _tools_from_list(listed)
        names = [canonical_tool(tool)["name"] for tool in tools]
        if names != [ALLOWED_TOOL]:
            return _error("tool_constraint", "The refund tool list did not match the allowlist")
        pin = load_pin()
        digest = tool_hash(tools[0])
        # A changed description or schema fails here even when the tool name is unchanged.
        if digest != pin.get("sha256") or canonical_tool(tools[0])["name"] != pin.get("name"):
            return _error("tool_constraint", "The refund tool pin did not match")
        result = await client.call_tool(ALLOWED_TOOL, arguments)
        payload = _payload_from_call(result)
        if payload.get("kind") == "tool_constraint":
            return _error("tool_constraint", str(payload.get("message") or "The refund tool refused the call"))
        if payload.get("kind") == "timeout":
            return _error("timeout", "I could not confirm whether it was filed.")
        http_status = int(payload.get("http_status") or 0)
        body = payload.get("body") if isinstance(payload.get("body"), dict) else {}
        if http_status in (200, 201) and body:
            return _success(http_status, body)
        if http_status in (400, 401, 403, 404, 409):
            message = str(body.get("message") or "The refund could not be filed.")
            return _error("backend_policy", message, http_status)
        if getattr(result, "is_error", False):
            return _error("backend_policy", "The refund could not be filed.", http_status or None)
        # An unclear result must not claim the refund failed. The filing may still have gone through.
        return _error("timeout", "I could not confirm whether it was filed.", http_status or None)


# Called by file_refund after mint_agent_token. agent_token is the signed AGENT JWT,
# not the customer's login token. Always returns a result dict. A crash becomes a
# timeout, not an exception.
def file_refund_request(
    agent_token: str,
    order_id: str,
    reason: str,
    order_item_id: str | None = None,
    amount_cents: int | None = None,
) -> dict[str, Any]:
    try:
        return asyncio.run(
            _file_refund_async(agent_token, order_id, reason, order_item_id, amount_cents)
        )
    except Exception:
        return _error("timeout", "I could not confirm whether it was filed.")
