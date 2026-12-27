import json
import logging
import os
import sys
from typing import Any

from mcp.server import Server
from mcp.server.stdio import stdio_server
from mcp.types import CallToolRequestParams, CallToolResult, ListToolsResult, TextContent, Tool
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from app.java_client import post_refund_request
from app.token_check import TokenRefused, check_agent_token

TOOL_NAME = "file_refund_request"
TOOL_DESCRIPTION = (
    "File one refund request for a paid order. Send the order id, a reason of at least "
    "20 characters, and either no line and no amount for a whole-order return, or both "
    "a line id and an amount for a partial refund. Do not send a token or a customer id."
)

LOGGER = logging.getLogger("mcp-refund")
logging.basicConfig(stream=sys.stderr, level=logging.INFO)


class FileRefundArguments(BaseModel):
    model_config = ConfigDict(extra="forbid")

    order_id: str = Field(min_length=1)
    reason: str = Field(min_length=1)
    order_item_id: str | None = None
    amount_cents: int | None = None


def tool_schema() -> dict[str, Any]:
    return FileRefundArguments.model_json_schema()


async def list_tools(_context, _params) -> ListToolsResult:
    return ListToolsResult(
        tools=[
            Tool(
                name=TOOL_NAME,
                description=TOOL_DESCRIPTION,
                input_schema=tool_schema(),
            )
        ]
    )


def _result(payload: dict[str, Any], *, is_error: bool = False) -> CallToolResult:
    return CallToolResult(
        content=[TextContent(type="text", text=json.dumps(payload))],
        structured_content=payload,
        is_error=is_error,
    )


async def call_tool(_context, params: CallToolRequestParams) -> CallToolResult:
    if params.name != TOOL_NAME:
        return _result({"kind": "tool_constraint", "message": "Unknown tool"}, is_error=True)
    try:
        arguments = FileRefundArguments.model_validate(params.arguments or {})
    except ValidationError:
        return _result({"kind": "tool_constraint", "message": "Refund arguments were refused"}, is_error=True)
    try:
        check_agent_token(os.environ.get("AGENT_TOKEN"))
    except TokenRefused:
        return _result({"kind": "tool_constraint", "message": "AGENT token was refused"}, is_error=True)
    token = os.environ.get("AGENT_TOKEN", "")
    try:
        status, body = post_refund_request(
            token,
            arguments.order_id,
            arguments.reason,
            arguments.order_item_id,
            arguments.amount_cents,
        )
    except Exception:
        LOGGER.error("Java refund call failed")
        return _result({"kind": "timeout", "message": "Java refund call failed"}, is_error=True)
    payload = {"http_status": status, "body": body or {}}
    return _result(payload, is_error=status >= 400)


server = Server(
    "mcp-refund",
    version="1.0.0",
    on_list_tools=list_tools,
    on_call_tool=call_tool,
)


async def main() -> None:
    async with stdio_server() as (read_stream, write_stream):
        await server.run(read_stream, write_stream, server.create_initialization_options())


if __name__ == "__main__":
    import asyncio

    asyncio.run(main())
