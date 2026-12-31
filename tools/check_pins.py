#!/usr/bin/env python3
"""Check the framework releases each mod's build.json compiles against (its classpath_mods).

  python tools/check_pins.py            every mod and framework (BML/frameworks/, Mods/)
  python tools/check_pins.py <id> ...   only these

For each classpath_mods entry ("<mod-id>" or "<mod-id>@<version>") it reports:
  MISSING      the release ZIP it names (<mod folder>/releases/<id>-<version>.zip) isn't there, or the mod isn't
               found, or a bare "<mod-id>" has no accepted version: build_mod.py can't build the mod as it is
  BELOW_REQUIRES  the pinned version is older than mod.json's "requires" min_version for that mod: the mod
               compiles against an API older than the one it says it needs
  BEHIND       the pin exists but isn't the accepted version (information: a later build may want the newer jar)
Exit code 1 when any MISSING or BELOW_REQUIRES is found. Writes nothing.
"""
from __future__ import annotations
import json, sys
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
import workspace as ws  # noqa: E402


def version_key(v: str) -> tuple:
    """Semver order: 1.5.0-dev.6 < 1.5.0-dev.7 < 1.5.0."""
    core, _, pre = v.partition("-")
    nums = tuple(int(x) for x in core.split("."))
    if not pre:
        return nums + ((1,),)
    return nums + ((0,) + tuple((0, int(x), "") if x.isdigit() else (1, 0, x) for x in pre.split(".")),)


def accepted() -> dict[str, str]:
    return {k: v for k, v in ws.accepted_table().items() if v not in ("", "—")}


def mod_ids() -> list[str]:
    return sorted(p.parent.name for d in ws.MOD_FOLDERS if d.is_dir() for p in d.glob("*/build.json")
                  if (p.parent / "mod.json").is_file())


def check(mod_id: str, acc: dict[str, str]) -> list[tuple[str, str]]:
    d = ws.mod_dir(mod_id)
    build = json.loads((d / "build.json").read_text("utf8"))
    manifest = json.loads((d / "mod.json").read_text("utf-8-sig"))
    needs = {r["id"]: r.get("min_version") for r in manifest.get("requires", []) if isinstance(r, dict)}
    hits = []
    for entry in build.get("classpath_mods", []):
        dep, _, pinned = entry.partition("@")
        version = pinned or acc.get(dep)
        if not version:
            hits.append(("MISSING", f"{entry}: no version named and {dep} has no accepted version"))
            continue
        folder = ws.find_mod_dir(dep)
        if folder is None:
            hits.append(("MISSING", f"{entry}: no mod folder for {dep}"))
            continue
        zip_path = folder / "releases" / f"{dep}-{version}.zip"
        if not zip_path.is_file():
            hits.append(("MISSING", f"{entry}: {ws.rel(zip_path)} doesn't exist"))
        if needs.get(dep) and version_key(version) < version_key(needs[dep]):
            hits.append(("BELOW_REQUIRES", f"{entry}: mod.json requires {dep} {needs[dep]} or later"))
        if pinned and acc.get(dep) and acc[dep] != pinned:
            hits.append(("BEHIND", f"{entry}: accepted is {acc[dep]}"))
    return hits


def main(argv: list[str]) -> int:
    acc = accepted()
    ids = argv or mod_ids()
    bad = 0
    for mod_id in ids:
        for kind, text in check(mod_id, acc):
            bad += kind != "BEHIND"
            print(f"{kind:15} {mod_id}: {text}")
    print(f"CHECKED {len(ids)} mods: {bad} problem(s)")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
