#!/usr/bin/env sh
set -eu
HERE=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
ROOT=$(CDPATH= cd -- "$HERE/.." && pwd)
BUILD=$(mktemp -d)
trap 'rm -rf "$BUILD"' EXIT
javac --release 21 -cp "$ROOT/app/patchbay.jar" -d "$BUILD" "$HERE/StudioCompanionInventorySmoke.java"
java -cp "$BUILD:$ROOT/app/patchbay.jar" patchbay.loader.StudioCompanionInventorySmoke
