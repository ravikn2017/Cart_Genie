from langchain_core.messages import AIMessage

from state.agent_state import AgentState


def explain_result(state: AgentState) -> dict:
    result = state.get("refund_result") or {}
    status = str(result.get("status") or "")
    amount = int(result.get("amount_cents") or 0)
    if status == "AUTO_APPROVED":
        text = (
            f"The fake refund of {amount} cents is AUTO_APPROVED for this learning phase. "
            "No real money moved."
        )
    elif status == "PENDING_APPROVAL":
        text = (
            f"The refund request of {amount} cents is waiting for a store manager."
        )
    else:
        text = str(state.get("refund_error") or "The refund could not be filed.")
    return {
        "messages": [AIMessage(content=text)],
        "reply": text,
        "pending_refund": None,
    }
