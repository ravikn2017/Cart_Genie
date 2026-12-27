from fastapi.testclient import TestClient

from app.main import UNAVAILABLE, app
from llms.chat_model import reset_chat_model
from nodes.bind_customer import SIGN_IN_REPLY
from tests.conftest import StructuredFake, auth_header, make_token

client = TestClient(app)
SESSION_ID = "session-phase-4"


def test_chat_returns_model_reply(monkeypatch, shop) -> None:
    fake = StructuredFake(["Hello from the fake model."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = client.post(
        "/chat",
        json={"message": "Hello", "session_id": SESSION_ID},
        headers=auth_header(make_token()),
    )

    assert response.status_code == 200
    assert response.json() == {"reply": "Hello from the fake model."}


def test_chat_without_token_asks_to_sign_in(monkeypatch, shop) -> None:
    fake = StructuredFake(["should not run"])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = client.post("/chat", json={"message": "Hello", "session_id": SESSION_ID})

    assert response.status_code == 200
    assert response.json() == {"reply": SIGN_IN_REPLY}


def test_chat_without_session_id_is_rejected() -> None:
    response = client.post(
        "/chat",
        json={"message": "Hello"},
        headers=auth_header(make_token()),
    )

    assert response.status_code == 422


def test_openapi_chat_uses_bearer_authorize_button() -> None:
    schema = client.get("/openapi.json").json()
    chat = schema["paths"]["/chat"]["post"]
    schemes = schema["components"]["securitySchemes"]

    assert chat.get("parameters") in (None, [])
    assert chat["security"] == [{"HTTPBearer": []}]
    assert schemes["HTTPBearer"]["type"] == "http"
    assert schemes["HTTPBearer"]["scheme"] == "bearer"


def test_chat_missing_key_returns_503(monkeypatch, shop) -> None:
    monkeypatch.setattr("llms.chat_model.load_dotenv", lambda *args, **kwargs: False)
    monkeypatch.setattr("config.load_dotenv", lambda *args, **kwargs: False)
    monkeypatch.delenv("OPENAI_API_KEY", raising=False)
    reset_chat_model()

    response = client.post(
        "/chat",
        json={"message": "Hello", "session_id": SESSION_ID},
        headers=auth_header(make_token()),
    )

    assert response.status_code == 503
    assert response.json() == {"detail": UNAVAILABLE}
    assert "sk-" not in response.text
    assert "Traceback" not in response.text


def test_cors_allows_react_origin(monkeypatch, shop) -> None:
    fake = StructuredFake(["Hello from the fake model."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = client.post(
        "/chat",
        json={"message": "Hello", "session_id": SESSION_ID},
        headers={
            **auth_header(make_token()),
            "Origin": "http://localhost:5174",
        },
    )

    assert response.status_code == 200
    assert response.headers.get("access-control-allow-origin") == "http://localhost:5174"
