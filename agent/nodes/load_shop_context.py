from typing import Any

from state.agent_state import AgentState
from tools.java_client import (
    JavaReadError,
    get_inventory,
    get_orders,
    get_product_reviews,
    get_refund_terms,
)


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


def _unpack(result: Any) -> tuple[Any, int | None]:
    if isinstance(result, tuple) and len(result) == 2:
        payload, status = result
        if status is None or isinstance(status, int):
            return payload, status
    return result, 200
