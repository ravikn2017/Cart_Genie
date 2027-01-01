"""Keep each customer's chat in memory for the next turn.

`app/main.py` calls `get` before the graph, `save` after a signed-in turn,
`claim_confirmation` when the customer clicks the refund card, and `end` when
the UI closes the chat. The store lives in this process. A restart
clears every session.
"""

from dataclasses import dataclass, field, replace
from hmac import compare_digest
from threading import Lock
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
    # Refund card the customer can click, with its one-time id. None when no card is active.
    confirmation: dict[str, Any] | None = None
    # Card ids already clicked in this visit. None of them can file again.
    used_confirmations: frozenset[str] = frozenset()


# Keyed by customer id and session id together, so a guessed session id
# cannot open another customer's chat.
_sessions: dict[tuple[str, str], Session] = {}
# FastAPI runs each request in its own thread. Without this, a double click could claim a card twice.
_lock = Lock()


# Customer id comes first so the pair is unique even when two customers reuse a session id.
def _key(session_id: str, customer_id: str) -> tuple[str, str]:
    return (customer_id, session_id)


# Idle longer than SESSION_IDLE_SECONDS (default 30 minutes) starts a fresh chat.
def _expired(session: Session, now: float) -> bool:
    return (now - session.last_seen) > session_idle_seconds()


# Called before each chat turn. Returns a copy so the turn cannot change the stored session.
def get(session_id: str, customer_id: str) -> Session:
    with _lock:
        session = _live(session_id, customer_id)
        return _copy(session) if session else Session()


# Called when the customer clicks Yes or No. The id works once, for this customer and visit only.
# Returns the session with the refund the card showed, or None when the click must be refused.
def claim_confirmation(session_id: str, customer_id: str, confirmation_id: str) -> Session | None:
    with _lock:
        session = _live(session_id, customer_id)
        if session is None or not session.confirmation or not session.pending_refund:
            return None
        active = str(session.confirmation.get("id") or "")
        if not active or not compare_digest(active.encode(), confirmation_id.encode()):
            return None
        session.used_confirmations = session.used_confirmations | {active}
        claimed = _copy(session)
        session.confirmation = None
        return claimed


# The caller holds the lock. An expired session is dropped here.
def _live(session_id: str, customer_id: str) -> Session | None:
    if not session_id or not customer_id:
        return None
    key = _key(session_id, customer_id)
    session = _sessions.get(key)
    if session is not None and _expired(session, time()):
        del _sessions[key]
        return None
    return session


def _copy(session: Session) -> Session:
    return replace(
        session,
        messages=list(session.messages),
        refund_draft=dict(session.refund_draft) if session.refund_draft else None,
        refund_offer=dict(session.refund_offer) if session.refund_offer else None,
        pending_refund=dict(session.pending_refund) if session.pending_refund else None,
        confirmation=dict(session.confirmation) if session.confirmation else None,
    )


# Called after a signed-in turn. Replaces the whole session and refreshes last_seen.
# Returns the refund card that is now active, if any.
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
    confirmation: dict[str, Any] | None = None,
) -> dict[str, Any] | None:
    if not session_id or not customer_id:
        return None
    stored_pending = dict(pending_refund) if pending_refund else None
    stored_draft = dict(refund_draft) if refund_draft else None
    stored_card = dict(confirmation) if confirmation else None
    key = _key(session_id, customer_id)
    with _lock:
        previous = _sessions.get(key)
        used = previous.used_confirmations if previous else frozenset()
        # A chat turn that was already running when the card was clicked must not bring it back.
        if stored_card and stored_card.get("id") in used:
            stored_card = None
            stored_pending = None
        _sessions[key] = Session(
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
            confirmation=stored_card,
            used_confirmations=used,
        )
    return dict(stored_card) if stored_card else None


# Called by POST /chat/end. The next chat with this id starts empty.
def end(session_id: str, customer_id: str) -> None:
    if not session_id or not customer_id:
        return
    with _lock:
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
