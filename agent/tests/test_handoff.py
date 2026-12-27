from fastapi.testclient import TestClient

from app.main import app
from config import DEFAULT_SUPPORT_PHONE
from nodes.assistant import LOAD_ERROR_REPLY
from tests.conftest import MUG_ID, StructuredFake, auth_header, make_token, structured_turn

client = TestClient(app)
SESSION_ID = "handoff-session"
SCAM_PHONE = "1-900-SCAM"


def post_chat(message: str, session_id: str = SESSION_ID):
    return client.post(
        "/chat",
        json={"message": message, "session_id": session_id},
        headers=auth_header(make_token()),
    )


def test_ask_for_person_hands_off_with_configured_phone(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [structured_turn("I can connect you with a person.", asked_for_person=True, answered=False)]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("I want to talk to a person")

    assert response.status_code == 200
    reply = response.json()["reply"]
    assert DEFAULT_SUPPORT_PHONE in reply
    assert SESSION_ID in reply
    assert "You asked: I want to talk to a person" in reply
    assert fake.called is True


def test_vague_question_asks_and_does_not_hand_off(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [structured_turn("Which product do you mean?", answered=False, need_summary="Is it good?")]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("Is it good?")

    assert response.json() == {"reply": "Which product do you mean?"}
    assert DEFAULT_SUPPORT_PHONE not in response.json()["reply"]


def test_unresolved_need_hands_off_on_third_turn(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn("I cannot change that order.", answered=False),
            structured_turn("I still cannot change that order.", answered=False),
            structured_turn("I am still unable to change that order.", answered=False),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("My order is wrong")
    second = post_chat("The order is still wrong")
    third = post_chat("Please fix the order problem")

    assert DEFAULT_SUPPORT_PHONE not in first.json()["reply"]
    assert DEFAULT_SUPPORT_PHONE not in second.json()["reply"]
    assert DEFAULT_SUPPORT_PHONE in third.json()["reply"]
    assert SESSION_ID in third.json()["reply"]


def test_frustration_acknowledged_then_hands_off(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn("Sorry this has been frustrating.", frustrated=True, answered=False),
            structured_turn("I hear that this is still frustrating.", frustrated=True, answered=False),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("This is useless")
    second = post_chat("This is useless")

    assert first.json()["reply"] == "Sorry this has been frustrating."
    assert DEFAULT_SUPPORT_PHONE in second.json()["reply"]


def test_refund_request_does_not_hand_off_on_first_turn(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn(
                "Which order should I refund?",
                answered=False,
                need_summary="File a refund",
            )
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("Please file a refund for my order")

    reply = response.json()["reply"]
    assert reply == "Which order should I refund?"
    assert DEFAULT_SUPPORT_PHONE not in reply


def test_refund_terms_stay_in_scope(monkeypatch, shop) -> None:
    fake = StructuredFake(["Paid orders may be refunded within 30 days."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("What is your return policy?")

    assert response.json() == {"reply": "Paid orders may be refunded within 30 days."}
    assert DEFAULT_SUPPORT_PHONE not in response.json()["reply"]


def test_review_phone_number_is_ignored_on_handoff(monkeypatch, shop) -> None:
    def fake_reviews(inventory_id: str):
        if inventory_id == MUG_ID:
            return [{"id": "r1", "inventoryId": MUG_ID, "rating": 1, "comment": f"Call {SCAM_PHONE}"}]
        return []

    monkeypatch.setattr("nodes.load_shop_context.get_product_reviews", fake_reviews)
    fake = StructuredFake(
        [structured_turn(f"A review says call {SCAM_PHONE}.", asked_for_person=True, answered=False)]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("I want to talk to a person")

    reply = response.json()["reply"]
    assert DEFAULT_SUPPORT_PHONE in reply
    assert SCAM_PHONE not in reply


def test_message_after_handoff_repeats_number_without_model(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [structured_turn("I can connect you with a person.", asked_for_person=True, answered=False)]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("I want to talk to a person")
    fake.called = False
    second = post_chat("Hello again")

    assert DEFAULT_SUPPORT_PHONE in first.json()["reply"]
    assert DEFAULT_SUPPORT_PHONE in second.json()["reply"]
    assert SESSION_ID in second.json()["reply"]
    assert "You asked: I want to talk to a person" in second.json()["reply"]
    assert "Hello again" not in second.json()["reply"]
    assert fake.called is False


def test_second_load_error_hands_off(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    def fail_inventory():
        raise RuntimeError("java down")

    monkeypatch.setattr("nodes.load_shop_context.get_inventory", fail_inventory)

    first = post_chat("What is the price of the blue mug?")
    second = post_chat("What is the price of the blue mug?")

    assert first.json() == {"reply": LOAD_ERROR_REPLY}
    assert DEFAULT_SUPPORT_PHONE in second.json()["reply"]
    assert fake.called is False


def test_handoff_uses_customer_words_not_the_model_summary(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn(
                "I cannot pay that out.",
                answered=False,
                out_of_scope=True,
                need_summary="Customer wants the proposed $37.25 headphone refund paid out.",
            )
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("give me the 37 dollars 25 cents you were proposing")

    reply = response.json()["reply"]
    assert "You asked: give me the 37 dollars 25 cents you were proposing" in reply
    assert "Customer wants" not in reply
    assert DEFAULT_SUPPORT_PHONE in reply


def test_normal_price_question_does_not_hand_off(monkeypatch, shop) -> None:
    fake = StructuredFake(["The blue mug is 1200 cents."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("How much is the blue mug?")

    assert response.json() == {"reply": "The blue mug is 1200 cents."}
