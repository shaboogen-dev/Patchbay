#!/bin/bash
# macOS: double-click this file in Finder to start Patchbay. It runs patchbay.sh beside it, as the
# Terminal line  sh <this folder>/patchbay.sh  does. Terminal starts it in another folder, so it
# finds its own folder first.
HERE=$(cd -- "$(dirname -- "$0")" && pwd) || exit 1
exec /bin/sh "$HERE/patchbay.sh" "$@"
