"""Keep each customer's chat in memory for the next turn.

`app/main.py` calls `get` before the graph, `save` after a signed-in turn, and
`end` when the UI closes the chat. The store lives in this process. A restart
clears every session.
"""

from dataclasses import dataclass, field
from time import time
from typing import Any

from langchain_core.messages import AIMessage, AnyMessage, HumanMessage

from config import session_idle_seconds


@dataclass
class Session:
    messages: list[AnyMessage] = field(default_factory=list)
    last_seen: float = 0.0
    unresolved_turns: int = 0
    frustration_count: int = 0
    load_error_count: int = 0
    refund_follow_ups: int = 0
    order_follow_ups: int = 0
    refund_mode: bool = False
    refund_draft: dict[str, Any] | None = None
    refund_offer: dict[str, Any] | None = None
    refund_missing_fact: str = ""
    refund_stall_count: int = 0
    handed_off: bool = False
    handoff_reason: str = ""
    need_summary: str = ""
    pending_refund: dict[str, Any] | None = None


# Keyed by customer id and session id together, so a guessed session id
# cannot open another customer's chat.
_sessions: dict[tuple[str, str], Session] = {}


# Customer id comes first so the pair is unique even when two customers reuse a session id.
def _key(session_id: str, customer_id: str) -> tuple[str, str]:
    return (customer_id, session_id)


# Idle longer than SESSION_IDLE_SECONDS (default 30 minutes) starts a fresh chat.
def _expired(session: Session, now: float) -> bool:
    return (now - session.last_seen) > session_idle_seconds()


# Called before each chat turn. Returns a copy so the turn cannot change the stored session.
def get(session_id: str, customer_id: str) -> Session:
    if not session_id or not customer_id:
        return Session()
    key = _key(session_id, customer_id)
    session = _sessions.get(key)
    if session is None:
        return Session()
    now = time()
    if _expired(session, now):
        del _sessions[key]
        return Session()
    pending = dict(session.pending_refund) if session.pending_refund else None
    draft = dict(session.refund_draft) if session.refund_draft else None
    return Session(
        messages=list(session.messages),
        last_seen=session.last_seen,
        unresolved_turns=session.unresolved_turns,
        frustration_count=session.frustration_count,
        load_error_count=session.load_error_count,
        refund_follow_ups=session.refund_follow_ups,
        order_follow_ups=session.order_follow_ups,
        refund_mode=session.refund_mode,
        refund_draft=draft,
        refund_offer=dict(session.refund_offer) if session.refund_offer else None,
        refund_missing_fact=session.refund_missing_fact,
        refund_stall_count=session.refund_stall_count,
        handed_off=session.handed_off,
        handoff_reason=session.handoff_reason,
        need_summary=session.need_summary,
        pending_refund=pending,
    )


# Called after a signed-in turn. Replaces the whole session and refreshes last_seen.
def save(
    session_id: str,
    customer_id: str,
    messages: list[AnyMessage],
    *,
    unresolved_turns: int = 0,
    frustration_count: int = 0,
    load_error_count: int = 0,
    refund_follow_ups: int = 0,
    order_follow_ups: int = 0,
    refund_mode: bool = False,
    refund_draft: dict[str, Any] | None = None,
    refund_offer: dict[str, Any] | None = None,
    refund_missing_fact: str = "",
    refund_stall_count: int = 0,
    handed_off: bool = False,
    handoff_reason: str = "",
    need_summary: str = "",
    pending_refund: dict[str, Any] | None = None,
) -> None:
    if not session_id or not customer_id:
        return
    stored_pending = dict(pending_refund) if pending_refund else None
    stored_draft = dict(refund_draft) if refund_draft else None
    _sessions[_key(session_id, customer_id)] = Session(
        messages=_copy_messages(messages),
        last_seen=time(),
        unresolved_turns=unresolved_turns,
        frustration_count=frustration_count,
        load_error_count=load_error_count,
        refund_follow_ups=refund_follow_ups,
        order_follow_ups=order_follow_ups,
        refund_mode=refund_mode,
        refund_draft=stored_draft,
        refund_offer=dict(refund_offer) if refund_offer else None,
        refund_missing_fact=refund_missing_fact,
        refund_stall_count=refund_stall_count,
        handed_off=handed_off,
        handoff_reason=handoff_reason,
        need_summary=need_summary,
        pending_refund=stored_pending,
    )


# Called by POST /chat/end. The next chat with this id starts empty.
def end(session_id: str, customer_id: str) -> None:
    if not session_id or not customer_id:
        return
    _sessions.pop(_key(session_id, customer_id), None)


# Called by tests so one test does not see another test's chat.
def reset() -> None:
    _sessions.clear()


# Store only the text and the role. Extra message fields from the graph are dropped.
def _copy_messages(messages: list[AnyMessage]) -> list[AnyMessage]:
    copied: list[AnyMessage] = []
    for message in messages:
        content = str(message.content)
        if isinstance(message, HumanMessage) or getattr(message, "type", "") == "human":
            copied.append(HumanMessage(content=content))
        else:
            copied.append(AIMessage(content=content))
    return copied
