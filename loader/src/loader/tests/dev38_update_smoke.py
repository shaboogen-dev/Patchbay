"""An in-place update from 0.37.0-dev.38 (the last release named BML) to a new release, run with dev.38's own updater code.

  python dev38_update_smoke.py <dev.38 test install> <new Windows release ZIP> <work folder>

The dev.38 test install comes from `patchbay_build.py suite <build> --loader BML-0.37.0-dev.38-core.zip --mods <a few>`;
the release ZIP from `patchbay_build.py test-release`. Windows only.

Copies the install into <work>/inst, runs dev.38's stage + helper (swap; its reopen through bml-ui.cmd finds nothing,
since releases no longer ship it) from a copy of dev.38's jar, and checks: the swap says updated dev.38 -> new; Patchbay's
files are exactly the new release's list; the old names (bml-control.jar, launch-bitwig.cmd, bml-ui.cmd) are gone;
people's files (config, state, maps, mods that aren't Patchbay's, sessions) are untouched; the window, started with
patchbay.cmd as a person would, runs from the new patchbay.jar with -Dpatchbay.root, and on its start renames config/bml.properties to patchbay.properties;
the command line (patchbay-cli.cmd) then says the new version. Prints DEV38_UPDATE_SMOKE_OK.
"""
import hashlib, json, os, shutil, subprocess, sys, time, zipfile
from pathlib import Path

JDK = Path(r"C:\Program Files\Java\jdk-25.0.4.1\bin")
BITWIG_JAVA = Path(r"C:\Program Files\Bitwig Studio\jre\bin\java.exe")  # what Patchbay's window runs on
HERE = Path(__file__).resolve().parent
failures = 0


def check(ok, what):
    global failures
    print(("ok   " if ok else "FAIL ") + what)
    if not ok:
        failures += 1


def sha(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()


def listed(root):
    out = {}
    for line in (root / "PATCHBAY-FILES.txt").read_text("utf-8").splitlines():
        if line.strip():
            out[line[66:].strip()] = line[:64]
    return out


def processes(needle):
    """(pid, command line) of every process whose command line contains needle (case ignored)."""
    ps = ("Get-CimInstance Win32_Process | Where-Object { $_.CommandLine -ne $null } | "
          "ForEach-Object { [string]$_.ProcessId + '#@#' + $_.CommandLine }")
    out = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", ps], capture_output=True, text=True).stdout
    return [(int(l.split("#@#", 1)[0]), l.split("#@#", 1)[1]) for l in out.splitlines()
            if "#@#" in l and needle.lower() in l.lower()]


def main():
    src, zip_path, work = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    inst = work / "inst"
    if inst.exists():
        shutil.rmtree(inst)
    shutil.copytree(src, inst)
    old_list = listed(inst)
    check("loader/app/bml-control.jar" in old_list and "bml-ui.cmd" in old_list and json.loads(
        (inst / "RELEASE-MANIFEST.json").read_text())["loader_version"] == "0.37.0-dev.38", "the install is dev.38 (bml-control.jar, bml-ui.cmd)")
    # People's files: everything neither version lists (except what the run itself writes).
    with zipfile.ZipFile(zip_path) as z:
        top = z.namelist()[0].split("/")[0]
        new_list = {l[66:].strip(): l[:64] for l in z.read(f"{top}/PATCHBAY-FILES.txt").decode().splitlines() if l.strip()}
        new_version = json.loads(z.read(f"{top}/RELEASE-MANIFEST.json"))["loader_version"]
    updated = f"updated 0.37.0-dev.38 -> {new_version}"
    # an old session, as dev.38 left it
    old_session = inst / "sessions" / "20261201-120000-000"
    old_session.mkdir(parents=True, exist_ok=True)
    (old_session / "bml.log").write_text("2026-12-01T12:00:00Z an old session's log\n", "utf-8")
    people = {p.relative_to(inst).as_posix(): sha(p) for p in inst.rglob("*") if p.is_file()
              and p.relative_to(inst).as_posix() not in old_list and p.relative_to(inst).as_posix() not in new_list
              and p.relative_to(inst).as_posix() != "PATCHBAY-FILES.txt" and not p.relative_to(inst).as_posix().startswith("update/")}
    old_config = (inst / "config" / "bml.properties").read_bytes()
    old_ticks = (inst / "state" / "enabled-mods.properties").read_text("utf-8")

    # dev.38's helper runs from a copy of its jar (as startSwap does), with the driver beside it
    helper = work / "helper-dev38.jar"
    shutil.copy2(inst / "loader" / "app" / "bml-control.jar", helper)
    classes = work / "driver-classes"
    shutil.rmtree(classes, ignore_errors=True)
    subprocess.run([str(JDK / "javac"), "--release", "21", "-cp", str(helper), "-d", str(classes),
                    str(HERE / "Dev38UpdateDriver.java")], check=True)
    before = {pid for pid, _ in processes(str(inst))}
    p = subprocess.run([str(BITWIG_JAVA), "-Djava.awt.headless=true", "-cp", f"{helper};{classes}", "dev.bitwigre.bml.Dev38UpdateDriver",
                        str(inst), str(zip_path)], capture_output=True, text=True)
    print(p.stdout.strip()); print(p.stderr.strip()[-2000:])
    check(p.returncode == 0 and "OUTCOME " + updated in p.stdout, "dev.38's helper: " + updated)

    # dev.38's helper reopens the window through bml-ui.cmd, which the release no longer ships (the update removes it):
    # the person starts patchbay.cmd, as here -> javaw -jar patchbay.jar
    check(not (inst / "bml-ui.cmd").exists() and not (inst / "bml-ui.sh").exists(), "bml-ui.cmd and bml-ui.sh are gone")
    subprocess.Popen(["cmd.exe", "/c", str(inst / "patchbay.cmd")], cwd=inst, stdin=subprocess.DEVNULL,
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    window = []
    for _ in range(60):
        window = [(pid, cl) for pid, cl in processes(str(inst)) if pid not in before and "patchbay.jar" in cl.lower() and "-jar" in cl]
        if window:
            break
        time.sleep(0.5)
    check(bool(window) and "-dpatchbay.root=" in window[0][1].lower() and "javaw" in window[0][1].lower(),
          "the window started with patchbay.cmd runs from the new patchbay.jar with -Dpatchbay.root" + (f": {window[0][1]}" if window else ""))
    # its first start renames the install's bml.properties (a test install keeps its settings in config/)
    for _ in range(40):
        if (inst / "config" / "patchbay.properties").is_file() and not (inst / "config" / "bml.properties").exists():
            break
        time.sleep(0.5)
    time.sleep(3)  # let the window settle before it is closed
    for pid, _ in window:
        subprocess.run(["taskkill", "/PID", str(pid), "/F"], capture_output=True)
    for pid, cl in processes(str(inst)):
        if pid not in before and "patchbay.jar" in cl.lower():
            subprocess.run(["taskkill", "/PID", str(pid), "/F"], capture_output=True)
    check((inst / "config" / "patchbay.properties").is_file() and (inst / "config" / "patchbay.properties").read_bytes() == old_config
          and not (inst / "config" / "bml.properties").exists(), "the new window renamed config/bml.properties to patchbay.properties, content unchanged")

    # Patchbay's files are exactly the new release's
    now = listed(inst)
    check(now == new_list, "the install's PATCHBAY-FILES.txt is the new release's")
    bad = [k for k, v in new_list.items() if not (inst / k).is_file() or sha(inst / k) != v]
    check(not bad, "every file of the new release is in place, byte for byte" + (f" (differs: {bad[:5]})" if bad else ""))
    gone = [k for k in old_list if k not in new_list and (inst / k).exists()]
    check(not gone, "files only dev.38 had are gone" + (f" (left: {gone[:5]})" if gone else ""))
    check(not (inst / "loader/app/bml-control.jar").exists() and not (inst / "launch-bitwig.cmd").exists()
          and (inst / "loader/app/patchbay.jar").is_file() and (inst / "patchbay-launch.cmd").is_file(), "bml-control.jar and launch-bitwig.cmd gone; patchbay.jar and patchbay-launch.cmd in place")
    check("PatchbayCli" in (inst / "patchbay-cli.cmd").read_text() and "-jar" in (inst / "patchbay.cmd").read_text(),
          "patchbay.cmd is the window; patchbay-cli.cmd is the command line")
    # The reopened window writes the tick file when it starts (the frameworks the update brought are new mods to it): the
    # ticks from before must all still be there.
    ticks_before = {l for l in old_ticks.splitlines() if l.startswith("mod.")}
    ticks_now = set((inst / "state" / "enabled-mods.properties").read_text("utf-8").splitlines())
    check(ticks_before <= ticks_now, "the ticks from before the update are kept")
    changed = [k for k, v in people.items() if k not in ("config/bml.properties", "state/enabled-mods.properties")
               and (not (inst / k).is_file() or sha(inst / k) != v)]
    check(not changed, f"people's files untouched ({len(people)}: config, state, maps, mods, sessions)" + (f" (changed: {changed[:5]})" if changed else ""))
    check((old_session / "bml.log").is_file(), "an old session's bml.log is still there")
    log = (inst / "update" / "update.log").read_text("utf-8", "replace")
    check(updated in log and "couldn't open" not in log, "update.log: updated, and no failure to reopen")
    check((inst / "update" / "previous" / "loader" / "app" / "bml-control.jar").is_file(), "update/previous keeps dev.38 (bml-control.jar) for Previous Version")

    # the command line after the update
    p = subprocess.run(["cmd", "/c", str(inst / "patchbay-cli.cmd"), "version", "--json"], capture_output=True, text=True)
    try:
        v = json.loads(p.stdout)
    except ValueError:
        v = {}
    check(p.returncode == 0 and new_version in json.dumps(v), f"patchbay-cli.cmd version: {p.stdout.strip()[:200]}")
    print("DEV38_UPDATE_SMOKE_OK" if failures == 0 else f"DEV38_UPDATE_SMOKE_FAILED {failures}")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
