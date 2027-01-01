"""Framework: Shell offline, on Bitwig's own classes: no window, no sound.

DetachedParamTest: a Grid module's parameters are read outside a project (Bitwig's pictures of module files) as inside one.
HiddenLabelTest: knobs lined up in a row, with and without labels.
ConditionsTest: visible_if and enabled_if on controls, rows and canvases, followed as the parameters change.
RegionTest: a region of controls on a module outside a project: a meter among them, toggles with and without a label.

  python <workspace>/Internal/tools/gated.py --name shell-offline -- python run.py <Framework: Shell zip or helper.jar> <Designer: Grid zip> <Designer: Grid's tools/dev/undo-roundtrip> <Framework: Interface zip>

Only through the gate: it writes in the current folder. The harness that makes a project is Designer: Grid's. Environment,
when they are elsewhere: JDK; BITWIG (Bitwig 6.1.4's own files), BITWIG_JAR, BITWIG_LIBS, PATCHBAY_API (its patchbay-api.jar).
"""
import os, subprocess, sys, zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE = Path(__file__).resolve().parent; work = Path.cwd(); E = os.environ.get
if "gated" not in work.parts: sys.exit("run it through the gate")
H = Path(sys.argv[3]); bin = E("JDK", "C:/Program Files/Java/jdk-25.0.4.1") + "/bin/"
bitwig = E("BITWIG", "D:/BitwigMCP/bitwig/unpacked/6.1.4/PFiles64/Bitwig Studio")
jars = [E("BITWIG_JAR", "D:/BitwigMCP/bitwig/jars/6.1.4/bitwig614.jar"), E("BITWIG_LIBS", "D:/BitwigMCP/bitwig/jars/6.1.4/libs614.jar"),
        E("PATCHBAY_API", "D:/BitwigMCP/BML/modkit/out/patchbay-api.jar")]
def helper(a, mod):
    if a.endswith(".jar"): return a
    out = work / (mod + ".jar")
    with zipfile.ZipFile(a) as z: out.write_bytes(z.read(mod + "/helper.jar"))
    return str(out)
cp = os.pathsep.join(["out", helper(sys.argv[1], "plugin-panels-framework"), helper(sys.argv[2], "grid-device-builder"), helper(sys.argv[4], "panel-management-framework"), *jars]); (work / "out").mkdir()
(work / "mod.properties").write_text("".join(f"mod.grid-device-builder.resource.{d}.path={(work / 'data' / d).as_posix()}\n" for d in ("layouts", "devices", "recipes", "cache", "settings")))
env = dict(os.environ, BML_MOD_CONFIG=str(work / "mod.properties"), PATH=bitwig + "/bin" + os.pathsep + os.environ["PATH"])
def run(*a): return subprocess.run(a, capture_output=True, text=True, encoding="utf8", errors="replace", env=env)
c = run(bin + "javac", "-encoding", "UTF-8", "-proc:none", "-nowarn", "-cp", cp, "-d", "out", str(H / "GdbHarness.java"), str(H / "OpenAgent.java"), *map(str, HERE.glob("*.java")))
if c.returncode: sys.exit(c.stdout + c.stderr)
(work / "m.txt").write_text("Premain-Class: OpenAgent\n"); run(bin + "jar", "cfm", "agent.jar", "m.txt", *[x for p in sorted((work / "out").glob("OpenAgent*.class")) for x in ("-C", "out", p.name)])
good = True
TESTS = E("TESTS", "HiddenLabelTest RegionTest DetachedParamTest ConditionsTest").split()
def test_run(test): return run(bin + "java", "-javaagent:agent.jar", "-DinstallationRoot=" + bitwig, "-Djava.library.path=" + bitwig + "/bin", "--enable-native-access=ALL-UNNAMED", "-cp", cp, test)
with ThreadPoolExecutor(4) as pool: results = list(pool.map(test_run, TESTS)) # at the same time
for test, r in zip(TESTS, results):
    out = r.stdout.splitlines(); (work / (test + ".log")).write_text(r.stdout + r.stderr, "utf8")
    ok = any(l.startswith("OK   ") for l in out) and not any(l.startswith("FAIL") for l in out); good &= ok
    print("\n".join(l[:600] for l in out if l.startswith(("OK", "FAIL", "     "))) or (r.stdout + r.stderr)[-3000:]); print("PASS" if ok else "FAIL", test)
print("SHELL_OFFLINE_OK" if good else "SHELL_OFFLINE_FAILED"); sys.exit(not good)
