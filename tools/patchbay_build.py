#!/usr/bin/env python3
"""Assemble Patchbay installs from the canonical folders.

  suite <build>     build <installs>/<build> (or --out) from loader + map + accepted mods
  release           build dist/Patchbay-<loader>-<platform>.zip (Patchbay for windows, linux, macos: the loader and our
                    frameworks; mods are separate downloads, Internal/tools/stage_mods_release.py)
                    and the workspace-maps ZIP
  clear <name>      after a passed user test: results -> <results>/<name>/, install deleted

A build is named as the mapper names it (workspace.build_name): "6.1.4" is Bitwig 6.1.4 for Windows,
"linux-6.1.4" for Linux, "macos-6.1.4" for macOS. A Linux install is for the Bitwig at /opt/bitwig-studio, run
under Linux (WSL here). A macOS install is for the Bitwig in /Applications/Bitwig Studio.app; it is also packed as
<installs>/<name>.zip, to copy to the Mac (whose launcher clears the quarantine macOS gives the unpacked files).
Only a macOS install carries the core's Patchbay.command (double-clicked in Finder once the quarantine is cleared).

Folders come from the workspace (tools/workspace.py: BML's parent folder, optionally workspace.json).
Inputs (never modified):
  loader/releases/  the release marked **Current.** in loader/README.md
  <maps>/<build>/   exactly one map pack ZIP per build (Mapper/maps/, or maps/ from a downloaded release):
                    maps/6.1.4/ for Windows, maps/linux-6.1.4/ for Linux, maps/macos-6.1.4/ for macOS
  Mods/accepted.json  the accepted version picks <mod folder>/releases/<id>-<version>.zip, the mod folder being
                    BML/frameworks/<id> or Mods/<id>; for a Nitro package (Mods/nitro/<id>/nitro.json), its
                    releases/<version>/ folder of files
  test components   suite-only: <mod folder>/test-components/ and <test_components>/<id>/: each *.zip is unpacked,
                    any other file or folder (a panel's .json, a theme's .bte) is copied as it is. Patchbay passes
                    components/ to the mods as it is; themes and panels are chosen inside Bitwig. A mod whose
                    build.json has "test_components_to" (a folder inside the install, e.g.
                    "config/mods/<id>/panels") gets them there instead of components/.

A mod is installed only when the map pack can translate it: mods are built against Windows builds, so
the pack must hold remap/windows-<built_against>__<target build key>.tsv.gz (the key is windows-<version>
linux-<version> or macos-<version>). Everything else is listed as skipped in BUILD-INFO.json.

Nitro packages (every platform): `suite --add-nitro <package folder or its releases/<version> folder>` (repeatable),
and every accepted package checked on the build's Bitwig version, are copied into <install>/components/nitro/<id>/ and that
folder is added to the install's Device Folders (config/mods/custom-device-registrar/config.json, keeping the folders
already there) as its absolute path (the WSL path for a Linux install; nitro/<id>, relative, for a macOS one). A package whose required mods aren't installed and ticked at the version it needs is refused (with
--add-nitro) or skipped (accepted). Their offline checks are the package's own check/ scripts, run separately: they
take minutes and need clang, which the suite's flow doesn't.

Never starts Bitwig. After a Windows suite build, run its guard_selective.py --check / --prepare; after a
Linux one, run loader/prepare-mod.sh in it under Linux (guard_selective.py is Windows-only); a macOS one
prepares on the Mac when the Patchbay window loads.
"""
from __future__ import annotations
import argparse, datetime, hashlib, json, os, re, shutil, subprocess, sys, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / "tools"
sys.path.insert(0, str(TOOLS))
import mod_uses  # noqa: E402
from check_pins import version_key  # noqa: E402
import workspace as ws  # noqa: E402
GUARD_KIND = "BML_SELECTIVE_MULTI_VERSION_V2_TRIAL"
TEST_INSTALL_MARKER = "portable"  # BmlPaths.TEST_INSTALL_MARKER, in config/


def sha_bytes(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def sha_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def names(z: zipfile.ZipFile, dirs: bool = False) -> list[tuple[zipfile.ZipInfo, str]]:
    # Some ZIPs were written on Windows with backslash separators.
    out = [(i, i.filename.replace("\\", "/")) for i in z.infolist()]
    return out if dirs else [(i, n) for i, n in out if not n.endswith("/")]


def extract(z: zipfile.ZipFile, dest: Path, strip: str = "") -> None:
    for info, name in names(z, dirs=True):
        if strip:
            if not name.startswith(strip):
                continue
            name = name[len(strip):]
        if not name:
            continue
        out = (dest / name).resolve()
        if not str(out).startswith(str(dest.resolve())):
            raise ValueError(f"Unsafe ZIP entry {info.filename!r}")
        if name.endswith("/"):  # empty folders matter (e.g. resources/config)
            out.mkdir(parents=True, exist_ok=True)
            continue
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_bytes(z.read(info))


# ---------------------------------------------------------------- inputs

def current_loader() -> Path:
    text = (ROOT / "loader" / "README.md").read_text("utf8")
    m = re.search(r"`releases/([^`]+\.zip)`\s*\|\s*\*\*Current\.\*\*", text)
    if not m:
        raise SystemExit("loader/README.md has no row marked **Current.**")
    return ROOT / "loader" / "releases" / m.group(1)


LINUX_BITWIG = "/opt/bitwig-studio/bitwig-studio"  # where Bitwig's Linux packages install its launcher
MAC_BITWIG = "/Applications/Bitwig Studio.app/Contents/MacOS/BitwigStudio"  # Bitwig's executable in its app bundle


def build_platform(build: str) -> tuple[str, str]:
    """(platform, version) of a build named by workspace.build_name: "6.1.4" -> ("windows", "6.1.4")."""
    return ws.parse_build(build)


def build_key(build: str) -> str:
    """The build key map packs use: windows-6.1.4, linux-6.1.4."""
    platform, version = build_platform(build)
    return f"{platform}-{version}"


def map_pack(build: str, override: Path | None = None) -> tuple[Path, dict, set[str]]:
    """The pack for a build, its map.json and the builds it translates from (its remaps
    <source key>__<the build's key>), named as workspace.build_name names them ("6.1.3", "macos-6.1.4")."""
    zips = [override] if override else sorted((ws.MAPS / build).glob("*.zip"))
    if len(zips) != 1:
        raise SystemExit(f"{rel(ws.MAPS / build)}/ must hold exactly one map ZIP, found {len(zips)}")
    with zipfile.ZipFile(zips[0]) as z:
        entries = [n for _, n in names(z)]
        meta_name = next(n for n in entries if n.count("/") == 1 and n.endswith("/map.json"))
        meta = json.loads(z.read(meta_name))
    key = build_key(build)
    if meta.get("target_build_key", key) != key:
        raise SystemExit(f"{zips[0].name} is a map for {meta['target_build_key']}, not {key}")
    pattern = r"/remap/([a-z]+)-([^/]+)__" + re.escape(key) + r"\.tsv\.gz$"
    sources = {ws.build_name(m.group(1), m.group(2)) for n in entries if (m := re.search(pattern, n))}
    return zips[0], meta, sources


def accepted_rows() -> dict[str, str]:
    """id -> accepted version, for every entry of Mods/accepted.json with one (a value starting with a digit)."""
    return {k: v for k, v in ws.accepted_table().items() if re.match(r"\d", v)}


def accepted_mods() -> dict[str, str]:
    """mod id -> accepted version, from Mods/accepted.json: the mods, not the Nitro packages."""
    return {k: v for k, v in accepted_rows().items() if not ws.is_package(k)}


def warn_newer_releases(wanted: dict[str, str]) -> None:
    """A warning for each mod whose releases/ holds a newer ZIP than the version the table lists: it may be
    waiting for a test, or the table may be behind."""
    for mod_id, version in sorted(wanted.items()):
        found = [m.group(1) for p in (ws.mod_dir(mod_id) / "releases").glob(f"{mod_id}-*.zip")
                 if (m := re.fullmatch(re.escape(mod_id) + r"-(\d+\.\d+\.\d+(?:-dev\.\d+)?)", p.stem))]
        newest = max(found, key=version_key, default=version)
        if version_key(newest) > version_key(version):
            print(f"WARNING {mod_id}: Mods/accepted.json lists {version}, the newest release is {newest}")


def accepted_packages() -> dict[str, str]:
    """Nitro package id -> accepted version, from the same table."""
    return {k: v for k, v in accepted_rows().items() if ws.is_package(k)}


def read_mod(mod_id: str, version: str) -> tuple[Path, str, dict]:
    path = ws.mod_dir(mod_id) / "releases" / f"{mod_id}-{version}.zip"
    if not path.is_file():
        raise SystemExit(f"Accepted release missing: {rel(path)}")
    with zipfile.ZipFile(path) as z:
        hits = [n for _, n in names(z) if n.endswith("mod.json") and n.count("/") == 1]
        if len(hits) != 1:
            raise SystemExit(f"{path.name}: expected one <folder>/mod.json, found {hits}")
        manifest = json.loads(z.read(next(i for i, n in names(z) if n == hits[0])))
    return path, hits[0][: -len("mod.json")], manifest


def built_against(manifest: dict) -> str:
    """The build a mod's names come from, named as workspace.build_name names it ("6.1.4", "macos-6.1.3")."""
    b = manifest.get("built_against") or {}
    if not b.get("bitwig_version"):
        raise SystemExit(f"mod.json lacks built_against.bitwig_version: {manifest.get('mod', manifest).get('id')}")
    return ws.build_name(b.get("platform") or "windows", b["bitwig_version"])


def manifest_id(manifest: dict) -> str:
    return (manifest.get("mod") or manifest).get("id")


# ---------------------------------------------------------------- assembly

# The core's macOS double-click launcher: macOS installs only.
MAC_COMMANDS = ("Patchbay.command",)
# The core's file names, now and in a loader from before 1.0 (a suite may install an older loader).
CONTROL_JARS = ("loader/app/patchbay.jar", "loader/app/bml-control.jar")
LOADER_ZIP_NAME = re.compile(r"^(?:Patchbay|BML)-|-core$")


def control_jar(install: Path) -> Path:
    """The install's control jar: patchbay.jar, or bml-control.jar in a loader from before 1.0."""
    return next((install / j for j in CONTROL_JARS if (install / j).is_file()), install / CONTROL_JARS[0])


def window_launcher(install: Path, ext: str) -> str:
    """The window's launcher: patchbay.<ext>."""
    return "patchbay" + ext
EXECUTABLE = (".sh", ".command")  # mode 0755 in a ZIP for a Mac


def install_core(dest: Path, loader_zip: Path, mac: bool = False) -> None:
    with zipfile.ZipFile(loader_zip) as z:
        top = {n.split("/")[0] for _, n in names(z)}
        if len(top) != 1:
            raise SystemExit(f"{loader_zip.name}: expected one top-level folder")
        extract(z, dest, top.pop() + "/")
    if not mac:
        for command in MAC_COMMANDS:
            (dest / command).unlink(missing_ok=True)


# Patchbay's own files, listed at a release's root and a test install's (loader PatchbayUpdate.FILES):
# what its updater replaces. Never people's or Bitwig's files (PatchbayUpdate.NEVER).
PATCHBAY_FILES = "PATCHBAY-FILES.txt"
NOT_PATCHBAYS = ("maps/", "config/", "state/", "sessions/", "components/", "nitro/", "update/", "logs/",
                 "loader/helper-cache/", "loader/mod-runtime/", "loader/jvmti/reports/", "loader/jvmti/active-session.txt")


def write_patchbay_files(root: Path, paths: list[str]) -> int:
    """Writes PATCHBAY-FILES.txt ("<sha256>  <path>" per file) for these paths under `root`; returns how many."""
    listed = sorted({p for p in paths if p != PATCHBAY_FILES and not p.startswith(NOT_PATCHBAYS) and (root / p).is_file()})
    (root / PATCHBAY_FILES).write_text("".join(f"{sha_file(root / p)}  {p}\n" for p in listed), "utf8", newline="\n")
    return len(listed)


def files_under(root: Path) -> list[str]:
    return [p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file()]


def install_map(dest: Path, map_zip: Path) -> None:
    with zipfile.ZipFile(map_zip) as z:
        extract(z, dest / "maps")


def install_mods(dest: Path, wanted: dict[str, str], sources: set[str] | None, target: str | None = None,
                 map_zip: Path | None = None) -> tuple[list, list]:
    """`target` is the build installed for (a mod built against it needs no remap). With map_zip, a mod whose
    Bitwig dependencies (uses.tsv) the pack can't all translate is left out."""
    installed, skipped = [], []
    for mod_id, version in sorted(wanted.items()):
        path, prefix, manifest = read_mod(mod_id, version)
        if manifest_id(manifest) != mod_id:
            raise SystemExit(f"{path.name}: mod.json id is {manifest_id(manifest)!r}, expected {mod_id!r}")
        src = built_against(manifest)
        if sources is not None and src not in sources and src != target:
            skipped.append({"id": mod_id, "version": version, "built_against": src,
                            "reason": f"map pack has no {build_key(src)}__{build_key(target)} remap"})
            continue
        with zipfile.ZipFile(path) as z:
            extract(z, dest / "mods" / mod_id, prefix)
        gaps = uses_gaps(dest / "mods" / mod_id, src, map_zip, target) if map_zip else []
        if gaps:
            shutil.rmtree(dest / "mods" / mod_id)
            skipped.append({"id": mod_id, "version": version, "built_against": src,
                            "reason": f"map pack can't translate {len(gaps)} of its Bitwig dependencies", "missing": gaps})
            continue
        installed.append({"id": mod_id, "version": version, "built_against": src,
                          "zip": rel(path), "zip_sha256": sha_file(path)})
    return installed, skipped


def uses_gaps(mod_dir: Path, built_against: str, map_zip: Path, target: str | None = None) -> list[str]:
    """What the pack can't translate of the mod's uses.tsv (generated from helper.jar for releases built
    before build_mod.py wrote one). A mod with parts (loader 0.37.0-dev.1): each part whose bitwig_versions
    include the target's version, from its own build and its own uses.tsv, as the loader checks them."""
    manifest = json.loads((mod_dir / "mod.json").read_text("utf-8-sig"))
    if manifest.get("parts") and target is not None:
        version = build_platform(target)[1]
        gaps, any_part = [], False
        for label, rng, src, uses in mod_records(mod_dir, manifest):
            if rng and not ws.in_version_range(version, rng.get("from"), rng.get("before")):
                continue
            any_part = True
            if src != target and uses.is_file():
                gaps += [label + g for g in mod_uses.missing(uses.read_text("utf8").splitlines(), map_zip, src)]
        return gaps if any_part else [f"no part for Bitwig {version}"]
    if built_against == target:
        return []
    uses = mod_dir / "uses.tsv"
    if uses.is_file():
        rows = uses.read_text("utf8").splitlines()
    elif (mod_dir / "helper.jar").is_file():
        rows = mod_uses.uses((mod_dir / "helper.jar").read_bytes(), ws.build_jars(built_against)[0])
    else:
        return []
    return mod_uses.missing(rows, map_zip, built_against)


def mod_records(mod_dir: Path, manifest: dict) -> list[tuple[str, dict | None, str, Path]]:
    """(label, bitwig_versions, built-against build, uses.tsv) of the main part and each part of mod.json."""
    out = [("", manifest.get("bitwig_versions"), built_against(manifest), mod_dir / "uses.tsv")]
    for p in manifest.get("parts", []):
        out.append((f"part {p['id']}: ", p.get("bitwig_versions"), built_against(p),
                    mod_dir / (p.get("uses") or f"parts/{p['id']}/uses.tsv")))
    return out


def loose_test_components(folder: Path) -> list[Path]:
    """What a test-components folder holds as it is, to copy into components/ unchanged: every file and
    folder except ZIPs (unpacked instead), READMEs and hidden ones. So a component
    kept in git as plain files (a panel's .json, a theme's .bte) needs no git-ignored ZIP."""
    if not folder.is_dir():
        return []
    return sorted(p for p in folder.iterdir()
                  if not p.name.startswith(".") and p.suffix.lower() != ".zip"
                  and not p.name.lower().startswith("readme") and not p.is_symlink())


def install_test_components(dest: Path, mod_ids: list[str]) -> tuple[list[str], list[str]]:
    """The components installed (ZIPs, unpacked, and loose files or folders, copied as they are), and the mods
    left out for a missing test component (none: Patchbay passes components/ to the mods as it is)."""
    added, missing = [], []
    for mod_id in mod_ids:
        mod_folder = ws.find_mod_dir(mod_id)  # None for --add-mods folders outside the repositories
        folder = mod_folder / "test-components" if mod_folder else ws.TEST_COMPONENTS / mod_id / "none"
        # test inputs that may not be shared (e.g. a theme with an edited Bitwig icon) live outside the repos
        private = ws.TEST_COMPONENTS / mod_id
        # build.json "test_components_to": where in the install they go instead of components/ (a mod that reads
        # its files from a folder of its own, e.g. "config/mods/<id>/panels", the test install's per-user folder)
        to = "components"
        build_json = mod_folder / "build.json" if mod_folder else None
        if build_json and build_json.is_file():
            to = json.loads(build_json.read_text("utf8")).get("test_components_to", to)
        if Path(to).is_absolute() or ".." in Path(to).parts:
            raise SystemExit(f"{mod_id}: build.json test_components_to must be a folder inside the install: {to}")
        to_dir = dest / to
        zips = sorted(folder.glob("*.zip")) + sorted(private.glob("*.zip"))
        for z_path in zips:
            to_dir.mkdir(parents=True, exist_ok=True)
            shutil.copy2(z_path, to_dir / z_path.name)
            with zipfile.ZipFile(z_path) as z:
                extract(z, to_dir)
            added.append(z_path.name)
        loose = loose_test_components(folder) + loose_test_components(private)
        for item in loose:
            target = to_dir / item.name
            target.parent.mkdir(parents=True, exist_ok=True)
            if target.exists():
                raise SystemExit(f"{mod_id}: test component {item.name} is there twice (a ZIP's content, or both "
                                 f"{rel(folder)} and {rel(private)}); keep one")
            if item.is_dir():
                shutil.copytree(item, target)
            else:
                shutil.copy2(item, target)
            added.append(item.name)
    return added, missing


def write_enabled(dest: Path, mod_ids: list[str], unticked: list[str] = ()) -> None:
    (dest / "state").mkdir(exist_ok=True)
    (dest / "state" / "enabled-mods.properties").write_text(
        "#Patchbay enabled mod state (written by tools/patchbay_build.py)\n"
        + "".join(f"mod.{m}={'false' if m in unticked else 'true'}\n" for m in sorted([*mod_ids, *unticked])), "utf8")


def stamp() -> str:
    return datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds")


# ---------------------------------------------------------------- suite

def preserve_results(old: Path) -> Path | None:
    """Before an install is replaced (e.g. after a failed test), keep its sessions and build info
    in <results>/<name>/replaced-<time>/."""
    keep = list(old.glob("sessions/**/*")) + [p for p in [old / "BUILD-INFO.json", old / "OFFLINE-SELECTIVE-SUMMARY.json"] if p.is_file()]
    keep = [p for p in keep if p.is_file()]
    if not any(p.parts[len(old.parts)] == "sessions" for p in keep):
        return None
    out = ws.RESULTS / old.name / ("replaced-" + stamp()[:19].replace(":", "-"))
    for p in keep:
        target = out / p.relative_to(old)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(p, target)
    return out


def install_mod_folders(dest: Path, source: Path, replace: bool = False) -> list[dict]:
    """Copy unpackaged development mods (folders holding mod.json) verbatim."""
    installed = []
    for folder in sorted(p for p in source.iterdir() if (p / "mod.json").is_file()):
        manifest = json.loads((folder / "mod.json").read_text("utf-8-sig"))
        mod_id = manifest_id(manifest)
        if replace and (dest / "mods" / mod_id).exists():
            shutil.rmtree(dest / "mods" / mod_id)
        shutil.copytree(folder, dest / "mods" / mod_id)
        installed.append({"id": mod_id, "version": (manifest.get("mod") or manifest).get("version"),
                          "built_against": built_against(manifest), "folder": str(folder)})
    if not installed:
        raise SystemExit(f"No mod folders (with mod.json) in {source}")
    return installed


def rel(p: Path) -> str:
    return ws.rel(p)


# ---------------------------------------------------------------- Nitro packages

def version_key(v: str) -> tuple:
    """Semver order: 1.5.0-dev.6 < 1.5.0-dev.7 < 1.5.0."""
    core, _, pre = v.partition("-")
    nums = tuple(int(x) for x in core.split("."))
    if not pre:
        return nums + ((1,),)
    return nums + ((0,) + tuple((0, int(x), "") if x.isdigit() else (1, 0, x) for x in pre.split(".")),)


def nitro_release(arg: Path, version: str | None = None) -> tuple[dict, str, Path]:
    """A Nitro package's built files: its folder (the version nitro.json names, or `version`) or a releases/<version>
    folder. Returns nitro.json, the version and the folder, its SHA256SUMS.txt checked."""
    arg = arg.resolve()
    if (arg / "nitro.json").is_file():
        pkg = arg
        spec = json.loads((pkg / "nitro.json").read_text("utf-8-sig"))
        version = version or spec["package"]["version"]
        folder = pkg / "releases" / version
    elif arg.parent.name == "releases" and (arg.parent.parent / "nitro.json").is_file():
        pkg, folder, version = arg.parent.parent, arg, arg.name
        spec = json.loads((pkg / "nitro.json").read_text("utf-8-sig"))
    else:
        raise SystemExit(f"--add-nitro {arg}: not a Nitro package folder (nitro.json) or its releases/<version> folder")
    if not folder.is_dir():
        raise SystemExit(f"{rel(folder)} doesn't exist: build it first (python BML/tools/build_mod.py {spec['package']['id']})")
    sums = folder / "SHA256SUMS.txt"
    if not sums.is_file():
        raise SystemExit(f"{rel(folder)}: no SHA256SUMS.txt")
    listed = dict(reversed(line.split("  ", 1)) for line in sums.read_text("utf8").splitlines() if line.strip())
    present = {f.name for f in folder.iterdir() if f.is_file()} - {"SHA256SUMS.txt"}
    want = {f["file"] for f in spec["files"]}
    if version != spec["package"]["version"]:
        # An older release (the accepted one): its SHA256SUMS.txt names its files, since nitro.json may have moved on
        # (a file renamed in a newer version).
        want = set(listed)
        spec = dict(spec, files=[{"file": n} for n in sorted(listed)])
    if set(listed) != present or present != want:
        raise SystemExit(f"{rel(folder)}: holds {sorted(present)}, SHA256SUMS.txt lists {sorted(listed)}, nitro.json {sorted(want)}")
    for name, digest in listed.items():
        if sha_file(folder / name) != digest:
            raise SystemExit(f"{rel(folder / name)}: sha256 differs from SHA256SUMS.txt")
    return spec, version, folder


def nitro_unmet(spec: dict, installed: list[dict], unticked: list[dict]) -> list[str]:
    """What a package needs that the install doesn't have, ticked, at the version it needs."""
    have = {m["id"]: m.get("version") for m in installed}
    off = {m["id"] for m in unticked}
    unmet = []
    for r in spec.get("requires", []):
        if r["id"] in off:
            unmet.append(f"{r['id']} is installed unticked")
        elif r["id"] not in have:
            unmet.append(f"{r['id']} (at least {r['min_version']}) isn't installed")
        elif not have[r["id"]] or version_key(have[r["id"]]) < version_key(r["min_version"]):
            unmet.append(f"{r['id']} {have[r['id']]} is older than the {r['min_version']} it needs")
    return unmet


def nitro_folder(final: Path, pkg: str, platform: str = "windows") -> str:
    """The Device Folder entry for a package installed in <install>/components/nitro/<id>/. A test install is used
    where it is built, so the entry is the folder's absolute path, which Settings > Device Folders shows as it is
    (user, 6 Dec: the relative nitro/<id> couldn't be found on disk). A Linux install is used in WSL, so its path is
    the WSL one; a macOS install is copied to the Mac, so it keeps the relative nitro/<id> (read from the install's
    components folder by Patchbay 0.36.0-dev.31 or later and Framework: Nitro Devices 1.5.0-dev.9 or later)."""
    folder = final.resolve() / "components" / "nitro" / pkg
    if platform == "windows":
        return str(folder)
    if platform == "linux":
        return wsl_path(folder) or f"nitro/{pkg}"
    return f"nitro/{pkg}"


def install_nitro(stage: Path, final: Path, spec: dict, version: str, folder: Path, platform: str = "windows") -> dict:
    """Copies the files into <install>/components/nitro/<id>/ and adds that folder to the install's Device Folders
    (nitro_folder), keeping the folders already there; the package's relative entry nitro/<id> is replaced."""
    pkg = spec["package"]["id"]
    dest = stage / "components" / "nitro" / pkg
    if dest.exists():
        shutil.rmtree(dest)
    dest.mkdir(parents=True)
    files = {}
    for f in spec["files"]:
        shutil.copy2(folder / f["file"], dest / f["file"])
        files[f["file"]] = sha_file(dest / f["file"])
    config = stage / "config" / "mods" / "custom-device-registrar" / "config.json"
    data = json.loads(config.read_text("utf8")) if config.is_file() else {"schema_version": 1}
    folders = data.setdefault("folders", [])
    where = nitro_folder(final, pkg, platform)
    folders[:] = [f for f in folders if f != f"nitro/{pkg}" or f == where]
    if where not in folders:
        folders.append(where)
    config.parent.mkdir(parents=True, exist_ok=True)
    config.write_text(json.dumps(data, indent=2) + "\n", "utf8")
    return {"id": pkg, "version": version, "source": rel(folder), "folder": f"components/nitro/{pkg}", "files_sha256": files,
            "sha256": sha_bytes("".join(f"{d}  {n}\n" for n, d in sorted(files.items())).encode())}


def build_suite(version: str, replace: bool, out: Path | None = None, *args, **kwargs) -> int:
    """Builds a test install (see _build_suite). If the build stops part-way (an error, a refused mod, Ctrl+C),
    its staging folder .building-<name>-<pid> is removed, so no half-built folder is left in the installs folder."""
    final = out or ws.INSTALLS / version
    stage = final.parent / f".building-{final.name}-{os.getpid()}"
    try:
        return _build_suite(version, replace, out, *args, **kwargs)
    except BaseException:
        if stage.is_dir():
            shutil.rmtree(stage, ignore_errors=True)
        raise


def _build_suite(version: str, replace: bool, out: Path | None = None, map_override: Path | None = None,
                loader: Path | None = None, mods_from: Path | None = None, add_mods: list[Path] | None = None,
                skip: dict[str, str] | None = None, only: list[str] | None = None,
                add_unticked: list[Path] | None = None, add_nitro: list[Path] | None = None,
                test_release: Path | None = None) -> int:
    """`version` is the build (6.1.4, linux-6.1.4, macos-6.1.4). `only`: these accepted mods instead of all of them.
    `add_unticked`: mod folders installed as they are but unticked, and not prepared (e.g. to see in the window
    a mod that isn't available on this build)."""
    platform = build_platform(version)[0]
    linux, mac = platform == "linux", platform == "macos"
    loader_zip = loader or current_loader()
    map_zip, meta, sources = map_pack(version, map_override)
    final = out or ws.INSTALLS / version
    if final.exists() and not replace:
        raise SystemExit(f"{rel(final)} exists; pass --replace (its sessions are kept in {rel(ws.RESULTS)}/ first)")
    if final.exists():
        refuse_if_in_use(final, "suite --replace")
    # Each run stages in a folder of its own (install name and process), so two suites built at once (in the
    # same installs folder, or the same --out parent) never share one; the last step renames it into place.
    final.parent.mkdir(parents=True, exist_ok=True)
    for old in final.parent.glob(f".building-{final.name}-*"):  # left by a run that was stopped, over an hour ago
        if old.is_dir() and datetime.datetime.now().timestamp() - old.stat().st_mtime > 3600:
            shutil.rmtree(old, ignore_errors=True)
    stage = final.parent / f".building-{final.name}-{os.getpid()}"
    if stage.exists():
        shutil.rmtree(stage)
    stage.mkdir(parents=True)

    install_core(stage, loader_zip, mac)
    for legal in LEGAL_FILES:
        shutil.copy2(legal, stage / legal.name)
    core_files = files_under(stage)
    if mac and not (stage / "loader" / "jvmti" / "bin" / "patchbay-agent.dylib").is_file():
        shutil.rmtree(stage)
        raise SystemExit(f"{loader_zip.name} has no macOS agent (loader/jvmti/bin/patchbay-agent.dylib): "
                         "build the loader with the Mac-built agent (loader/build.py --mac-dylib)")
    install_map(stage, map_zip)
    if mods_from:
        installed, skipped = install_mod_folders(stage, mods_from), []
        for m in list(installed):  # the same uses.tsv check as for accepted mods
            gaps = uses_gaps(stage / "mods" / m["id"], m["built_against"], map_zip, version)
            if gaps:
                shutil.rmtree(stage / "mods" / m["id"])
                installed.remove(m)
                skipped.append({"id": m["id"], "version": m["version"], "built_against": m["built_against"],
                                "reason": f"map pack can't translate {len(gaps)} of its Bitwig dependencies", "missing": gaps})
    else:
        wanted = {k: v for k, v in accepted_mods().items() if k not in (skip or {})}
        if only:
            missing = set(only) - set(wanted)
            if missing:
                raise SystemExit(f"Not accepted (or skipped): {sorted(missing)}")
            wanted = {k: v for k, v in wanted.items() if k in only}
        warn_newer_releases(wanted)
        installed, skipped = install_mods(stage, wanted, sources, version, map_zip)
        skipped += [{"id": k, "reason": why} for k, why in sorted((skip or {}).items())]
    for extra_dir in add_mods or []:
        for extra in install_mod_folders(stage, extra_dir, replace=True):
            installed = [m for m in installed if m["id"] != extra["id"]] + [dict(extra, added=True)]
    components, no_component = install_test_components(stage, [m["id"] for m in installed])
    for m in [m for m in installed if m["id"] in no_component]:
        shutil.rmtree(stage / "mods" / m["id"])
        installed.remove(m)
        skipped.append({"id": m["id"], "version": m["version"], "reason": "its test component is not in this workspace "
                        f"({rel(ws.TEST_COMPONENTS / m['id'])}/)"})
    ids = [m["id"] for m in installed]
    unticked = []
    for extra_dir in add_unticked or []:
        for extra in install_mod_folders(stage, extra_dir, replace=True):
            if extra["id"] in ids:
                raise SystemExit(f"--add-unticked {extra['id']}: that mod is already installed ticked")
            unticked.append(extra)
    write_enabled(stage, ids, [m["id"] for m in unticked])
    (stage / "config").mkdir(exist_ok=True)
    nitro, base = [], build_platform(version)[1]
    picks = [(p, None, True) for p in add_nitro or []]
    explicit = {nitro_release(p)[0]["package"]["id"] for p in add_nitro or []}
    picks += [(ws.find_package_dir(k), v, False) for k, v in sorted(accepted_packages().items()) if k not in explicit and k not in (skip or {})]
    for source, accepted, asked in picks:
        spec, ver, folder = nitro_release(source, accepted)
        pkg = spec["package"]["id"]
        unmet = nitro_unmet(spec, installed, unticked)
        if not asked and base not in spec.get("bitwig_versions", [spec.get("built_against")]):
            unmet = [f"not checked on Bitwig {base} (nitro.json bitwig_versions)"]
        if unmet:
            if asked:
                shutil.rmtree(stage)
                raise SystemExit(f"--add-nitro {pkg}: " + "; ".join(unmet))
            skipped.append({"id": pkg, "version": ver, "kind": "nitro", "reason": "; ".join(unmet)})
            continue
        nitro.append(dict(install_nitro(stage, final, spec, ver, folder, platform), added=asked))
    # patchbay.properties; bml.properties for a loader from before 1.0, which reads only that name
    config_name = "patchbay.properties" if control_jar(stage).name == "patchbay.jar" else "bml.properties"
    (stage / "config" / config_name).write_text(
        "#Patchbay configuration\n"
        + (f"bitwig.executable={LINUX_BITWIG}\n" if linux else f"bitwig.executable={MAC_BITWIG}\n" if mac else
           "bitwig.executable=C\\:\\\\Program Files\\\\Bitwig Studio\\\\Bitwig Studio.exe\n")
        + "ui.hide_debug_mode=false\n", "utf8")
    # The marker keeps this install's settings in its own folders: a test never touches the user's real ones,
    # and `clear` takes them with the install. A release doesn't have it.
    (stage / "config" / TEST_INSTALL_MARKER).write_text(
        "This is a test install: Patchbay keeps its settings in this folder and in state/, not in the per-user folder.\n", "utf8")

    # Patchbay's own files: the core and the frameworks (BML/frameworks/), for the updater.
    framework_root = (ws.BML / "frameworks").resolve()
    owned = core_files + [p for m in ids if (d := ws.find_mod_dir(m)) and d.resolve().parent == framework_root
                          for p in (f"mods/{m}/{q}" for q in files_under(stage / "mods" / m))]
    write_patchbay_files(stage, owned)
    if test_release:  # a stand-in release for the updater (test-release); only test installs get this
        (stage / "config" / "test-releases.properties").write_text(
            f"# Tests only: Patchbay's updater reads this folder's releases.json instead of GitHub.\nfolder={test_release.resolve().as_posix()}\n", "utf8")

    windows = not linux and not mac
    if windows:  # guard_selective.py runs the Windows preparer; the install opens with patchbay.cmd
        shutil.copy2(TOOLS / "guard_selective.py", stage / "guard_selective.py")
    mod_binaries = {}
    for m in ids + [u["id"] for u in unticked]:  # provider-registration-only mods have no helper.jar
        files = {"mod_json_sha256": sha_file(stage / "mods" / m / "mod.json")}
        if (stage / "mods" / m / "helper.jar").is_file():
            files["helper_jar_sha256"] = sha_file(stage / "mods" / m / "helper.jar")
        mod_binaries[m] = files
    remap = next(k for k in meta["file_sha256"] if k.startswith("remap/"))
    (stage / "TRIAL-SELECTIVE-SETUP.json").write_text(json.dumps({
        "kind": GUARD_KIND, "status": "BUILT_UNTESTED", "created_utc": stamp(),
        "version": version, "target_build_key": meta["target_build_key"],
        "target_sha256": meta["target_jar_sha256"], "map_id": meta["id"],
        "map_version": meta["version"], "map_remap_sha256": meta["file_sha256"][remap],
        "control_sha256": sha_file(control_jar(stage)),
        "mod_count": len(mod_binaries), "mod_binaries": mod_binaries,
    }, indent=2) + "\n", "utf8")
    (stage / "BUILD-INFO.json").write_text(json.dumps({
        "built_utc": stamp(), "bitwig": version,
        "loader": rel(loader_zip), "mods_from": rel(mods_from) if mods_from else None,
        "map": rel(map_zip), "map_sha256": sha_file(map_zip), "map_version": meta["version"],
        "map_sources": sorted(sources), "mods": installed, "unticked": unticked, "nitro": nitro, "skipped": skipped,
        "test_components": components,
    }, indent=2) + "\n", "utf8")

    if final.exists():
        kept = preserve_results(final)
        if kept:
            print("RESULTS_KEPT", rel(kept))
        shutil.rmtree(final)
    stage.rename(final)
    archive = final.parent / f"{final.name}.zip"
    if mac:  # to copy to the Mac
        write_zip(archive, final, final.name, unix_modes=True)
    print("SUITE_BUILT", final, f"{len(ids)} mods" + (f", {len(nitro)} Nitro packages" if nitro else ""))
    for n in nitro:
        print("  nitro", n["id"], n["version"], "->", n["folder"], "sha256=" + n["sha256"])
    for s in skipped:
        print("  skipped", s["id"], s.get("version", ""), "-", s["reason"])
        for g in s.get("missing", [])[:10]:
            print("      missing", g)
    if linux:
        print("Next, under Linux:", f"sh loader/prepare-mod.sh /opt/bitwig-studio/bin mods  (in {final})")
    elif mac:
        print("MAC_ZIP", archive, "sha256=" + sha_file(archive))
        print("Next, on the Mac: unpack", archive.name, "in Downloads, then in Terminal:",
              f"sh ~/Downloads/{final.name}/{window_launcher(final, '.sh')}",
              f"(the first time; after that, double-click Patchbay.command in that folder)")
    else:
        print("Next:", f"python {final / 'guard_selective.py'} --prepare")
    return 0


# ---------------------------------------------------------------- release

RELEASE_PLATFORMS = ("windows", "linux", "macos")
KIT_JARS = ("patchbay-api.jar", "patchbay-modkit.jar", "bml-api.jar", "bml-modkit.jar")
RELEASE_DATE = (2026, 1, 1, 0, 0, 0)  # fixed entry times: the same inputs give the same ZIP
# Shipped at a release's root and a test install's; the window's Acknowledgements… opens the last.
LEGAL_FILES = (ws.BML / "LICENSE", ws.BML / "THIRD_PARTY_NOTICES.md", ws.BML / "ACKNOWLEDGEMENTS.md")
AGENTS = {"windows": "patchbay-agent.dll", "linux": "patchbay-agent.so", "macos": "patchbay-agent.dylib"}


def core_platforms(path: str) -> set[str]:
    """The platforms a core file (its path in the core, e.g. loader/prepare-mod.cmd) ships on. Windows runs
    the .cmd, .bat and .ps1 scripts and the DLL; Linux and macOS run the .sh scripts (one set: loader/platform.sh
    tells the two apart), Linux loads the .so, macOS the .dylib, and only macOS has the .command launchers. The agent's
    platform build inputs go with their platform: include/linux/ and include/darwin/ (jni_md.h), and on macOS
    build-agent-mac.sh and the dylib's record. Every other file (the jars, the agent's source, the docs,
    schemas and tests) ships on every platform."""
    name, suffix = Path(path).name, Path(path).suffix
    if (suffix in (".dylib", ".command") or path.startswith("loader/jvmti/include/darwin/")
            or name in ("build-agent-mac.sh", "patchbay-agent.dylib.sha256")):
        return {"macos"}
    if suffix == ".so" or path.startswith("loader/jvmti/include/linux/"):
        return {"linux"}
    if suffix in (".cmd", ".bat", ".ps1", ".dll"):
        return {"windows"}
    if suffix == ".sh":
        return {"linux", "macos"}
    return set(RELEASE_PLATFORMS)


def prune_core(stage: Path, platform: str) -> list[str]:
    """Deletes the unpacked core's files for other platforms (core_platforms); returns their paths."""
    removed = []
    for p in sorted(p for p in stage.rglob("*") if p.is_file()):
        r = p.relative_to(stage).as_posix()
        if platform not in core_platforms(r):
            p.unlink()
            removed.append(r)
            d = p.parent
            while d != stage and not any(d.iterdir()):  # e.g. include/darwin/, emptied
                d.rmdir()
                d = d.parent
    return removed


def release_builds(platform: str) -> list[str]:
    """The platform's builds in <maps>/, oldest first: 6.0 ... 6.1.4 for Windows, linux-6.1.4 for Linux."""
    pattern = (r"" if platform == "windows" else re.escape(platform) + "-") + r"\d+(\.\d+)*"
    builds = [p.name for p in ws.MAPS.iterdir() if p.is_dir() and re.fullmatch(pattern, p.name)]
    if not builds:
        raise SystemExit(f"no {platform} map packs in {rel(ws.MAPS)}/")
    return sorted(builds, key=lambda b: [int(x) for x in build_platform(b)[1].split(".")])


def write_zip(archive: Path, folder: Path, top: str, unix_modes: bool = False) -> None:
    """`folder` as `top/...`, entries sorted with fixed times, so a rebuild is byte-identical. Empty folders
    get their own entries (some mods need one, e.g. resources/config). unix_modes: marked as made on Unix,
    .sh and .command files executable (for a Mac)."""
    paths = sorted(p for p in folder.rglob("*") if p.is_file() or not any(p.iterdir()))
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for p in paths:
            entry = f"{top}/{p.relative_to(folder).as_posix()}"
            if p.is_dir():
                info = zipfile.ZipInfo(entry + "/", RELEASE_DATE)
                info.external_attr = (0o40755 << 16) | 0x10
                if unix_modes:
                    info.create_system = 3
                z.writestr(info, b"")
                continue
            info = zipfile.ZipInfo(entry, RELEASE_DATE)
            info.compress_type, info.external_attr = zipfile.ZIP_DEFLATED, 0o644 << 16
            if unix_modes:
                info.create_system = 3
                info.external_attr = (0o100755 if p.suffix in EXECUTABLE else 0o100644) << 16
            z.writestr(info, p.read_bytes())


def build_modkit() -> Path:
    """The kit's jars from source (modkit/build.py rebuilds only what changed); the kit's patchbay-api.jar is the
    loader's, so a mismatch means one of them is stale."""
    import subprocess
    subprocess.run([sys.executable, str(ROOT / "modkit" / "build.py")], check=True)
    return ROOT / "modkit" / "out"


def release_mods(values: list[str] | None, platforms: list[str]) -> dict[str, list[str] | None]:
    """--mods values -> the framework ids per platform built (None: every accepted framework). "a,b" narrows every
    platform built; "linux=a,b" only that platform."""
    out: dict[str, list[str] | None] = {p: None for p in platforms}
    for value in values or []:
        platform, sep, ids = value.partition("=")
        if not sep:
            platform, ids = None, value
        elif platform not in out:
            raise SystemExit(f"--mods {value}: {platform!r} is not a platform being built ({', '.join(platforms)})")
        for p in [platform] if platform else platforms:
            out[p] = [i for i in ids.split(",") if i]
    return out


def release_unavailable(values: list[str] | None) -> dict[str, set[str]]:
    """--unavailable-on values (ID=VERSION) -> mod id -> the Bitwig versions it is known not to translate to."""
    out: dict[str, set[str]] = {}
    for value in values or []:
        mod_id, sep, bitwig = value.partition("=")
        if not sep or not mod_id or not bitwig:
            raise SystemExit(f"--unavailable-on {value}: expected ID=VERSION, e.g. add-to-drum-machine=6.0")
        out.setdefault(mod_id, set()).add(bitwig)
    return out


def build_release(platforms: list[str], only: dict[str, list[str] | None], out_dir: Path,
                  loader: Path | None = None, unavailable: dict[str, set[str]] | None = None) -> int:
    """A tester release per platform: Patchbay-<loader>-<platform>.zip, an install folder that runs as it is
    unpacked (loader and the accepted frameworks, no mods, no theme or other test content, and no map
    packs: people choose theirs), plus the mod kit and the guide. Each map pack is its own asset,
    patchbay-map-<build key>-<pack version>.zip (what Patchbay's Get Map and no-map message name), listed
    with its SHA-256 in maps-SHA256SUMS.txt. A further ZIP holds every platform's map pack ZIPs in a
    workspace's maps/<build>/ layout, for testers who build mods with a clone of the repository. No mod is chosen per
    version here: the loader lists a mod the installed Bitwig's map can't translate as unavailable, unticked.
    `unavailable` names the gaps that are known and accepted; any other gap refuses the release."""
    loader_zip = loader or current_loader()
    version = LOADER_ZIP_NAME.sub("", loader_zip.stem)
    out_dir.mkdir(parents=True, exist_ok=True)
    kit = build_modkit()
    for platform in platforms:
        platform_release(platform, only.get(platform), out_dir, loader_zip, version, kit, unavailable or {})

    sums = []
    for build in (b for p in platforms for b in release_builds(p)):
        map_zip, meta, _ = map_pack(build)
        asset = out_dir / f"patchbay-map-{meta['target_build_key']}-{meta['version']}.zip"
        shutil.copy2(map_zip, asset)
        sums.append(f"{sha_file(asset)}  {asset.name}")
    (out_dir / "maps-SHA256SUMS.txt").write_text("".join(s + "\n" for s in sorted(sums, key=lambda x: x[66:])),
                                                 "utf8", newline="\n")
    print("MAP_ASSETS", len(sums), out_dir / "maps-SHA256SUMS.txt")

    maps_stage = out_dir / f"Patchbay-{version}-workspace-maps"
    if maps_stage.exists():
        shutil.rmtree(maps_stage)
    for build in (b for p in RELEASE_PLATFORMS for b in release_builds(p)):
        map_zip = map_pack(build)[0]
        (maps_stage / "maps" / build).mkdir(parents=True)
        shutil.copy2(map_zip, maps_stage / "maps" / build / map_zip.name)
    maps_archive = out_dir / f"{maps_stage.name}.zip"
    with zipfile.ZipFile(maps_archive, "w", zipfile.ZIP_STORED) as z:  # the packs are ZIPs already
        for p in sorted(maps_stage.rglob("*.zip")):
            info = zipfile.ZipInfo(p.relative_to(maps_stage).as_posix(), RELEASE_DATE)
            info.external_attr = 0o644 << 16
            z.writestr(info, p.read_bytes())
    shutil.rmtree(maps_stage)
    print("WORKSPACE_MAPS", maps_archive, "sha256=" + sha_file(maps_archive))
    return 0


def accepted_frameworks() -> dict[str, str]:
    """framework id -> accepted version: the accepted mods whose folder is in BML/frameworks/."""
    root = (ws.BML / "frameworks").resolve()
    return {k: v for k, v in accepted_mods().items() if (d := ws.find_mod_dir(k)) and d.resolve().parent == root}


def check_release_mod(mod_dir: Path, m: dict, map_zips: list[tuple[str, Path, set[str]]],
                      unavailable: dict[str, set[str]]) -> list[dict]:
    """What every release ships a mod or framework under (an unpacked folder; m: id, version, built_against,
    zip): its src/ (standard 9), no Bitwig class names in strings (build_mod.py --strict-reflection), and every
    map that has a remap from its build translating every name it uses, except gaps named in `unavailable`
    (mod id -> Bitwig versions), which Patchbay lists as unavailable there. Returns those known gaps."""
    if not (mod_dir / "src").is_dir():  # standard 9
        raise SystemExit(f"{m['zip']} has no src/: a release ships only mods with their source")
    if (mod_dir / "helper.jar").is_file():
        hits = mod_uses.reflection_strings((mod_dir / "helper.jar").read_bytes(), ws.build_jars(m["built_against"])[0])
        for h in hits:
            print("REFUSED " + mod_uses.reflection_message(h))
        if hits:
            raise SystemExit(f"{m['id']} {m['version']}: {len(hits)} string(s) name a Bitwig class; our releases refuse "
                             "these (build_mod.py --strict-reflection). Fix the mod or leave it out")
    # The loader lists a mod the installed version can't translate as unavailable, and it stays unticked.
    # A gap ships only when it is named, so an unexpected one still stops the release.
    known = []
    for build, map_zip, sources in map_zips:
        if m["built_against"] not in sources and m["built_against"] != build:
            continue
        gaps = uses_gaps(mod_dir, m["built_against"], map_zip, build)
        if not gaps and m["built_against"] == build:
            continue
        named = build_platform(build)[1] in unavailable.get(m["id"], ())
        if gaps and not named:
            raise SystemExit(f"{m['id']} {m['version']}: the {build} map can't translate {len(gaps)} of its Bitwig "
                             f"dependencies (e.g. {gaps[0]}); fix the mod, leave it out, or name the "
                             f"gap with --unavailable-on {m['id']}={build_platform(build)[1]}")
        if named and not gaps:
            raise SystemExit(f"--unavailable-on {m['id']}={build_platform(build)[1]}: the {build} map translates "
                             "this mod; remove the option")
        if gaps:
            known.append({"id": m["id"], "version": m["version"], "bitwig": build, "missing": gaps})
    return known


def release_map_zips(platforms) -> list[tuple[str, Path, set[str]]]:
    """(build, pack ZIP, builds it translates from) for every map pack of these platforms."""
    out = []
    for platform in platforms:
        for build in release_builds(platform):
            map_zip, _, sources = map_pack(build)
            out.append((build, map_zip, sources))
    return out


def platform_release(platform: str, only: list[str] | None, out_dir: Path, loader_zip: Path, version: str,
                     kit: Path, unavailable: dict[str, set[str]]) -> Path:
    name = f"Patchbay-{version}-{platform}"
    stage = out_dir / name
    if stage.exists():
        shutil.rmtree(stage)
    stage.mkdir(parents=True)

    install_core(stage, loader_zip, mac=True)  # prune_core decides about the .command launchers
    left_out = prune_core(stage, platform)
    agent = stage / "loader" / "jvmti" / "bin" / AGENTS[platform]
    if not agent.is_file():
        raise SystemExit(f"{loader_zip.name} has no {platform} agent (loader/jvmti/bin/{AGENTS[platform]})")
    # The core's README.md is for the core ZIP; a release has Patchbay's own, with the install steps for every platform.
    readme = (ws.BML / "README.md").read_bytes()
    (stage / "README.md").write_bytes(readme)
    for legal in LEGAL_FILES:
        shutil.copy2(legal, stage / legal.name)

    packs, map_zips = [], []
    builds = release_builds(platform)
    for build in builds:
        map_zip, meta, sources = map_pack(build)
        map_zips.append((build, map_zip, sources))  # not installed: the release ships without maps
        packs.append({"bitwig": build, "map": map_zip.name, "map_sha256": sha_file(map_zip),
                      "sources": sorted(sources)})
    versions = [build_platform(b)[1] for b in builds]
    supported = re.search(r"\*\*Supported:\*\*.*", readme.decode("utf8"))
    named = set(re.findall(r"\b6(?:\.\d+)+", supported.group())) if supported else set()
    if named != set(versions):
        raise SystemExit(f"README.md's Supported line names Bitwig {sorted(named)}, but there are {platform} maps for {sorted(versions)}")
    # maps/ holds only this note until a map is imported; the loader passes plain files in maps/ over.
    (stage / "maps").mkdir()
    (stage / "maps" / "README.txt").write_bytes(
        b"Maps go here. In Patchbay, open Maps and choose Get Map: it downloads the map for your Bitwig\n"
        b"version and installs it. For a map you already have as a ZIP, choose Import Map... instead.\n")

    # The Patchbay download holds the loader and our frameworks only; mods are separate downloads
    # (Internal/tools/stage_mods_release.py), added with Add Mod.
    wanted = accepted_frameworks()
    if only:
        not_frameworks = sorted(set(only) - set(wanted) - set(accepted_mods()))
        if not_frameworks:
            raise SystemExit(f"Not accepted: {not_frameworks}")
        mods = sorted(set(only) - set(wanted))
        if mods:
            raise SystemExit(f"--mods {', '.join(mods)}: not frameworks. The Patchbay download ships only the frameworks; "
                             "mods are their own downloads (Internal/tools/stage_mods_release.py)")
        wanted = {k: v for k, v in wanted.items() if k in only}
    warn_newer_releases(wanted)
    installed, _ = install_mods(stage, wanted, None)
    known_gaps = []
    for m in installed:
        known_gaps += check_release_mod(stage / "mods" / m["id"], m, map_zips, unavailable)
    unused = sorted(set(unavailable) - {m["id"] for m in installed})
    if unused:
        raise SystemExit(f"--unavailable-on names frameworks not in this release: {unused}")
    if (stage / "components").exists() or (stage / "state").exists() or (stage / "config").exists():
        raise SystemExit("A release ships no components, no saved selections and no config (nor the test-install marker)")

    (stage / "modkit").mkdir()
    for jar in KIT_JARS:  # the kit's jars, and the same jars under their names from before 1.0
        shutil.copy2(kit / jar, stage / "modkit" / jar)
    shutil.copy2(ROOT / "modkit" / "README.md", stage / "modkit" / "README.md")
    if sha_file(stage / "modkit" / "patchbay-api.jar") != sha_file(stage / "loader" / "api" / "patchbay-api.jar"):
        raise SystemExit("modkit/out/patchbay-api.jar differs from the loader's: rebuild both from source")
    shutil.copytree(ROOT / "docs", stage / "docs", ignore=shutil.ignore_patterns("__pycache__", "*.pyc"))

    unix = platform != "windows"
    if unix:  # sh refuses a script with CR line ends
        crlf = [p.relative_to(stage).as_posix() for p in stage.rglob("*")
                if p.suffix in EXECUTABLE and p.is_file() and b"\r" in p.read_bytes()]
        if crlf:
            raise SystemExit(f"{name}: shell scripts with CR line ends: {crlf}")

    (stage / "BUILD-INFO.json").write_text(json.dumps({
        "platform": platform, "loader": loader_zip.name, "loader_sha256": sha_file(loader_zip),
        "core_left_out": left_out, "maps": packs,
        "frameworks": [{k: m[k] for k in ("id", "version", "built_against", "zip_sha256")} for m in installed],
        "unavailable": known_gaps,
        "modkit": {jar: sha_file(stage / "modkit" / jar) for jar in KIT_JARS},
    }, indent=2) + "\n", "utf8", newline="\n")

    listed = write_patchbay_files(stage, files_under(stage))  # what the updater replaces: everything but maps/
    archive = out_dir / f"{name}.zip"
    write_zip(archive, stage, name, unix_modes=unix)
    print("RELEASE_BUILT", archive, f"{len(installed)} frameworks, no mods (checked against {len(packs)} maps, which ship separately)", "sha256=" + sha_file(archive))
    for gap in known_gaps:
        print("  unavailable", gap["id"], gap["version"], "on", gap["bitwig"], f"({len(gap['missing'])} names)")
    return archive


def build_test_release(loader_zip: Path, platform: str, out_dir: Path) -> int:
    """A stand-in Patchbay release for testing the updater, never shipped: the platform's release ZIP built
    from `loader_zip`, plus releases.json in GitHub's answer format naming it (with its SHA-256 as GitHub's
    digest and a file address), followed by the real maps release when GitHub can be read. A test install
    built with suite --test-release <out> reads it instead of GitHub."""
    version = LOADER_ZIP_NAME.sub("", loader_zip.stem)
    out_dir.mkdir(parents=True, exist_ok=True)
    archive = platform_release(platform, None, out_dir, loader_zip, version, build_modkit(), {})
    shutil.rmtree(out_dir / archive.stem, ignore_errors=True)
    releases = [{"tag_name": version, "name": f"Patchbay {version} (test stand-in)", "draft": False, "prerelease": False,
                 "html_url": "https://github.com/shaboogen-dev/Patchbay/releases",
                 "assets": [{"name": archive.name, "size": archive.stat().st_size, "digest": "sha256:" + sha_file(archive),
                             "browser_download_url": archive.resolve().as_uri()}]}]
    try:
        import subprocess
        got = subprocess.run(["gh", "api", "repos/shaboogen-dev/Patchbay/releases/tags/maps"], capture_output=True, text=True, timeout=60)
        if got.returncode == 0:
            releases.append(json.loads(got.stdout))
    except (OSError, ValueError, subprocess.SubprocessError):
        pass
    (out_dir / "releases.json").write_text(json.dumps(releases, indent=2) + "\n", "utf8", newline="\n")
    print("TEST_RELEASE_BUILT", archive, "sha256=" + sha_file(archive), f"({len(releases) - 1} maps release)")
    return 0


# ---------------------------------------------------------------- clear

def refuse_if_in_use(install: Path, action: str) -> None:
    """Whether Bitwig or the Patchbay window still runs from this install, before anything is copied or deleted.
    Windows refuses to rename a folder while any file in it is open, which covers Windows sessions. A session under
    WSL (a Linux install run from /mnt/<drive>/...) holds no Windows lock, so each running WSL distribution is asked
    for processes whose command line, environment or working folder names the install. A macOS install runs on the
    Mac, from its own copy: nothing here can see it (clear asks for its sessions instead)."""
    probe = install.with_name(install.name + ".in-use-check")
    try:
        install.rename(probe)
    except OSError:
        raise SystemExit(f"{rel(install)} is in use: close Bitwig and the Patchbay window started from it, then run {action} again")
    probe.rename(install)
    users = wsl_users(install)
    if users:
        raise SystemExit(f"{rel(install)} is in use under WSL ({users[0]}"
                         + (f", and {len(users) - 1} more" if len(users) > 1 else "")
                         + f"): close Bitwig and the Patchbay window there, then run {action} again")


def wsl_path(p: Path) -> str | None:
    """C:\a\b -> /mnt/c/a/b (WSL's default automount); None for a path with no drive letter."""
    p = p.resolve()
    if not p.drive or not p.drive[0].isalpha() or p.drive[1:] != ":":
        return None
    return "/mnt/" + p.drive[0].lower() + "/" + "/".join(p.parts[1:])


def wsl_users(install: Path) -> list[str]:
    """'<distro> pid <command>' for each process in a running WSL distribution that uses the install. Never starts a
    distribution. If WSL can't be asked, says so and returns nothing (the Windows check above still ran)."""
    if os.name != "nt" or not shutil.which("wsl.exe") or not (target := wsl_path(install)):
        return []
    env = dict(os.environ, WSL_UTF8="1")  # wsl.exe writes UTF-16 otherwise
    try:
        r = subprocess.run(["wsl.exe", "--list", "--running", "--quiet"], capture_output=True, timeout=30, env=env)
        distros = [d.strip() for d in r.stdout.decode("utf8", "replace").replace("\x00", "").splitlines() if d.strip()]
        if r.returncode != 0:  # no distribution running (or WSL not set up)
            return []
    except (OSError, subprocess.TimeoutExpired) as ex:
        print(f"WARNING: couldn't ask WSL whether {rel(install)} is in use: {ex}")
        return []
    # The script comes in on standard input, so the install's path is in no process's command line but the ones
    # that really use it (the checking shell's own subshells are forks of `sh -s`).
    quoted = "'" + target.replace("'", "'\''") + "'"
    script = ("P=" + quoted + "\n"
              "for d in /proc/[0-9]*; do\n"
              "  [ \"$d\" = \"/proc/$$\" ] && continue\n"
              "  c=$({ tr '\000' '\n' < \"$d/cmdline\"; tr '\000' '\n' < \"$d/environ\"; readlink \"$d/cwd\"; } 2>/dev/null | sed 's|$|/|')\n"
              "  case \"$c\" in *\"$P/\"*) echo \"${d#/proc/} $(tr '\000' ' ' < \"$d/cmdline\" 2>/dev/null | cut -c1-100)\";; esac\n"
              "done\n")
    users = []
    for d in distros:
        try:
            r = subprocess.run(["wsl.exe", "-d", d, "--cd", "/", "-e", "sh", "-s"], input=script.encode("utf8"),
                               capture_output=True, timeout=60, env=env)
        except (OSError, subprocess.TimeoutExpired) as ex:
            print(f"WARNING: couldn't ask WSL {d} whether {rel(install)} is in use: {ex}")
            continue
        users += [f"{d} pid {line}" for line in r.stdout.decode("utf8", "replace").splitlines() if line.strip()]
    return users


def clear_install(name: str, note: str, sessions_from: Path | None = None, no_sessions: bool = False) -> int:
    """After a passed user test: keep the results in <results>/<name>/, delete the install (standard 2).
    A macOS install is tested on the Mac, from its own copy, so its sessions are there, not here: `sessions_from`
    is the copy brought back (the install folder, or its sessions/ folder); `no_sessions` clears without them."""
    install = ws.INSTALLS / name
    if not (install / "BUILD-INFO.json").is_file():
        raise SystemExit(f"not a generated test install: {rel(install)}")
    refuse_if_in_use(install, "clear")
    mac = str(json.loads((install / "BUILD-INFO.json").read_text("utf8")).get("bitwig", "")).startswith("macos-")
    if sessions_from:
        sessions_from = sessions_from / "sessions" if (sessions_from / "sessions").is_dir() else sessions_from
        if not sessions_from.is_dir():
            raise SystemExit(f"--sessions {sessions_from}: not a folder")
    elif mac and not no_sessions and not any(p.is_dir() for p in (install / "sessions").glob("*")):
        raise SystemExit(f"{rel(install)} is a macOS install: its sessions are on the Mac. Copy the install folder "
                         f"(or its sessions/ folder) back and pass --sessions <folder>, or pass --no-sessions")
    out = ws.RESULTS / name
    # an earlier --replace may already have kept sessions here (replaced-*/); anything else is a clash
    if out.exists() and any(not p.name.startswith("replaced-") for p in out.iterdir()):
        raise SystemExit(f"{rel(out)} already holds results")
    out.mkdir(parents=True, exist_ok=True)
    for f in ("BUILD-INFO.json", "OFFLINE-SELECTIVE-SUMMARY.json"):
        if (install / f).is_file():
            shutil.copy2(install / f, out / f)
    sessions = sorted(p for p in (sessions_from or install / "sessions").glob("*") if p.is_dir())
    for s in sessions:
        shutil.copytree(s, out / "sessions" / s.name)
    (out / "RESULT.json").write_text(json.dumps({
        "result": "PASS", "recorded_utc": stamp(), "note": note, "sessions": [s.name for s in sessions],
    }, indent=2) + "\n", "utf8")
    shutil.rmtree(install)
    (install.parent / f"{install.name}.zip").unlink(missing_ok=True)  # a macOS install's copy for the Mac
    print(f"CLEARED {rel(install)}  results -> {rel(out)} ({len(sessions)} sessions)")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("suite", help="build <installs>/<build>")
    s.add_argument("version", metavar="build", help="6.1.4 (Windows), linux-6.1.4 or macos-6.1.4")
    s.add_argument("--mods", help="comma-separated accepted mod ids to install (default: every accepted mod)")
    s.add_argument("--replace", action="store_true", help="replace an existing install (its sessions are kept in <results>/)")
    s.add_argument("--out", type=Path, help="build somewhere else, e.g. <installs>/<test-name>")
    s.add_argument("--loader", type=Path, help="loader core ZIP to use instead of the current release")
    s.add_argument("--map", type=Path, help="map pack ZIP to use instead of <maps>/<version>/ (to test a new pack)")
    s.add_argument("--mods-from", type=Path, help="install these development mod folders instead of the accepted mods")
    s.add_argument("--skip", action="append", metavar="ID=REASON", help="leave out an accepted mod, with the reason recorded in BUILD-INFO.json (repeatable)")
    s.add_argument("--add-mods", type=Path, action="append", help="also install these development mod folders, replacing accepted mods with the same id (repeatable)")
    s.add_argument("--add-unticked", type=Path, action="append", help="also install these mod folders unticked, as they are; they aren't prepared (repeatable)")
    s.add_argument("--add-nitro", type=Path, action="append", help="also install this Nitro package's built files (its folder, for the version nitro.json names, or a releases/<version> folder) into components/nitro/<id>/ and the install's Device Folders (repeatable)")
    r = sub.add_parser("release", help="build the Patchbay download per platform in dist/ (loader and frameworks)")
    r.add_argument("--platform", choices=(*RELEASE_PLATFORMS, "all"), default="all",
                   help="the platform to build the release for (default: all)")
    r.add_argument("--mods", action="append", metavar="[PLATFORM=]IDS",
                   help="comma-separated framework ids (default: every accepted framework; mods ship separately); with linux= etc. only for that "
                        "platform (repeatable)")
    r.add_argument("--unavailable-on", action="append", metavar="ID=VERSION",
                   help="ship this mod although that Bitwig version's maps can't translate it: Patchbay lists it as "
                        "unavailable there; any gap not named refuses the release (repeatable)")
    r.add_argument("--out", type=Path, default=ROOT / "dist")
    r.add_argument("--loader", type=Path, help="loader core ZIP to use instead of the current release")
    s.add_argument("--test-release", type=Path, help="tests only: Patchbay's updater reads this folder's releases.json (from test-release) instead of GitHub")
    t = sub.add_parser("test-release", help="tests only: build a stand-in Patchbay release a test install can update to (never shipped)")
    t.add_argument("--loader", type=Path, required=True, help="loader core ZIP of the version to update to")
    t.add_argument("--platform", choices=RELEASE_PLATFORMS, default="windows")
    t.add_argument("--out", type=Path, required=True, help="the folder to build it in (pass it to suite --test-release)")
    c = sub.add_parser("clear", help="after a passed test: keep results in <results>/<name>/ and delete the install")
    c.add_argument("name", help="folder name under <installs>/")
    c.add_argument("--note", required=True, help="what was tested and passed")
    c.add_argument("--sessions", type=Path, help="take the sessions from this folder (a macOS install's folder, or its "
                   "sessions/ folder, copied back from the Mac) instead of the install's own")
    c.add_argument("--no-sessions", action="store_true", help="clear a macOS install without its sessions")
    a = ap.parse_args()
    if a.cmd == "clear":
        return clear_install(a.name, a.note, a.sessions, a.no_sessions)
    if a.cmd == "suite":
        skip = dict(s.split("=", 1) for s in a.skip or [])
        return build_suite(a.version, a.replace, a.out, a.map, a.loader, a.mods_from, a.add_mods, skip,
                           a.mods.split(",") if a.mods else None, a.add_unticked, a.add_nitro, a.test_release)
    if a.cmd == "test-release":
        return build_test_release(a.loader, a.platform, a.out)
    platforms = list(RELEASE_PLATFORMS) if a.platform == "all" else [a.platform]
    return build_release(platforms, release_mods(a.mods, platforms), a.out, a.loader, release_unavailable(a.unavailable_on))


if __name__ == "__main__":
    sys.exit(main())
