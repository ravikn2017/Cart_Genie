"""File a confirmed refund through the refund MCP server.

The graph runs this only after the customer confirmed and `validate_proposal`
passed. This node checks the proposal again, mints a short agent token, and
calls `file_refund_request`. `explain_result` then writes the customer sentence.
"""

from mcp_client.refund_client import file_refund_request
from refund.checks import (
    correct_whole_order_flag,
    find_order,
    map_proposal_to_java,
    normalize_proposal,
    order_item_label,
    validate_proposal,
)
from refund.stand_in_token import mint_agent_token
from state.agent_state import AgentState

TOOL_CONSTRAINT_REPLY = "The refund could not be filed. You can talk to a person."
BACKEND_POLICY_REPLY = "The refund could not be filed."
ONE_REFUND_RULE = "An order can have only one refund."
TIMEOUT_REPLY = "I could not confirm whether it was filed."


# Graph node. A validation miss never calls Java. A Java refusal is stored as refund_error.
def file_refund(state: AgentState) -> dict:
    proposal = correct_whole_order_flag(state) or normalize_proposal(state.get("refund_proposal")) or {}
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
    # The router already checked this. Check again so a stale proposal cannot be filed.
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

    try:
        # The customer token is exchanged for a short token that can file this refund.
        agent_token = mint_agent_token(str(state.get("access_token") or ""))
    except Exception:
        call["status"] = None
        return _failed(call, "tool_constraint", TOOL_CONSTRAINT_REPLY)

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
