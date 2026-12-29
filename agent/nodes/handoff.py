"""End the chat with a support number when the assistant cannot finish.

The graph runs this when the customer asks for a person, the request is out of
scope, a refund stalls, or the same failure repeats. The next message in this
visit repeats the handoff instead of starting a new shop turn.
"""

import re

from langchain_core.messages import AIMessage

from config import (
    FRUSTRATION_HANDOFF_COUNT,
    LOAD_ERROR_HANDOFF_COUNT,
    support_phone,
)
from refund.checks import latest_human_text, unresolved_handoff_turns
from state.agent_state import AgentState

# Strip phone numbers from the summary so a review cannot put a different number in the handoff.
PHONE_PATTERN = re.compile(r"\+?\d[\d\s().-]{6,}\d|1-900-[A-Z0-9-]+", re.IGNORECASE)

TRIED_BY_REASON = {
    "asked_for_person": "You asked to speak with a person",
    "out_of_scope": "This chat cannot complete that request",
    "unresolved": "I answered and the need was still unresolved",
    "refund_stall": "I asked for the same missing refund detail and it was still missing",
    "refund_unsupported": "Only one item on an order can get money back",
    "frustration": "I acknowledged the frustration",
    "load_error": "Shop data failed to load twice",
    "handed_off": "This visit already ended with a handoff",
}


# Graph node. Writes the support sentence and marks the visit as handed off.
def handoff(state: AgentState) -> dict:
    reason = state.get("handoff_reason") or _reason(state)
    summary = _customer_need(state)
    tried = TRIED_BY_REASON.get(reason, "I answered from the shop data I could load")
    session_id = state.get("session_id") or ""
    phone = support_phone()
    text = (
        f"I could not finish this in chat. You asked: {summary}. "
        f"What we tried: {tried}. "
        f"Please call {phone} and mention session {session_id}."
    )
    return {
        "messages": [AIMessage(content=text)],
        "handoff": True,
        "handed_off": True,
        "handoff_reason": reason,
        "need_summary": summary,
        "reply": text,
    }


# Same order as route_after_assistant, so the reason matches why the graph came here.
def _reason(state: AgentState) -> str:
    if state.get("asked_for_person"):
        return "asked_for_person"
    if state.get("refund_stall_handoff"):
        return "refund_stall"
    if state.get("refund_handoff"):
        return "refund_unsupported"
    if state.get("out_of_scope"):
        return "out_of_scope"
    if int(state.get("unresolved_turns") or 0) >= unresolved_handoff_turns(state):
        return "unresolved"
    if int(state.get("frustration_count") or 0) >= FRUSTRATION_HANDOFF_COUNT:
        return "frustration"
    if int(state.get("load_error_count") or 0) >= LOAD_ERROR_HANDOFF_COUNT:
        return "load_error"
    if state.get("handed_off"):
        return state.get("handoff_reason") or "handed_off"
    return "handoff"


# A later message in a handed-off visit reuses the saved summary when it is still usable.
def _customer_need(state: AgentState) -> str:
    if state.get("handed_off"):
        saved = _safe_summary(str(state.get("need_summary") or ""))
        if saved != "your request":
            return saved
    return _safe_summary(latest_human_text(state))


# Drop phone numbers, collapse spaces, and keep the summary short.
def _safe_summary(summary: str) -> str:
    cleaned = PHONE_PATTERN.sub("", summary)
    cleaned = " ".join(cleaned.split()).strip(" .")
    if len(cleaned) > 180:
        cleaned = cleaned[:177].rstrip() + "..."
    return cleaned or "your request"
