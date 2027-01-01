"""Wire the shop graph and choose the next node after a turn.

`app/main.py` calls `compiled_graph.invoke` for each chat turn.
`export_graph.py` reads the same compiled graph when it draws the picture.
Nodes do the work. The routers here only pick the next step from the state.
"""

from langgraph.graph import END, START, StateGraph

from config import (
    FRUSTRATION_HANDOFF_COUNT,
    LOAD_ERROR_HANDOFF_COUNT,
)
from nodes.assistant import assistant
from nodes.bind_customer import bind_customer
from nodes.explain_result import explain_result
from nodes.file_refund import file_refund
from nodes.handoff import handoff
from nodes.load_shop_context import load_shop_context
from refund.checks import unresolved_handoff_turns
from state.agent_state import AgentState


# Called after bind_customer. Picks load_shop_context, handoff, or stop.
def route_after_bind(state: AgentState) -> str:
    # bind_customer already wrote the sign-in reply. Stop before any shop data is read.
    if not state.get("customer_id"):
        return END
    # This visit already ended with a handoff. Repeat that instead of starting a new shop turn.
    if state.get("handed_off"):
        return "handoff"
    return "load_shop_context"


# Called after load_shop_context. A Yes click on the refund card goes straight to filing, so the
# model is not called on that turn. Without shop data the refund cannot be checked, so nothing is filed.
def route_after_load(state: AgentState) -> str:
    if state.get("refund_decision") == "yes" and not state.get("load_error"):
        return "file_refund"
    return "assistant"


# Called after assistant. Picks handoff or stop. It can never pick file_refund.
def route_after_assistant(state: AgentState) -> str:
    # A person request, a stalled refund, or several partials goes to a person
    # even while a refund is still being collected.
    if state.get("asked_for_person"):
        return "handoff"
    if state.get("refund_stall_handoff"):
        return "handoff"
    if state.get("refund_handoff"):
        return "handoff"
    # An in-progress refund stays in the chat so follow-up questions are not
    # treated as unresolved or out of scope. Repeated shop-load failures still hand off.
    if state.get("refund_mode"):
        if int(state.get("load_error_count") or 0) >= LOAD_ERROR_HANDOFF_COUNT:
            return "handoff"
        return END
    if state.get("out_of_scope"):
        return "handoff"
    if int(state.get("unresolved_turns") or 0) >= unresolved_handoff_turns(state):
        return "handoff"
    if int(state.get("frustration_count") or 0) >= FRUSTRATION_HANDOFF_COUNT:
        return "handoff"
    if int(state.get("load_error_count") or 0) >= LOAD_ERROR_HANDOFF_COUNT:
        return "handoff"
    return END


# Adds the nodes and edges, then compiles. Importing this module builds the graph once.
def build_shop_graph():
    graph = StateGraph(AgentState)
    graph.add_node("bind_customer", bind_customer)
    graph.add_node("load_shop_context", load_shop_context)
    graph.add_node("assistant", assistant)
    graph.add_node("handoff", handoff)
    graph.add_node("file_refund", file_refund)
    graph.add_node("explain_result", explain_result)
    graph.add_edge(START, "bind_customer")
    graph.add_conditional_edges(
        "bind_customer",
        route_after_bind,
        {"load_shop_context": "load_shop_context", "handoff": "handoff", END: END},
    )
    graph.add_conditional_edges(
        "load_shop_context",
        route_after_load,
        {"assistant": "assistant", "file_refund": "file_refund"},
    )
    graph.add_conditional_edges(
        "assistant",
        route_after_assistant,
        {"handoff": "handoff", END: END},
    )
    # The customer hears Java's result as a sentence, then the turn ends.
    graph.add_edge("file_refund", "explain_result")
    graph.add_edge("explain_result", END)
    graph.add_edge("handoff", END)
    return graph.compile()


# Built once when the module is imported. Chat turns and the graph picture share this.
compiled_graph = build_shop_graph()
