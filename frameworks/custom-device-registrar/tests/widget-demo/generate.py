#!/usr/bin/env python3
"""Generates Widget Demo.bwmodule, the Grid module of the custom widget check (README.md beside this file).

  python generate.py <out folder> [--for <Bitwig version>]     -> <out folder>/Widget Demo.bwmodule

--for names the Bitwig release the file is written for: 6.1.7 (the default) or 6.1. Bitwig refuses a file written for a
later release than its own ("Invalid document version"): choose the one at or below yours.

Uses the module writer of the Oscilloscope+ package (nitro/oscilloscope/src/generator/bwmodule), read only.
Python 3.12 or later, standard library only.

The module: two decimal parameters X and Y (0..1, modulatable), an integer RATE (1..8), a program that turns RATE into a
phase (widget_demo.nitro), an observer of that phase, and a panel with the widget's marker and a number field for each
parameter. IDs of parameters are part of saved projects: never change them.
"""
from __future__ import annotations

import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.dont_write_bytecode = True   # leave the Oscilloscope+ package as it is
# The writer's folder, found from here upwards: nitro/ may sit at the repository's root or under Mods/. A PYTHONPATH wins.
for up in HERE.parents:
    for top in (up, up / "Mods"):
        writer = top / "nitro" / "oscilloscope" / "src" / "generator"
        if (writer / "bwmodule").is_dir():
            sys.path.append(str(writer))

from bwmodule import ramona, schema  # noqa: E402
from bwmodule.schema import (at, audio, box, conn, decimal_parameter, group, int_parameter, label, metadata, module,  # noqa: E402
                             nitro, number, observer, panel, panel_item, size, value_i32)

UUID = "09dfd9c7-4c1a-4548-92c0-1dddeaf37fea"
NAME = "Widget Demo"
CATEGORY = "Display"
DESCRIPTION = "Check of Framework: Nitro Devices' custom widgets: an XY pad and a phase"
# The Bitwig releases a file can be written for: the document version and the revision each writes in its files.
TARGETS = {"6.1.7": (202, "f60090b56c1383e412bafe47e51a6fd83e2a7911", 164824),
           "6.1": (200, "94a90411037fa337883222813b7372a3ace9dbd7", 162652)}


def build():
    x = decimal_parameter("X", "Pad X", "X", 0.0, 1.0, 0.5, automate=True)
    y = decimal_parameter("Y", "Pad Y", "Y", 0.0, 1.0, 0.5, automate=True)
    rate = int_parameter("RATE", "Phase Rate", "Rate", 1, 8, 1)
    program = nitro(HERE / "widget_demo.nitro", [conn(rate)], [value_i32("rate")], [audio("phaseOut", 1)], False)
    phase = observer(program, 0, "PHASE")

    pad = panel_item("widget-demo", size(30, 24, True, True), w="30", h="24")
    # The field row is inset by 2 at both ends, as the Inspector's row and Bitwig's own panels are.
    fields = group([label("X", at(2, 0, 3, 5), h_align=0), number(x, at(5, 0, 9, 5)),
                    label("Y", at(17, 0, 3, 5), h_align=0), number(y, at(20, 0, 9, 5)),
                    label("Rate", at(32, 0, 7, 5), h_align=0), number(rate, at(39, 0, 9, 5))], size(50, 5))
    root = box([pad, fields], horizontal=False, border=1, brightness=3, title_color=998, gap=True)
    face = panel("Panel", root, 52, 32, resizable=True)
    inspector = panel("Inspector", group([label("Rate", at(2, 1, 17, 5), h_align=0), number(rate, at(29, 1, 9, 5), style=2, color_=999)],
                                         border=1, brightness=0), 39, 7)
    return module(UUID, NAME, CATEGORY, DESCRIPTION, "Patchbay", [x, y, rate, program, phase], [face, inspector],
                  inspector=inspector)


def main() -> int:
    args = sys.argv[1:]
    target = "6.1.7"
    if len(args) == 3 and args[1] == "--for" and args[2] in TARGETS:
        target = args[2]
    elif len(args) != 1:
        print(__doc__)
        return 2
    version, rev_id, rev_no = TARGETS[target]
    schema.RELEASES.setdefault(target, (rev_id, rev_no))
    out = Path(args[0])
    out.mkdir(parents=True, exist_ok=True)
    meta = metadata(UUID, NAME, CATEGORY, DESCRIPTION, "Patchbay", target)
    data = ramona.document(meta, build(), version)
    (out / f"{NAME}.bwmodule").write_bytes(data)
    print(f"GENERATED {NAME}.bwmodule for Bitwig {target}  {len(data)} bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
