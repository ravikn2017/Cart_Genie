import hashlib
from pathlib import Path

from graph.shop_graph import compiled_graph

DOCS_DIR = Path(__file__).resolve().parents[2] / "docs"
PNG_PATH = DOCS_DIR / "shop_graph.png"
HASH_PATH = DOCS_DIR / "shop_graph.mmd.sha256"


def mermaid_source() -> str:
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

    png_bytes = compiled_graph.get_graph().draw_mermaid_png()
    png_path.write_bytes(png_bytes)
    hash_path.write_text(digest + "\n", encoding="utf-8")
    return True
