import json

import httpx

from observability.record_client import RECORDER_HEADER, save_flight_record


def test_save_posts_masked_json_with_the_recorder_key(monkeypatch) -> None:
    captured: dict = {}

    def fake_post(url, headers, json, timeout):
        captured["url"] = url
        captured["headers"] = headers
        captured["json"] = json
        captured["timeout"] = timeout
        request = httpx.Request("POST", url)
        return httpx.Response(201, request=request)

    monkeypatch.setattr("observability.record_client.httpx.post", fake_post)
    monkeypatch.setattr("observability.record_client.agent_recorder_key", lambda: "recorder-secret")
    monkeypatch.setattr("observability.record_client.java_api_base_url", lambda: "http://127.0.0.1:8095")

    token = "eyJhbGciOiJIUzI1NiJ9.aaa.bbb"
    save_flight_record({"reply": "ok", "access_token": token, "context": f"Bearer {token}"})

    assert captured["url"] == "http://127.0.0.1:8095/api/v1/agent-turns"
    assert captured["headers"][RECORDER_HEADER] == "recorder-secret"
    assert captured["timeout"] == 2.0
    dumped = json.dumps(captured["json"])
    assert token not in dumped
    assert "eyJ" not in dumped
    assert captured["json"]["access_token"] == "[REDACTED]"
