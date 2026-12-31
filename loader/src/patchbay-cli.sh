#!/usr/bin/env sh
# Patchbay's command line, for this install: sh patchbay.sh <command> [options]. sh patchbay.sh --help lists the commands.
# Exit codes: 0 done, 1 refused, 2 usage, 3 Bitwig not found or not supported, 4 Bitwig is running, 5 busy.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
. "$ROOT/loader/platform.sh"
# Anything but the command's own output goes to stderr.
patchbay_unquarantine "$ROOT" >&2

json_error() {
  for _pb_a in "$@"; do
    if [ "$_pb_a" = --json ]; then printf '{"format": 1, "error": {"code": "%s", "message": "%s"}}\n' "$PB_CODE" "$PB_MESSAGE"; return 0; fi
  done
  return 0
}

APP="$ROOT/loader/app/patchbay.jar"
if [ ! -f "$APP" ]; then
  PB_CODE=INSTALL_BROKEN PB_MESSAGE="Patchbay's application is missing from this install: loader/app/patchbay.jar."
  json_error "$@"
  echo "Patchbay: Patchbay's application is missing from this install: $APP" >&2
  exit 1
fi
# The command line runs on Bitwig's own Java unless PATCHBAY_JAVA says otherwise; see patchbay_find_java in loader/platform.sh for the order.
JAVA=$(patchbay_find_java "$ROOT" || true)
if [ -z "$JAVA" ] && patchbay_no_desktop "$ROOT"; then
  PB_CODE=JAVA_NEEDED PB_MESSAGE="$PATCHBAY_NO_DESKTOP_MESSAGE"
  json_error "$@"
  echo "Patchbay: $PB_MESSAGE" >&2
  exit 3
fi
if [ -z "$JAVA" ]; then
  PB_CODE=BITWIG_NOT_FOUND PB_MESSAGE="No Java to run Patchbay was found. Install Bitwig Studio: Patchbay runs on its Java. Or set PATCHBAY_JAVA or JAVA_HOME to a Java 21 or later."
  json_error "$@"
  echo "Patchbay: $PB_MESSAGE" >&2
  exit 3
fi
# Plain text is UTF-8, as macOS and Linux terminals expect.
exec "$JAVA" -Djava.awt.headless=true -Dpatchbay.root="$ROOT" -Dpatchbay.text.encoding=UTF-8 -cp "$APP" patchbay.loader.PatchbayCli "$@"
