"""Load catalog, reviews, this customer's orders, and the refund terms.

The graph runs this after a customer is bound. Each read goes through
`tools/java_client.py`. One failed read clears all shop data so the assistant
does not answer from a partial load.
"""

from typing import Any

from state.agent_state import AgentState
from tools.java_client import (
    JavaReadError,
    get_inventory,
    get_orders,
    get_product_reviews,
    get_refund_terms,
)


# Graph node. Reviews are loaded for every catalog row, then orders and terms.
def load_shop_context(state: AgentState) -> dict:
    tool_calls: list[dict[str, Any]] = []
    try:
        catalog = _read(
            tool_calls,
            "get_inventory",
            {"path": "/api/v1/inventory"},
            get_inventory,
        )
        reviews: dict[str, list] = {}
        for item in catalog:
            inventory_id = str(item.get("id") or "")
            if not inventory_id:
                raise ValueError("Catalog row is missing an id")
            reviews[inventory_id] = _read(
                tool_calls,
                "get_product_reviews",
                {
                    "path": f"/api/v1/inventory/{inventory_id}/product-reviews",
                    "inventory_id": inventory_id,
                },
                get_product_reviews,
                inventory_id,
            )
        # Orders use this customer's token. Catalog, reviews, and terms do not.
        orders = _read(
            tool_calls,
            "get_orders",
            {"path": "/api/v1/orders"},
            get_orders,
            state.get("access_token") or "",
        )
        refund_policy = _read(
            tool_calls,
            "get_refund_terms",
            {"path": "/api/v1/refund-terms"},
            get_refund_terms,
        )
    except Exception:
        # Empty data plus load_error. The assistant then replies without calling the model.
        return {
            "catalog": [],
            "reviews": {},
            "orders": [],
            "refund_policy": {},
            "load_error": True,
            "tool_calls": tool_calls,
        }
    return {
        "catalog": catalog,
        "reviews": reviews,
        "orders": orders,
        "refund_policy": refund_policy,
        "load_error": False,
        "tool_calls": tool_calls,
    }


# Records the call even when Java fails, so the flight record can show which read broke.
def _read(
    tool_calls: list[dict[str, Any]],
    name: str,
    arguments: dict[str, Any],
    reader,
    *args: Any,
) -> Any:
    try:
        payload, status = _unpack(reader(*args))
    except JavaReadError as exc:
        tool_calls.append({"name": name, "arguments": arguments, "status": exc.status})
        raise
    except Exception:
        tool_calls.append({"name": name, "arguments": arguments, "status": None})
        raise
    tool_calls.append({"name": name, "arguments": arguments, "status": status})
    return payload


# java_client may return (payload, status) or just the payload. A bare payload counts as 200.
def _unpack(result: Any) -> tuple[Any, int | None]:
    if isinstance(result, tuple) and len(result) == 2:
        payload, status = result
        if status is None or isinstance(status, int):
            return payload, status
    return result, 200
