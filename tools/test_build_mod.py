#!/usr/bin/env python3
"""Tests build_mod.py's check that every file a shipped stylesheet names is in the package. Writes nothing.

  python tools/test_build_mod.py
"""
import json, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_mod as bm  # noqa: E402

EDITOR = {"mod.json": json.dumps({"registrations": [{"consumer": "editor-server-framework", "descriptor": "editor.properties"}]}).encode(),
          "editor.properties": b"api.version=1\nstatic.root=editor\n"}


def missing(css: str, *others: str, at: str = "editor/page.css", base: dict = EDITOR) -> list[str]:
    return [m.split(": ", 1)[1] for m in bm.missing_stylesheet_files({**base, at: css.encode(), **{n: b"" for n in others}})]


# refused: a file of the package that isn't there, in every way of writing it
for css, ref in (('src: url("fonts/X.ttf") format("truetype")', "fonts/X.ttf"), ("src: url('fonts/X.ttf')", "fonts/X.ttf"),
                 ("src: url( fonts/X.ttf )", "fonts/X.ttf"), ("src: URL(./fonts/X.ttf?v=2#a)", "./fonts/X.ttf?v=2#a"),
                 ('@import "more.css";', "more.css"), ("@import url(more.css) screen;", "more.css")):
    assert missing(css) == [ref], (css, missing(css))
assert missing("a{b:url(x.png)} c{d:url(y.png)}", "editor/x.png") == ["y.png"]
assert missing("url(../img/x.png)", at="editor/css/page.css") == ["../img/x.png"]
assert missing("url(X.png)", "editor/x.png") == ["X.png"]  # another case is another file on Linux and macOS
# there
assert not missing('url("fonts/X.ttf")', "editor/fonts/X.ttf")
assert not missing("url(my%20font.ttf)", "editor/my font.ttf")
assert not missing("url(../x.png)", "editor/x.png", at="editor/css/page.css")
# not the package's own files
for css in ("url(data:image/svg+xml;utf8,<svg/>)", 'url("data:font/woff2;base64,AA(b)==")', "fill:url(#grad)", "url('#grad')",
            "url(https://example.com/x.png)", "url(//example.com/x.png)", "url(/mods/other/x.png)", "url()", 'url("")',
            "url(../editor-server-framework/core.css)", '@import "../editor-server-framework/core.css";',
            "/* url(gone.png) */", "@import/**/none"):
    assert not missing(css), (css, missing(css))
assert not missing("url(../../elsewhere.png)", at="look/page.css", base={"mod.json": b"{}"})
assert not bm.missing_stylesheet_files({**EDITOR, "src/web/page.css": b"url(gone.png)"})  # source isn't served
print("TEST_BUILD_MOD_OK")
