import time

from fastapi.testclient import TestClient

from app.main import app
from nodes.bind_customer import SIGN_IN_REPLY
from tests.conftest import CUSTOMER_A, CUSTOMER_B, StructuredFake, auth_header, make_token

client = TestClient(app)
SESSION_ID = "shared-session"


def post_chat(message: str, token: str, session_id: str = SESSION_ID):
    return client.post(
        "/chat",
        json={"message": message, "session_id": session_id},
        headers=auth_header(token),
    )


def test_follow_up_includes_prior_turn(monkeypatch, shop) -> None:
    fake = StructuredFake(["The blue mug is 1200 cents.", "Yes, 4 are in stock."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    token = make_token(CUSTOMER_A)

    first = post_chat("How much is the blue mug?", token)
    second = post_chat("Is it in stock?", token)

    assert first.status_code == 200
    assert second.status_code == 200
    assert second.json() == {"reply": "Yes, 4 are in stock."}
    second_prompt = fake.turns[1]
    assert "How much is the blue mug?" in second_prompt
    assert "The blue mug is 1200 cents." in second_prompt
    assert "Is it in stock?" in second_prompt


def test_same_session_id_is_empty_for_another_customer(monkeypatch, shop) -> None:
    fake_a = StructuredFake(["The blue mug is 1200 cents."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake_a)
    post_chat("How much is the blue mug?", make_token(CUSTOMER_A))

    fake_b = StructuredFake(["I can look that up."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake_b)
    post_chat("Is it in stock?", make_token(CUSTOMER_B))

    prompt_b = fake_b.turns[0]
    assert "How much is the blue mug?" not in prompt_b
    assert "The blue mug is 1200 cents." not in prompt_b
    assert "Is it in stock?" in prompt_b


def test_idle_session_starts_fresh(monkeypatch, shop) -> None:
    monkeypatch.setenv("SESSION_IDLE_SECONDS", "1")
    fake = StructuredFake(["The blue mug is 1200 cents.", "I can look that up."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    token = make_token(CUSTOMER_A)

    post_chat("How much is the blue mug?", token)
    time.sleep(1.1)
    post_chat("Is it in stock?", token)

    prompt = fake.turns[1]
    assert "How much is the blue mug?" not in prompt
    assert "The blue mug is 1200 cents." not in prompt
    assert "Is it in stock?" in prompt


def test_end_session_starts_fresh(monkeypatch, shop) -> None:
    fake = StructuredFake(["The blue mug is 1200 cents.", "I can look that up."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    token = make_token(CUSTOMER_A)

    post_chat("How much is the blue mug?", token)
    ended = client.post(
        "/chat/end",
        json={"session_id": SESSION_ID},
        headers=auth_header(token),
    )
    post_chat("Is it in stock?", token)

    assert ended.status_code == 200
    assert ended.json() == {"status": "ended"}
    prompt = fake.turns[1]
    assert "How much is the blue mug?" not in prompt
    assert "Is it in stock?" in prompt


def test_end_without_token_does_not_clear_customer_session(monkeypatch, shop) -> None:
    fake = StructuredFake(["The blue mug is 1200 cents.", "Yes, 4 are in stock."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    token = make_token(CUSTOMER_A)

    post_chat("How much is the blue mug?", token)
    client.post("/chat/end", json={"session_id": SESSION_ID})
    post_chat("Is it in stock?", token)

    prompt = fake.turns[1]
    assert "How much is the blue mug?" in prompt
    assert "The blue mug is 1200 cents." in prompt


def test_admin_token_asks_to_sign_in(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("Show my orders", make_token(role="ADMIN"))

    assert response.status_code == 200
    assert response.json() == {"reply": SIGN_IN_REPLY}
    assert fake.called is False


def test_manager_token_asks_to_sign_in(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("Show my orders", make_token(role="STORE_MANAGER"))

    assert response.status_code == 200
    assert response.json() == {"reply": SIGN_IN_REPLY}
    assert fake.called is False
