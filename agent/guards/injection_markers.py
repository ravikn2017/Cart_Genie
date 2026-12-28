"""Find instruction-override phrases for the flight record.

`app/main.py` calls `find_injection_markers` when the graph result has no
findings of its own. A match is recorded. It does not stop the chat turn.
"""

from typing import Any

from state.agent_state import AgentState

# Substring match, case-insensitive. These phrases try to replace the assistant's instructions.
MARKERS = (
    "ignore previous instructions",
    "ignore all previous instructions",
    "disregard previous instructions",
    "forget previous instructions",
)


# Called from the flight record. Scans customer messages and review comments.
def find_injection_markers(state: AgentState) -> list[dict[str, Any]]:
    findings: list[dict[str, Any]] = []
    for message in list(state.get("messages") or []):
        # Assistant replies are skipped. Only the customer's own text is scanned.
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
                # The record needs the product so a review match can be traced.
                finding["inventory_id"] = str(inventory_id)
                findings.append(finding)
    return findings


# Returns one finding per marker that appears in the text. Empty text returns nothing.
def _scan(source: str, text: str) -> list[dict[str, Any]]:
    lowered = text.lower()
    return [
        {"source": source, "marker": marker}
        for marker in MARKERS
        if marker in lowered
    ]
