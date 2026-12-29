from refund.agent_token import request_agent_token
from tests.conftest import make_token


class FakeResponse:
    def __init__(self, status_code: int, body: dict):
        self.status_code = status_code
        self._body = body

    def json(self) -> dict:
        return self._body


def test_request_agent_token_returns_the_java_token(monkeypatch) -> None:
    captured = {}

    class FakeClient:
        def __init__(self, timeout):
            captured["timeout"] = timeout

        def __enter__(self):
            return self

        def __exit__(self, *_args):
            return False

        def post(self, url, headers):
            captured["url"] = url
            captured["headers"] = headers
            return FakeResponse(200, {"token": "issued-agent-token", "expiresAt": "soon"})

    monkeypatch.setattr("refund.agent_token.httpx.Client", FakeClient)
    monkeypatch.setattr("refund.agent_token.agent_exchange_key", lambda: "exchange-secret")
    monkeypatch.setattr("refund.agent_token.java_api_base_url", lambda: "http://127.0.0.1:8095")

    result = request_agent_token(make_token())

    assert result["ok"] is True
    assert result["token"] == "issued-agent-token"
    assert captured["url"].endswith("/api/v1/auth/agent-token")
    assert captured["headers"]["X-Agent-Exchange-Key"] == "exchange-secret"
    assert captured["headers"]["Authorization"].startswith("Bearer ")


def test_request_agent_token_keeps_the_kill_switch_code(monkeypatch) -> None:
    class FakeClient:
        def __init__(self, timeout):
            pass

        def __enter__(self):
            return self

        def __exit__(self, *_args):
            return False

        def post(self, url, headers):
            return FakeResponse(403, {"code": "AGENT_REFUNDS_OFF", "message": "Agent refunds are turned off"})

    monkeypatch.setattr("refund.agent_token.httpx.Client", FakeClient)

    result = request_agent_token(make_token())

    assert result["ok"] is False
    assert result["code"] == "AGENT_REFUNDS_OFF"
