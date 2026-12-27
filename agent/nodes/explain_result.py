from langchain_core.messages import AIMessage

from state.agent_state import AgentState

TIMEOUT_REPLY = "I could not confirm whether it was filed."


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
        if "could not confirm" in text.lower():
            text = TIMEOUT_REPLY
    return {
        "messages": [AIMessage(content=text)],
        "reply": text,
        "pending_refund": None,
    }
