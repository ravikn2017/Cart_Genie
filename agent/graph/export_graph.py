"""Write the shop graph picture into docs when the graph changes.

`app/main.py` calls `export_graph_image` once, while the process is starting.
The picture is skipped when the graph text still matches the saved hash, so a
restart does not redraw it.
"""

import hashlib
from pathlib import Path

from graph.shop_graph import compiled_graph

# This file is agent/graph/export_graph.py. Two parents up is the repo root.
DOCS_DIR = Path(__file__).resolve().parents[2] / "docs"
PNG_PATH = DOCS_DIR / "shop_graph.png"
HASH_PATH = DOCS_DIR / "shop_graph.mmd.sha256"


def mermaid_source() -> str:
    # Text form of the compiled graph. The hash is taken from this, not from the PNG bytes.
    return compiled_graph.get_graph().draw_mermaid()


def mermaid_hash(source: str) -> str:
    return hashlib.sha256(source.encode("utf-8")).hexdigest()


def export_graph_image(
    png_path: Path = PNG_PATH,
    hash_path: Path = HASH_PATH,
) -> bool:
    """Write the graph PNG when the mermaid source changed. Return True if rewritten."""
    source = mermaid_source()
    digest = mermaid_hash(source)
    png_path.parent.mkdir(parents=True, exist_ok=True)

    if png_path.exists() and hash_path.exists() and hash_path.read_text(encoding="utf-8").strip() == digest:
        return False

    # The PNG renderer runs only after the hash shows the graph actually changed.
    png_bytes = compiled_graph.get_graph().draw_mermaid_png()
    png_path.write_bytes(png_bytes)
    hash_path.write_text(digest + "\n", encoding="utf-8")
    return True
