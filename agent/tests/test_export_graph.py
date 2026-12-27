from pathlib import Path

from graph.export_graph import export_graph_image, mermaid_hash, mermaid_source


def test_export_skips_rewrite_when_hash_matches(tmp_path: Path, monkeypatch) -> None:
    png_path = tmp_path / "shop_graph.png"
    hash_path = tmp_path / "shop_graph.mmd.sha256"
    source = mermaid_source()
    png_path.write_bytes(b"existing-png")
    hash_path.write_text(mermaid_hash(source) + "\n", encoding="utf-8")

    def fail_draw() -> bytes:
        raise AssertionError("PNG should not be regenerated")

    monkeypatch.setattr(
        "graph.export_graph.compiled_graph.get_graph",
        lambda: type("G", (), {"draw_mermaid": staticmethod(lambda: source), "draw_mermaid_png": staticmethod(fail_draw)})(),
    )

    rewritten = export_graph_image(png_path=png_path, hash_path=hash_path)

    assert rewritten is False
    assert png_path.read_bytes() == b"existing-png"


def test_export_rewrites_when_png_missing(tmp_path: Path, monkeypatch) -> None:
    png_path = tmp_path / "shop_graph.png"
    hash_path = tmp_path / "shop_graph.mmd.sha256"
    source = mermaid_source()

    monkeypatch.setattr(
        "graph.export_graph.compiled_graph.get_graph",
        lambda: type(
            "G",
            (),
            {
                "draw_mermaid": staticmethod(lambda: source),
                "draw_mermaid_png": staticmethod(lambda: b"new-png"),
            },
        )(),
    )

    rewritten = export_graph_image(png_path=png_path, hash_path=hash_path)

    assert rewritten is True
    assert png_path.read_bytes() == b"new-png"
    assert hash_path.read_text(encoding="utf-8").strip() == mermaid_hash(source)
