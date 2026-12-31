#!/usr/bin/env python3
"""The build tool is tools/patchbay_build.py; this name forwards to it for scripts written before 1.0.
Run as a script it runs patchbay_build.py; imported, it is patchbay_build."""
import runpy
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
if __name__ == "__main__":
    sys.argv[0] = str(HERE / "patchbay_build.py")
    runpy.run_path(str(HERE / "patchbay_build.py"), run_name="__main__")
else:
    sys.path.insert(0, str(HERE))
    import patchbay_build
    sys.modules[__name__] = patchbay_build
