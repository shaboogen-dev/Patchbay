"""Where the parts of a Patchbay workspace are.

A workspace is one folder holding the repositories side by side, plus Bitwig's jars and the generated
test installs (none of which are committed):

  <workspace>/
    BML/        loader, mod kit, the frameworks (frameworks/), build tools (this repository)
    Mods/       the mods; Mods/accepted.json lists the accepted versions
    Mapper/     optional: builds map packs; Mapper/maps/<version>/ holds the current packs
    Internal/   optional: project notes, test results (Internal/testing/results/), test-only inputs
    bitwig/     jars/<version>/bitwig<v>.jar and libs<v>.jar, read-only
    maps/       map packs from a downloaded release, when there is no Mapper
    testing/    installs/ (generated test installs) and, without Internal, results/

The workspace is BML's parent folder (or PATCHBAY_WORKSPACE; BML_WORKSPACE is still read). An optional, untracked <workspace>/workspace.json
overrides any of these, as a path relative to the workspace or absolute:

  {"bml": "BML", "mods": "Mods", "mapper": "Mapper", "internal": "Internal", "bitwig": "bitwig",
   "maps": "Mapper/maps", "installs": "testing/installs", "results": "Internal/testing/results",
   "test_components": "Internal/test-components", "accepted": "Mods/accepted.json",
   "bitwig_jars": {"6.1.4": "C:/Program Files/Bitwig Studio/bin"},
   "jdk": "/opt/jdk-25.0.4.1/bin"}

"bitwig_jars" names a folder holding bitwig.jar and libs.jar for a version (e.g. an installed Bitwig's bin folder),
instead of bitwig/jars/<version>/bitwig<v>.jar and libs<v>.jar.
"jdk" names the folder holding javac, java, jar and javap. Without it: C:\\Program Files\\Java\\jdk-25.0.4.1\\bin on
Windows, $JAVA_HOME/bin on Linux and macOS (or the PATH, when JAVA_HOME isn't set).

Mods are found by ID in BML/frameworks/ and Mods/. Nitro packages (plain .bwdevice/.bwmodule files, not mods) are
found by ID in Mods/nitro/<id>/, by their nitro.json.
"""
from __future__ import annotations
import json, os, re, subprocess
from pathlib import Path

BML = Path(__file__).resolve().parent.parent
WORKSPACE = Path(os.environ.get("PATCHBAY_WORKSPACE") or os.environ.get("BML_WORKSPACE") or BML.parent).resolve()
_CONFIG = WORKSPACE / "workspace.json"
_cfg = json.loads(_CONFIG.read_text("utf8")) if _CONFIG.is_file() else {}


def _path(key: str, default: Path) -> Path:
    return (WORKSPACE / _cfg[key]).resolve() if key in _cfg else default


BML = _path("bml", BML)
MODS = _path("mods", WORKSPACE / "Mods")
MAPPER = _path("mapper", WORKSPACE / "Mapper")
INTERNAL = _path("internal", WORKSPACE / "Internal")
BITWIG = _path("bitwig", WORKSPACE / "bitwig")
MAPS = _path("maps", MAPPER / "maps" if MAPPER.is_dir() else WORKSPACE / "maps")
INSTALLS = _path("installs", WORKSPACE / "testing" / "installs")
RESULTS = _path("results", INTERNAL / "testing" / "results" if INTERNAL.is_dir() else WORKSPACE / "testing" / "results")
TEST_COMPONENTS = _path("test_components", INTERNAL / "test-components" if INTERNAL.is_dir() else WORKSPACE / "test-components")
ACCEPTED = _path("accepted", MODS / "accepted.json")
MOD_FOLDERS = (BML / "frameworks", MODS)
NITRO = MODS / "nitro"   # Nitro packages: Mods/nitro/<id>/nitro.json
if os.name == "nt":
    _jdk_default = Path(r"C:\Program Files\Java\jdk-25.0.4.1\bin")
else:  # Path() / "javac" is plain "javac", which is looked up on the PATH
    _jdk_default = Path(os.environ["JAVA_HOME"]) / "bin" if os.environ.get("JAVA_HOME") else Path()
JDK = _path("jdk", _jdk_default)


def check_toolchain() -> None:
    javac = str(JDK / "javac")
    try:
        found = subprocess.run([javac, "-version"], capture_output=True, text=True).stdout.strip()
    except OSError as e:
        raise SystemExit(f"can't run {javac} ({e.strerror}); set \"jdk\" in {_CONFIG}")
    if found != "javac 25.0.4.1":  # standard 11: pinned toolchain
        raise SystemExit(f"expected javac 25.0.4.1, found {found!r} ({javac}); set \"jdk\" in {_CONFIG}")


def accepted_table() -> dict[str, str]:
    """Mod or Nitro package id -> its accepted version as written in ACCEPTED (Mods/accepted.json); a value
    that doesn't start with a digit is for people only."""
    return dict(json.loads(ACCEPTED.read_text("utf8"))["accepted"])


def find_mod_dir(mod_id: str) -> Path | None:
    """The source folder of a mod or framework, by ID, or None."""
    hits = [d / mod_id for d in MOD_FOLDERS if (d / mod_id / "mod.json").is_file()]
    if len(hits) > 1:
        raise SystemExit(f"{mod_id} is in more than one place: {[str(h) for h in hits]}")
    return hits[0] if hits else None


def find_package_dir(package_id: str) -> Path | None:
    """The source folder of a Nitro package, by ID, or None."""
    d = NITRO / package_id
    return d if (d / "nitro.json").is_file() else None


def is_package(item_id: str) -> bool:
    """Whether an ID names a Nitro package (and not a mod: an ID used by both stops the tools)."""
    if find_package_dir(item_id) is None:
        return False
    if find_mod_dir(item_id) is not None:
        raise SystemExit(f"{item_id} is both a mod and a Nitro package")
    return True


def mod_dir(mod_id: str) -> Path:
    """The source folder of a mod or framework, by ID."""
    found = find_mod_dir(mod_id)
    if not found:
        raise SystemExit(f"{mod_id}: no mod folder in {', '.join(rel(d) for d in MOD_FOLDERS)}")
    return found


def bitwig_jar(version: str, name: str = "bitwig") -> Path:
    """bitwig/jars/<version>/<name><version without dots>.jar; when that folder doesn't exist,
    bitwig/jars/<version>-windows/<name>.jar (the jars as installed); or <name>.jar in the folder workspace.json names"""
    if version in _cfg.get("bitwig_jars", {}):
        return (WORKSPACE / _cfg["bitwig_jars"][version] / f"{name}.jar").resolve()
    d = BITWIG / "jars" / version
    if not d.is_dir() and (BITWIG / "jars" / f"{version}-windows").is_dir():
        return BITWIG / "jars" / f"{version}-windows" / f"{name}.jar"
    return d / f"{name}{version.replace('.', '')}.jar"


PLATFORMS = {"windows": "", "macos": "-mac", "linux": "-linux"}  # platform -> suffix of its bitwig/jars/ folder


def build_name(platform: str, version: str) -> str:
    """A Bitwig build as tools name it: "<version>" on Windows, "<platform>-<version>" (macos, linux) otherwise."""
    return version if platform.lower() == "windows" else f"{platform.lower()}-{version}"


VERSION = re.compile(r"(\d{1,4}(?:\.\d{1,4}){0,3})(?:-(a|b|rc)(\d{1,4}))?")


def valid_version(v: str) -> bool:
    """Whether v is a Bitwig version as Patchbay reads it: "6.1.10", "6.2-b1" (beta), "6.2-rc1", "6.2-a1"."""
    return bool(VERSION.fullmatch(v or ""))


def version_key(v: str, bound: bool = False) -> tuple:
    """Patchbay's version order (the loader's BitwigVersions, bml.api.Bml): numbers part by part, a missing
    part 0; with equal numbers alpha < beta < release candidate < the release, so
    6.1.10 < 6.2-b1 < 6.2-b2 < 6.2-rc1 < 6.2 = 6.2.0. A range bound without a label (bound=True) comes before
    its version's pre-releases: "from 6.2" includes 6.2-b1, "before 6.2" excludes it."""
    m = VERSION.fullmatch(v or "")
    if not m:
        raise ValueError(f"{v!r} isn't a Bitwig version like 6.1, 6.0.11 or 6.2-b1")
    nums = tuple(int(x) for x in m.group(1).split("."))
    nums += (0,) * (4 - len(nums))
    if m.group(2) is None:
        return nums + ((-1 if bound else 3), 0)
    return nums + ({"a": 0, "b": 1, "rc": 2}[m.group(2)], int(m.group(3)))


def in_version_range(version: str, start: str | None = None, before: str | None = None) -> bool:
    """Whether installed version `version` is in the range from `start` (included) to `before` (excluded)."""
    k = version_key(version)
    return (not start or k >= version_key(start, True)) and (not before or k < version_key(before, True))


def parse_build(build: str) -> tuple[str, str]:
    """(platform, version) of a build named by build_name: "6.1.4" -> ("windows", "6.1.4"), "linux-6.1.4" ->
    ("linux", "6.1.4"). A pre-release version carries a label after its numbers ("6.2-b1" is 6.2 Beta 1), so
    only a known platform in front counts as one."""
    platform, sep, version = build.partition("-")
    if not sep or platform not in PLATFORMS:
        platform, version = "windows", build
    if not valid_version(version):
        raise SystemExit(f"not a build name: {build!r} ([<platform>-]<version>, e.g. 6.1.4, linux-6.1.4, 6.2-b1; "
                         f"platforms: {', '.join(PLATFORMS)})")
    return platform, version


def build_jars(build: str) -> list[Path]:
    """bitwig.jar, then the library jars, of a build named by build_name: on Windows bitwig_jar()'s;
    on macOS and Linux bitwig/jars/<version>-mac|-linux/bitwig.jar, libs.jar and, where shipped, lwjgl.jar."""
    platform, version = parse_build(build)
    if platform == "windows":
        return [bitwig_jar(version), bitwig_jar(version, "libs")]
    d = BITWIG / "jars" / f"{version}{PLATFORMS[platform]}"
    return [d / "bitwig.jar", d / "libs.jar", *[p for p in (d / "lwjgl.jar",) if p.is_file()]]


def rel(p: Path) -> str:
    """A path as written in build records: relative to the workspace when inside it."""
    try:
        return Path(p).resolve().relative_to(WORKSPACE).as_posix()
    except ValueError:
        return str(p)
