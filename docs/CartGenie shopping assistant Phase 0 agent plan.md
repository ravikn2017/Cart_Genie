# Phase 0: Agent skeleton and the door

Add a Python agent process in this repo that listens on unique port `127.0.0.1:8090` and answers `GET /health`. Create the full agent folder tree from the service plan, but leave LangGraph, LLM, Java, MCP, and React wiring for later phases.

## Review of the two source docs

The [phased learning plan](CartGenie%20shopping%20assistant%20phased%20learning%20plan.md) is the right sequence. Phase 0 is only the process and the door: no LangGraph, no LLM, no Java calls, no MCP, no React change.

The shop assistant service plan is the target architecture and folder layout. Two facts in it are stale against the live shop:

- Java is on **8095**, not 8080.
- React is on **5174**, not 5173.
- Agent **8090** stays the unique agent port. It does not reuse Java 8095, React 5174, Postgres 5436, or Digital Wallet 8080-8088.
- Postgres **5436** is unchanged.

The React assistant already exists as a local preview. Phase 0 leaves it disconnected. Wiring `POST /chat` is Phase 4.

## Goal

The agent runs as its own process on unique port `127.0.0.1:8090` and answers `GET /health`. Catalog, cart, and pay keep working if that process is stopped.

Port map, each process on its own port:

- Postgres: **5436**
- Java API: **8095** (Scalar lives here, at `/scalar`)
- Agent: **8090**
- React: **5174**
- Refund MCP: no port (stdio child process, Phase 7)

```mermaid
flowchart LR
  browser[Browser or FastAPI docs]
  agent[Python agent :8090]
  react[React :5174]
  api[Java API :8095]
  db[(Postgres :5436)]

  browser -->|GET /health| agent
  react -->|shop calls| api
  api --> db
```

Phase 0 does not connect the agent to Java, MCP, or React.

## Folder structure

Create the tree from the service plan now, so later phases only fill files. Empty packages get `__init__.py` and nothing else. Do not add LangGraph nodes, a chat route, a Java client, or `mcp-refund/` in this phase.

```
agent/
  README.md
  requirements.txt
  app/
    __init__.py
    main.py              GET /health only
  llms/__init__.py       Phase 2
  state/__init__.py      Phase 1
  nodes/__init__.py      Phase 1+
  graph/__init__.py      Phase 1
  tools/__init__.py      Phase 3
  mcp_client/__init__.py Phase 7
  tests/
    __init__.py
    test_health.py
```

`mcp-refund/` stays out until Phase 7. The refund server is a child process with no port; Phase 0 has nothing to start.

## What to build

**Dependencies.** Pin FastAPI, uvicorn, and Pydantic in `agent/requirements.txt`. Add pytest and httpx for the health test. No LangGraph, LangChain, or MCP packages yet.

**Door.** `agent/app/main.py` is a FastAPI app with one route. `GET /health` returns a Pydantic model such as `{"status":"ok"}`. No `POST /chat`. No CORS yet; the browser does not call the agent until Phase 4.

**Start command.** From `agent/`, after creating `.venv` and installing requirements:

```bash
uvicorn app.main:app --host 127.0.0.1 --port 8090
```

Bind to `127.0.0.1` so the process is local-only. Keep port **8090**. Do not put the agent on 8095, 5174, 5436, or 8080.

**Repo hygiene.** `.venv/`, `__pycache__/`, and `.pytest_cache/` stay out of git. The root README has a short Agent section: start order Postgres, Java, agent, React; health URL; shop still works if the agent is down. The existing React preview copy stays as-is.

**Agent README.** `agent/README.md` lists the three layers (door, brain, hands), the Phase 0 start steps, and that later folders stay empty until their phase.

## Out of scope

- `POST /chat`, LangGraph, LLM, JWT, Java reads, sessions, handoff, refunds, MCP, AGENT tokens, audit hash chain
- Any change under `frontend/` or `backend/`
- Creating `mcp-refund/`

## Test it

Scalar on port 8095 documents only the Java API. It does not list agent routes.

1. Create the venv, install requirements, start uvicorn on unique port `127.0.0.1:8090`.
2. Open `http://127.0.0.1:8090/health` in the browser, or FastAPI docs at `http://127.0.0.1:8090/docs`. curl is optional.
3. `pytest` in `agent/` passes `tests/test_health.py` with FastAPI `TestClient` (no live server required).
4. Start Postgres and Java, then stop the agent. Catalog, cart, and pay in React still work. The current assistant page still uses the local preview.

## Exit check

- Why bind to `127.0.0.1` instead of `0.0.0.0`?
- Why does the agent use port 8090, separate from Java 8095 and React 5174?
- Why start Postgres, then Java, then the agent, then React?
- Why does Phase 0 create empty packages instead of writing nodes now?
