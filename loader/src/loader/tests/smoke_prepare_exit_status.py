"""loader/prepare-mod.sh exits 0 only when the preparer printed PREPARE_OK, whatever Java's exit status:
Bitwig's own Java on Linux reports 0 even when the preparer exits with 1. A stand-in java prints a
given output and exits with a given status. Needs sh (Git Bash's on Windows); prints SKIP without it."""
import os, shutil, subprocess, sys, tempfile
from pathlib import Path

REL = Path(__file__).resolve().parents[2]
SH = shutil.which('sh') or (r'C:\Program Files\Git\bin\sh.exe' if Path(r'C:\Program Files\Git\bin\sh.exe').is_file() else None)
if not SH:
    print('SKIP: no sh'); sys.exit(0)

base = Path(tempfile.mkdtemp(prefix='bml-prep-exit-'))
try:
    root = base / 'Prepare (exit) test'
    shutil.copytree(REL / 'loader', root / 'loader', ignore=shutil.ignore_patterns('mod-runtime', 'build', 'tests', '__pycache__'))
    fake = base / 'fake java'
    fake.write_text('#!/bin/sh\n'
                    'if [ -n "${FAKE_OUT:-}" ]; then printf \'%s\\n\' "$FAKE_OUT"; fi\n'
                    'if [ -n "${FAKE_ERR:-}" ]; then printf \'%s\\n\' "$FAKE_ERR" >&2; fi\n'
                    'exit "${FAKE_RC:-0}"\n', newline='\n')
    fake.chmod(0o755)
    tmp = base / 'tmp'; tmp.mkdir()

    def sh_path(p):
        # Git Bash's sh takes C:/ paths as they are
        return str(p).replace('\\', '/')

    def run(out='', err='', rc=0):
        env = dict(os.environ, PATCHBAY_JAVA=sh_path(fake), FAKE_OUT=out, FAKE_ERR=err, FAKE_RC=str(rc), TMPDIR=sh_path(tmp))
        r = subprocess.run([SH, sh_path(root / 'loader' / 'prepare-mod.sh'), sh_path(base / 'bin'), sh_path(base / 'mods')],
                           env=env, capture_output=True, text=True, timeout=60)
        return r.returncode, r.stdout, r.stderr

    def check(ok, what):
        if not ok: raise SystemExit('FAIL: ' + what)
        print('PASS:', what)

    rc, o, e = run(err='PREPARE_FAILED: Missing Bitwig JAR', rc=0)
    check(rc == 1 and 'PREPARE_FAILED' in e, f'PREPARE_FAILED with Java exit status 0 exits 1 (got {rc})')
    rc, o, e = run(out='\nPREPARE_OK loader=x mods=1', rc=0)
    check(rc == 0 and 'PREPARE_OK' in o, f'PREPARE_OK exits 0, and the output is still shown (got {rc})')
    rc, o, e = run(err='PREPARE_FAILED: refused', rc=1)
    check(rc == 1, f'Java exit status 1 stays 1 (got {rc})')
    rc, o, e = run(out='PREPARE_OK', rc=2)
    check(rc == 2, f"Java's own failure status is kept, even after PREPARE_OK (got {rc})")
    rc, o, e = run(out='something else', rc=0)
    check(rc == 1, f'no PREPARE_OK at all exits 1 (got {rc})')
    check(not any(tmp.iterdir()), 'no temporary files are left')
    print('PREPARE_EXIT_STATUS_SMOKE_OK')
finally:
    shutil.rmtree(base, ignore_errors=True)
