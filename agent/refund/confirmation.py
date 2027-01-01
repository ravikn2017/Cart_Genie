"""Build the refund card the customer clicks Yes or No on.

`app/main.py` calls this after a turn that leaves a refund waiting. The card is
made from the stored refund, and that same stored refund is filed on a Yes, so
the customer agrees to exactly what is sent to Java. The one-time card id is
added by `app/main.py` and never enters the graph state or the prompt.
"""

from typing import Any

from refund.checks import (
    find_order,
    is_partial,
    normalize_proposal,
    order_item_label,
    partial_refund_notes,
    resolve_line,
    resolved_amount_cents,
)
from state.agent_state import AgentState


# Returns None when nothing is waiting, or when the orders could not be loaded this turn.
def build_refund_card(state: AgentState) -> dict[str, Any] | None:
    pending = normalize_proposal(state.get("pending_refund"))
    if pending is None:
        return None
    order = find_order(state.get("orders") or [], str(pending.get("order_id") or ""))
    if order is None:
        return None
    partial = is_partial(pending)
    line = resolve_line(order, pending) if partial else None
    items = str((line or {}).get("name") or "") if partial else order_item_label(order)
    return {
        "items": items or "your order",
        # Two orders can hold the same items, so the date tells them apart.
        "ordered_on": str(order.get("createdAt") or "")[:10],
        "amount_cents": resolved_amount_cents(order, pending),
        # Chat files a partial refund on a kept item, or a full return of the whole order.
        "goes_back": not partial,
        "reason": str(pending.get("reason") or ""),
        "notes": partial_refund_notes(state, order, line) if partial else [],
    }
