import json

from fastapi.testclient import TestClient

from app.main import app
from nodes.bind_customer import SIGN_IN_REPLY
from tests.conftest import StructuredFake, auth_header, make_token

client = TestClient(app)
SESSION_ID = "session-record-save"


def test_signed_in_chat_saves_a_masked_record(monkeypatch, shop) -> None:
    fake = StructuredFake(["The blue mug is 1200 cents."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    saved: list[dict] = []
    monkeypatch.setattr("app.main.save_flight_record", saved.append)
    token = make_token()

    response = client.post(
        "/chat",
        json={"message": "What is the price of the blue mug?", "session_id": SESSION_ID},
        headers=auth_header(token),
    )

    assert response.status_code == 200
    assert response.json() == {"reply": "The blue mug is 1200 cents."}
    assert len(saved) == 1
    record = saved[0]
    assert record["reply"] == "The blue mug is 1200 cents."
    assert record["customer_id"]
    assert record["customer_message"] == "What is the price of the blue mug?"
    assert record["route"] == "reply"
    assert record["shop_reads"] == "ok"
    assert "context" not in record
    assert "tool_calls" not in record
    dumped = json.dumps(record)
    assert token not in dumped
    assert "eyJ" not in dumped


def test_signed_out_chat_saves_nothing(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    saved: list[dict] = []
    monkeypatch.setattr("app.main.save_flight_record", saved.append)

    response = client.post("/chat", json={"message": "Hello", "session_id": SESSION_ID})

    assert response.status_code == 200
    assert response.json() == {"reply": SIGN_IN_REPLY}
    assert saved == []


def test_failed_save_still_returns_the_chat_reply(monkeypatch, shop, caplog) -> None:
    fake = StructuredFake(["Hello from the fake model."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    def fail(_record: dict) -> None:
        raise RuntimeError("java down")

    monkeypatch.setattr("app.main.save_flight_record", fail)

    response = client.post(
        "/chat",
        json={"message": "Hello", "session_id": SESSION_ID},
        headers=auth_header(make_token()),
    )

    assert response.status_code == 200
    assert response.json() == {"reply": "Hello from the fake model."}
    assert "Could not save the flight record" in caplog.text
    assert "java down" not in caplog.text
    assert "AGENT_RECORDER_KEY" not in caplog.text
