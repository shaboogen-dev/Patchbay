#!/usr/bin/env sh
set -eu
HERE=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
. "$HERE/platform.sh"
# The Java the window runs on (it passes it as PATCHBAY_JAVA), else the order in patchbay_find_java: the runtime
# of the Bitwig being prepared for ($1, its bin folder; Contents/Java on macOS) first.
JAVA=$(patchbay_find_java "$(dirname -- "$HERE")" "${1:-}" || true)
if [ -z "${JAVA:-}" ]; then echo 'Java 21+ not found: install Bitwig Studio, or set PATCHBAY_JAVA or JAVA_HOME' >&2; exit 3; fi
if [ "$#" -ge 2 ]; then set -- --bitwig-bin "$1" --mods-root "$2"
elif [ "$#" -eq 1 ]; then set -- --bitwig-bin "$1"
fi
# Bitwig's own Java on Linux reports exit status 0 even when the preparer exits with 1, so its status
# alone can't be trusted: preparing worked only when it printed PREPARE_OK. Its output is shown as it
# comes, and a copy of stdout (where PREPARE_OK goes) is kept to check.
OUT=$(mktemp "${TMPDIR:-/tmp}/patchbay-prepare.XXXXXX")
trap 'rm -f "$OUT" "$OUT.rc"' EXIT
{ "$JAVA" -cp "$HERE/app/patchbay.jar" patchbay.loader.JavaPreparer --loader-root "$HERE" "$@" && rc=0 || rc=$?; echo "$rc" > "$OUT.rc"; } | tee "$OUT"
rc=$(cat "$OUT.rc" 2>/dev/null || echo 1)
if [ "$rc" -ne 0 ]; then exit "$rc"; fi
if grep -q '^PREPARE_OK' "$OUT"; then exit 0; fi
exit 1
