"""HTTP entry for the shop assistant.

The browser talks to this service. Each chat turn loads the customer's session,
runs the shop graph, and returns only the reply text. A signed-in customer is
required before any shop data is read.
"""

import logging
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from uuid import uuid4

from fastapi import Depends, FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from langchain_core.messages import HumanMessage
from pydantic import BaseModel, Field

from config import require_jwt_public_key
from graph.export_graph import export_graph_image
from graph.shop_graph import compiled_graph
from guards.injection_markers import find_injection_markers
from nodes.bind_customer import customer_id_from_token
from observability.record_client import save_flight_record
from observability.tracing import chat_trace, init_langfuse, mask_data, shutdown_langfuse
from refund.checks import latest_human_text
from state import session_store
from state.session_store import Session

# Shown to the browser when a turn fails. The real error stays in the server log.
UNAVAILABLE = "The assistant could not reply."
LOGGER = logging.getLogger(__name__)
# auto_error=False: a missing token is not a 401 here. The graph replies "please sign in".
bearer_scheme = HTTPBearer(auto_error=False)
# The shop UI is served from Vite on 5174. Credentials stay off because the
# access token is sent as a Bearer header, not as a cookie.
CORS_ORIGINS = [
    "http://localhost:5174",
    "http://127.0.0.1:5174",
]


@asynccontextmanager
async def lifespan(_app: FastAPI):
    # Chat cannot check a login without the public key. Missing file stops startup.
    require_jwt_public_key()
    # Tracing and the graph picture are set up once, then closed when the process stops.
    init_langfuse()
    export_graph_image()
    yield
    shutdown_langfuse()


app = FastAPI(title="CartGenie agent", lifespan=lifespan)
app.add_middleware(
    CORSMiddleware,
    allow_origins=CORS_ORIGINS,
    allow_credentials=False,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["Authorization", "Content-Type"],
)


class HealthResponse(BaseModel):
    status: str


class ChatRequest(BaseModel):
    message: str = Field(min_length=1)
    session_id: str = Field(min_length=1)


class ChatResponse(BaseModel):
    reply: str


class EndSessionRequest(BaseModel):
    session_id: str = Field(min_length=1)


class EndSessionResponse(BaseModel):
    status: str


def bearer_token(credentials: HTTPAuthorizationCredentials | None) -> str:
    if credentials is None or credentials.scheme.lower() != "bearer":
        return ""
    return credentials.credentials.strip()


def _invoke_graph(
    messages: list,
    access_token: str,
    session_id: str,
    session: Session,
    turn_id: str,
    turn_time: str,
    config: dict | None = None,
) -> dict:
    # Each turn starts with empty per-turn fields. Counters, the refund draft,
    # and a handoff already in progress are copied in from the session so the
    # next message continues the same conversation.
    return compiled_graph.invoke(
        {
            "messages": messages,
            "access_token": access_token,
            "customer_id": "",
            "session_id": session_id,
            "turn_id": turn_id,
            "turn_time": turn_time,
            "context": "",
            "tool_calls": [],
            "refund": None,
            "blocked_by": [],
            "findings": [],
            "catalog": [],
            "reviews": {},
            "orders": [],
            "refund_policy": {},
            "load_error": False,
            "unresolved_turns": session.unresolved_turns,
            "frustration_count": session.frustration_count,
            "load_error_count": session.load_error_count,
            "refund_follow_ups": session.refund_follow_ups,
            "order_follow_ups": session.order_follow_ups,
            "refund_mode": session.refund_mode,
            "refund_draft": session.refund_draft,
            "refund_offer": session.refund_offer,
            "refund_missing_fact": session.refund_missing_fact,
            "refund_stall_count": session.refund_stall_count,
            "refund_stall_handoff": False,
            "handed_off": session.handed_off,
            "handoff": False,
            "handoff_reason": session.handoff_reason,
            "need_summary": session.need_summary,
            "answered": False,
            "asked_for_person": False,
            "frustrated": False,
            "out_of_scope": False,
            "reply": "",
            "pending_refund": session.pending_refund,
            "refund_proposal": None,
            "refund_confirmed": False,
            "refund_ready": False,
            "refund_handoff": False,
            "refund_amount_cents": 0,
            "refund_result": None,
            "refund_error": "",
        },
        config=config,
    )


@app.get("/health", response_model=HealthResponse)
def health() -> HealthResponse:
    return HealthResponse(status="ok")


@app.post("/chat", response_model=ChatResponse)
def chat(
    body: ChatRequest,
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
) -> ChatResponse:
    try:
        access_token = bearer_token(credentials)
        customer_id = customer_id_from_token(access_token)
        # A bad or non-customer token gets an empty session. The graph then
        # answers with the sign-in message and does not load shop data.
        # The key is customer id plus session id, so one customer cannot read
        # another customer's chat by guessing a session id.
        session = session_store.get(body.session_id, customer_id) if customer_id else Session()
        turn_id = str(uuid4())
        turn_time = datetime.now(timezone.utc).isoformat()
        with chat_trace(
            user_id=customer_id,
            session_id=body.session_id,
            turn_id=turn_id,
        ) as trace_config:
            result = _invoke_graph(
                [*session.messages, HumanMessage(content=body.message)],
                access_token,
                body.session_id,
                session,
                turn_id,
                turn_time,
                trace_config,
            )
        if customer_id:
            session_store.save(
                body.session_id,
                customer_id,
                result["messages"],
                unresolved_turns=int(result.get("unresolved_turns") or 0),
                frustration_count=int(result.get("frustration_count") or 0),
                load_error_count=int(result.get("load_error_count") or 0),
                refund_follow_ups=int(result.get("refund_follow_ups") or 0),
                order_follow_ups=int(result.get("order_follow_ups") or 0),
                refund_mode=bool(result.get("refund_mode")),
                refund_draft=result.get("refund_draft"),
                refund_offer=result.get("refund_offer"),
                refund_missing_fact=str(result.get("refund_missing_fact") or ""),
                refund_stall_count=int(result.get("refund_stall_count") or 0),
                handed_off=bool(result.get("handed_off")),
                handoff_reason=str(result.get("handoff_reason") or ""),
                need_summary=str(result.get("need_summary") or ""),
                pending_refund=result.get("pending_refund"),
            )
        last = result["messages"][-1]
        reply = str(last.content)
        if customer_id:
            _save_turn_record(result, reply, body.message)
        return ChatResponse(reply=reply)
    except Exception:
        # Do not leak the exception text to the browser.
        raise HTTPException(status_code=503, detail=UNAVAILABLE) from None


@app.post("/chat/end", response_model=EndSessionResponse)
def end_chat(
    body: EndSessionRequest,
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
) -> EndSessionResponse:
    customer_id = customer_id_from_token(bearer_token(credentials))
    # Ending is a no-op without a customer token. The response is still "ended"
    # so the UI can clear the chat either way.
    if customer_id:
        session_store.end(body.session_id, customer_id)
    return EndSessionResponse(status="ended")


def _save_turn_record(result: dict, reply: str, customer_message: str) -> None:
    # The customer already has the reply. A recorder outage must not turn
    # a successful turn into an error.
    try:
        save_flight_record(mask_data(data=_flight_record(result, reply, customer_message)))
    except Exception:
        LOGGER.error("Could not save the flight record")


def _flight_record(result: dict, reply: str, customer_message: str = "") -> dict:
    findings = list(result.get("findings") or [])
    if not findings:
        # Older turns may not have stored findings on the graph result.
        findings = find_injection_markers(result)
    blocked_by = list(result.get("blocked_by") or [])
    route = _route(result)
    record = {
        "turn_id": result.get("turn_id") or "",
        "customer_id": result.get("customer_id") or "",
        "session_id": result.get("session_id") or "",
        "time": result.get("turn_time") or "",
        "customer_message": customer_message or latest_human_text(result),
        "reply": reply,
        "route": route,
        "shop_reads": _shop_reads(result),
    }
    # Optional fields are left off when they do not apply, so a normal reply
    # record stays small.
    if route == "handoff":
        record["handoff_reason"] = str(result.get("handoff_reason") or "")
    refund = _refund_summary(result)
    if refund is not None:
        record["refund"] = refund
    if blocked_by:
        record["blocked_by"] = blocked_by
    if findings:
        record["findings"] = findings
    return record


def _route(result: dict) -> str:
    if result.get("handoff"):
        return "handoff"
    if _refund_attempted(result):
        return "file_refund"
    return "reply"


def _shop_reads(result: dict) -> str | dict:
    # file_refund_request is a write. This summary is only about the shop reads
    # the assistant used to answer.
    calls = [
        call
        for call in list(result.get("tool_calls") or [])
        if call.get("name") != "file_refund_request"
    ]
    failed = next((call for call in calls if call.get("status") != 200), None)
    if result.get("load_error") or failed is not None:
        if failed is None:
            return {"ok": False}
        return {
            "ok": False,
            "name": failed.get("name") or "",
            "status": failed.get("status"),
        }
    return "ok"


def _refund_attempted(result: dict) -> bool:
    return any(
        call.get("name") == "file_refund_request"
        for call in list(result.get("tool_calls") or [])
    )


def _refund_summary(result: dict) -> dict | None:
    if not _refund_attempted(result):
        return None
    refund = result.get("refund") if isinstance(result.get("refund"), dict) else {}
    call = next(
        (
            item
            for item in list(result.get("tool_calls") or [])
            if item.get("name") == "file_refund_request"
        ),
        {},
    )
    arguments = call.get("arguments") if isinstance(call.get("arguments"), dict) else {}
    # Prefer what the agent asked Java to file. Fall back to Java's response
    # when the tool call did not keep the argument.
    return {
        "order_id": arguments.get("order_id") or refund.get("orderId") or "",
        "order_item_id": arguments.get("order_item_id") or "",
        "amount_cents": arguments.get("amount_cents")
        if arguments.get("amount_cents") is not None
        else refund.get("amountCents"),
        "status": refund.get("status") or "",
        "refund_id": str(refund.get("id") or refund.get("refund_id") or ""),
    }
