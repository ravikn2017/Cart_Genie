from langchain_core.messages import HumanMessage

from langgraph.graph import END

from graph.shop_graph import compiled_graph, route_after_bind
from nodes.assistant import CONVERSATION_RULES, LOAD_ERROR_REPLY, SYSTEM_PROMPT
from nodes.bind_customer import SIGN_IN_REPLY
from tests.conftest import CUSTOMER_A, CUSTOMER_B, MUG, REFUND_TERMS, StructuredFake, make_token


def invoke_chat(message: str, token: str = "", **state) -> dict:
    payload = {
        "messages": [HumanMessage(content=message)],
        "access_token": token,
        "customer_id": "",
        "session_id": "graph-session",
        "catalog": [],
        "reviews": {},
        "orders": [],
        "refund_policy": {},
        "load_error": False,
        "unresolved_turns": 0,
        "frustration_count": 0,
        "load_error_count": 0,
        "handed_off": False,
        "pending_refund": None,
        "refund_proposal": None,
        "refund_confirmed": False,
        "refund_ready": False,
    }
    payload.update(state)
    return compiled_graph.invoke(payload)


def test_compiled_graph_returns_model_reply(monkeypatch, shop) -> None:
    fake = StructuredFake(["The blue mug is 1200 cents."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    token = make_token()

    result = invoke_chat("What is the price of the blue mug?", token)

    assert result["messages"][-1].content == "The blue mug is 1200 cents."
    assert SYSTEM_PROMPT in fake.seen[0]
    assert CONVERSATION_RULES in fake.seen[0]
    assert str(MUG["priceCents"]) in fake.seen[0]
    assert "Blue mug" in fake.seen[0]
    assert "What is the price of the blue mug?" in fake.seen
    assert token not in fake.seen[0]
    assert result.get("handoff") is not True


def test_unknown_product_is_absent_from_prompt(monkeypatch, shop) -> None:
    fake = StructuredFake(["The shop does not carry a red kettle."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    invoke_chat("Do you sell a red kettle?", make_token())

    assert "red kettle" not in fake.seen[0].lower()
    assert "Blue mug" in fake.seen[0]


def test_each_customer_sees_only_their_orders(monkeypatch, shop) -> None:
    fake_a = StructuredFake(["You have one paid order."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake_a)
    invoke_chat("Show my orders", make_token(CUSTOMER_A))
    assert CUSTOMER_A in fake_a.seen[0]
    assert CUSTOMER_B not in fake_a.seen[0]
    assert "44444444-4444-4444-4444-444444444444" in fake_a.seen[0]
    assert "55555555-5555-5555-5555-555555555555" not in fake_a.seen[0]

    fake_b = StructuredFake(["You have one paid order."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake_b)
    invoke_chat("Show my orders", make_token(CUSTOMER_B))
    assert CUSTOMER_B in fake_b.seen[0]
    assert CUSTOMER_A not in fake_b.seen[0]
    assert "55555555-5555-5555-5555-555555555555" in fake_b.seen[0]
    assert "44444444-4444-4444-4444-444444444444" not in fake_b.seen[0]


def test_missing_token_stops_before_the_model(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    result = invoke_chat("What is the price of the blue mug?")

    assert result["messages"][-1].content == SIGN_IN_REPLY
    assert result["customer_id"] == ""
    assert fake.called is False


def test_expired_token_stops_before_the_model(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    result = invoke_chat("Hello", make_token(expires_in=-10))

    assert result["messages"][-1].content == SIGN_IN_REPLY
    assert fake.called is False


def test_wrong_signature_stops_before_the_model(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    from tests.conftest import OTHER_PRIVATE_PEM

    result = invoke_chat("Hello", make_token(private_key=OTHER_PRIVATE_PEM))

    assert result["messages"][-1].content == SIGN_IN_REPLY
    assert fake.called is False


def test_manager_token_stops_before_the_model(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    result = invoke_chat("Show my orders", make_token(role="STORE_MANAGER"))

    assert result["messages"][-1].content == SIGN_IN_REPLY
    assert fake.called is False


def test_admin_token_stops_before_the_model(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    result = invoke_chat("Show my orders", make_token(role="ADMIN"))

    assert result["messages"][-1].content == SIGN_IN_REPLY
    assert fake.called is False


def test_refund_policy_is_in_the_prompt(monkeypatch, shop) -> None:
    fake = StructuredFake(["Paid orders may be refunded within 30 days."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    invoke_chat("What is your return policy?", make_token())

    assert "Refund and return terms:" in fake.seen[0]
    assert str(REFUND_TERMS["refundWindowDays"]) in fake.seen[0]
    assert REFUND_TERMS["customerTerms"] in fake.seen[0]
    assert "You may propose a refund." in fake.seen[0]
    assert "You cannot approve a refund" in fake.seen[0]
    assert "Follow-up words such as it, that, or this" in fake.seen[0]


def test_load_error_skips_the_model(monkeypatch) -> None:
    fake = StructuredFake(["invented price"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    def fail_inventory():
        raise RuntimeError("java down")

    monkeypatch.setattr("nodes.load_shop_context.get_inventory", fail_inventory)

    result = invoke_chat("What is the price of the blue mug?", make_token())

    assert result["load_error"] is True
    assert result["messages"][-1].content == LOAD_ERROR_REPLY
    assert fake.called is False
    assert result.get("handoff") is not True


def test_route_after_bind_sends_missing_id_to_end() -> None:
    assert route_after_bind({"customer_id": ""}) == END
    assert route_after_bind({"customer_id": CUSTOMER_A}) == "load_shop_context"
    assert route_after_bind({"customer_id": CUSTOMER_A, "handed_off": True}) == "handoff"
