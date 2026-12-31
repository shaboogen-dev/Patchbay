"""INSERT_AT_ENTRY on a method whose stack map frames name a NEW instruction (Uninitialized(offset)).

The inserted call moves every instruction, NEW included, so each frame's Uninitialized offset has to move with it.
Found 7 Nov 2026 on Bitwig's dhu.cfM(String,String,Set,oDc,CuM,Z), which starts with `new`: the patched class
failed verification. Both patchers that insert at entry are checked: patchbay-typed-local-patcher.jar (the one the
preparer uses) and the older patch-*-entry commands of patchbay-mod-preparer.jar.

Run from an install or a release folder: python loader/tests/smoke_entry_uninitialized.py. Needs javac and java
on PATH. Works only in a temporary folder; it touches no settings folder. Prints ENTRY_UNINITIALIZED_OK.
"""
from pathlib import Path
import shutil, subprocess, tempfile

S = Path(__file__).resolve().parents[2]
TOOLS = [S / "loader/tools/patchbay-typed-local-patcher.jar", S / "loader/tools/patchbay-mod-preparer.jar"]
T = Path(tempfile.mkdtemp(prefix="bml-entry-uninit-"))
try:
    src = T / "src/t"; src.mkdir(parents=True)
    # Each method starts with NEW, and a branch inside the constructor's arguments gives frames that hold the
    # uninitialized object on the stack, the shape of Bitwig's method.
    (src / "Make.java").write_text("""package t;
public class Make {
    public static Object pick(boolean f, String a) { return new StringBuilder(f ? a : "b"); }
    public Object inst(int n, String s) { return new java.util.ArrayList<String>(n > 0 ? n : 1); }
}
""")
    (src / "Bridge.java").write_text("""package t;
public class Bridge {
    public static final StringBuilder SEEN = new StringBuilder();
    public static void enter(Object a) { SEEN.append("[" + a + "]"); }
}
""")
    (src / "Main.java").write_text("""package t;
public class Main { public static void main(String[] x) {
    System.out.println(Make.pick(true, "a") + " " + Make.pick(false, "a") + " " + new Make().inst(3, "s") + " " + Bridge.SEEN);
}}
""")
    classes = T / "classes"
    subprocess.run(["javac", "--release", "21", "-d", str(classes), *map(str, src.glob("*.java"))], check=True)
    javap = subprocess.run(["javap", "-c", "-v", "-cp", str(classes), "t.Make"], capture_output=True, text=True).stdout
    assert "uninitialized(0)" in javap or "uninitialized 0" in javap, "the test class no longer has a frame naming a NEW:\n" + javap

    for tool in TOOLS:
        out = T / tool.stem; out.mkdir()
        cmd = "patch-class-entry"
        a = out / "a.class"; b = out / "b.class"
        for args in ([cmd, classes / "t/Make.class", a, "pick", "(ZLjava/lang/String;)Ljava/lang/Object;", "t.Bridge", "enter", "(Ljava/lang/Object;)V", "arg1"],
                     [cmd, a, b, "inst", "(ILjava/lang/String;)Ljava/lang/Object;", "t.Bridge", "enter", "(Ljava/lang/Object;)V", "arg2"]):
            p = subprocess.run(["java", "-jar", str(tool), *map(str, args)], capture_output=True, text=True)
            assert p.returncode == 0, (tool.name, args, p.stdout, p.stderr)
        run = T / ("run-" + tool.stem); shutil.copytree(classes, run); shutil.copy(b, run / "t/Make.class")
        p = subprocess.run(["java", "-Xverify:all", "-cp", str(run), "t.Main"], capture_output=True, text=True)
        assert p.returncode == 0, (tool.name, p.stderr)
        assert p.stdout.strip() == "a b [] [a][a][s]", (tool.name, p.stdout)
    print("ENTRY_UNINITIALIZED_OK")
finally:
    shutil.rmtree(T, ignore_errors=True)
