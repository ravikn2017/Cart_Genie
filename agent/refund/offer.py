"""Work out the partial refund the assistant offers when the customer keeps an item.

The assistant node calls this after the order, item, and reason are known. The
percentages come from the admin policy on every offer, so an admin change applies
to the next offer. The customer hears amounts written here, never by the model.
Java still checks the amount and decides the approval when the refund is filed.
"""

from typing import Any

from refund.agent_token import request_agent_token
from refund.checks import line_total_cents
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


# Amounts for one item. right_away_cents is None when the live policy could not be read.
def build_offer(
    line: dict[str, Any],
    public_policy: dict[str, Any],
    agent_policy: dict[str, Any] | None,
) -> dict[str, Any]:
    total = line_total_cents(line)
    source = agent_policy if agent_policy is not None else public_policy
    max_percent = _percent(source.get("maxPartialPercent"))
    right_away_percent = None
    if agent_policy is not None:
        # An auto limit above the partial maximum does not raise the maximum.
        right_away_percent = min(_percent(agent_policy.get("autoRefundLimitPercent")), max_percent)
    return {
        "order_item_id": str(line.get("id") or ""),
        "damage_asked": True,
        "max_percent": max_percent,
        "max_cents": total * max_percent // 100,
        "right_away_percent": right_away_percent,
        "right_away_cents": None if right_away_percent is None else total * right_away_percent // 100,
    }


# The sentence the customer hears.
def offer_reply(line: dict[str, Any], offer: dict[str, Any]) -> str:
    name = _name(line)
    top = f"{dollars(offer['max_cents'])} ({offer['max_percent']}% of its price)"
    right_away = offer.get("right_away_cents")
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
