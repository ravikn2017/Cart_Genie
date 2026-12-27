# Phase 1: A graph with a fake brain

`POST /chat` on unique port **8090** runs a one-node LangGraph graph and returns a hardcoded reply. The door stays FastAPI. The graph does not serve HTTP.

This phase follows [CartGenie shopping assistant phased learning plan.md](CartGenie%20shopping%20assistant%20phased%20learning%20plan.md) Phase 1. JWT, catalog reads, sessions, and the React page stay later.

```mermaid
flowchart TD
  chat[POST /chat]
  assistant[assistant node]
  reply[fixed sentence]
  chat --> assistant
  assistant --> reply
```

## What to build

**Dependencies.** Pin `langgraph` and `langchain-core` in `agent/requirements.txt`. Keep the Phase 0 packages. No LLM SDK, no MCP.

**State.** `agent/state/agent_state.py` holds only `messages`. Use `add_messages` so new messages append.

**Fake brain.** `agent/nodes/assistant.py` returns one fixed AI message. It does not call a model.

Fixed reply:

`I am the CartGenie shop assistant. I cannot look up products yet.`

**Graph.** `agent/graph/shop_graph.py`: `START` to `assistant` to `END`. Compile the graph once at import. Each request only calls `invoke()`.

**Graph image.** `agent/graph/export_graph.py` reads `compiled.get_graph().draw_mermaid()`, then writes:

- Image: `docs/shop_graph.png`
- Sidecar hash: `docs/shop_graph.mmd.sha256`

On each run, hash the current mermaid text with SHA-256. If the PNG exists and the stored hash matches, leave both files alone. If the graph changed, or the PNG is missing, render a new PNG and update the hash. The exporter runs once at agent startup.

**Door.** `agent/app/main.py` keeps `GET /health` and adds `POST /chat`. Request `{ "message": "..." }`, response `{ "reply": "..." }`. No JWT, no session id, no CORS. React still uses the local preview until Phase 4.

## Out of scope

- Real LLM, API keys, `llms/chat_model.py`
- `bind_customer`, JWT, Java reads, sessions, handoff, refunds, MCP
- Any change under `frontend/` or `backend/`
- Creating `mcp-refund/`

## Test it

Scalar on 8095 still documents only the Java API. Use FastAPI docs on 8090.

1. `pip install -r requirements.txt` in the agent venv. Restart uvicorn on `127.0.0.1:8090`.
2. Open `http://127.0.0.1:8090/docs`, run `POST /chat` with any message, and confirm the fixed sentence.
3. `GET /health` still returns `{"status":"ok"}`.
4. Unit test: invoke the compiled graph with a state dictionary, without FastAPI, and assert on `messages`.
5. HTTP test: `POST /chat` returns the fixed `reply`.
6. Confirm `docs/shop_graph.png` shows START to assistant to END.
7. Restart the agent with no graph change and confirm the PNG timestamp and hash file stay the same.
8. Change the mermaid source and confirm the PNG is rewritten.

## Exit check

- What does LangGraph do with the dictionary a node returns?
- What happens if a node returns a field that is not in the state?
- Where is the graph compiled, and why only once?
