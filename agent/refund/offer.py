"""Work out the partial refund the assistant offers when the customer keeps an item.

The assistant node calls this after the order, item, and reason are known. The
percentages come from the admin policy on every offer, so an admin change applies
to the next offer. The customer hears amounts written here, never by the model.
Java still checks the amount and decides the approval when the refund is filed.
"""

from typing import Any

from refund.agent_token import request_agent_token
from refund.checks import line_total_cents, order_lines
from state.agent_state import AgentState
from tools.java_client import JavaReadError, get_agent_refund_policy

SWITCH_OFF_CODE = "AGENT_REFUNDS_OFF"


# Asked once before the offer, so the amount is not the first thing the customer hears.
def damage_question(line: dict[str, Any]) -> str:
    return (
        f"Thanks, you'd like to keep the {_name(line)}. How bad is the problem? "
        "For example, is it only cosmetic, or does it affect how you use it?"
    )


# Reads the live policy. Returns the policy or None, the call record, and whether refunds are off.
def read_agent_policy(state: AgentState) -> tuple[dict[str, Any] | None, dict[str, Any], bool]:
    call = {
        "name": "get_agent_refund_policy",
        "arguments": {"path": "/api/v1/agent/refund-policy"},
        "status": None,
    }
    # Keep the token local. Graph state is traced to Langfuse.
    token = request_agent_token(str(state.get("access_token") or ""))
    if not token.get("ok"):
        call["status"] = token.get("http_status")
        return None, call, token.get("code") == SWITCH_OFF_CODE
    try:
        policy, status = get_agent_refund_policy(str(token.get("token") or ""))
    except JavaReadError as exc:
        call["status"] = exc.status
        return None, call, False
    call["status"] = status
    return policy, call, False


# True when the product has enough reviews and none below the policy's rating. Java applies the
# same rule when the refund is filed. The customer's own review is left out in both places.
def has_clean_record(
    line: dict[str, Any],
    reviews: dict[str, list],
    agent_policy: dict[str, Any] | None,
    customer_id: str,
) -> bool:
    if agent_policy is None:
        return False
    try:
        min_reviews = int(agent_policy.get("cleanRecordMinReviews"))
        min_rating = int(agent_policy.get("cleanRecordMinRating"))
    except (TypeError, ValueError):
        return False
    if min_reviews <= 0:
        return False
    others = [
        row
        for row in reviews.get(str(line.get("inventoryId") or "")) or []
        if isinstance(row, dict) and str(row.get("userId") or "") != customer_id
    ]
    return len(others) >= min_reviews and all(
        int(row.get("rating") or 0) >= min_rating for row in others
    )


# Chat can return an item only when it is the whole order.
def can_return_in_chat(order: dict[str, Any]) -> bool:
    lines = order_lines(order)
    return len(lines) == 1 and int(lines[0].get("quantity") or 0) == 1


# Amounts for one item. right_away_cents is None when the live policy could not be read.
# manager_only means every partial amount waits. return_cents is set when a return is suggested first.
def build_offer(
    line: dict[str, Any],
    public_policy: dict[str, Any],
    agent_policy: dict[str, Any] | None,
    *,
    clean_record: bool = False,
    return_cents: int | None = None,
) -> dict[str, Any]:
    total = line_total_cents(line)
    source = agent_policy if agent_policy is not None else public_policy
    max_percent = _percent(source.get("maxPartialPercent"))
    right_away_percent = None
    if agent_policy is not None:
        # An auto limit above the partial maximum does not raise the maximum.
        right_away_percent = min(_percent(agent_policy.get("autoRefundLimitPercent")), max_percent)
        if clean_record:
            right_away_percent = 0
    return {
        "order_item_id": str(line.get("id") or ""),
        "damage_asked": True,
        "max_percent": max_percent,
        "max_cents": total * max_percent // 100,
        "right_away_percent": right_away_percent,
        "right_away_cents": None if right_away_percent is None else total * right_away_percent // 100,
        "manager_only": clean_record,
        "return_cents": return_cents if clean_record else None,
        # A full refund is automatic only when the auto limit is 100 percent.
        "return_right_away": agent_policy is not None
        and _percent(agent_policy.get("autoRefundLimitPercent")) >= 100,
    }


# The sentence the customer hears.
def offer_reply(line: dict[str, Any], offer: dict[str, Any]) -> str:
    name = _name(line)
    top = f"{dollars(offer['max_cents'])} ({offer['max_percent']}% of its price)"
    right_away = offer.get("right_away_cents")
    if offer.get("return_cents"):
        decided = "back right away" if offer.get("return_right_away") else "once a store manager approves it"
        return (
            f"The {name} has a very good record with other customers, so yours may be a faulty one. "
            f"I'd suggest returning it for a full refund of {dollars(offer['return_cents'])}, {decided}. "
            f"If you'd rather keep it, I can ask a store manager for up to {top}. "
            "Which would you prefer?"
        )
    if right_away is None:
        return (
            f"You can keep the {name} and ask for up to {top}. "
            "A store manager may need to approve it. How much would you like?"
        )
    if right_away <= 0:
        return (
            f"You can keep the {name} and ask for up to {top}. "
            "A store manager must approve it, and I can file the request for you. "
            "How much would you like?"
        )
    if right_away >= offer["max_cents"]:
        return f"You can keep the {name} and get up to {top} back right away. How much would you like?"
    quick = f"{dollars(right_away)} ({offer['right_away_percent']}% of its price)"
    return (
        f"You can keep the {name} and get up to {quick} back right away. "
        f"You can also ask for up to {dollars(offer['max_cents'])} ({offer['max_percent']}%), "
        "but a store manager must approve that, and I can file the request for you. "
        "How much would you like?"
    )


def dollars(cents: int) -> str:
    return f"${cents // 100:,}.{cents % 100:02d}"


def _name(line: dict[str, Any]) -> str:
    return str(line.get("name") or "").strip() or "item"


# A missing or broken percent offers nothing instead of guessing.
def _percent(raw: Any) -> int:
    try:
        value = int(raw)
    except (TypeError, ValueError):
        return 0
    return max(0, min(value, 100))
