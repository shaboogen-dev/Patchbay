"""A final-return hook (BEFORE_RETURN, WRAP_RETURN) that takes a local the method no longer holds there is refused in words.

Bitwig's stack map frames can drop a local the method no longer uses (an obfuscator does it to parameters; javac does
it to a block's locals), and loading one at the return fails verification ("Bad local variable type"). The patcher
refuses such a hook with a HOOK_REFUSED sentence the preparer shows as it is, and still patches a hook whose locals
are held, as accepted mods' WRAP_RETURN hooks with @This or @Arg do.

Run from an install or a release folder: python loader/tests/smoke_return_held_locals.py. Needs javac and java on PATH.
Works only in a temporary folder; it touches no settings folder. Prints RETURN_HELD_LOCALS_OK.
"""
from pathlib import Path
import shutil, subprocess, tempfile

S = Path(__file__).resolve().parents[2]
TOOL = S / "loader/tools/patchbay-mod-preparer.jar"
T = Path(tempfile.mkdtemp(prefix="bml-held-locals-"))
OBJ = "Ljava/lang/Object;"
try:
    src = T / "src/t"; src.mkdir(parents=True)
    # Slot 3 (t) lives only inside the if: the frame where the branches meet, before the return, no longer has it.
    (src / "Held.java").write_text("""package t;
public class Held {
    public Object pick(String s, boolean f) { if (f) { String t = s + "x"; System.out.print(""); s = s + t.length(); } return s; }
    public void run(String s, boolean f) { if (f) { String t = s + "x"; System.out.print(t.isEmpty() ? "" : ""); } System.out.print(""); }
}
""")
    (src / "Bridge.java").write_text("""package t;
public class Bridge {
    public static Object wrap(Object r, Object a) { return r + "|" + a; }
    public static void after(Object a) { }
}
""")
    classes = T / "classes"
    subprocess.run(["javac", "--release", "21", "-g", "-d", str(classes), *map(str, src.glob("*.java"))], check=True)

    def tool(*args):
        p = subprocess.run(["java", "-jar", str(TOOL), *map(str, args)], capture_output=True, text=True)
        return p.returncode, p.stdout + p.stderr

    held = classes / "t/Held.class"
    rc, out = tool("patch-class-wrap-object", held, T / "a.class", "pick", f"(Ljava/lang/String;Z){OBJ}", "t.Bridge", "wrap", f"({OBJ}{OBJ}){OBJ}", "arg3")
    assert rc != 0 and "HOOK_REFUSED WRAP_RETURN on pick" in out and "takes local slot 3" in out and "allReturns = true" in out, out
    rc, out = tool("patch-class-final", held, T / "b.class", "run", "(Ljava/lang/String;Z)V", "t.Bridge", "after", f"({OBJ})V", "arg3")
    assert rc != 0 and "HOOK_REFUSED BEFORE_RETURN on run" in out, out
    # Held locals still patch: @This and @Arg(0) (slot 1), as accepted mods use them.
    rc, out = tool("patch-class-wrap-object", held, T / "c.class", "pick", f"(Ljava/lang/String;Z){OBJ}", "t.Bridge", "wrap", f"({OBJ}{OBJ}){OBJ}", "arg1")
    assert rc == 0, out
    rc, out = tool("patch-class-wrap-object", held, T / "d.class", "pick", f"(Ljava/lang/String;Z){OBJ}", "t.Bridge", "wrap", f"({OBJ}{OBJ}){OBJ}", "this")
    assert rc == 0, out
    run = T / "run"; shutil.copytree(classes, run); shutil.copy(T / "c.class", run / "t/Held.class")
    (T / "M.java").write_text("public class M { public static void main(String[] a) { System.out.println(new t.Held().pick(\"s\", true) + \" \" + new t.Held().pick(\"s\", false)); } }")
    subprocess.run(["javac", "-cp", str(run), "-d", str(run), str(T / "M.java")], check=True)
    p = subprocess.run(["java", "-Xverify:all", "-cp", str(run), "M"], capture_output=True, text=True)
    assert p.returncode == 0 and p.stdout.strip() == "s2|s2 s|s", (p.stdout, p.stderr)
    print("RETURN_HELD_LOCALS_OK")
finally:
    shutil.rmtree(T, ignore_errors=True)
