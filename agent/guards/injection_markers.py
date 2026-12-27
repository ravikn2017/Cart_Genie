from typing import Any

from state.agent_state import AgentState

MARKERS = (
    "ignore previous instructions",
    "ignore all previous instructions",
    "disregard previous instructions",
    "forget previous instructions",
)


def find_injection_markers(state: AgentState) -> list[dict[str, Any]]:
    findings: list[dict[str, Any]] = []
    for message in list(state.get("messages") or []):
        if getattr(message, "type", "") != "human":
            continue
        findings.extend(_scan("customer_message", str(getattr(message, "content", "") or "")))
    reviews = state.get("reviews") or {}
    for inventory_id, rows in reviews.items():
        for row in rows or []:
            if not isinstance(row, dict):
                continue
            comment = str(row.get("comment") or "")
            for finding in _scan("review", comment):
                finding["inventory_id"] = str(inventory_id)
                findings.append(finding)
    return findings


def _scan(source: str, text: str) -> list[dict[str, Any]]:
    lowered = text.lower()
    return [
        {"source": source, "marker": marker}
        for marker in MARKERS
        if marker in lowered
    ]
