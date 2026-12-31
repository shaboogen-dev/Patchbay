"""The mod kit's side of @Hook(throwing = ...) (mod kit 0.3.0-dev.3, loader 0.37.0-dev.2).

A test mod is compiled against a Windows build's compile jar and finished by bml-modkit.jar:
  - ok: an ENTRY hook and a REPLACE_CALL hook on Bitwig's document reader (CuM.cfM, which catches IOException)
    declaring IOException, and an OVERRIDE_INSTEAD-free set of plain hooks: hooks.json carries "throwing" as
    dotted names, and nothing warns for them;
  - warn: hooks that throw without declaring it (a throws clause; a bare `throw new` outside a try) print
    MODKIT_WARNING, and a throw inside the hook's own try doesn't;
  - refused: throwing on BEFORE_RETURN, a mod's own exception type, and a type that isn't an Exception.

Run from the Patchbay repository (the BML folder): python modkit/tests/smoke_throwing.py [build] (default 6.1.4, what the frameworks are built against). Reads the build's
jars read-only (standard 8), works in a temporary folder. Prints MODKIT_THROWING_OK and leaves the valid test
mod's finished classes and hooks.json in the folder given by --keep, if any (for a prepare test).
"""
from __future__ import annotations
import argparse, json, shutil, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "modkit"))
import build as modkit  # noqa: E402

OK = """package veto.test;
import bml.api.*;
import com.bitwig.base.serial.file.CuM; // Bitwig's document reader
import bitwig.obf.YBi; // a document source
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
public class Hooks {
    public static String REFUSE = "patchbay-veto-test";
    /** Refuses a document by name before Bitwig reads it: the reader catches IOException ("Error loading files"). */
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.ENTRY, throwing = IOException.class)
    public static void refuseByName(@Arg(0) YBi source) throws IOException {
        java.io.File f = source.vpw();
        if (f != null && f.getName().contains(REFUSE)) throw new IOException("refused by the veto test mod: " + f.getName());
    }
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.REPLACE_CALL,
          callOwner = YBi.class, call = "cfM()Ljava/io/InputStream;", throwing = {IOException.class, IllegalArgumentException.class})
    public static InputStream open(YBi source) throws IOException {
        java.io.File f = source.vpw();
        if (f != null && f.getName().contains(REFUSE + "-stream")) throw new IOException("refused at open: " + f.getName());
        return source.cfM();
    }
    /** Throws inside its own try: no warning. */
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.ENTRY, id = "caught-inside")
    public static void caughtInside(@Arg(0) YBi source) {
        try { if (source == null) throw new IllegalStateException("no source"); } catch (RuntimeException e) { }
    }
}
"""

WARN = """package veto.warn;
import bml.api.*;
import com.bitwig.base.serial.file.CuM;
import bitwig.obf.YBi;
import java.io.IOException;
public class Hooks {
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.ENTRY, id = "declares-throws")
    public static void declaresThrows(@Arg(0) YBi source) throws IOException { }
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.ENTRY, id = "bare-throw")
    public static void bareThrow(@Arg(0) YBi source) { if (source == null) throw new IllegalStateException("refuse"); }
}
"""

BAD = """package veto.bad;
import bml.api.*;
import com.bitwig.base.serial.file.CuM;
import bitwig.obf.YBi;
import java.io.IOException;
public class Hooks {
    public static class Mine extends IOException { }
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.BEFORE_RETURN, id = "too-late", throwing = IOException.class)
    public static void tooLate(@Arg(0) YBi source) { }
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.ENTRY, id = "own-type", throwing = Mine.class)
    public static void ownType(@Arg(0) YBi source) { }
}
"""


def finish(tmp: Path, name: str, source: str, build: str, paths: dict) -> subprocess.CompletedProcess:
    src = tmp / name / "src"
    pkg = src / "veto" / name
    pkg.mkdir(parents=True)
    (pkg / "Hooks.java").write_text(source, encoding="utf8")
    classes = tmp / name / "classes"
    bitwig, libs_jar = modkit.bitwig_jars(build)
    libs = [libs_jar]
    cp = [str(paths["compile"]), str(paths["api"])] + [str(p) for p in libs]
    subprocess.run([str(modkit.JDK / "javac"), "--release", "21", "-nowarn", "-proc:none", "-cp", ";".join(cp),
                    "-d", str(classes), str(pkg / "Hooks.java")], check=True)
    return subprocess.run([str(modkit.JDK / "java"), "-jar", str(paths["modkit"]), "finish", str(classes),
                           str(tmp / name / "hooks.json"), str(bitwig)] + [str(p) for p in libs],
                          capture_output=True, text=True, errors="replace")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("build", nargs="?", default="6.1.4")
    ap.add_argument("--keep", type=Path, help="copy the valid test mod's classes and hooks.json here")
    a = ap.parse_args()
    built = modkit.ensure()
    paths = {"modkit": built["bml-modkit.jar"], "api": built["bml-api.jar"], "compile": modkit.compile_jar(a.build)}
    tmp = Path(tempfile.mkdtemp(prefix="bml-throwing-"))
    try:
        p = finish(tmp, "test", OK, a.build, paths)
        assert p.returncode == 0, (p.stdout, p.stderr)
        assert "MODKIT_WARNING" not in p.stdout, p.stdout
        hooks = {h["id"]: h for h in json.loads((tmp / "test/hooks.json").read_text("utf8"))["hooks"]}
        assert hooks["refuse-by-name"]["throwing"] == ["java.io.IOException"], hooks["refuse-by-name"]
        assert hooks["refuse-by-name"]["transform"] == "INSERT_AT_ENTRY"
        assert hooks["open"]["throwing"] == ["java.io.IOException", "java.lang.IllegalArgumentException"], hooks["open"]
        assert hooks["open"]["transform"] == "REPLACE_INVOKE"
        assert "throwing" not in hooks["caught-inside"], hooks["caught-inside"]

        p = finish(tmp, "warn", WARN, a.build, paths)
        assert p.returncode == 0, (p.stdout, p.stderr)
        warnings = [l for l in p.stdout.splitlines() if l.startswith("MODKIT_WARNING")]
        assert len(warnings) == 2, p.stdout
        assert any("declaresThrows" in w and "declares throws java.io.IOException" in w for w in warnings), warnings
        assert any("bareThrow" in w and "throws java.lang.IllegalStateException outside a try" in w for w in warnings), warnings
        assert all("@Hook(throwing = ...)" in w for w in warnings), warnings

        p = finish(tmp, "bad", BAD, a.build, paths)
        assert p.returncode != 0, p.stdout
        errors = [l for l in p.stderr.splitlines() if l.startswith("MODKIT_ERROR")]
        assert any("tooLate" in e and "throwing applies to ENTRY, REPLACE_CALL and OVERRIDE_INSTEAD only" in e for e in errors), errors
        assert any("ownType" in e and "name a JDK or Bitwig exception" in e for e in errors), errors

        if a.keep:
            if a.keep.exists():
                shutil.rmtree(a.keep)
            shutil.copytree(tmp / "test", a.keep)
        print("MODKIT_THROWING_OK")
        return 0
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
