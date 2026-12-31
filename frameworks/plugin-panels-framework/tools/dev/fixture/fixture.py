"""The test-only custom view (never shipped): build it and check custom views offline, with no Bitwig launch.

  python fixture.py --registrar <Nitro Devices helper.jar> --registrar-src <custom-device-registrar folder>
                    --bitwig <bitwig.jar> --bitwig <libs.jar> --api <bml-api.jar> --out <folder>

Writes <out>/fixture.jar (fixture.TestView, the kind panel-items.json declares) and runs FixtureViewCheck on
panel-items.json, printing its last line (FIXTURE_VIEW_OK). Exits 1 on a failure. Bitwig's jars are read only.
"""
import argparse, os, shutil, subprocess, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ap = argparse.ArgumentParser()
ap.add_argument("--registrar", required=True)
ap.add_argument("--registrar-src", required=True)
ap.add_argument("--bitwig", action="append", required=True)
ap.add_argument("--api", required=True)
ap.add_argument("--out", required=True)
a = ap.parse_args()
out = Path(a.out)
classes = out / "classes"
shutil.rmtree(classes, ignore_errors=True)
classes.mkdir(parents=True)
cp = os.pathsep.join([a.registrar] + a.bitwig + [a.api])
src = [str(Path(a.registrar_src) / "tests/WidgetTest.java")] + [str(p) for p in sorted((HERE / "src").rglob("*.java"))]
p = subprocess.run(["javac", "-nowarn", "-proc:none", "-cp", cp, "-d", str(classes)] + src, capture_output=True, text=True)
if p.returncode:
    print(p.stdout + p.stderr); print("FIXTURE_BUILD_FAIL"); sys.exit(1)
jar = out / "fixture.jar"
jar.unlink(missing_ok=True)
subprocess.run(["jar", "cf", str(jar), "-C", str(classes), "fixture"], check=True)
p = subprocess.run(["java", "-cp", os.pathsep.join([str(classes), cp]), "bml.nitro.widget.FixtureViewCheck", str(HERE / "panel-items.json")],
                   capture_output=True, text=True)
print("\n".join(x for x in (p.stderr.strip(), p.stdout.strip()) if x))  # the result line last
sys.exit(p.returncode)
