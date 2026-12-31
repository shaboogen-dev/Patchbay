#!/usr/bin/env python3
"""Offline test of Framework: Interface's Readable text: active, dimmed and disabled text stay apart.

  python test/run_test.py <bitwig.jar> <helper.jar> [theme.bte ...]

Compiles test/ against the built helper.jar and that Bitwig (the version the framework is built against) with the pinned JDK,
and runs ReadableLevelsTest on Bitwig's own colours and the themes given. Prints READABLE_LEVELS_TEST_PASS / _FAIL and exits
0 / 1. Nothing is written outside a temporary folder.
"""
from __future__ import annotations
import os, subprocess, sys, tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
BML = HERE.parents[2]
JDK = Path(r"C:\Program Files\Java\jdk-25.0.4.1\bin")
ORIGINAL = BML / "frameworks/editor-server-framework/package/core/default-theme.js"


def main() -> int:
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    cp = os.pathsep.join([sys.argv[2], str(BML / "modkit/out/bml-api.jar"), sys.argv[1]])
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([str(JDK / "javac"), "--release", "21", "-encoding", "UTF-8", "-cp", cp, "-d", tmp, str(HERE / "bml/panels/ReadableLevelsTest.java")], check=True)
        return subprocess.run([str(JDK / "java"), "-cp", tmp + os.pathsep + cp, "bml.panels.ReadableLevelsTest", str(ORIGINAL)] + sys.argv[3:]).returncode


if __name__ == "__main__":
    sys.exit(main())
