from uuid import uuid4

from config import fake_auto_refund_limit_cents
from refund.checks import normalize_proposal, refund_amount_for, validate_proposal
from state.agent_state import AgentState


def file_refund(state: AgentState) -> dict:
    proposal = normalize_proposal(state.get("refund_proposal")) or {}
    call = {
        "name": "file_refund",
        "arguments": {
            "order_id": str(proposal.get("order_id") or ""),
            "order_item_id": str(proposal.get("order_item_id") or ""),
            "amount_cents": proposal.get("amount_cents"),
            "reason": str(proposal.get("reason") or ""),
        },
        "status": None,
    }
    error = validate_proposal(state)
    if error:
        return {
            "refund_result": None,
            "refund": None,
            "refund_error": error,
            "pending_refund": None,
            "tool_calls": [call],
            "blocked_by": ["input_validation"],
        }

    amount = refund_amount_for(state)
    status = (
        "AUTO_APPROVED"
        if amount <= fake_auto_refund_limit_cents()
        else "PENDING_APPROVAL"
    )
    result = {
        "status": status,
        "refund_id": str(uuid4()),
        "amount_cents": amount,
    }
    return {
        "refund_result": result,
        "refund": result,
        "refund_error": "",
        "pending_refund": None,
        "tool_calls": [call],
    }
