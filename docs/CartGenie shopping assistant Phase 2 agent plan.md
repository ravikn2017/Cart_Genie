# Phase 2: A real LLM in the assistant node

`POST /chat` on port **8090** still runs the one-node graph from Phase 1. The `assistant` node calls one OpenAI chat model and returns its text. It still knows nothing about the shop, so a price question can be invented. Phase 3 is what stops that.

The key comes from `OPENAI_API_KEY` in the repo-root `.env`. It is never written into code, docs, or logs. Gemini, LangSmith, Tavily, and Langfuse stay unused.

```mermaid
flowchart TD
  chat[POST /chat]
  assistant[assistant node]
  model[ChatOpenAI]
  reply[model text]
  chat --> assistant
  assistant --> model
  model --> reply
```

## What to build

**Dependencies.** Pin `langchain-openai` and `python-dotenv` in `agent/requirements.txt`.

**Secrets.** `.env` stays out of git. `agent/llms/chat_model.py` loads the repo-root `.env`.

**One model.** `agent/llms/chat_model.py` builds `ChatOpenAI` once:

- model from `OPENAI_MODEL`, default `gpt-6-luna`
- reasoning effort from `OPENAI_REASONING_EFFORT`, default `none`
- key from `OPENAI_API_KEY`
- timeout 20 seconds, no retries
- a missing key raises before any HTTP call

**Assistant node.** `agent/nodes/assistant.py` sends this system prompt plus the messages in state, and returns only the new AI message:

`You are the CartGenie shop assistant. Answer in one or two short sentences. You cannot place orders, pay, or refund.`

**Door.** `GET /health` stays. If the key is missing or the model call fails, `POST /chat` returns HTTP 503 with `{"detail":"The assistant could not reply."}`.

**Tests.** Graph and chat tests inject `GenericFakeChatModel`. A missing-key test expects 503 and that detail string.

The graph shape is unchanged, so `docs/shop_graph.png` stays as it is.

## Out of scope

- JWT, catalog, reviews, orders, sessions, handoff, refunds, MCP
- React wiring
- Gemini, Tavily, LangSmith tracing, Langfuse
- Changing `frontend/` or `backend/`

## Test it

1. Restart uvicorn on `127.0.0.1:8090`.
2. In FastAPI docs, `POST /chat` with `What is the price of the blue mug?` The reply is the model's own sentence.
3. `GET /health` still returns `{"status":"ok"}`.
4. `pytest` passes with the fake model and no network.
5. A missing `OPENAI_API_KEY` makes `/chat` return 503 with `The assistant could not reply.`

## Exit check

- Why is the system prompt not a guardrail you can rely on?
- Why should exactly one node call the LLM?
