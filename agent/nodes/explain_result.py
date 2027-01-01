"""Turn Java's refund result into the sentence the customer hears.

The graph runs this after `file_refund`. It does not call Java again.
"""

from langchain_core.messages import AIMessage

from state.agent_state import AgentState

TIMEOUT_REPLY = "I could not confirm whether it was filed."


# Graph node. Approved and waiting statuses get a fixed sentence. Anything else uses the error.
def explain_result(state: AgentState) -> dict:
    result = state.get("refund_result") or {}
    status = str(result.get("status") or "")
    amount = int(result.get("amount_cents") or result.get("amountCents") or 0)
    if status in {"AUTO_APPROVED", "APPROVED"}:
        text = f"The refund of {amount} cents has been returned."
    elif status == "PENDING_APPROVAL":
        text = f"The refund request of {amount} cents is waiting for a store manager."
    else:
        text = str(state.get("refund_error") or "The refund could not be filed.")
        # A timeout must not claim the refund failed. The filing may still have gone through.
        if "could not confirm" in text.lower():
            text = TIMEOUT_REPLY
    return {
        "messages": [AIMessage(content=text)],
        "reply": text,
        # This refund is finished either way. Clear it so the next turn starts without a checklist.
        "pending_refund": None,
        "refund_mode": False,
        "refund_draft": None,
        "refund_offer": None,
        "refund_missing_fact": "",
        "refund_stall_count": 0,
    }
