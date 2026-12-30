"""Read refund facts from the chat and decide whether a proposal can be filed.

The assistant, the graph router, `file_refund`, and `handoff` call these helpers.
`app/main.py` calls `latest_human_text` for the flight record. Nothing here
calls Java. The checks only read `AgentState` and the customer's messages.
"""

import re
from datetime import datetime, timedelta, timezone
from typing import Any

from config import (
    MAX_UNRESOLVED_HANDOFF_TURNS,
    MIN_UNRESOLVED_HANDOFF_TURNS,
    UNRESOLVED_HANDOFF_TURNS,
)
from state.agent_state import AgentState

MIN_REASON_LENGTH = 20
DEFAULT_FOLLOW_UP_LIMIT = 5
REFUND_WORDS = re.compile(r"\b(refund|refunds|return|returns|money back)\b", re.IGNORECASE)
# A policy question is not a refund request, even when it uses the word refund.
POLICY_WORDS = re.compile(r"\b(return policy|refund policy|refund terms|return terms)\b", re.IGNORECASE)
WHOLE_ORDER_WORDS = re.compile(
    r"\b(whole order|entire order|all items|everything on (that|the) order|return (the )?whole)\b",
    re.IGNORECASE,
)
ONE_UNIT_WORDS = re.compile(
    r"\b(one unit|one of (them|the)|only one|a single unit|1 unit)\b",
    re.IGNORECASE,
)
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
# A "yes" may be followed only by these words. Anything else could be a change to the refund.
AGREEMENT_WORDS = frozenset(
    "yes yeah yep ok okay sure please confirm confirmed i do it that this go ahead file "
    "the refund correct right is thanks thank you".split()
)
# Signs that the customer is changing or refusing the restated refund, even after a "yes".
CHANGE_WORDS = re.compile(
    r"\d|[$%]|\b(but|instead|change|make|rather|actually|wait|more|less|half|percent|"
    r"full|whole|entire|no|not|don'?t|cancel|stop)\b",
    re.IGNORECASE,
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
    "resolution": "whether you want to keep the item or return it",
    "damage": "how bad the problem is",
    "amount": "the partial refund amount",
    "confirm": "a yes to file the restated refund",
}
KEEP_OR_RETURN_QUESTION = "Do you want to keep the item or return it?"
KEEP_AMOUNT_QUESTION = "How much of the item's price would you like back?"
UNSUPPORTED_ITEM_RETURN = (
    "I cannot return one item from that order. You can return the whole order, "
    "keep the item and get part of its price back, or talk to a person."
)
UNSUPPORTED_SEVERAL_PARTIALS = (
    "Only one item on an order can get money back. A person needs to handle a refund "
    "for several items."
)


# Blank proposal used when a field is missing. Callers fill it from the chat.
def empty_proposal() -> dict[str, Any]:
    return {
        "order_id": "",
        "order_item_id": "",
        "amount_cents": None,
        "reason": "",
        "whole_order": False,
        "keep_item": None,
        "damage_known": False,
    }


# Turns a model object or dict into the same fields. An empty proposal returns None.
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
    whole_order = bool(raw.get("whole_order"))
    keep_item = raw.get("keep_item")
    keep_item = None if keep_item is None else bool(keep_item)
    damage_known = bool(raw.get("damage_known"))
    # An amount means money back on one item. It cannot also be a whole-order return.
    if amount is not None:
        whole_order = False
        keep_item = True
    # Keeping the item and returning the whole order cannot both be true.
    if keep_item:
        whole_order = False
    if (
        not order_id
        and not item_id
        and amount is None
        and not reason
        and not whole_order
        and keep_item is None
        and not damage_known
    ):
        return None
    return {
        "order_id": order_id,
        "order_item_id": item_id,
        "amount_cents": amount,
        "reason": reason,
        "whole_order": whole_order,
        "keep_item": keep_item,
        "damage_known": damage_known,
    }


# True when two proposals name the same order, item, amount, and whole-order flag. Reason is ignored.
def proposals_match(left: dict[str, Any] | None, right: dict[str, Any] | None) -> bool:
    if not left or not right:
        return False
    return (
        str(left.get("order_id") or "") == str(right.get("order_id") or "")
        and str(left.get("order_item_id") or "") == str(right.get("order_item_id") or "")
        and left.get("amount_cents") == right.get("amount_cents")
        and bool(left.get("whole_order")) == bool(right.get("whole_order"))
    )


# Reads a follow-up limit from the refund terms. A missing or out-of-range value uses 5.
def follow_up_limit(state: AgentState, field: str) -> int:
    raw = (state.get("refund_policy") or {}).get(field)
    try:
        value = int(raw)
    except (TypeError, ValueError):
        return DEFAULT_FOLLOW_UP_LIMIT
    if value < 1 or value > 20:
        return DEFAULT_FOLLOW_UP_LIMIT
    return value


# Called by the assistant stall check. How many times the same missing refund fact may repeat.
def refund_follow_up_limit(state: AgentState) -> int:
    return follow_up_limit(state, "refundFollowUpLimit")


# Same lookup for order follow-ups. The assistant currently keeps that counter from the session.
def order_follow_up_limit(state: AgentState) -> int:
    return follow_up_limit(state, "orderFollowUpLimit")


# Unanswered turns before a handoff, from the admin policy. A missing or out-of-range value uses 3.
def unresolved_handoff_turns(state: AgentState) -> int:
    raw = (state.get("refund_policy") or {}).get("unresolvedHandoffTurns")
    try:
        value = int(raw)
    except (TypeError, ValueError):
        return UNRESOLVED_HANDOFF_TURNS
    if value < MIN_UNRESOLVED_HANDOFF_TURNS or value > MAX_UNRESOLVED_HANDOFF_TURNS:
        return UNRESOLVED_HANDOFF_TURNS
    return value


# True when this visit is already collecting a refund, or the latest message asks for one.
def is_refund_conversation(state: AgentState, proposal: dict[str, Any] | None = None) -> bool:
    if state.get("refund_mode") or state.get("pending_refund") or state.get("refund_ready") or proposal:
        return True
    current = latest_human_text(state)
    if POLICY_WORDS.search(current):
        return False
    return bool(REFUND_WORDS.search(current))


# Looks through every customer message. A later short answer does not erase an earlier whole-order ask.
def customer_said_whole_order(state: AgentState) -> bool:
    for message in list(state.get("messages") or []):
        if getattr(message, "type", "") != "human":
            continue
        if WHOLE_ORDER_WORDS.search(str(getattr(message, "content", "") or "")):
            return True
    return False


# Called on this turn's model proposal. Whole-order words in the latest message set the flag.
def mark_whole_order_from_message(proposal: dict[str, Any] | None, text: str) -> dict[str, Any] | None:
    draft = normalize_proposal(proposal)
    if draft is None:
        return None
    if draft.get("amount_cents") is not None or draft.get("keep_item"):
        draft["whole_order"] = False
        return draft
    if WHOLE_ORDER_WORDS.search(text or ""):
        draft["whole_order"] = True
        draft["order_item_id"] = ""
        return draft
    draft["whole_order"] = False
    return draft


# Called before validation. Fixes whole_order from the customer's words and fills a named line.
def correct_whole_order_flag(state: AgentState) -> dict[str, Any] | None:
    proposal = normalize_proposal(state.get("refund_proposal"))
    if proposal is None:
        return None
    if proposal.get("amount_cents") is not None or proposal.get("keep_item"):
        proposal["whole_order"] = False
    elif customer_said_whole_order(state):
        proposal["whole_order"] = True
        proposal["order_item_id"] = ""
    else:
        proposal["whole_order"] = False
        if not proposal.get("order_item_id"):
            order = find_order(state.get("orders") or [], str(proposal.get("order_id") or ""))
            if order is not None:
                text = " ".join(
                    str(getattr(message, "content", "") or "")
                    for message in list(state.get("messages") or [])
                    if getattr(message, "type", "") == "human"
                )
                named = named_order_lines(order, text)
                if len(named) == 1:
                    proposal["order_item_id"] = str(named[0].get("id") or "")
    # Write the corrected proposal back so later checks see the same facts.
    state["refund_proposal"] = proposal
    pending = normalize_proposal(state.get("pending_refund"))
    if pending is not None:
        pending["whole_order"] = proposal["whole_order"]
        pending["order_item_id"] = proposal["order_item_id"]
        state["pending_refund"] = pending
    return proposal


# Keeps facts already collected. A new non-empty field replaces the old one.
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
    keep_item = right.get("keep_item")
    if keep_item is None and not right.get("whole_order"):
        keep_item = left.get("keep_item")
    amount = right.get("amount_cents")
    # A customer who now wants to return the item no longer wants the earlier partial amount.
    if amount is None and keep_item is not False and not right.get("whole_order"):
        amount = left.get("amount_cents")
    whole_order = bool(right.get("whole_order") or left.get("whole_order"))
    if amount is not None or keep_item:
        whole_order = False
    item_id = right.get("order_item_id") or left.get("order_item_id") or ""
    if whole_order:
        item_id = ""
    return {
        "order_id": right.get("order_id") or left.get("order_id") or "",
        "order_item_id": item_id,
        "amount_cents": amount,
        "reason": right.get("reason") or left.get("reason") or "",
        "whole_order": whole_order,
        "keep_item": keep_item,
        "damage_known": bool(right.get("damage_known") or left.get("damage_known")),
    }


# True only for a short cancel phrase. A longer sentence that mentions cancel is not enough.
def is_cancel_message(text: str) -> bool:
    cleaned = " ".join(text.strip().lower().rstrip(".!").split())
    return cleaned in CANCEL_PHRASES


# Names the next missing refund fact. A pending restatement waits for confirmation.
def missing_refund_fact(state: AgentState, proposal: dict[str, Any] | None) -> str:
    if normalize_proposal(state.get("pending_refund")):
        return "confirm"
    draft = normalize_proposal(proposal)
    if draft is None or not draft.get("order_id"):
        return "order"
    order = find_order(state.get("orders") or [], str(draft.get("order_id") or ""))
    if order is None:
        return "order"
    if not draft.get("whole_order") and resolve_line(order, draft) is None:
        return "item"
    if len(str(draft.get("reason") or "")) < MIN_REASON_LENGTH:
        return "reason"
    if is_partial(draft) and int(draft.get("amount_cents") or 0) <= 0:
        return "amount"
    if draft.get("amount_cents") is None and not draft.get("whole_order"):
        if draft.get("keep_item") is None:
            return "resolution"
        if draft.get("keep_item"):
            return "amount"
    return ""


# Called when the same missing fact has been asked enough times. Offers a person before handoff.
def stall_offer_reply(missing_fact: str) -> str:
    label = MISSING_FACT_LABELS.get(missing_fact, "the missing refund detail")
    return (
        f"I still need {label}. You can answer that, or ask to speak with a person."
    )


# Called by the assistant, handoff, and the flight record. Returns the latest customer message.
def latest_human_text(state: AgentState) -> str:
    for message in reversed(list(state.get("messages") or [])):
        if getattr(message, "type", "") == "human":
            return str(message.content or "")
    return ""


# True for a plain yes. "yes please file it" confirms. "yes but make it 50%" does not.
def is_confirmation_message(text: str) -> bool:
    cleaned = " ".join(text.strip().lower().rstrip(".!").split())
    if cleaned in CONFIRM_PHRASES:
        return True
    words = re.findall(r"[^\s,.!]+", cleaned)
    return bool(words) and words[0] == "yes" and all(word in AGREEMENT_WORDS for word in words)


# True when the message carries an amount or a word that changes or refuses the refund.
def changes_the_refund(text: str) -> bool:
    return bool(CHANGE_WORDS.search((text or "").replace("\u2019", "'")))


# True when two proposals would file the same refund. A blank item id on a one-line order is the same item.
def same_refund(state: AgentState, left: dict[str, Any] | None, right: dict[str, Any] | None) -> bool:
    if proposals_match(left, right):
        return True
    if not left or not right or str(left.get("order_id") or "") != str(right.get("order_id") or ""):
        return False
    order = find_order(state.get("orders") or [], str(left.get("order_id") or ""))
    if order is None:
        return False
    mapped = map_proposal_to_java(order, left)
    return mapped is not None and mapped == map_proposal_to_java(order, right)


# Filing needs a restatement from an earlier turn, then a yes on this later turn.
def customer_confirmed_later(state: AgentState) -> bool:
    pending = normalize_proposal(state.get("pending_refund"))
    if pending is None:
        return False
    text = latest_human_text(state)
    # The model's flag cannot confirm a message that also changes the refund.
    if changes_the_refund(text):
        return False
    return bool(state.get("refund_confirmed")) or is_confirmation_message(text)


# Finds one of this customer's loaded orders. An unknown id returns None.
def find_order(orders: list[dict[str, Any]], order_id: str) -> dict[str, Any] | None:
    wanted = str(order_id or "")
    for order in orders or []:
        if str(order.get("id") or "") == wanted:
            return order
    return None


# Drops any order item that is not a dict.
def order_lines(order: dict[str, Any]) -> list[dict[str, Any]]:
    items = order.get("items") or []
    return [item for item in items if isinstance(item, dict)]


# Names an order by its items. Used in customer replies so the order id stays hidden.
def order_item_label(order: dict[str, Any] | None) -> str:
    if not order:
        return ""
    return _order_item_names(order_lines(order))


# Finds one line on an order. A blank id returns None.
def find_line(order: dict[str, Any], order_item_id: str) -> dict[str, Any] | None:
    wanted = str(order_item_id or "")
    if not wanted:
        return None
    for line in order_lines(order):
        if str(line.get("id") or "") == wanted:
            return line
    return None


# Price times quantity. Partial refunds cannot exceed this line total.
def line_total_cents(line: dict[str, Any]) -> int:
    return int(line.get("unitPriceCents") or 0) * int(line.get("quantity") or 0)


# Picks the line a proposal is about. A one-line order needs no item id.
def resolve_line(order: dict[str, Any], proposal: dict[str, Any]) -> dict[str, Any] | None:
    if proposal.get("whole_order"):
        lines = order_lines(order)
        return lines[0] if lines else None
    item_id = str(proposal.get("order_item_id") or "")
    if item_id:
        return find_line(order, item_id)
    lines = order_lines(order)
    if len(lines) == 1:
        return lines[0]
    return None


# A partial refund has an amount and is not a whole-order return.
def is_partial(proposal: dict[str, Any]) -> bool:
    return proposal.get("amount_cents") is not None and not proposal.get("whole_order")


# Amount the customer will hear in the restatement. A whole-order return uses the order total.
def resolved_amount_cents(order: dict[str, Any], proposal: dict[str, Any]) -> int:
    mapped = map_proposal_to_java(order, proposal)
    if mapped is None:
        return 0
    if mapped.get("amount_cents") is None:
        return int(order.get("totalCents") or 0)
    return int(mapped.get("amount_cents") or 0)


# Maps a chat proposal to Java's fields. None means this return shape is not supported.
def map_proposal_to_java(order: dict[str, Any], proposal: dict[str, Any]) -> dict[str, Any] | None:
    draft = normalize_proposal(proposal) or empty_proposal()
    lines = order_lines(order)
    if draft.get("whole_order"):
        return {"order_item_id": None, "amount_cents": None}
    amount = draft.get("amount_cents")
    # Keeping the item without an amount must never be filed as a full return.
    if amount is None and draft.get("keep_item"):
        return None
    item_id = str(draft.get("order_item_id") or "")
    if amount is not None and item_id:
        return {"order_item_id": item_id, "amount_cents": int(amount)}
    if amount is not None and not item_id and len(lines) == 1:
        return {"order_item_id": str(lines[0].get("id") or ""), "amount_cents": int(amount)}
    if amount is None and item_id:
        line = find_line(order, item_id)
        # A full return of one item is allowed only when that is the whole order.
        if line is not None and len(lines) == 1 and int(line.get("quantity") or 0) == 1:
            return {"order_item_id": None, "amount_cents": None}
        return None
    if amount is None and not item_id and len(lines) == 1 and int(lines[0].get("quantity") or 0) == 1:
        return {"order_item_id": None, "amount_cents": None}
    return None


# Lines whose name or sku appears in the customer's text.
def named_order_lines(order: dict[str, Any], text: str) -> list[dict[str, Any]]:
    lowered = (text or "").lower()
    named = []
    for line in order_lines(order):
        name = str(line.get("name") or "").strip().lower()
        sku = str(line.get("sku") or "").strip().lower()
        if (name and name in lowered) or (sku and sku in lowered):
            named.append(line)
    return named


# A partial refund that names more than one item needs a person.
def several_partials_requested(state: AgentState, order: dict[str, Any], proposal: dict[str, Any]) -> bool:
    if not is_partial(proposal) and not proposal.get("keep_item"):
        return False
    text = " ".join(
        str(getattr(message, "content", "") or "")
        for message in list(state.get("messages") or [])
        if getattr(message, "type", "") == "human"
    )
    return len(named_order_lines(order, text)) > 1


# Returning one item from a multi-item order, or one unit from a quantity above 1, is not supported.
def unsupported_item_return(state: AgentState, order: dict[str, Any], proposal: dict[str, Any]) -> bool:
    if proposal.get("whole_order") or is_partial(proposal):
        return False
    lines = order_lines(order)
    line = resolve_line(order, proposal)
    if line is None:
        return False
    if len(lines) > 1:
        return True
    if int(line.get("quantity") or 0) > 1:
        return True
    return bool(ONE_UNIT_WORDS.search(latest_human_text(state)))


# Reads the order date. A value with no timezone is treated as UTC.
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


# Soft follow-up questions. A missing order that is not in the loaded list is left to the caller.
def missing_fact_reply(proposal: dict[str, Any], order: dict[str, Any] | None) -> str | None:
    if not proposal.get("order_id"):
        return "Which order should I refund?"
    if order is None:
        return None
    if not proposal.get("whole_order") and resolve_line(order, proposal) is None:
        return "Which product on that order should I refund?"
    if len(str(proposal.get("reason") or "")) < MIN_REASON_LENGTH:
        return "What happened, and do you want to keep the item or return it?"
    return None


# Restates the refund in item names and cents, then asks the customer to confirm.
def confirmation_reply(state: AgentState) -> str:
    proposal = normalize_proposal(state.get("refund_proposal")) or empty_proposal()
    order = find_order(state.get("orders") or [], str(proposal.get("order_id") or ""))
    if order is None:
        return "Please confirm the restated refund."
    lines = order_lines(order)
    amount = resolved_amount_cents(order, proposal)
    if proposal.get("whole_order") or (
        not is_partial(proposal) and map_proposal_to_java(order, proposal) == {"order_item_id": None, "amount_cents": None}
    ):
        names = _order_item_names(lines)
        item_word = "item" if len(lines) == 1 else "items"
        named = f" of {names}" if names else ""
        return (
            f"whole order{named}, {len(lines)} {item_word}, "
            f"{amount} cents. Please confirm."
        )
    line = resolve_line(order, proposal)
    name = str((line or {}).get("name") or "the item")
    text = f"partial refund of {amount} cents on {name}."
    if len(lines) > 1:
        text += " After this refund, no other refund is possible on this order."
    offer = state.get("refund_offer") or {}
    if offer.get("manager_only") and offer.get("order_item_id") == str((line or {}).get("id") or ""):
        text += " A store manager will decide this request."
    return f"{text} Please confirm."


# Checks the shop facts. Confirmation is checked separately by validate_proposal.
def validate_refund_facts(state: AgentState, now: datetime | None = None) -> str | None:
    proposal = correct_whole_order_flag(state)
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

    if several_partials_requested(state, order, proposal):
        return UNSUPPORTED_SEVERAL_PARTIALS

    # No amount could mean a full return or an unnamed partial. Ask instead of assuming.
    if proposal.get("amount_cents") is None and not proposal.get("whole_order"):
        if proposal.get("keep_item") is None:
            return KEEP_OR_RETURN_QUESTION
        if proposal.get("keep_item"):
            if not bool(policy.get("allowPartialRefund")):
                return "Partial refunds are not allowed."
            return KEEP_AMOUNT_QUESTION

    if unsupported_item_return(state, order, proposal):
        return UNSUPPORTED_ITEM_RETURN

    line = resolve_line(order, proposal)
    if line is None and not proposal.get("whole_order"):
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
        cap_line = line if line is not None else resolve_line(order, proposal)
        if cap_line is None:
            return "A partial refund needs the product line."
        cap = line_total_cents(cap_line)
        max_percent = int(policy.get("maxPartialPercent") or 0)
        max_partial = cap * max_percent // 100
        if amount <= 0:
            return "The partial refund amount must be greater than 0."
        if amount > cap or amount > max_partial:
            return "That amount is over the partial refund limit for this item."

    if map_proposal_to_java(order, proposal) is None:
        return UNSUPPORTED_ITEM_RETURN
    return None


# Called by the graph router and file_refund. None means the refund may be filed.
def validate_proposal(state: AgentState, now: datetime | None = None) -> str | None:
    facts_error = validate_refund_facts(state, now=now)
    if facts_error:
        return facts_error
    if not customer_confirmed_later(state):
        return "Please confirm the restated refund before I file it."
    return None


# Amount stored on the turn after the customer confirms. 0 when the order cannot be found.
def refund_amount_for(state: AgentState) -> int:
    proposal = normalize_proposal(state.get("refund_proposal")) or empty_proposal()
    order = find_order(state.get("orders") or [], str(proposal.get("order_id") or ""))
    if order is None:
        return 0
    return resolved_amount_cents(order, proposal)


# Joins item names for a customer sentence. Quantity is included when it is more than 1.
def _order_item_names(lines: list[dict[str, Any]]) -> str:
    names: list[str] = []
    for line in lines:
        name = str(line.get("name") or "").strip()
        if not name:
            continue
        quantity = int(line.get("quantity") or 0)
        names.append(f"{quantity} {name}" if quantity > 1 else name)
    if not names:
        return ""
    if len(names) == 1:
        return names[0]
    return ", ".join(names[:-1]) + " and " + names[-1]
