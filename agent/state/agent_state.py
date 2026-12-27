from typing import Annotated, Any, TypedDict

from langchain_core.messages import AnyMessage
from langgraph.graph.message import add_messages


def add_records(left: list[Any] | None, right: list[Any] | None) -> list[Any]:
    return list(left or []) + list(right or [])


class AgentState(TypedDict, total=False):
    messages: Annotated[list[AnyMessage], add_messages]
    access_token: str
    customer_id: str
    session_id: str
    catalog: list[dict[str, Any]]
    reviews: dict[str, list[dict[str, Any]]]
    orders: list[dict[str, Any]]
    refund_policy: dict[str, Any]
    load_error: bool
    unresolved_turns: int
    frustration_count: int
    load_error_count: int
    refund_follow_ups: int
    order_follow_ups: int
    refund_mode: bool
    refund_draft: dict[str, Any] | None
    refund_missing_fact: str
    refund_stall_count: int
    refund_stall_handoff: bool
    handed_off: bool
    handoff: bool
    handoff_reason: str
    reply: str
    answered: bool
    asked_for_person: bool
    frustrated: bool
    out_of_scope: bool
    need_summary: str
    pending_refund: dict[str, Any] | None
    refund_proposal: dict[str, Any] | None
    refund_confirmed: bool
    refund_ready: bool
    refund_handoff: bool
    refund_amount_cents: int
    refund_result: dict[str, Any] | None
    refund_error: str
    turn_id: str
    turn_time: str
    context: str
    tool_calls: Annotated[list[dict[str, Any]], add_records]
    refund: dict[str, Any] | None
    blocked_by: Annotated[list[str], add_records]
    findings: Annotated[list[dict[str, Any]], add_records]
