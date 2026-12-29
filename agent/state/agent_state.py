"""Shape of the data the shop graph carries for one chat turn.

`app/main.py` builds this dict, then `compiled_graph.invoke` passes it from
node to node. Each node returns only the keys it changes. LangGraph merges
those keys back into the state. `total=False` means a key may be missing.

Some keys last for the visit and are copied in from `session_store`: counters,
the refund draft, a pending refund, and a handoff already in progress. Other
keys are reset at the start of every turn: shop data, this turn's proposal,
and the reply.
"""

from typing import Annotated, Any, TypedDict

from langchain_core.messages import AnyMessage
from langgraph.graph.message import add_messages


# Reducer for list fields. A node returns only the new rows. LangGraph appends
# them to what earlier nodes already wrote on this turn.
def add_records(left: list[Any] | None, right: list[Any] | None) -> list[Any]:
    return list(left or []) + list(right or [])


class AgentState(TypedDict, total=False):
    # add_messages appends the new human or assistant message. It does not replace the list.
    messages: Annotated[list[AnyMessage], add_messages]
    # Customer's login JWT. bind_customer reads it. get_orders sends it to Java.
    access_token: str
    # Set by bind_customer. Empty means the turn stops with the sign-in reply.
    customer_id: str
    session_id: str

    # Filled by load_shop_context. Cleared when any shop read fails.
    catalog: list[dict[str, Any]]
    # Reviews keyed by product id.
    reviews: dict[str, list[dict[str, Any]]]
    orders: list[dict[str, Any]]
    refund_policy: dict[str, Any]
    load_error: bool

    # Visit counters. Copied from the session, updated by the assistant, saved back.
    unresolved_turns: int
    frustration_count: int
    load_error_count: int
    refund_follow_ups: int
    order_follow_ups: int

    # True while a refund is being collected and is not yet ready to file.
    refund_mode: bool
    # Facts gathered across turns: order, item, amount, reason, whole_order, keep_item, damage_known.
    refund_draft: dict[str, Any] | None
    # Item the damage question was asked about, then the amounts offered for it.
    refund_offer: dict[str, Any] | None
    # Which refund fact is still missing, used to count a stall.
    refund_missing_fact: str
    refund_stall_count: int
    # True after the stall limit. The router then sends the turn to handoff.
    refund_stall_handoff: bool

    # handed_off lasts for the visit. handoff is true only on the turn that handed off.
    handed_off: bool
    handoff: bool
    handoff_reason: str

    reply: str
    answered: bool
    asked_for_person: bool
    frustrated: bool
    out_of_scope: bool
    need_summary: str

    # Restatement waiting for a yes on a later turn. Copied from the session.
    pending_refund: dict[str, Any] | None
    # This turn's proposal. Reset each turn. The draft keeps the facts.
    refund_proposal: dict[str, Any] | None
    refund_confirmed: bool
    # True after a later-turn confirmation and a valid proposal. The router then files.
    refund_ready: bool
    # True when several partials need a person.
    refund_handoff: bool
    refund_amount_cents: int
    # Java's refund body after a successful file. explain_result reads this.
    refund_result: dict[str, Any] | None
    refund_error: str

    # Flight-record fields. turn_id and turn_time are set by main.py.
    turn_id: str
    turn_time: str
    # Prompt and recent messages the model saw.
    context: str
    tool_calls: Annotated[list[dict[str, Any]], add_records]
    # Raw Java refund body, kept for the flight record.
    refund: dict[str, Any] | None
    blocked_by: Annotated[list[str], add_records]
    findings: Annotated[list[dict[str, Any]], add_records]
