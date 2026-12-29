"""MCP server with one tool, `file_refund_request`.

The agent starts this server for each confirmed refund and stops it afterwards.
Do not start it by hand. It decides nothing about the refund itself: it checks the
call, passes it to Java, and returns Java's answer.

The flow:

    customer confirms in chat
        |
    agent/nodes/file_refund.py           checks the refund again and gets a
        |                                5-minute AGENT token from Java
    agent/mcp_client/refund_client.py    starts this server as a child process
        |
        |  MCP messages over stdin and stdout
        v
    server.py: list_tools                the agent compares the tool with its pin
    server.py: call_tool                 checks the tool name and the arguments
    token_check.py                       checks the AGENT token
    java_client.py                       sends the refund to Java
        |
        |  POST /api/v1/orders/{id}/refund-requests
        v
    Java API                             checks the token, order, and refund policy,
        |                                then approves the refund or leaves it waiting
        v
    the answer goes back the same way, and the agent writes the reply

The agent passes three settings as environment variables:
- `AGENT_TOKEN`: names the customer and lets this server file for them
- `JWT_PUBLIC_KEY_PATH`: the key used to check that token
- `JAVA_API_BASE_URL`: where the Java API runs

`call_tool` returns one of these:
- `{"http_status": ..., "body": ...}`: Java answered, with a yes or a no
- `{"kind": "tool_constraint", ...}`: refused here, so Java was never called
- `{"kind": "timeout", ...}`: no usable answer, so the refund may or may not be filed
"""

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

# The agent keeps a hash of the tool's name, description, and argument schema in
# agent/mcp_client/tool_pin.json. Changing any of them stops all assistant refunds
# until that hash is updated.
TOOL_NAME = "file_refund_request"
TOOL_DESCRIPTION = (
    "File one refund request for a paid order. Send the order id, a reason of at least "
    "20 characters, and either no line and no amount for a whole-order return, or both "
    "a line id and an amount for a partial refund. Do not send a token or a customer id."
)

# Logs go to stderr because stdout carries the MCP messages. A stray print would break them.
LOGGER = logging.getLogger("mcp-refund")
logging.basicConfig(stream=sys.stderr, level=logging.INFO)


# The arguments the tool accepts. Keep these notes as comments: Pydantic copies a class
# docstring into the schema, which would change the pinned hash.
class FileRefundArguments(BaseModel):
    # Refuse unknown fields, so a caller cannot slip in a token or a customer id.
    model_config = ConfigDict(extra="forbid")

    order_id: str = Field(min_length=1)
    # Java enforces the 20-character minimum.
    reason: str = Field(min_length=1)
    # Send both for a partial refund, or neither for the whole order. Java refuses just one.
    order_item_id: str | None = None
    amount_cents: int | None = None


# The JSON schema the agent sees. It is part of the pinned hash.
def tool_schema() -> dict[str, Any]:
    return FileRefundArguments.model_json_schema()


# Answers "which tools do you have?". The agent asks this first and continues only if
# the list is exactly this one tool and its hash matches the pin.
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


# Wraps a payload as an MCP result. The same data is sent as text and as structured
# content, because a client may read either one.
def _result(payload: dict[str, Any], *, is_error: bool = False) -> CallToolResult:
    return CallToolResult(
        content=[TextContent(type="text", text=json.dumps(payload))],
        structured_content=payload,
        is_error=is_error,
    )


# Files the refund. Java is called only after the tool name, arguments, and token all
# pass. Error messages stay short and never include the token or the arguments.
async def call_tool(_context, params: CallToolRequestParams) -> CallToolResult:
    # 1. Only the one known tool.
    if params.name != TOOL_NAME:
        return _result({"kind": "tool_constraint", "message": "Unknown tool"}, is_error=True)

    # 2. Only the expected arguments.
    try:
        arguments = FileRefundArguments.model_validate(params.arguments or {})
    except ValidationError:
        return _result({"kind": "tool_constraint", "message": "Refund arguments were refused"}, is_error=True)

    # 3. Only a valid AGENT token. It comes from the environment, not from the arguments,
    # so it never appears in the tool call.
    try:
        check_agent_token(os.environ.get("AGENT_TOKEN"))
    except TokenRefused:
        return _result({"kind": "tool_constraint", "message": "AGENT token was refused"}, is_error=True)
    token = os.environ.get("AGENT_TOKEN", "")

    # 4. Send it to Java, once. There is no retry, because the first attempt may have
    # gone through even if its answer was lost.
    try:
        status, body = post_refund_request(
            token,
            arguments.order_id,
            arguments.reason,
            arguments.order_item_id,
            arguments.amount_cents,
        )
    except Exception:
        # Covers timeouts and connection errors. Log no details, as they could hold private data.
        LOGGER.error("Java refund call failed")
        return _result({"kind": "timeout", "message": "Java refund call failed"}, is_error=True)

    # 5. Return Java's answer unchanged. A refusal, such as 409 for an order that already
    # has a refund, is also an answer. The agent turns it into a reply for the customer.
    payload = {"http_status": status, "body": body or {}}
    return _result(payload, is_error=status >= 400)


# Connects the two functions above to the MCP requests they answer.
server = Server(
    "mcp-refund",
    version="1.0.0",
    on_list_tools=list_tools,
    on_call_tool=call_tool,
)


# Reads requests from stdin and writes answers to stdout until the agent disconnects.
async def main() -> None:
    async with stdio_server() as (read_stream, write_stream):
        await server.run(read_stream, write_stream, server.create_initialization_options())


# The agent runs `python -m app.server` from the mcp-refund folder.
if __name__ == "__main__":
    import asyncio

    asyncio.run(main())
