#!/usr/bin/env python3
"""Offline test of Framework: Editor Server's request filter, against a real server on loopback.

  python test/run_test.py

Compiles the framework's src/ without Bitwig (only the classes that don't touch Bitwig: the server,
the gate, the browser commands) plus test/, with the pinned JDK, and runs ServerTest. Prints
EDITOR_SERVER_TEST_PASS / _FAIL and exits 0 / 1. Nothing is written outside a temporary folder.
Environment, when they are elsewhere: JDK, PATCHBAY_API (Patchbay's patchbay-api.jar).
"""
from __future__ import annotations
import os, subprocess, sys, tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
MOD = HERE.parent
BML = MOD.parent.parent
JDK = Path(os.environ.get("JDK", r"C:\Program Files\Java\jdk-25.0.4.1")) / "bin"
API = Path(os.environ.get("PATCHBAY_API", BML / "modkit/out/bml-api.jar"))
# the classes that run without Bitwig (Bitwig.java and EditorServer.java need Bitwig's classes)
SOURCES = ["bml/editor/Handler.java", "bml/editor/Reply.java", "bml/editor/Request.java", "bml/editor/Routes.java",
           "bml/editor/EditorProvider.java", "bml/editor/internal/Editors.java", "bml/editor/internal/Gate.java", "bml/editor/internal/Mime.java",
           "bml/editor/internal/Site.java", "bml/editor/internal/Server.java", "bml/editor/internal/Browser.java",
           "bml/editor/internal/Window.java"]


def main() -> int:
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp) / "classes"
        files = [str(MOD / "src" / s) for s in SOURCES] + [str(p) for p in (HERE / "bml").rglob("*.java")]
        subprocess.run([str(JDK / "javac"), "--release", "21", "-encoding", "UTF-8", "-cp", str(API), "-d", str(out)] + files, check=True)
        return subprocess.run([str(JDK / "java"), "-cp", f"{out}{os.pathsep}{API}", "bml.editor.internal.ServerTest"]).returncode


if __name__ == "__main__":
    sys.exit(main())
