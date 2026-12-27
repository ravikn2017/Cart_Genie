import re
from datetime import datetime, timedelta, timezone
from typing import Any

from state.agent_state import AgentState

MIN_REASON_LENGTH = 20
DEFAULT_FOLLOW_UP_LIMIT = 5
REFUND_WORDS = re.compile(r"\b(refund|refunds|return|returns|money back)\b", re.IGNORECASE)
POLICY_WORDS = re.compile(r"\b(return policy|refund policy|refund terms|return terms)\b", re.IGNORECASE)
CONFIRM_PHRASES = (
    "yes",
    "yes please",
    "confirm",
    "i confirm",
    "go ahead",
    "please do",
    "do it",
    "file it",
    "please file it",
)
CANCEL_PHRASES = (
    "cancel",
    "cancel the refund",
    "stop",
    "stop the refund",
    "never mind",
    "nevermind",
    "forget it",
)
MISSING_FACT_LABELS = {
    "order": "which order this is about",
    "item": "which item this is about",
    "reason": "what happened",
    "amount": "the partial refund amount",
    "confirm": "a yes to file the restated refund",
}


def empty_proposal() -> dict[str, Any]:
    return {
        "order_id": "",
        "order_item_id": "",
        "amount_cents": None,
        "reason": "",
    }


def normalize_proposal(raw: Any) -> dict[str, Any] | None:
    if raw is None:
        return None
    if hasattr(raw, "model_dump"):
        raw = raw.model_dump()
    if not isinstance(raw, dict):
        return None
    order_id = str(raw.get("order_id") or "").strip()
    reason = str(raw.get("reason") or "").strip()
    item_id = str(raw.get("order_item_id") or "").strip()
    amount = raw.get("amount_cents")
    if amount is not None:
        try:
            amount = int(amount)
        except (TypeError, ValueError):
            amount = None
    if not order_id and not item_id and amount is None and not reason:
        return None
    return {
        "order_id": order_id,
        "order_item_id": item_id,
        "amount_cents": amount,
        "reason": reason,
    }


def proposals_match(left: dict[str, Any] | None, right: dict[str, Any] | None) -> bool:
    if not left or not right:
        return False
    return (
        str(left.get("order_id") or "") == str(right.get("order_id") or "")
        and str(left.get("order_item_id") or "") == str(right.get("order_item_id") or "")
        and left.get("amount_cents") == right.get("amount_cents")
    )


def follow_up_limit(state: AgentState, field: str) -> int:
    raw = (state.get("refund_policy") or {}).get(field)
    try:
        value = int(raw)
    except (TypeError, ValueError):
        return DEFAULT_FOLLOW_UP_LIMIT
    if value < 1 or value > 20:
        return DEFAULT_FOLLOW_UP_LIMIT
    return value


def refund_follow_up_limit(state: AgentState) -> int:
    return follow_up_limit(state, "refundFollowUpLimit")


def order_follow_up_limit(state: AgentState) -> int:
    return follow_up_limit(state, "orderFollowUpLimit")


def is_refund_conversation(state: AgentState, proposal: dict[str, Any] | None = None) -> bool:
    if state.get("refund_mode") or state.get("pending_refund") or state.get("refund_ready") or proposal:
        return True
    current = latest_human_text(state)
    if POLICY_WORDS.search(current):
        return False
    return bool(REFUND_WORDS.search(current))


def merge_proposal(
    previous: dict[str, Any] | None,
    incoming: dict[str, Any] | None,
) -> dict[str, Any] | None:
    left = normalize_proposal(previous)
    right = normalize_proposal(incoming)
    if left is None:
        return right
    if right is None:
        return left
    amount = right.get("amount_cents")
    if amount is None:
        amount = left.get("amount_cents")
    return {
        "order_id": right.get("order_id") or left.get("order_id") or "",
        "order_item_id": right.get("order_item_id") or left.get("order_item_id") or "",
        "amount_cents": amount,
        "reason": right.get("reason") or left.get("reason") or "",
    }


def is_cancel_message(text: str) -> bool:
    cleaned = " ".join(text.strip().lower().rstrip(".!").split())
    return cleaned in CANCEL_PHRASES


def missing_refund_fact(state: AgentState, proposal: dict[str, Any] | None) -> str:
    if normalize_proposal(state.get("pending_refund")):
        return "confirm"
    draft = normalize_proposal(proposal)
    if draft is None or not draft.get("order_id"):
        return "order"
    order = find_order(state.get("orders") or [], str(draft.get("order_id") or ""))
    if order is None:
        return "order"
    if resolve_line(order, draft) is None:
        return "item"
    if len(str(draft.get("reason") or "")) < MIN_REASON_LENGTH:
        return "reason"
    if is_partial(draft) and int(draft.get("amount_cents") or 0) <= 0:
        return "amount"
    return ""


def stall_offer_reply(missing_fact: str) -> str:
    label = MISSING_FACT_LABELS.get(missing_fact, "the missing refund detail")
    return (
        f"I still need {label}. You can answer that, or ask to speak with a person."
    )


def latest_human_text(state: AgentState) -> str:
    for message in reversed(list(state.get("messages") or [])):
        if getattr(message, "type", "") == "human":
            return str(message.content or "")
    return ""


def is_confirmation_message(text: str) -> bool:
    cleaned = " ".join(text.strip().lower().rstrip(".!").split())
    return cleaned in CONFIRM_PHRASES or cleaned.startswith("yes ")


def customer_confirmed_later(state: AgentState) -> bool:
    pending = normalize_proposal(state.get("pending_refund"))
    if pending is None:
        return False
    if state.get("refund_confirmed"):
        return True
    return is_confirmation_message(latest_human_text(state))


def find_order(orders: list[dict[str, Any]], order_id: str) -> dict[str, Any] | None:
    wanted = str(order_id or "")
    for order in orders or []:
        if str(order.get("id") or "") == wanted:
            return order
    return None


def order_lines(order: dict[str, Any]) -> list[dict[str, Any]]:
    items = order.get("items") or []
    return [item for item in items if isinstance(item, dict)]


def find_line(order: dict[str, Any], order_item_id: str) -> dict[str, Any] | None:
    wanted = str(order_item_id or "")
    if not wanted:
        return None
    for line in order_lines(order):
        if str(line.get("id") or "") == wanted:
            return line
    return None


def line_total_cents(line: dict[str, Any]) -> int:
    return int(line.get("unitPriceCents") or 0) * int(line.get("quantity") or 0)


def resolve_line(order: dict[str, Any], proposal: dict[str, Any]) -> dict[str, Any] | None:
    item_id = str(proposal.get("order_item_id") or "")
    if item_id:
        return find_line(order, item_id)
    lines = order_lines(order)
    if len(lines) == 1:
        return lines[0]
    return None


def is_partial(proposal: dict[str, Any]) -> bool:
    return proposal.get("amount_cents") is not None


def resolved_amount_cents(order: dict[str, Any], proposal: dict[str, Any]) -> int:
    if is_partial(proposal):
        return int(proposal.get("amount_cents") or 0)
    return int(order.get("totalCents") or 0)


def parse_created_at(value: Any) -> datetime | None:
    if isinstance(value, datetime):
        created = value
    elif isinstance(value, str) and value.strip():
        text = value.strip().replace("Z", "+00:00")
        try:
            created = datetime.fromisoformat(text)
        except ValueError:
            return None
    else:
        return None
    if created.tzinfo is None:
        return created.replace(tzinfo=timezone.utc)
    return created


def missing_fact_reply(proposal: dict[str, Any], order: dict[str, Any] | None) -> str | None:
    if not proposal.get("order_id"):
        return "Which order should I refund?"
    if order is None:
        return None
    if resolve_line(order, proposal) is None:
        return "Which product on that order should I refund?"
    if len(str(proposal.get("reason") or "")) < MIN_REASON_LENGTH:
        return "What happened, and do you want to keep the item or return it?"
    return None


def validate_refund_facts(state: AgentState, now: datetime | None = None) -> str | None:
    proposal = normalize_proposal(state.get("refund_proposal"))
    if proposal is None:
        return "I need the order, the product, and a reason before I can file a refund."

    order = find_order(state.get("orders") or [], str(proposal.get("order_id") or ""))
    if order is None:
        if not proposal.get("order_id"):
            return "Which order should I refund?"
        return "That order is not in your loaded orders."

    missing = missing_fact_reply(proposal, order)
    if missing:
        return missing

    status = str(order.get("status") or "")
    if status != "PAID":
        return "Only a paid order can be refunded."

    policy = state.get("refund_policy") or {}
    window_days = int(policy.get("refundWindowDays") or 0)
    created = parse_created_at(order.get("createdAt"))
    clock = now or datetime.now(timezone.utc)
    if created is None or window_days < 1 or created < clock - timedelta(days=window_days):
        return "That order is outside the refund window."

    line = resolve_line(order, proposal)
    if line is None:
        return "Which product on that order should I refund?"

    reason = str(proposal.get("reason") or "")
    if len(reason) < MIN_REASON_LENGTH:
        return "The refund reason must be at least 20 characters."

    if is_partial(proposal):
        if not proposal.get("order_item_id") and len(order_lines(order)) != 1:
            return "A partial refund needs the product line."
        if not bool(policy.get("allowPartialRefund")):
            return "Partial refunds are not allowed."
        amount = int(proposal.get("amount_cents") or 0)
        cap = line_total_cents(line)
        max_percent = int(policy.get("maxPartialPercent") or 0)
        max_partial = cap * max_percent // 100
        if amount <= 0:
            return "The partial refund amount must be greater than 0."
        if amount > cap or amount > max_partial:
            return "That amount is over the partial refund limit for this item."
    return None


def validate_proposal(state: AgentState, now: datetime | None = None) -> str | None:
    facts_error = validate_refund_facts(state, now=now)
    if facts_error:
        return facts_error
    if not customer_confirmed_later(state):
        return "Please confirm the restated refund before I file it."
    return None


def refund_amount_for(state: AgentState) -> int:
    proposal = normalize_proposal(state.get("refund_proposal")) or empty_proposal()
    order = find_order(state.get("orders") or [], str(proposal.get("order_id") or ""))
    if order is None:
        return 0
    return resolved_amount_cents(order, proposal)
