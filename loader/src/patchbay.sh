#!/usr/bin/env sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
. "$ROOT/loader/platform.sh"
patchbay_unquarantine "$ROOT"
APP="$ROOT/loader/app/patchbay.jar"
if [ ! -f "$APP" ]; then
  echo "ERROR: Patchbay control application not found: $APP" >&2
  exit 2
fi
# The window runs on Bitwig's own Java (21 modules, Swing among them) unless PATCHBAY_JAVA says otherwise;
# see patchbay_find_java in loader/platform.sh for the order.
JAVA=$(patchbay_find_java "$ROOT" || true)
if [ -z "$JAVA" ] && patchbay_no_desktop "$ROOT"; then
  echo "ERROR: $PATCHBAY_NO_DESKTOP_MESSAGE" >&2
  exit 3
fi
if [ -z "$JAVA" ]; then
  echo "ERROR: No Java to run Patchbay was found. Install Bitwig Studio (Patchbay runs on its Java), or set PATCHBAY_JAVA or JAVA_HOME to a Java 21 or later." >&2
  exit 3
fi
if [ "$PATCHBAY_OS" = Darwin ]; then
  exec "$JAVA" -Xdock:name=Patchbay --enable-native-access=ALL-UNNAMED -Dpatchbay.root="$ROOT" -jar "$APP"
fi
exec "$JAVA" --enable-native-access=ALL-UNNAMED -Dpatchbay.root="$ROOT" -jar "$APP"
