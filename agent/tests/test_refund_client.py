import asyncio
import json
import os
import sys
from pathlib import Path

from mcp import Client, StdioServerParameters

from mcp_client.refund_client import ALLOWED_TOOL, file_refund_request, load_pin, tool_hash
from tests.conftest import make_agent_token

MCP_DIR = Path(__file__).resolve().parents[2] / "mcp-refund"


def test_inspector_lists_exactly_one_pinned_tool() -> None:
    async def run() -> None:
        params = StdioServerParameters(
            command=sys.executable,
            args=["-m", "app.server"],
            cwd=str(MCP_DIR),
            env={
                "AGENT_TOKEN": make_agent_token(),
                "JWT_PUBLIC_KEY_PATH": os.environ["JWT_PUBLIC_KEY_PATH"],
                "JAVA_API_BASE_URL": "http://127.0.0.1:8095",
            },
        )
        async with Client(params, read_timeout_seconds=12) as client:
            listed = await client.list_tools()
            tools = list(listed.tools)
            assert [tool.name for tool in tools] == [ALLOWED_TOOL]
            assert tool_hash(tools[0]) == load_pin()["sha256"]
            result = await client.call_tool(
                ALLOWED_TOOL,
                {
                    "order_id": "44444444-4444-4444-4444-444444444444",
                    "reason": "The mug arrived broken and the glaze is cracked.",
                    "customerId": "should-be-refused",
                },
            )
            assert result.is_error
            payload = result.structured_content or json.loads(result.content[0].text)
            assert payload["kind"] == "tool_constraint"

    asyncio.run(run())


def test_pin_mismatch_returns_tool_constraint(monkeypatch) -> None:
    monkeypatch.setattr(
        "mcp_client.refund_client.load_pin",
        lambda: {"name": "file_refund_request", "sha256": "00" * 32},
    )
    result = file_refund_request(
        make_agent_token(),
        "44444444-4444-4444-4444-444444444444",
        "The mug arrived broken and the glaze is cracked.",
    )
    assert result["ok"] is False
    assert result["kind"] == "tool_constraint"


def test_child_env_does_not_include_openai_or_recorder_keys(monkeypatch) -> None:
    monkeypatch.setenv("OPENAI_API_KEY", "sk-test-openai")
    monkeypatch.setenv("AGENT_RECORDER_KEY", "recorder-secret")
    monkeypatch.setenv("AGENT_EXCHANGE_KEY", "exchange-secret")
    captured = {}

    original = StdioServerParameters

    def wrapped(**kwargs):
        captured["env"] = kwargs.get("env") or {}
        return original(**kwargs)

    monkeypatch.setattr("mcp_client.refund_client.StdioServerParameters", wrapped)
    monkeypatch.setattr(
        "mcp_client.refund_client.load_pin",
        lambda: {"name": "file_refund_request", "sha256": "00" * 32},
    )
    file_refund_request(
        make_agent_token(),
        "44444444-4444-4444-4444-444444444444",
        "The mug arrived broken and the glaze is cracked.",
    )
    env = captured["env"]
    assert "AGENT_TOKEN" in env
    assert "JWT_PUBLIC_KEY_PATH" in env
    assert "JAVA_API_BASE_URL" in env
    assert "JWT_SECRET" not in env
    assert "JWT_PRIVATE_KEY_PATH" not in env
    assert "AGENT_EXCHANGE_KEY" not in env
    assert "OPENAI_API_KEY" not in env
    assert "AGENT_RECORDER_KEY" not in env
    assert "sk-test-openai" not in json.dumps(env)
