#!/usr/bin/env python3
"""Offline test: our module writers refuse a group or box child with no layout.

Bitwig lays out a group's or box's children by reading each child's layout with no null check, so a module file with
such a child closes Bitwig when its panel is built, also for the browser's preview of a search result. Each copy of the
writer (Mods/nitro/<package>/src/generator/bwmodule) must refuse to write one, naming the element, and still write the
same file laid out properly.

  python writer_layout_test.py [<Mods/nitro folder>]

Prints WRITER_LAYOUT_OK, or the failures and exits 1. Standard library only.
"""
import importlib
import sys
from pathlib import Path

sys.dont_write_bytecode = True   # leave the packages as they are


def nitro_folder() -> Path:
    if len(sys.argv) > 1:
        return Path(sys.argv[1])
    for up in Path(__file__).resolve().parents:   # nitro/ at the repository's root or under Mods/
        for top in (up / "nitro", up / "Mods" / "nitro"):
            if top.is_dir():
                return top
    raise SystemExit("Mods/nitro not found; pass its path")


def check(writer: Path) -> list[str]:
    """The failures of the writer in this generator folder."""
    for name in [m for m in sys.modules if m == "bwmodule" or m.startswith("bwmodule.")]:
        del sys.modules[name]
    sys.path.insert(0, str(writer))
    try:
        schema = importlib.import_module("bwmodule.schema")
    finally:
        sys.path.remove(str(writer))
    s = schema
    fails = []
    rows = [s.label("Hot Test v1", s.at(2, 0, 28, 5), h_align=0)]

    try:
        s.box([s.group(rows)], horizontal=False, border=1)
        fails.append("a box holding a group with no layout was written")
    except ValueError as e:
        if "group" not in str(e) or "Hot Test v1" not in str(e) or "no layout" not in str(e):
            fails.append(f"the error doesn't name the element: {e}")

    try:
        s.group([s.group([], s.at(0, 0, 4, 4)), s.label("No place", s.NULL_OBJECT)])
        fails.append("a group holding a label with no layout was written")
    except ValueError as e:
        if "label 'No place'" not in str(e):
            fails.append(f"the error doesn't name the label: {e}")

    try:
        s.box([s.group(rows, s.size(30, 17))], horizontal=False, border=1)
        s.group(rows, s.at(0, 0, 30, 17))
        s.panel("Panel", s.box([s.group(rows, s.size(30, 17))]), 32, 19)   # a panel's root needs no layout
    except ValueError as e:
        fails.append(f"a properly laid out panel was refused: {e}")
    return fails


def main() -> int:
    writers = sorted(p.parent.parent for p in nitro_folder().glob("*/src/generator/bwmodule/schema.py"))   # generator folders
    if not writers:
        print("WRITER_LAYOUT_FAIL no writers found")
        return 1
    failures = 0
    for writer in writers:
        fails = check(writer)
        package = writer.parent.parent.name
        print(("ok   " if not fails else "FAIL ") + package + "".join("\n     " + f for f in fails))
        failures += len(fails)
    print("WRITER_LAYOUT_OK " + str(len(writers)) + " writers" if failures == 0 else f"WRITER_LAYOUT_FAIL {failures}")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
