"""Hook guards: a mod's exception never reaches Bitwig's code.

A class gets one hook of each kind with the preparer's own tools (REPLACE_CALL by INVOKEVIRTUAL, INVOKESTATIC on a
private method, INVOKEINTERFACE with a widened receiver and INVOKESPECIAL; ENTRY with long and double parameters;
BEFORE_RETURN; WRAP_RETURN), each calling its guard, and the guards are added by the preparer's HookGuards. Run with
-Xverify:all, first with hooks that work (the modded results), then with hooks that throw: every call must give what
the class does without the hook (the original call, the original return value, or nothing), except INVOKESPECIAL,
which can't be replayed from a guard and is thrown on. Each failure is logged once with the mod's ID, and repeats are
counted (a line at 10), not logged each time.

Declared exceptions (@Hook throwing, loader 0.37.0-dev.2): an ENTRY hook declaring IOException and a REPLACE_CALL
hook declaring IOException and IllegalArgumentException. A declared exception is thrown on to the caller (one
"stopped Bitwig" log line), with no replay; an undeclared one is still caught, and the first catch for a hook that
could have declared it logs the throwing hint once.

Run from an install or a release folder: python loader/tests/smoke_hook_guards.py. Needs javac and java on PATH.
Works only in a temporary folder; it touches no settings folder. Prints HOOK_GUARDS_OK.
"""
from pathlib import Path
import os, shutil, subprocess, tempfile

S = Path(__file__).resolve().parents[2]
TOOLS = S / "loader/tools"
CONTROL = S / "loader/app/patchbay.jar"
API = S / "loader/api/patchbay-api.jar"
T = Path(tempfile.mkdtemp(prefix="bml-hook-guards-"))
OBJ = "Ljava/lang/Object;"
try:
    src = T / "src/t"; src.mkdir(parents=True)
    (src / "Host.java").write_text("""package t;
import java.util.List;
public class Host {
    public String greet(String s) { return "hi " + s.trim(); }
    public static int twice(int x) { return helper(x); }
    private static int helper(int x) { return 2 * x; }
    public void touch(List<String> out) { out.add("body"); }
    public Object label() { return "label"; }
    public int size(List<String> l) { return l.size(); }
    public String sup() { return super.toString(); }
    public long wide(long a, double d, String s) { return a + (long) d + s.length(); }
    public String open(String path) { return "opened " + path; }
    public int count(String s) { return s.length(); }
}
""")
    (src / "Hooks.java").write_text("""package t;
import java.util.List;
public class Hooks {
    public static boolean THROW;
    public static final StringBuilder SEEN = new StringBuilder();
    static void maybe(String n) { if (THROW) throw new IllegalStateException("boom " + n); }
    public static String trim(String s) { maybe("trim"); return "<" + s.strip() + ">"; }
    public static int helper(int x) { maybe("helper"); return 3 * x; }
    @SuppressWarnings("unchecked") public static void enter(Object self, Object out) { maybe("enter"); ((List<String>) out).add("enter"); }
    @SuppressWarnings("unchecked") public static void after(Object self, Object out) { maybe("after"); ((List<String>) out).add("after"); }
    public static Object label(Object r, Object self) { maybe("label"); return r + "!"; }
    public static int size(Object l) { maybe("size"); return -1; }
    public static String sup(Object self) { maybe("sup"); return "SUPER"; }
    public static void wide(Object self, long a, double d, Object s) { maybe("wide"); SEEN.append(a).append(d).append(s); }
    public static String MODE = "";
    public static void veto(Object self, Object path) throws java.io.IOException {
        if (MODE.equals("veto")) throw new java.io.IOException("refused " + path);
        if (MODE.equals("bug")) throw new IllegalStateException("bug veto");
    }
    public static int len(String s) {
        if (MODE.equals("veto")) throw new IllegalArgumentException("refused " + s);
        if (MODE.equals("bug")) throw new IllegalStateException("bug len");
        return 100 + s.length();
    }
}
""")
    (src / "Main.java").write_text("""package t;
import java.util.*;
public class Main { public static void main(String[] a) {
    Host h = new Host();
    for (int pass = 0; pass < 2; pass++) {
        Hooks.THROW = pass == 1;
        List<String> out = new ArrayList<>(); h.touch(out);
        String sup; try { sup = h.sup(); } catch (IllegalStateException e) { sup = "threw:" + e.getMessage(); }
        System.out.println(h.greet(" x ") + "|" + Host.twice(5) + "|" + out + "|" + h.label() + "|" + h.size(List.of("a", "b")) + "|" + sup + "|" + h.wide(1L, 2.0, "abc"));
    }
    for (int i = 0; i < 25; i++) h.touch(new ArrayList<>());
    System.out.println(Hooks.SEEN);
    Hooks.THROW = false;
    for (String mode : new String[]{"", "veto", "bug", "bug"}) {
        Hooks.MODE = mode;
        String open; try { open = h.open("x"); } catch (Exception e) { open = "threw:" + e; }
        String count; try { count = "" + h.count("abc"); } catch (Exception e) { count = "threw:" + e; }
        System.out.println(mode + "|" + open + "|" + count);
    }
}}
""")
    classes = T / "classes"
    subprocess.run(["javac", "--release", "21", "-d", str(classes), *map(str, src.glob("*.java"))], check=True)
    probe = T / "probe"
    subprocess.run(["javac", "-cp", str(CONTROL), "-d", str(probe), str(Path(__file__).with_name("HookGuardsSmoke.java"))], check=True)

    def guard(hook):
        return "bml$hook$m$" + hook

    def tool(jar, *args):
        p = subprocess.run(["java", "-jar", str(TOOLS / jar), *map(str, args)], capture_output=True, text=True)
        assert p.returncode == 0, (jar, args, p.stdout, p.stderr)

    steps = [
        ("patchbay-invoke-replacer.jar", "patch-class", "-", "greet", "(Ljava/lang/String;)Ljava/lang/String;", "INVOKEVIRTUAL", "java/lang/String", "trim", "()Ljava/lang/String;", "1", "t.Host", guard("trim"), "(Ljava/lang/String;)Ljava/lang/String;"),
        ("patchbay-invoke-replacer.jar", "patch-class", "-", "twice", "(I)I", "INVOKESTATIC", "t/Host", "helper", "(I)I", "1", "t.Host", guard("helper"), "(I)I"),
        ("patchbay-invoke-replacer.jar", "patch-class", "-", "size", "(Ljava/util/List;)I", "INVOKEINTERFACE", "java/util/List", "size", "()I", "1", "t.Host", guard("size"), f"({OBJ})I"),
        ("patchbay-invoke-replacer.jar", "patch-class", "-", "sup", "()Ljava/lang/String;", "INVOKESPECIAL", "java/lang/Object", "toString", "()Ljava/lang/String;", "1", "t.Host", guard("sup"), f"({OBJ})Ljava/lang/String;"),
        ("patchbay-typed-local-patcher.jar", "patch-class-entry", "touch", "(Ljava/util/List;)V", "t.Host", guard("enter"), f"({OBJ}{OBJ})V", "this,arg1"),
        ("patchbay-mod-preparer.jar", "patch-class-final", "touch", "(Ljava/util/List;)V", "t.Host", guard("after"), f"({OBJ}{OBJ})V", "this,arg1"),
        ("patchbay-mod-preparer.jar", "patch-class-wrap-object", "label", f"(){OBJ}", "t.Host", guard("label"), f"({OBJ}{OBJ}){OBJ}", "this"),
        ("patchbay-typed-local-patcher.jar", "patch-class-entry", "wide", "(JDLjava/lang/String;)J", "t.Host", guard("wide"), f"({OBJ}JD{OBJ})V", "this,arg1,arg3,arg5"),
        ("patchbay-typed-local-patcher.jar", "patch-class-entry", "open", "(Ljava/lang/String;)Ljava/lang/String;", "t.Host", guard("veto"), f"({OBJ}{OBJ})V", "this,arg1"),
        ("patchbay-invoke-replacer.jar", "patch-class", "-", "count", "(Ljava/lang/String;)I", "INVOKEVIRTUAL", "java/lang/String", "length", "()I", "1", "t.Host", guard("len"), "(Ljava/lang/String;)I"),
    ]
    current = classes / "t/Host.class"
    for n, (jar, cmd, *rest) in enumerate(steps):
        nxt = T / f"step{n}.class"
        if jar == "patchbay-invoke-replacer.jar":
            tool(jar, cmd, current, rest[0], nxt, *rest[1:])
        else:
            tool(jar, cmd, current, nxt, *rest)
        current = nxt

    specs = [f"m|trim|t.Hooks|trim|(Ljava/lang/String;)Ljava/lang/String;|REPLAY|INVOKEVIRTUAL|java/lang/String|trim|()Ljava/lang/String;",
             "m|helper|t.Hooks|helper|(I)I|REPLAY|INVOKESTATIC|t/Host|helper|(I)I",
             f"m|size|t.Hooks|size|({OBJ})I|REPLAY|INVOKEINTERFACE|java/util/List|size|()I",
             f"m|sup|t.Hooks|sup|({OBJ})Ljava/lang/String;|REPLAY|INVOKESPECIAL|java/lang/Object|toString|()Ljava/lang/String;",
             f"m|enter|t.Hooks|enter|({OBJ}{OBJ})V|RETURN",
             f"m|after|t.Hooks|after|({OBJ}{OBJ})V|RETURN",
             f"m|label|t.Hooks|label|({OBJ}{OBJ}){OBJ}|RETURN_FIRST",
             f"m|wide|t.Hooks|wide|({OBJ}JD{OBJ})V|RETURN",
             f"m|veto|t.Hooks|veto|({OBJ}{OBJ})V|RETURN|throwing=java/io/IOException|hint",
             "m|len|t.Hooks|len|(Ljava/lang/String;)I|REPLAY|INVOKEVIRTUAL|java/lang/String|length|()I|throwing=java/io/IOException,java/lang/IllegalArgumentException"]
    guarded = T / "guarded.class"
    p = subprocess.run(["java", "-cp", os.pathsep.join([str(CONTROL), str(probe)]), "patchbay.loader.HookGuardsSmoke",
                        str(current), str(guarded), str(classes), *specs], capture_output=True, text=True)
    assert p.returncode == 0, (p.stdout, p.stderr)
    assert p.stdout.split() == ["NO_REPLAY", "sup", "GUARDS_ADDED", "10"], p.stdout

    run = T / "run"; shutil.copytree(classes, run); shutil.copy(guarded, run / "t/Host.class")
    log = T / "mod.log"
    env = dict(os.environ, PATCHBAY_MOD_LOG=str(log))
    p = subprocess.run(["java", "-Xverify:all", "-cp", os.pathsep.join([str(run), str(API)]), "t.Main"], capture_output=True, text=True, env=env)
    assert p.returncode == 0, p.stderr
    lines = p.stdout.splitlines()
    assert lines == ["hi <x>|15|[enter, body, after]|label!|-1|SUPER|6",
                     "hi x|10|[body]|label|2|threw:boom sup|6",
                     "12.0abc",
                     "|opened x|103",
                     "veto|threw:java.io.IOException: refused x|threw:java.lang.IllegalArgumentException: refused abc",
                     "bug|opened x|3",
                     "bug|opened x|3"], lines
    text = log.read_text()
    for hook in ["trim", "helper", "size", "sup", "enter", "after", "label", "wide"]:
        assert text.count(f"[m] ") and text.count(f"hook {hook} threw java.lang.IllegalStateException: boom {hook}") == 1, (hook, text)
    assert text.count("at t.Hooks.maybe") == 8, text  # one stack trace per failure
    assert text.count("hook enter has thrown java.lang.IllegalStateException 10 times") == 1, text
    assert text.count("hook after has thrown java.lang.IllegalStateException 10 times") == 1, text
    assert "Bitwig made its original call instead" in text and "Bitwig carried on with the value it was returning" in text
    assert "This kind of hook has nothing to fall back to" in text
    assert p.stderr.count("hook enter threw") == 1, p.stderr  # the same lines on standard error, which Bitwig logs
    # declared exceptions: passed on with one line each, no replay; undeclared ones still caught
    assert text.count("hook veto stopped Bitwig with java.io.IOException: refused x (declared in throwing)") == 1, text
    assert text.count("hook len stopped Bitwig with java.lang.IllegalArgumentException: refused abc (declared in throwing)") == 1, text
    assert text.count("hook veto threw java.lang.IllegalStateException: bug veto") == 1, text
    assert text.count("hook len threw java.lang.IllegalStateException: bug len") == 1, text
    hint = "If this hook meant to stop Bitwig, declare the exception with @Hook(throwing = ...)"
    assert text.count(hint) == 1, text  # once, for the hook given the hint (veto), on its first catch only
    assert hint in next(l for l in text.splitlines() if "hook veto threw" in l), text
    print("HOOK_GUARDS_OK")
finally:
    shutil.rmtree(T, ignore_errors=True)
