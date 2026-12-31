"""Patchbay refuses mods that reference Bitwig's licensing or activation code; build_mod.py refuses to build one.

The classes are the loader's own list, loader/src/loader/app/resources/patchbay/loader/licensing-code.tsv: SHA-256
hashes of class names in one Bitwig build (C rows), or of a package's name in any build (P rows), not the names. A
mod built against another build follows them through the remap between the two in the workspace's map packs. What
counts: a class the code uses, calls, extends or implements (constant pool classes and descriptors), a String
constant naming one (dotted or internal), and a class a manifest target names (and so a hook).
"""
from __future__ import annotations

import gzip
import hashlib
import re
import struct
import zipfile
from functools import lru_cache
from pathlib import Path

import workspace as ws

REASON = "Touches Bitwig's licensing code; Patchbay doesn't load mods that do"
ROWS = ws.BML / "loader/src/loader/app/resources/patchbay/loader/licensing-code.tsv"
DESCRIPTOR_CLASS = re.compile(r"L([A-Za-z0-9_$/]+)[;<]")


def sha(s: str) -> str:
    return hashlib.sha256(s.encode("utf-8")).hexdigest()


@lru_cache(maxsize=None)
def rows() -> tuple[frozenset, dict]:
    packages, classes = set(), {}
    for line in ROWS.read_text("utf-8").splitlines():
        f = line.strip().split("\t")
        if len(f) != 3 or f[0].startswith("#"):
            continue
        if f[0] == "P":
            packages.add(f[2])
        elif f[0] == "C":
            classes.setdefault(f[1], set()).add(f[2])
    if not packages or not classes:
        raise SystemExit(f"{ws.rel(ROWS)} is incomplete")
    return frozenset(packages), classes


def build_key(built: dict) -> str:
    """windows-6.1.4, macos-6.1.10, ... from a built_against."""
    return f"{(built.get('platform') or 'windows').lower()}-{built['bitwig_version']}"


@lru_cache(maxsize=None)
def names_in(key: str) -> tuple[frozenset, frozenset]:
    """(names, hashes) of the licensing classes in build `key`'s names: a row's own build matches by hash, any other
    row's build is followed through a map pack's remap to `key`."""
    packages, classes = rows()
    found = set()
    for home, hashes in classes.items():
        if home == key:
            continue
        for pack in sorted(ws.MAPS.glob("*/*.zip")):
            with zipfile.ZipFile(pack) as z:
                hit = [n for n in z.namelist() if Path(n).name == f"{home}__{key}.tsv.gz"]
                if not hit:
                    continue
                for r in gzip.decompress(z.read(hit[0])).decode().splitlines():
                    if r.startswith("C\t"):
                        f = r.split("\t")
                        # a package's classes too, one by one: a build may move them (6.2's beta flattens packages)
                        if len(f) >= 3 and (sha(f[1]) in hashes or sha(f[1].rpartition("/")[0]) in packages):
                            found.add(f[2])
            break
    return frozenset(found), frozenset(classes.get(key, ()))


def matches(name: str, key: str) -> bool:
    if not name:
        return False
    names, hashes = names_in(key)
    if name in names or sha(name) in hashes:
        return True
    pkg = name.rpartition("/")[0]
    return bool(pkg) and sha(pkg) in rows()[0]


def scan_class(data: bytes, key: str) -> str | None:
    """"uses one" or "names one in a string", from one class file's constant pool; None for neither."""
    n = struct.unpack_from(">H", data, 8)[0]
    utf, classes, strings = {}, [], []
    p, i = 10, 1
    while i < n:
        t = data[p]
        if t == 1:
            ln = struct.unpack_from(">H", data, p + 1)[0]
            utf[i] = data[p + 3:p + 3 + ln].decode("utf-8", errors="surrogateescape"); p += 3 + ln
        elif t in (7, 8, 16, 19, 20):
            (classes if t == 7 else strings if t == 8 else []).append(struct.unpack_from(">H", data, p + 1)[0]); p += 3
        elif t in (9, 10, 11, 12, 17, 18, 3, 4):
            p += 5
        elif t in (5, 6):
            p += 9; i += 1
        elif t == 15:
            p += 4
        else:
            raise ValueError(f"constant tag {t}")
        i += 1
    for k in classes:
        c = utf.get(k, "")
        if any(matches(x, key) for x in (DESCRIPTOR_CLASS.findall(c) if c.startswith("[") else [c])):
            return "uses one"
    for s in utf.values():
        if ";" in s and any(matches(x, key) for x in DESCRIPTOR_CLASS.findall(s)):
            return "uses one"
    for k in strings:
        if matches(utf.get(k, "").strip().replace(".", "/"), key):
            return "names one in a string"
    return None


def find(jar: bytes | None, manifest: dict, built: dict) -> str | None:
    """Where a mod (or one part) references licensing code, without naming the class; None when it doesn't."""
    key = build_key(built)
    for tid, t in (manifest.get("targets") or {}).items():
        if not isinstance(t, dict):
            continue
        named = [t[k].replace(".", "/") for k in ("class", "owner") if isinstance(t.get(k), str)]
        if isinstance(t.get("descriptor"), str):
            named += DESCRIPTOR_CLASS.findall(t["descriptor"])
        if any(matches(x, key) for x in named):
            return f"its target {tid} names one"
    if jar:
        import io
        with zipfile.ZipFile(io.BytesIO(jar)) as z:
            for e in sorted(z.namelist()):
                if e.endswith(".class"):
                    how = scan_class(z.read(e), key)
                    if how:
                        return f"its class {e[:-6]} {how}"
    return None


def refuse(mod: str, jar: bytes | None, manifest: dict, built: dict, what: str = "") -> None:
    where = find(jar, manifest, built)
    if where:
        raise SystemExit(f"{mod}{what}: {REASON} ({where}); refusing to build")
