"""File a confirmed refund through the refund MCP server.

The graph runs this only after the customer clicked Yes on the refund card. The
model is not called on that turn. This node checks the stored refund, asks Java
for a short agent token, and calls `file_refund_request`. `explain_result` then writes the customer sentence.
"""

from config import support_phone
from mcp_client.refund_client import file_refund_request
from refund.agent_token import request_agent_token
from refund.checks import (
    find_order,
    map_proposal_to_java,
    normalize_proposal,
    order_item_label,
    validate_proposal,
)
from state.agent_state import AgentState

TOOL_CONSTRAINT_REPLY = "The refund could not be filed. You can talk to a person."
BACKEND_POLICY_REPLY = "The refund could not be filed."
ONE_REFUND_RULE = "An order can have only one refund."
TIMEOUT_REPLY = "I could not confirm whether it was filed."


# Graph node. A validation miss never calls Java. A Java refusal is stored as refund_error.
def file_refund(state: AgentState) -> dict:
    # The stored refund is what the card showed. Nothing from this turn's chat can change it.
    proposal = normalize_proposal(state.get("pending_refund")) or {}
    order = find_order(state.get("orders") or [], str(proposal.get("order_id") or ""))
    mapped = map_proposal_to_java(order, proposal) if order is not None else None
    call = {
        "name": "file_refund_request",
        "arguments": {
            "order_id": str(proposal.get("order_id") or ""),
            "order_item_id": "" if mapped is None else str(mapped.get("order_item_id") or ""),
            "amount_cents": None if mapped is None else mapped.get("amount_cents"),
            "reason": str(proposal.get("reason") or ""),
        },
        "status": None,
    }
    # The order or the policy may have changed since the card was shown.
    error = validate_proposal(state)
    if error or mapped is None:
        return {
            "refund_result": None,
            "refund": None,
            "refund_error": error or "I cannot return one item from that order.",
            "pending_refund": None,
            "tool_calls": [call],
            "blocked_by": ["input_validation"],
        }

    # Ask Java just before the child starts, so the 5 minutes begin as late as possible.
    # Keep the token local. Graph state is traced to Langfuse.
    token_result = request_agent_token(str(state.get("access_token") or ""))
    if not token_result.get("ok"):
        if token_result.get("code") == "AGENT_REFUNDS_OFF":
            return _failed(call, "backend_policy", switch_off_reply(str(state.get("session_id") or "")))
        return _failed(call, "backend_policy", BACKEND_POLICY_REPLY)

    agent_token = str(token_result.get("token") or "")
    result = file_refund_request(
        agent_token,
        str(proposal.get("order_id") or ""),
        str(proposal.get("reason") or ""),
        mapped.get("order_item_id"),
        mapped.get("amount_cents"),
    )
    call["status"] = result.get("http_status")
    if result.get("ok"):
        body = result.get("body") or {}
        typed = {
            "status": body.get("status") or result.get("status"),
            "refund_id": str(body.get("id") or result.get("refund_id") or ""),
            "amount_cents": body.get("amountCents")
            if body.get("amountCents") is not None
            else result.get("amount_cents"),
            "id": body.get("id"),
            "amountCents": body.get("amountCents"),
        }
        return {
            "refund_result": typed,
            "refund": body or typed,
            "refund_error": "",
            "pending_refund": None,
            "tool_calls": [call],
        }

    kind = str(result.get("kind") or "")
    http_status = result.get("http_status")
    if kind == "tool_constraint":
        return _failed(call, "tool_constraint", TOOL_CONSTRAINT_REPLY)
    if kind == "timeout":
        return {
            "refund_result": None,
            "refund": None,
            "refund_error": TIMEOUT_REPLY,
            "pending_refund": None,
            "tool_calls": [call],
        }
    if _switch_off(result):
        return _failed(
            call,
            "backend_policy",
            switch_off_reply(str(state.get("session_id") or "")),
            body=result.get("body"),
        )
    if http_status == 409:
        return _failed(
            call,
            "backend_policy",
            waiting_reply(order, str(result.get("message") or "")),
            body=result.get("body"),
        )
    message = str(result.get("message") or "")
    safe = _safe_java_reason(http_status, message)
    return _failed(call, "backend_policy", safe, body=result.get("body"))


# Kill switch reply. Chat stays open. Do not mention a switch.
def switch_off_reply(session_id: str) -> str:
    session = session_id.strip() or "unknown"
    return (
        f"I can't file refunds in chat right now. Please call {support_phone()} "
        f"and mention session {session}."
    )


def _switch_off(result: dict) -> bool:
    if result.get("code") == "AGENT_REFUNDS_OFF":
        return True
    body = result.get("body")
    return isinstance(body, dict) and body.get("code") == "AGENT_REFUNDS_OFF"


# Called on HTTP 409. Names the order by its items, not by the order id.
def waiting_reply(order: dict | None, java_message: str) -> str:
    label = order_item_label(order)
    named = f"the {label} order" if label else "that order"
    lowered = java_message.lower()
    if "waiting" in lowered:
        status = "That order already has a refund waiting."
    elif "already has a refund" in lowered:
        status = "That order already has a refund."
    else:
        status = "That order already has a refund, or one is waiting."
    return f"I cannot file another refund on {named}. {status} {ONE_REFUND_RULE}"


# Pass a 400 or 404 reason only when it does not mention a token. Auth failures stay generic.
def _safe_java_reason(http_status: int | None, message: str) -> str:
    if http_status in (400, 404) and message and "token" not in message.lower():
        return f"{BACKEND_POLICY_REPLY} {message}"
    return TOOL_CONSTRAINT_REPLY if http_status in (401, 403) else BACKEND_POLICY_REPLY


# Shared failure shape. explain_result reads refund_error and writes the customer sentence.
def _failed(call: dict, blocked: str, reply: str, body=None) -> dict:
    return {
        "refund_result": None,
        "refund": body,
        "refund_error": reply,
        "pending_refund": None,
        "tool_calls": [call],
        "blocked_by": [blocked],
    }
