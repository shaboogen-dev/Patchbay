#!/usr/bin/env python3
"""Build a mod release from its mod folder: BML/frameworks/<id> or Mods/<id> (tools/workspace.py); or a Nitro
package's files from Mods/nitro/<id> (below).

  python tools/build_mod.py <mod-id> --check    build in a temp folder and compare with the existing
                                                releases/<id>-<version>.zip; writes nothing
  python tools/build_mod.py <mod-id>            -> <mod folder>/releases/<id>-<version>.zip
  python tools/build_mod.py <mod-id> --replace  rebuild an existing version (prints the comparison first)
  python tools/build_mod.py <mod-id> --out DIR  write the ZIP to DIR instead (for testing a rebuild before it
                                                replaces the release)
  python tools/build_mod.py <mod-id> --strict-reflection  refuse the build (or --check) when helper.jar names a
                                                Bitwig class in a string (below) instead of warning

Mod layout:
  mod.json     shipped manifest, copied verbatim; mod.version names the release
  build.json   {"release": 21, "release_overrides": {"<path under src>": 17}, "classpath_mods": ["<mod-id>"],
                "debug": true}   (debug: javac -g, for mods whose accepted jar carries local-variable tables)
  src/         *.java is compiled into helper.jar; every other file is copied into helper.jar as is. A mod with
               no Java (src/ holds only, say, a generator) gets no helper.jar and no uses.tsv: its mod.json
               must have no helper, an empty hooks list and registrations without jar; it ships as written.
               src/ must still hold something, and ships (standard 9).
  README.md    required; the mod's one README, shipped in the release folder (and shown by GitHub)
  images/      optional; the README's images (PNG, JPEG or GIF), linked by relative path, e.g.
               ![Alt text](images/window.png). Each image the README references ships at the same path,
               so the README shows the same on GitHub and in Patchbay; a referenced image that is
               missing, outside the mod folder, or not a PNG, JPEG or GIF stops the build. Unreferenced files
               in images/ are listed and not shipped. Web images are left alone (Patchbay shows their alt text).
  package/     optional; copied verbatim into the release folder (descriptors, resources/...); no README.md
  build.json "generate": "<path in the mod folder>"  optional; a Python script run as `python <script> <out folder>`
               before packaging; every file it writes ships in the release folder, as package/ does (for files
               generated from src/, such as Grid module files). "jar_exclude": ["<path under src>/", ...] keeps
               those source files out of helper.jar; they still ship in the release's src/.

Mod kit ("kit": true in build.json): the mod compiles against the kit's compile jar (modkit/build.py) and
patchbay-api.jar instead of Bitwig's jar, `modkit finish` checks its @Hook methods and renames bitwig.obf back,
and the shipped mod.json is generated: the mod folder's mod.json (no hooks needed) plus a hook per @Hook and
an "opens" list of the non-public Bitwig classes and members the code uses (needs loader 0.34.0-dev.4),
each target reusing the ID of an identical declared target or getting <owner>.<name> (<class> for a class).

Version-specific parts (mod kit only; needs loader 0.37.0-dev.1, docs/MANIFEST-FORMAT.md "parts"):
  common/                 optional: code that names no Bitwig class, compiled against patchbay-api.jar alone into
                          common.jar, which every part sees. mod.json must then say "common": {"jar": "common.jar"}.
  parts/<part-id>/src/    one folder per mod.json "parts" entry ({"id", "bitwig_versions", "built_against", ...}),
                          compiled against that entry's built_against (plus common.jar) and finished by the kit
                          against that build: the entry gets its own helper (parts/<id>/helper.jar), hooks, targets,
                          opens and version_specific, and parts/<id>/uses.tsv. A part target ID that the main part
                          (or an earlier part) already uses is renamed <part-id>.<id>; hook IDs must be unique.
Every shipped mod.json carries "loader": {"min_version": ...}, the oldest Patchbay that runs it (worked out from
the features it uses; a declared value may be newer, not older). Loaders from 0.37.0-dev.1 refuse an older self
in words; older loaders ignore the key, so a mod that needs 0.37.0-dev.1 or later also gets a requires entry
for "patchbay" (no mod has that ID), which older loaders refuse in words. --check accepts an accepted release whose mod.json differs only by it.

Each file is compiled with its own --release (release_overrides, else release), one javac run per
release with -sourcepath src -implicit:none, so a file only ever produces classes at its own target.
The classpath is bitwig/jars/<mod.json built_against> plus the helper.jar of each classpath_mods
entry's accepted release (Mods/accepted.json), or of the release an entry names as "<mod-id>@<version>". The release ZIP contains src/ and build.json (standard 9), uses.tsv (the mod's Bitwig dependencies,
see tools/mod_uses.py),
and every entry gets a fixed timestamp so the same source always produces the same ZIP.
Every build of a mod with Java (--check too) scans helper.jar for string constants naming a Bitwig class
(tools/mod_uses.py strings: Class.forName("xWM") and the like, which no map translates) and prints a
WARNING REFLECTION_STRING line for each; the build goes on. It also finds lambdas and method references implementing
a Bitwig method that a map pack (in the workspace's maps folder) renames: loaders before 0.37.0-dev.55 keep such a
lambda's method name as built, and Bitwig ends on the AbstractMethodError. A WARNING LAMBDA_RENAMED line per method,
and the shipped mod.json's loader.min_version is raised to 0.37.0-dev.55 (with requires patchbay), so older loaders
refuse the mod in words; a named class implementing the interface needs no such floor. With --strict-reflection it refuses instead (our own
releases are held to this: Internal's staging and patchbay_build.py release refuse such a ZIP).
A mod (any part, its common.jar, or a manifest target its hooks use) that references Bitwig's licensing or activation
code is refused, as the loader refuses it (tools/licensing_code.py; the loader's list of hashes, not names).

Nitro packages (Mods/nitro/<id>/, found by nitro.json; not mods): plain .bwdevice, .bwmodulator and .bwmodule files,
loaded by Framework: Nitro Devices from a Device Folder. The release is the files alone:
  python tools/build_mod.py <package-id>            -> Mods/nitro/<id>/releases/<version>/: the files and SHA256SUMS.txt
  python tools/build_mod.py <package-id> --check    generate again and compare, byte for byte, with that folder
  python tools/build_mod.py <package-id> --replace  rebuild an existing version (prints the comparison first)
  python tools/build_mod.py <package-id> --out DIR  write DIR/<version>/ instead
Package layout:
  nitro.json   {"nitro_version": 1, "package": {"id", "name", "version", "author"}, "built_against": "6.1.7",
                "bitwig_versions": [the Bitwig versions it is checked on], "generate": "<script in the package>",
                "files": [{"kind": "device" | "modulator" | "module", "file": "<name>.bwdevice"}, ...],
                "requires": [{"id": "<mod id>", "min_version": "<version>"}, ...]}
  src/         the source; required (standard 1: nothing is built without it). The files are generated from it by
               "generate", run as `python <script> <out folder>`, which must write exactly the files listed.
  README.md    the package's README (on GitHub; not shipped: the release is the files alone)
  check/       optional offline checks
Every build generates the files twice and refuses if the two runs differ: the generator must be deterministic.
Python 3.12 or later; no Java is compiled.
"""
from __future__ import annotations
import argparse, hashlib, io, json, os, posixpath, re, shutil, subprocess, sys, tempfile, urllib.parse, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import mod_uses  # noqa: E402
import licensing_code  # noqa: E402
import workspace as ws  # noqa: E402
import importlib.util  # noqa: E402
_kit_spec = importlib.util.spec_from_file_location("modkit_build", ROOT / "modkit/build.py")
modkit = importlib.util.module_from_spec(_kit_spec)
_kit_spec.loader.exec_module(modkit)
JDK = ws.JDK
METHOD_DIFF = ROOT / "tools/method_diff.py"
FIXED_DATE = "2026-01-01T00:00:00Z"
FIXED_ZIP_TIME = (2026, 1, 1, 0, 0, 0)
MAJOR = {61: "17", 65: "21"}


def sha(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def accepted_version(mod: str) -> str | None:
    table = ws.accepted_table()
    if mod not in table:
        raise SystemExit(f"{mod} is not listed in {ws.rel(ws.ACCEPTED)}")
    return None if table[mod] in ("", "—") else table[mod]


def release_member(zip_path: Path, name: str) -> bytes:
    """Read <top>/<name> from a release ZIP, whatever its top folder is called."""
    with zipfile.ZipFile(zip_path) as z:
        hits = [n for n in z.namelist() if n.replace("\\", "/").split("/", 1)[-1] == name]
        if len(hits) != 1:
            raise SystemExit(f"{zip_path.name}: expected one {name}, found {hits}")
        return z.read(hits[0])


def load_mod(mod: str) -> tuple[Path, dict, dict]:
    d = ws.mod_dir(mod)
    src = d / "src"
    if not src.is_dir() or not any(f.is_file() and "__pycache__" not in f.parts for f in src.rglob("*")):
        raise SystemExit(f"{mod}: no source in {ws.rel(src)}; refusing to build")  # standard 9: no release without source
    for f in ("mod.json", "build.json"):
        if not (d / f).is_file():
            raise SystemExit(f"{mod}: missing {f}")
    manifest = json.loads((d / "mod.json").read_text("utf-8-sig"))
    if manifest["mod"]["id"] != mod:
        raise SystemExit(f"{mod}: mod.json says id {manifest['mod']['id']!r}")
    build = json.loads((d / "build.json").read_text("utf8"))
    for rel in build.get("release_overrides", {}):
        if not (src / rel).is_file():
            raise SystemExit(f"{mod}: release_overrides names {rel}, which is not in src/")
    if not has_java(d):  # a mod with no Java: nothing in mod.json may need a jar
        if "helper" in manifest or manifest.get("hooks"):
            raise SystemExit(f"{mod}: src/ has no Java, but mod.json declares a helper or hooks")
        if any("jar" in r for r in manifest.get("registrations", [])):
            raise SystemExit(f"{mod}: src/ has no Java; leave \"jar\" out of its registrations")
        if not isinstance(manifest.get("targets"), dict) or not isinstance(manifest.get("hooks"), list):
            raise SystemExit(f"{mod}: mod.json needs \"targets\": {{}} and \"hooks\": [] (the loader requires both)")
    return d, manifest, build


def has_java(d: Path) -> bool:
    return any((d / "src").rglob("*.java"))


def classpath(manifest: dict, build: dict, tmp: Path, built: dict | None = None,
              extra: list[Path] = ()) -> tuple[Path, list[str]]:
    """Bitwig's own jar (for checks) and the javac classpath; `built` is a part's built_against, `extra` common.jar."""
    built = built or manifest["built_against"]
    ver = ws.build_name(built.get("platform") or "windows", built["bitwig_version"])
    bitwig, libs = modkit.bitwig_jars(ver)
    if build.get("kit"):
        cp = [modkit.compile_jar(ver), libs, modkit.ensure()["patchbay-api.jar"]]
    else:
        cp = [bitwig, libs]
    cp += list(extra)
    for dep in build.get("classpath_mods", []):
        dep, _, acc = dep.partition("@")  # "<mod-id>" (its accepted version) or "<mod-id>@<version>"
        acc = acc or accepted_version(dep)
        if not acc:
            raise SystemExit(f"classpath mod {dep} has no accepted version; name one as {dep}@<version>")
        jar = tmp / f"cp-{dep}.jar"
        pinned = ws.mod_dir(dep) / "releases" / f"{dep}-{acc}.zip"
        if not pinned.is_file():  # tools/check_pins.py lists every such pin
            raise SystemExit(f"build.json classpath_mods {dep}@{acc}: {ws.rel(pinned)} doesn't exist; "
                             f"build that release (build_mod.py {dep}) or pin one that exists")
        jar.write_bytes(release_member(pinned, "helper.jar"))
        cp.append(jar)
    for p in cp:
        if not Path(p).is_file():
            raise SystemExit(f"classpath entry missing: {p}")
    return bitwig, [str(p) for p in cp]


def build_jar(d: Path, build: dict, cp: list[str], tmp: Path, bitwig: Path | None, src: Path | None = None,
              tag: str = "main", kit: bool | None = None) -> tuple[bytes, dict | None]:
    """helper.jar, and for kit mods what `modkit finish` found (hooks, non-public members). `src` is another
    source root (common/, parts/<id>/src); release_overrides and jar_exclude apply to src/ only."""
    main = src is None
    src = d / "src" if main else src
    classes = tmp / f"classes-{tag}"; classes.mkdir()
    groups: dict[str, list[Path]] = {}
    overrides = build.get("release_overrides", {}) if main else {}
    for f in sorted(src.rglob("*.java")):
        rel = f.relative_to(src).as_posix()
        groups.setdefault(str(overrides.get(rel, build["release"])), []).append(f)
    for release, files in sorted(groups.items()):
        args = tmp / f"sources-{tag}-{release}.txt"
        args.write_text("\n".join(f'"{f.as_posix()}"' for f in files))
        p = subprocess.run([str(JDK / "javac"), "--release", release, "-nowarn", "-proc:none", "-encoding", "UTF-8"]
                           + (["-g"] if build.get("debug") else []) + [
                            "-implicit:none", "-sourcepath", str(src), "-cp", os.pathsep.join(cp), "-d", str(classes), f"@{args}"],
                           capture_output=True, text=True, errors="replace")
        if p.returncode:
            raise SystemExit(f"javac --release {release} failed:\n{p.stdout}{p.stderr}")
    found = None
    if build.get("kit") if kit is None else kit:
        hooks_json = tmp / f"hooks-{tag}.json"
        others = [c for c in cp[1:] if not c.endswith("patchbay-api.jar")]
        p = subprocess.run([str(JDK / "java"), "-jar", str(modkit.ensure()["patchbay-modkit.jar"]), "finish",
                            str(classes), str(hooks_json), str(bitwig)] + others,
                           capture_output=True, text=True, errors="replace")
        print(p.stdout.strip())
        if p.returncode:
            raise SystemExit(f"modkit finish failed:\n{p.stderr}")
        found = json.loads(hooks_json.read_text("utf8"))
    excluded = tuple(build.get("jar_exclude", [])) if main else ()
    for f in sorted(src.rglob("*")):
        if f.is_file() and f.suffix != ".java" and not f.relative_to(src).as_posix().startswith(excluded) and "__pycache__" not in f.parts:
            out = classes / f.relative_to(src)
            out.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(f, out)
    jar = tmp / f"helper-{tag}.jar"
    subprocess.run([str(JDK / "jar"), "--create", "--file", str(jar), f"--date={FIXED_DATE}", "-C", str(classes), "."], check=True)
    return jar.read_bytes(), found


MANIFEST_ORDER = ["manifest_version", "package_type", "mod", "built_against", "helper", "targets", "hooks", "fields", "opens",
                  "version_specific"]
PART_ORDER = ["id", "bitwig_versions", "built_against", "helper", "provides", "targets", "hooks", "fields", "opens",
              "version_specific"]
PART_ID = re.compile(r"[a-z0-9][a-z0-9.-]{0,39}")  # ModParts.ID

# The oldest loader for each manifest feature (loader.min_version is the newest of those a mod uses)
LOADER_BASE = ("0.36.0-dev.17", "the first public Patchbay")
LOADER_LIBRARY = ("0.36.0-dev.18", "a library (a helper and no hooks)")
LOADER_RANGES = ("0.36.0-dev.30", "bitwig_versions / version_specific / an array WRAP_OBJECT_RETURN")
LOADER_PARTS = ("0.37.0-dev.1", "parts, common, provides or a pre-release Bitwig version (6.2-b1)")
LOADER_VETO = ("0.37.0-dev.2", "a hook's throwing (declared exceptions passed on to Bitwig)")
LOADER_LAMBDAS = ("0.37.0-dev.55", "a lambda or method reference implementing a Bitwig method another build renames")
PRE_RELEASE = re.compile(r"\d+(?:\.\d+){0,3}-(?:a|b|rc)\d+")


def semver_key(v: str) -> tuple:
    m = re.fullmatch(r"(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?", v or "")
    if not m:
        raise SystemExit(f"loader.min_version {v!r} is not a semver version")
    pre = m.group(4)
    tag = (1,) if pre is None else (0,) + tuple((0, int(x), "") if x.isdigit() else (1, 0, x) for x in pre.split("."))
    return int(m[1]), int(m[2]), int(m[3]), tag


def loader_floor(m: dict, needs: tuple[str, str] | None = None) -> tuple[str, str]:
    """The oldest loader that runs this shipped manifest, and the feature that sets it; `needs` is one found in
    the helper rather than the manifest (lambdas on renamed Bitwig methods)."""
    floor = LOADER_BASE

    def need(f):
        nonlocal floor
        if semver_key(f[0]) > semver_key(floor[0]):
            floor = f

    def versions(x) -> list[str]:
        out = []
        if isinstance(x, dict):
            for k, v in x.items():
                out += [v] if isinstance(v, str) and k in ("from", "before") else versions(v)
        elif isinstance(x, list):
            for v in x:
                out += versions(v)
        return out

    if m.get("parts") or m.get("common") or any(r.get("provides") for r in m.get("parts", [])):
        need(LOADER_PARTS)
    for r in [m] + list(m.get("parts", [])):
        hooks = r.get("hooks", [])
        if r is m and r.get("helper") and not hooks and not m.get("parts"):
            need(LOADER_LIBRARY)
        ranged = [r.get("bitwig_versions"), r.get("version_specific")] + [h.get("bitwig_versions") for h in hooks]
        if any(x is not None for x in ranged):
            need(LOADER_RANGES)
        if any(PRE_RELEASE.fullmatch(v) for v in versions(ranged)):
            need(LOADER_PARTS)
        for h in hooks:
            if h.get("throwing"):
                need(LOADER_VETO)
            t = r.get("targets", {}).get(h.get("target"), {})
            if h.get("transform") == "WRAP_OBJECT_RETURN" and ")[" in t.get("descriptor", ""):
                need(LOADER_RANGES)
    if needs:
        need(needs)
    return floor


def with_loader(mod: str, shipped: bytes, needs: tuple[str, str] | None = None) -> bytes:
    """The shipped mod.json with "loader": {"min_version"} added at the end (text kept as it is otherwise)."""
    m = json.loads(shipped)
    floor, why = loader_floor(m, needs)
    declared = m.get("loader")
    if declared is not None:
        if not isinstance(declared, dict) or set(declared) != {"min_version"}:
            raise SystemExit(f"{mod}: mod.json \"loader\" must be {{\"min_version\": \"<semver>\"}}")
        if semver_key(declared["min_version"]) < semver_key(floor):
            raise SystemExit(f"{mod}: loader.min_version {declared['min_version']} is older than {floor}, which {why} needs")
        print(f"loader.min_version {declared['min_version']} (declared; the features need {floor})")
        return with_patchbay_requirement(mod, shipped, declared["min_version"])
    if semver_key(floor) >= semver_key(LOADER_PARTS[0]):
        return with_patchbay_requirement(mod, shipped, floor, why)
    text = shipped.decode("utf-8")
    bom = "\ufeff" if text.startswith("\ufeff") else ""
    nl = "\r\n" if "\r\n" in text else "\n"
    end = text.rstrip().rfind("}")
    body = text[len(bom):end].rstrip()
    out = bom + body + ("," if body.rstrip() != "{" else "") + nl + f'  "loader": {{"min_version": "{floor}"}}' + nl + text[end:]
    if json.loads(out) != {**m, "loader": {"min_version": floor}}:
        raise SystemExit(f"{mod}: couldn't add loader.min_version to mod.json")
    print(f"loader.min_version {floor} ({why})")
    return out.encode("utf-8")


def with_patchbay_requirement(mod: str, shipped: bytes, floor: str, why: str | None = None) -> bytes:
    """For a mod that needs loader 0.37.0-dev.1 or later: loader.min_version plus a requires entry for "patchbay"
    (Prerequisites.PATCHBAY). Older loaders ignore loader.min_version, but find no mod "patchbay" and refuse the mod
    in words ("Needs patchbay <floor> or later, which isn't installed") instead of loading it without what it needs."""
    m = json.loads(shipped)
    if semver_key(floor) < semver_key(LOADER_PARTS[0]):
        return shipped
    m["loader"] = {"min_version": floor}
    reqs = [r for r in m.get("requires", []) if r.get("id") != "patchbay"]
    m["requires"] = reqs + [{"id": "patchbay", "min_version": floor}]
    order = MANIFEST_ORDER + ["common", "parts"]
    ordered = {k: m[k] for k in order if k in m}
    ordered.update({k: v for k, v in m.items() if k not in ordered})
    if why:
        print(f"loader.min_version {floor} ({why}); requires patchbay {floor}, which older loaders refuse in words")
    return (json.dumps(ordered, indent=2, ensure_ascii=False) + "\n").encode()


def rename_taken_targets(part: dict, taken: set[str], prefix: str) -> None:
    """Rename the part's target IDs another record already uses to <prefix>.<id>, and every reference to them."""
    ren = {}
    for tid in part.get("targets", {}):
        if tid in taken:
            new, n = f"{prefix}.{tid}", 2
            while new in taken or new in part["targets"]:
                new, n = f"{prefix}.{tid}-{n}", n + 1
            ren[tid] = new
    if not ren:
        return
    part["targets"] = {ren.get(k, k): v for k, v in part["targets"].items()}
    for h in part.get("hooks", []):
        h["target"] = ren.get(h["target"], h["target"])
        for key in ("method", "match"):
            for sub in ("from_target", "target"):
                if sub in h.get(key, {}):
                    h[key][sub] = ren.get(h[key][sub], h[key][sub])
    for f in part.get("fields", []):
        f["owner"] = ren.get(f["owner"], f["owner"])
    if "opens" in part:
        part["opens"] = sorted(ren.get(o, o) for o in part["opens"])
    vs = part.get("version_specific", {})
    if "opens" in vs:
        vs["opens"] = dict(sorted((ren.get(k, k), v) for k, v in vs["opens"].items()))


def build_common(d: Path, manifest: dict, build: dict, tmp: Path) -> bytes | None:
    """common.jar from common/: compiled against patchbay-api.jar alone, so it names no Bitwig class."""
    c = d / "common"
    if not c.is_dir():
        if "common" in manifest:
            raise SystemExit(f"{d.name}: mod.json declares common but there is no common/ folder")
        return None
    if manifest.get("common") != {"jar": "common.jar"}:
        raise SystemExit(f"{d.name}: common/ exists; mod.json needs \"common\": {{\"jar\": \"common.jar\"}}")
    if not any(c.rglob("*.java")):
        raise SystemExit(f"{d.name}: common/ holds no Java")
    jar, _ = build_jar(d, build, [str(modkit.ensure()["patchbay-api.jar"])], tmp, None, src=c, tag="common", kit=False)
    with zipfile.ZipFile(io.BytesIO(jar)) as z:
        hooked = [n for n in z.namelist() if n.endswith(".class") and b"Lbml/api/Hook;" in z.read(n)]
    if hooked:
        raise SystemExit(f"{d.name}: @Hook methods in common/ ({hooked}); hooks live in src/ or a part")
    return jar


def build_parts(mod: str, d: Path, manifest: dict, build: dict, tmp: Path, common: bytes | None,
                taken_targets: set[str], taken_hooks: set[str], strict: bool) -> tuple[list[dict], dict[str, bytes]]:
    """Each mod.json "parts" entry compiled from parts/<id>/src against its own build: the shipped entries and
    their files (parts/<id>/helper.jar, parts/<id>/uses.tsv)."""
    decl = manifest.get("parts", [])
    if not decl:
        return [], {}
    if not build.get("kit"):
        raise SystemExit(f"{mod}: parts need the mod kit (\"kit\": true in build.json)")
    extra = []
    if common is not None:
        extra = [tmp / "common.jar"]
        extra[0].write_bytes(common)
    entries, files, seen = [], {}, set()
    for p in decl:
        pid = p.get("id")
        if not isinstance(pid, str) or not PART_ID.fullmatch(pid) or pid in seen:
            raise SystemExit(f"{mod}: part id {pid!r} must be unique and match {PART_ID.pattern}")
        seen.add(pid)
        for k in ("bitwig_versions", "built_against"):
            if k not in p:
                raise SystemExit(f"{mod} part {pid}: {k} is required")
        unknown = set(p) - {"id", "bitwig_versions", "built_against", "helper", "targets", "hooks", "fields", "opens",
                            "registrations", "provides"}
        if unknown:
            raise SystemExit(f"{mod} part {pid}: unknown keys {sorted(unknown)} (hooks, opens and uses come from the build)")
        psrc = d / "parts" / pid / "src"
        if not psrc.is_dir() or not any(psrc.rglob("*.java")):
            raise SystemExit(f"{mod} part {pid}: no Java in {ws.rel(psrc)}")
        print(f"part {pid}: built against {p['built_against']['bitwig_version']}")
        bitwig, cp = classpath(manifest, build, tmp, p["built_against"], extra)
        jar, found = build_jar(d, build, cp, tmp, bitwig, src=psrc, tag=f"part-{pid}")
        view = {k: manifest[k] for k in ("manifest_version", "package_type", "mod") if k in manifest}
        view.update({k: v for k, v in p.items() if k not in ("id", "bitwig_versions")})
        pm = json.loads(kit_manifest(mod, view, found))
        if pm.get("helper", {}).get("jar") == "helper.jar":
            pm["helper"]["jar"] = f"parts/{pid}/helper.jar"
        rename_taken_targets(pm, taken_targets, pid)
        taken_targets |= set(pm.get("targets", {}))
        dup = taken_hooks & {h["id"] for h in pm.get("hooks", [])}
        if dup:
            raise SystemExit(f"{mod} part {pid}: hook IDs {sorted(dup)} are already used; set @Hook(id = ...)")
        taken_hooks |= {h["id"] for h in pm.get("hooks", [])}
        uses = mod_uses.with_fields(mod_uses.uses(jar, bitwig, pm.get("version_specific", {}).get("classes")), pm)
        report_reflection_strings(jar, bitwig, strict)
        licensing_code.refuse(mod, jar, pm, p["built_against"], f" part {pid}")
        if common is not None:
            named = mod_uses.uses(common, bitwig)
            if named:
                raise SystemExit(f"{mod}: common.jar names Bitwig {pid}'s classes or members: {named[:5]}")
        entry = {"id": pid, "bitwig_versions": p["bitwig_versions"]}
        entry.update({k: v for k, v in pm.items() if k not in ("manifest_version", "package_type", "mod")})
        ordered = {k: entry[k] for k in PART_ORDER if k in entry}
        ordered.update({k: v for k, v in entry.items() if k not in ordered})
        entries.append(ordered)
        files[f"parts/{pid}/helper.jar"] = jar
        files[f"parts/{pid}/uses.tsv"] = "".join(r + "\n" for r in uses).encode()
    return entries, files


def kit_manifest(mod: str, manifest: dict, found: dict) -> bytes:
    """The shipped mod.json of a kit mod: the declared manifest plus one hook per @Hook."""
    m = json.loads(json.dumps(manifest))
    targets = m.setdefault("targets", {})
    by_physical = {json.dumps(t, sort_keys=True): tid for tid, t in targets.items()}

    def target_id(physical: dict) -> str:
        key = json.dumps(physical, sort_keys=True)
        if key not in by_physical:
            base = physical["class"] if physical["kind"] == "class" else f"{physical['owner']}.{physical['name']}"
            base = base.replace("/", ".").replace("$", "_")  # IDs allow [A-Za-z0-9_.-] only
            base = re.sub(r"[^A-Za-z0-9_.-]", "", base)  # constructors: <init> -> init
            tid, n = base, 2
            while tid in targets:
                tid, n = f"{base}-{n}", n + 1
            targets[tid] = physical
            by_physical[key] = tid
        return by_physical[key]

    hooks = m.get("hooks", [])
    for h in found["hooks"]:
        out = {"id": h["id"], "target": target_id(h["target"]), "transform": h["transform"]}
        if "returns" in h:  # only "all" is written; without it the hook runs at the final return
            out["returns"] = h["returns"]
        if "method_from" in h:
            out["method"] = {"from_target": target_id(h["method_from"])}
            out["body"] = {"template": h["body"]}
        if "match" in h:
            mt = h["match"]
            out["match"] = {"opcode": mt["opcode"], "target": target_id(mt["target"]), "occurrence": mt["occurrence"]} if "target" in mt \
                else {"opcode": mt["opcode"], "owner": mt["owner"], "name": mt["name"], "descriptor": mt["descriptor"], "occurrence": mt["occurrence"]}
        out["bridge"] = h["bridge"]
        if "throwing" in h:  # @Hook(throwing): exceptions the loader's guard passes on to Bitwig
            out["throwing"] = h["throwing"]
        if "bitwig_versions" in h:  # @ForVersions: the loader leaves the hook out on other Bitwig versions
            out["bitwig_versions"] = h["bitwig_versions"]
        hooks.append(out)
    ids = [h["id"] for h in hooks]
    if len(ids) != len(set(ids)):
        raise SystemExit(f"{mod}: duplicate hook IDs {sorted({i for i in ids if ids.count(i) > 1})}; set @Hook(id = ...)")
    m["hooks"] = hooks
    if found.get("fields"):
        namespace = re.sub(r"[^A-Za-z0-9]", "_", mod) + "$"  # ModFields.namespace
        for f in found["fields"]:
            if not f["name"].startswith(namespace) or not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_$]*", f["name"][len(namespace):]):
                raise SystemExit(f"{mod}: @AddField name {f['name']} must be {namespace}<name>")
            for t in mod_uses.DESC_CLASS.findall(f["descriptor"]):
                if not t.startswith("java/"):
                    target_id({"kind": "class", "class": t})
        m["fields"] = m.get("fields", []) + [{"id": f["id"], "owner": target_id(f["owner"]), "name": f["name"], "descriptor": f["descriptor"]}
                                             for f in found["fields"]]
    classes = found["hook_classes"]
    if len(classes) > 1:
        raise SystemExit(f"{mod}: @Hook methods are spread over {classes}; the loader calls one helper class, so keep them in one")
    if classes:
        helper = m.setdefault("helper", {"jar": "helper.jar", "class": classes[0]})
        if helper.get("class") != classes[0]:
            raise SystemExit(f"{mod}: mod.json names helper class {helper.get('class')} but the @Hook methods are in {classes[0]}")
    if found["access"]:  # non-public Bitwig classes and members the code uses; the loader opens them
        def physical(a):
            return {k: v for k, v in a.items() if k != "bitwig_versions"}
        m["opens"] = sorted({target_id(physical(a)) for a in found["access"]})
        # one only @ForVersions classes use is opened only on their versions (still listed in opens, so an
        # older loader opens it everywhere)
        scoped = {target_id(physical(a)): a["bitwig_versions"] for a in found["access"] if "bitwig_versions" in a}
        if scoped:
            m.setdefault("version_specific", {})["opens"] = dict(sorted(scoped.items()))
    if found.get("version_classes"):  # the mod's own classes marked @ForVersions (uses.tsv rows carry the range)
        m.setdefault("version_specific", {})["classes"] = found["version_classes"]
    ordered = {k: m[k] for k in MANIFEST_ORDER if k in m}
    ordered.update({k: v for k, v in m.items() if k not in ordered})
    return (json.dumps(ordered, indent=2, ensure_ascii=False) + "\n").encode()


README_IMAGE = re.compile(r"!\[([^\]\n]{0,400})\]\(([^)\n]{1,2000})\)")  # SafeMarkdown.TOKEN, images only
IMAGE_TYPES = {".png": (b"\x89PNG\r\n\x1a\n",), ".jpg": (b"\xff\xd8\xff",), ".jpeg": (b"\xff\xd8\xff",),
               ".gif": (b"GIF87a", b"GIF89a")}


def readme_images(d: Path, readme: bytes) -> dict[str, bytes]:
    """The local images README.md references, by the relative path it uses (anywhere in the mod folder
    except src/, releases/, test/ and dev/; images/ is the convention). A web image (a URL) is left alone;
    a local one that is missing or isn't a PNG, JPEG or GIF stops the build."""
    from urllib.parse import unquote
    text, fence = [], False
    for line in readme.decode("utf-8-sig").replace("\r\n", "\n").split("\n"):
        if line.strip().startswith(("```", "~~~")):  # fenced code shows as code, as in Patchbay and on GitHub
            fence = not fence
        elif not fence:
            text.append(line)
    found: dict[str, bytes] = {}
    for m in README_IMAGE.finditer("\n".join(text)):
        target = m.group(2).strip()
        target = target[1:target.index(">")] if target.startswith("<") and ">" in target else target.split(" ", 1)[0]
        if re.match(r"^[A-Za-z][A-Za-z0-9+.-]*:", target) and not re.match(r"^[A-Za-z]:[\\/]", target):
            continue  # a web image (https:, data:, ...): Patchbay shows its alt text and fetches nothing
        path = unquote(target)
        why = None
        if not path or "\\" in path or path.startswith("/") or ":" in path or "?" in path or "#" in path:
            why = "use a relative path with forward slashes, like images/window.png"
        elif ".." in path.split("/"):
            why = "\"..\" isn't allowed; keep the image inside the mod's folder"
        elif path.split("/", 1)[0] in ("src", "releases", "test", "dev"):
            why = "an image can't come from src/, releases/, test/ or dev/; images/ beside the README is the usual place"
        elif Path(path).suffix.lower() not in IMAGE_TYPES:
            why = "only PNG, JPEG or GIF can be shown (Patchbay can't render SVG or other formats)"
        elif not (d / path).is_file():
            why = "the file is missing"
        if why:
            raise SystemExit(f"{d.name}: README.md image {target!r}: {why}")
        data = (d / path).read_bytes()
        if not data.startswith(IMAGE_TYPES[Path(path).suffix.lower()]):
            raise SystemExit(f"{d.name}: README.md image {target!r}: the file's content isn't a {Path(path).suffix[1:].upper()}")
        found[path] = data
    images = d / "images"
    if images.is_dir():
        unused = sorted(f.relative_to(d).as_posix() for f in images.rglob("*") if f.is_file()
                        and f.relative_to(d).as_posix() not in found)
        if unused:
            print(f"  not shipped (README.md doesn't reference them): {unused}")
    return found


def generated_files(d: Path, build: dict, tmp: Path) -> dict[str, bytes]:
    """What build.json's "generate" script writes, by path relative to the release folder."""
    script = build.get("generate")
    if not script:
        return {}
    out = tmp / "generated"
    p = subprocess.run([sys.executable, str(d / script), str(out)], cwd=d, capture_output=True, text=True, errors="replace")
    if p.returncode:
        raise SystemExit(f"{d.name}: {script} failed:\n{p.stdout}{p.stderr}")
    print(p.stdout.strip())
    return {f.relative_to(out).as_posix(): f.read_bytes() for f in sorted(out.rglob("*")) if f.is_file()}


def release_files(d: Path, jar: bytes | None, uses: list[str], manifest: bytes, generated: dict[str, bytes] | None = None,
                  extra: dict[str, bytes] | None = None) -> dict[str, bytes]:
    """Every file in the release folder, by path relative to it. No jar (a mod with no Java): no helper.jar or uses.tsv.
    `extra`: common.jar and each part's helper.jar and uses.tsv."""
    files = {"mod.json": manifest}
    if jar is not None:
        files["helper.jar"] = jar
        files["uses.tsv"] = "".join(r + "\n" for r in uses).encode()
    files.update(extra or {})
    readme = d / "README.md"
    if not readme.is_file():
        raise SystemExit(f"{d.name}: no README.md in the mod folder (it ships with the release)")
    files["README.md"] = readme.read_bytes()
    pkg = d / "package"
    if (pkg / "README.md").exists():
        raise SystemExit(f"{d.name}: package/README.md: the README lives at the mod folder's root")
    if pkg.is_dir():
        for f in sorted(pkg.rglob("*")):
            if f.is_file():
                files[f.relative_to(pkg).as_posix()] = f.read_bytes()
            elif not any(f.iterdir()):  # empty folders ship as folder entries
                files[f.relative_to(pkg).as_posix() + "/"] = b""
    for n, b in (generated or {}).items():
        if n in files:
            raise SystemExit(f"{d.name}: generated {n} clashes with a packaged file")
        files[n] = b
    for n, b in readme_images(d, files["README.md"]).items():
        if n in files or any(k.startswith(n + "/") for k in files):
            raise SystemExit(f"{d.name}: README.md image {n} clashes with package/{n}")
        files[n] = b
    # git keeps no empty folders, so a directory resource the manifest declares is shipped even when a fresh
    # checkout has no package/<path>/ (e.g. Shortcut Aliases' resources/config, which it fills at runtime)
    for r in json.loads(manifest).get("resources", {}).values():
        path = r.get("path", "").strip("/")
        if r.get("kind") == "directory" and path and not any(n == path + "/" or n.startswith(path + "/") for n in files):
            files[path + "/"] = b""
    files["SHA256SUMS.txt"] = "".join(f"{sha(b)}  {n}\n" for n, b in sorted(files.items()) if not n.endswith("/")).encode()
    files["build.json"] = (d / "build.json").read_bytes()
    for root in [d / "src"] + source_roots(d):
        for f in sorted(root.rglob("*")):
            if f.is_file() and "__pycache__" not in f.parts:
                files[root.relative_to(d).as_posix() + "/" + f.relative_to(root).as_posix()] = f.read_bytes()
    return files


CSS_REFERENCE = re.compile(r"""/\*.*?\*/|(?:\burl\(\s*|@import\s+)(?:"([^"]*)"|'([^']*)')|\burl\(\s*([^"'()\s][^()\s]*)\s*\)""",
                           re.S | re.I)


def editor_roots(files: dict[str, bytes]) -> list[str]:
    """The folders of the package that Framework: Editor Server serves pages from (static.root in each descriptor)."""
    roots = []
    for r in json.loads(files["mod.json"]).get("registrations", []):
        if r.get("consumer") == "editor-server-framework" and r.get("descriptor") in files:
            m = re.search(r"^\s*static\.root\s*[=:]\s*(\S+)", files[r["descriptor"]].decode("utf-8", "replace"), re.M)
            if m:
                roots.append(m.group(1).strip("/"))
    return roots


def missing_stylesheet_files(files: dict[str, bytes]) -> list[str]:
    """What the shipped stylesheets name (url(...), @import) that isn't in the package, as "<stylesheet>: <reference>".
    Only the package's own files count: not data: and web addresses, #fragments, paths from the server's root, and
    paths that leave the package or the folder an editor's pages are served from (the shared core, another mod's)."""
    roots, missing = editor_roots(files), []
    for name, data in sorted(files.items()):
        if not name.lower().endswith(".css") or is_source(name):
            continue
        root = next((r for r in roots if name.startswith(r + "/")), "")
        for m in CSS_REFERENCE.finditer(data.decode("utf-8", "replace")):
            ref = next((g for g in m.groups() if g is not None), "").strip()
            path = urllib.parse.unquote(re.split(r"[?#]", ref)[0])
            if not path or path.startswith("/") or re.match(r"[a-z][a-z0-9+.-]*:", path, re.I):
                continue
            target = posixpath.normpath(posixpath.join(posixpath.dirname(name), path))
            if target.startswith("../") or root and not target.startswith(root + "/"):
                continue
            if target not in files:
                missing.append(f"{name}: {ref}")
    return missing


def source_roots(d: Path) -> list[Path]:
    """The source besides src/: common/ and parts/<id>/src (they ship, as src/ does)."""
    roots = [d / "common"] if (d / "common").is_dir() else []
    if (d / "parts").is_dir():
        roots += sorted(p / "src" for p in (d / "parts").iterdir() if (p / "src").is_dir())
    return roots


def is_source(n: str) -> bool:
    return n.startswith(("src/", "common/")) or bool(re.match(r"parts/[^/]+/src/", n))


def write_zip(mod: str, files: dict[str, bytes]) -> bytes:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for n, b in sorted(files.items()):
            info = zipfile.ZipInfo(f"{mod}/{n}", FIXED_ZIP_TIME)
            info.create_system = 0  # the same bytes wherever it is built (Python writes 3 outside Windows)
            info.external_attr = 0o600 << 16
            info.compress_type = zipfile.ZIP_STORED if n.endswith("/") else zipfile.ZIP_DEFLATED
            z.writestr(info, b)
    return buf.getvalue()


FRAME_LINE = re.compile(r"^\s*(frame_type|locals =|stack =|StackMapTable:)")
LOOSE = {"frames": "stack-map frames differ (verifier type hints; the old javac inferred different types)",
         "attr-order": "class attributes in a different order (old bytecode patcher)"}


def classify(want: Path, got: Path) -> set[str] | str:
    """Same instructions, member by member? Returns the set of tolerated differences, or what differs."""
    sys.path.insert(0, str(METHOD_DIFF.parent))
    import method_diff

    def split(p: Path):
        """method_diff keys every 2-space-indented javap line as a member; everything after the closing
        "}" (InnerClasses / BootstrapMethods entries included) is class attributes, grouped per attribute."""
        members, tail, attrs = {}, None, []
        for k, lines in method_diff.methods(str(p)).items():
            if tail is None:
                if "}" not in lines:
                    members[k] = lines; continue
                i = lines.index("}")
                members[k], tail = lines[:i], lines[i + 1:]
            else:
                tail += [" " + k] + lines
        for ln in tail or []:
            if ln and not ln.startswith(" "):
                attrs.append([])
            if attrs:
                attrs[-1].append(ln)
        return members, attrs

    (wm, wa), (gm, ga) = split(want), split(got)
    if set(wm) != set(gm):
        return f"members: only in accepted {sorted(set(wm) - set(gm))[:3]}, only in built {sorted(set(gm) - set(wm))[:3]}"
    kinds = set()
    if wa != ga:
        if sorted(wa) != sorted(ga):
            return "class attributes differ"
        kinds.add("attr-order")
    for k in wm:
        if wm[k] != gm[k]:
            if [l for l in wm[k] if not FRAME_LINE.match(l)] != [l for l in gm[k] if not FRAME_LINE.match(l)]:
                return f"instructions differ in {k[:100]}"
            kinds.add("frames")
    return kinds


def compare(old_zip: Path, files: dict[str, bytes], tmp: Path) -> bool:
    """Compare a fresh build with an existing release: classes, jar resources and shipped files."""
    exact, strict, bad, loose = 0, 0, [], {}
    with zipfile.ZipFile(old_zip) as z:
        old_has_jar = any(n.replace("\\", "/").split("/", 1)[-1] == "helper.jar" for n in z.namelist())
    want = zipfile.ZipFile(io.BytesIO(release_member(old_zip, "helper.jar"))) if old_has_jar else None
    got = zipfile.ZipFile(io.BytesIO(files["helper.jar"])) if "helper.jar" in files else None
    if (want is None) != (got is None):
        bad.append("helper.jar only in " + ("accepted release" if got is None else "new build"))
    wn = {n for n in want.namelist() if not n.endswith("/") and not n.startswith("META-INF/")} if want and got else set()
    gn = {n for n in got.namelist() if not n.endswith("/") and not n.startswith("META-INF/")} if want and got else set()
    for n in sorted(wn & gn):
        a, b = want.read(n), got.read(n)
        if a == b:
            exact += 1; continue
        if not n.endswith(".class"):
            bad.append(f"resource differs: {n}"); continue
        wa, gb = tmp / "cmp/want" / n, tmp / "cmp/got" / n
        for p, data in ((wa, a), (gb, b)):
            p.parent.mkdir(parents=True, exist_ok=True); p.write_bytes(data)
        wmaj, gmaj = int.from_bytes(a[6:8], "big"), int.from_bytes(b[6:8], "big")
        if wmaj != gmaj:
            bad.append(f"class version differs: {n} (accepted Java {MAJOR.get(wmaj, wmaj)}, built Java {MAJOR.get(gmaj, gmaj)})")
            continue
        verdict = classify(wa, gb)
        if isinstance(verdict, str):
            bad.append(f"code differs: {n} ({verdict})")
        else:
            strict += 1
            for kind in verdict:
                loose.setdefault(kind, []).append(n)
    bad += [f"only in accepted jar: {n}" for n in sorted(wn - gn)]
    bad += [f"only in built jar: {n}" for n in sorted(gn - wn)]
    with zipfile.ZipFile(old_zip) as z:
        shipped = {n.replace("\\", "/").split("/", 1)[-1]: n for n in z.namelist() if not n.endswith("/")}
        notes = []
        for n, b in sorted(files.items()):
            if n in ("helper.jar", "build.json", "SHA256SUMS.txt") or is_source(n) or n.endswith("/"):
                continue
            if n not in shipped:
                notes.append(f"new file: {n}")
            elif z.read(shipped[n]) != b:
                if n == "mod.json" and only_loader_added(z.read(shipped[n]), b):
                    notes.append(f"mod.json: only \"loader\": {json.loads(b)['loader']} added (the oldest Patchbay it runs on)")
                else:
                    bad.append(f"shipped file differs: {n}")
        notes += [f"not in new build: {n}" for n in sorted(set(shipped) - set(files) - {"SHA256SUMS.txt"})
                  if not is_source(n)]
        folders = {n.replace("\\", "/").split("/", 1)[-1] for n in z.namelist() if n.endswith("/")} - {""}
        bad += [f"folder only in accepted release: {n}" for n in sorted(folders - set(files)) if not is_source(n)]
    print(f"compared with {ws.rel(old_zip)}: {len(wn)} jar entries; "
          f"exact={exact} equivalent={strict} (same instructions; line numbers / constant-pool / lambda numbering may differ) "
          f"not matching={len(bad)}")
    for kind, names in sorted(loose.items()):
        print(f"  equivalent, but {LOOSE[kind]}: {len(names)} {[Path(x).stem for x in names][:8]}")
    for line in bad + notes:
        print("  " + line)
    return not bad


def only_loader_added(old: bytes, new: bytes) -> bool:
    """The accepted mod.json predates loader.min_version and the build only added it."""
    try:
        o, n = json.loads(old), json.loads(new)
    except ValueError:
        return False
    return "loader" not in o and "loader" in n and {k: v for k, v in n.items() if k != "loader"} == o


# ---------------------------------------------------------------- Nitro packages

NITRO_KINDS = {"device": ".bwdevice", "modulator": ".bwmodulator", "module": ".bwmodule"}
SEMVER = re.compile(r"^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$")


def load_package(pkg: str) -> tuple[Path, dict]:
    d = ws.find_package_dir(pkg)
    src = d / "src"
    if not src.is_dir() or not any(f.is_file() and "__pycache__" not in f.parts for f in src.rglob("*")):
        raise SystemExit(f"{pkg}: no source in {ws.rel(src)}; refusing to build")  # standard 1: built from source only
    spec = json.loads((d / "nitro.json").read_text("utf-8-sig"))
    meta = spec.get("package") or {}
    if spec.get("nitro_version") != 1:
        raise SystemExit(f"{pkg}: nitro.json: nitro_version must be 1")
    if meta.get("id") != pkg:
        raise SystemExit(f"{pkg}: nitro.json says id {meta.get('id')!r}")
    if not SEMVER.match(str(meta.get("version", ""))):
        raise SystemExit(f"{pkg}: nitro.json: version {meta.get('version')!r} isn't semver")
    files = spec.get("files") or []
    if not files:
        raise SystemExit(f"{pkg}: nitro.json lists no files")
    for f in files:
        ext = NITRO_KINDS.get(f.get("kind"))
        if ext is None or not str(f.get("file", "")).endswith(ext) or "/" in f["file"] or "\\" in f["file"]:
            raise SystemExit(f"{pkg}: nitro.json: {f} (kind device, modulator or module; a file name with its extension)")
    for r in spec.get("requires", []):
        if not r.get("id") or not SEMVER.match(str(r.get("min_version", ""))):
            raise SystemExit(f"{pkg}: nitro.json: requires {r} (id and a semver min_version)")
    script = (d / spec.get("generate", "")).resolve()
    if not spec.get("generate") or not script.is_file() or d.resolve() not in script.parents:
        raise SystemExit(f"{pkg}: nitro.json: generate {spec.get('generate')!r} must name a script in the package")
    return d, spec


def generate_package(d: Path, spec: dict, tmp: Path) -> dict[str, bytes]:
    """The package's files, generated twice: the two runs must give the same bytes."""
    runs = []
    for k in (1, 2):
        out = tmp / f"generated-{k}"
        p = subprocess.run([sys.executable, str(d / spec["generate"]), str(out)], cwd=d, capture_output=True, text=True, errors="replace")
        if p.returncode:
            raise SystemExit(f"{d.name}: {spec['generate']} failed:\n{p.stdout}{p.stderr}")
        if k == 1:
            print(p.stdout.strip())
        runs.append({f.relative_to(out).as_posix(): f.read_bytes() for f in sorted(out.rglob("*")) if f.is_file()})
    differ = sorted(n for n in set(runs[0]) | set(runs[1]) if runs[0].get(n) != runs[1].get(n))
    if differ:
        raise SystemExit(f"{d.name}: the generator isn't deterministic: two runs differ in {differ}")
    want = sorted(f["file"] for f in spec["files"])
    if sorted(runs[0]) != want:
        raise SystemExit(f"{d.name}: {spec['generate']} wrote {sorted(runs[0])}; nitro.json lists {want}")
    return runs[0]


def compare_package(folder: Path, files: dict[str, bytes]) -> bool:
    old = {f.name: f.read_bytes() for f in sorted(folder.iterdir()) if f.is_file()}
    bad = [f"differs: {n}" for n in sorted(set(old) & set(files)) if old[n] != files[n]]
    bad += [f"only in {ws.rel(folder)}: {n}" for n in sorted(set(old) - set(files))]
    bad += [f"only in the new build: {n}" for n in sorted(set(files) - set(old))]
    print(f"compared with {ws.rel(folder)}: {len(files)} files, {len(files) - len(bad)} identical" + ("" if not bad else ", not matching:"))
    for line in bad:
        print("  " + line)
    return not bad


def build_package(pkg: str, a) -> int:
    if sys.version_info < (3, 12):
        raise SystemExit("Nitro packages are generated with Python 3.12 or later")
    d, spec = load_package(pkg)
    ver = spec["package"]["version"]
    folder = d / "releases" / ver
    if a.check and not folder.is_dir():
        raise SystemExit(f"--check: {ws.rel(folder)} does not exist")
    target = a.out / ver if a.out else folder
    if target.exists() and not (a.check or a.replace):
        raise SystemExit(f"{target} exists; pass --check to compare or --replace to rebuild it")
    with tempfile.TemporaryDirectory() as tmp:
        generated = generate_package(d, spec, Path(tmp))
    files = dict(generated)
    files["SHA256SUMS.txt"] = "".join(f"{sha(b)}  {n}\n" for n, b in sorted(generated.items())).encode()
    ok = compare_package(folder, files) if folder.is_dir() else True
    if a.check:
        print("CHECK_OK" if ok else "CHECK_MISMATCH")
        return 0 if ok else 1
    if target.exists():
        shutil.rmtree(target)
    target.mkdir(parents=True)
    for n, b in files.items():
        (target / n).write_bytes(b)
    print(f"BUILT {target}")
    for n, b in sorted(generated.items()):
        print(f"  {n}  sha256={sha(b)}")
    return 0


def report_reflection_strings(jar: bytes, bitwig: Path, strict: bool = False) -> list[str]:
    """Warn about string constants in the helper that name a Bitwig class (mod_uses.reflection_strings):
    Class.forName("xWM") and the like. The map pack doesn't translate them and uses.tsv doesn't check them,
    so on another Bitwig version they find another class or none. A warning, unless strict: then the build stops."""
    rows = mod_uses.reflection_strings(jar, bitwig)
    for r in rows:
        print(("REFUSED " if strict else "WARNING ") + mod_uses.reflection_message(r))
    if rows and strict:
        raise SystemExit(f"--strict-reflection: {len(rows)} string(s) name a Bitwig class; nothing was built")
    return rows


def report_lambda_renames(mod: str, jar: bytes, bitwig: Path, built: dict) -> tuple[str, str] | None:
    """Lambdas and method references implementing a Bitwig method that a map pack renames. The call site names the
    method, and loaders before 0.37.0-dev.55 leave that name as built: on the other build Bitwig calls the new name,
    the generated class lacks it, and the AbstractMethodError ends Bitwig when it is thrown on its GUI thread. A
    warning per site and build; the mod then needs LOADER_LAMBDAS, so older loaders refuse it in words. A named class
    implementing the interface avoids the floor (its override is translated by every loader)."""
    targets = mod_uses.lambda_targets(jar, bitwig)
    if not targets:
        return None
    source = ws.build_name(built.get("platform") or "windows", built["bitwig_version"])
    key = source if source.partition("-")[0] in ("macos", "linux") else f"windows-{source}"
    renamed = []
    for pack in sorted(ws.MAPS.glob("*/*.zip")):
        got = mod_uses.pack_method_names(pack, key)
        if not got:
            continue
        names, target = got
        for cls, fi, name, t, dec in targets:
            new = names.get((dec, name, t))
            if new is not None and new != name:
                renamed.append((cls, fi, name, t, dec, target, new))
    grouped: dict[tuple, tuple[set, dict]] = {}
    for cls, fi, name, t, dec, target, new in renamed:
        via, builds = grouped.setdefault((cls, dec, name, t), (set(), {}))
        via.add(fi); builds[target] = new
    for (cls, dec, name, t), (via, builds) in sorted(grouped.items()):
        sample = ", ".join(f"{b} {n}" for b, n in sorted(builds.items())[:3])
        print(f"WARNING LAMBDA_RENAMED {cls}: a lambda or method reference implements {dec}.{name}{t} "
              f"(through {', '.join(sorted(via))}), which {len(builds)} mapped build(s) rename ({sample}"
              f"{', ...' if len(builds) > 3 else ''})")
    if renamed:
        print(f"WARNING LAMBDA_RENAMED loaders before {LOADER_LAMBDAS[0]} keep a lambda's method name as built, so on "
              f"those builds Bitwig would end with an AbstractMethodError: loader.min_version is raised to "
              f"{LOADER_LAMBDAS[0]}. A named class implementing the interface runs on older loaders too.")
    return LOADER_LAMBDAS if renamed else None


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("mod")
    g = ap.add_mutually_exclusive_group()
    g.add_argument("--check", action="store_true", help="compare with the existing release, write nothing")
    g.add_argument("--replace", action="store_true", help="overwrite an existing release of this version")
    g.add_argument("--out", type=Path, help="write the ZIP to this folder; releases/ is not touched")
    ap.add_argument("--strict-reflection", action="store_true",
                    help="refuse, instead of warning, when helper.jar names a Bitwig class in a string")
    a = ap.parse_args()
    if ws.is_package(a.mod):
        return build_package(a.mod, a)
    ws.check_toolchain()
    d, manifest, build = load_mod(a.mod)
    ver = manifest["mod"]["version"]
    out = d / "releases" / f"{a.mod}-{ver}.zip"
    if a.check and not out.is_file():
        raise SystemExit(f"--check: {ws.rel(out)} does not exist")
    target = a.out / out.name if a.out else out
    if target.exists() and not (a.check or a.replace):
        raise SystemExit(f"{target} exists; pass --check to compare or --replace to rebuild it")
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        common = build_common(d, manifest, build, tmp)
        extra = {"common.jar": common} if common is not None else {}
        if has_java(d):
            if common is not None:
                (tmp / "common.jar").write_bytes(common)
            bitwig, cp = classpath(manifest, build, tmp, extra=[tmp / "common.jar"] if common is not None else [])
            jar, found = build_jar(d, build, cp, tmp, bitwig)
            main_decl = {k: v for k, v in manifest.items() if k != "parts"}
            shipped = kit_manifest(a.mod, main_decl, found) if found is not None else (d / "mod.json").read_bytes()
            shipped_manifest = json.loads(shipped)
            uses = mod_uses.with_fields(mod_uses.uses(jar, bitwig, shipped_manifest.get("version_specific", {}).get("classes")),
                                        shipped_manifest)
            report_reflection_strings(jar, bitwig, a.strict_reflection)
            lambdas = report_lambda_renames(a.mod, jar, bitwig, manifest["built_against"])
            licensing_code.refuse(a.mod, jar, shipped_manifest, manifest["built_against"])
            licensing_code.refuse(a.mod, common, {}, manifest["built_against"], " common.jar")
            if common is not None and mod_uses.uses(common, bitwig):
                raise SystemExit(f"{a.mod}: common.jar names Bitwig classes or members: {mod_uses.uses(common, bitwig)[:5]}")
            parts, part_files = build_parts(a.mod, d, manifest, build, tmp, common,
                                            set(shipped_manifest.get("targets", {})),
                                            {h["id"] for h in shipped_manifest.get("hooks", [])}, a.strict_reflection)
            if parts:
                shipped_manifest["parts"] = parts
                shipped = (json.dumps(shipped_manifest, indent=2, ensure_ascii=False) + "\n").encode()
                extra.update(part_files)
        else:  # no Java: nothing to compile, translate or check against Bitwig; mod.json ships as written
            if manifest.get("parts") or common is not None:
                raise SystemExit(f"{a.mod}: parts and common/ need Java in src/")
            jar, shipped, uses = None, (d / "mod.json").read_bytes(), []
            lambdas = None
            if manifest.get("built_against"):
                licensing_code.refuse(a.mod, None, manifest, manifest["built_against"])
        shipped = with_loader(a.mod, shipped, lambdas)
        files = release_files(d, jar, uses, shipped, generated_files(d, build, tmp), extra)
        missing = missing_stylesheet_files(files)
        if missing:
            raise SystemExit(f"{a.mod}: a stylesheet names a file that isn't in the package (files git ignores, such as "
                             "fonts, are missing from a fresh checkout):\n  " + "\n  ".join(missing))
        ok = compare(out, files, tmp) if out.is_file() else True
        if a.check:
            print("CHECK_OK" if ok else "CHECK_MISMATCH")
            return 0 if ok else 1
        data = write_zip(a.mod, files)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        print(f"BUILT {target}  helper_jar_sha256={sha(jar) if jar is not None else 'none (no Java)'}  sha256={sha(data)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
