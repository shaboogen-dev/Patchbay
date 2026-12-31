# Updating Patchbay

> This document was initially drafted by an LLM (Claude).

Patchbay updates itself in place, in the folder it is installed in, so shortcuts to that folder keep working.

## What the update does

1. **Update available** in the sidebar (its tooltip names the version) means GitHub has a newer Patchbay release than the one running. Clicking it shows the version, the size of this platform's download and a link to the release notes.
2. **Download** fetches the release ZIP for this platform (`Patchbay-<version>-<platform>.zip`, or `BML-...` for releases named before the rename) and checks it against the SHA-256 GitHub gives for it. A download that doesn't match is deleted and nothing changes.
3. The ZIP is unpacked into the install's `update/ready.part/`, checked against its own file list (below), and renamed to `update/ready/`. The ZIP is then deleted.
4. Patchbay then asks **Install Now** or **Install Later**. The files are swapped by a helper that runs from a copy of the running control jar (`update/helper-<time>.jar`), so it never runs from a file it replaces. It waits for Patchbay to exit and, if Bitwig is running, for Bitwig to close, then swaps the files.
   - **Install Now** closes Patchbay at once, and the helper opens it again after the swap. If Bitwig is running, Patchbay stays open and says **Update waiting** until Bitwig has closed.
   - **Install Later** keeps `update/ready/`. A short message says Patchbay will install the update when you close it (and once Bitwig has closed, if it is running), and the sidebar says **Update ready** (clicking it still offers Install Now). Closing the window starts the helper, which swaps without opening Patchbay again: the next launch is the new version. A staged update is installed on any close of the window, so if Patchbay crashes or is ended instead, the update stays ready for the next close.

## Patchbay opened while an update waits

Every Patchbay process, the window and the command line, holds a shared lock on `update/install.lock` while it runs, and the helper swaps only while it holds that lock on its own. The helper writes its process id to `update/helper.pid` while it runs.

- A window opened while the helper waits for Bitwig opens the version still in place. The sidebar says **Update waiting**, no second helper is started, and **Restore…** in Settings › Updates is greyed out. The helper swaps once that window and Bitwig have both closed.
- A window or command opened while the helper is swapping waits for the swap to finish (a few seconds), then starts the new version.
- On a file system that can't lock files, the helper goes by Patchbay's process alone.

## Which files are Patchbay's

Each release lists its own files in `PATCHBAY-FILES.txt` at its root, one line per file: the file's SHA-256 in hex, two spaces, and its path relative to the install with `/` separators. The list covers the launchers, `loader/`, `docs/`, `modkit/`, the README and the frameworks in `mods/`. The install keeps the list of the version it holds.

A swap replaces the files on the new list and deletes the files on the old list that the new one doesn't have. It never touches, whatever a list says: `maps/`, `config/`, `state/`, `sessions/`, `components/`, `nitro/`, `update/`, `logs/`, and what Bitwig writes while it runs (`loader/helper-cache/`, `loader/mod-runtime/`, `loader/jvmti/reports/`, `loader/jvmti/active-session.txt`). Mods not on the list stay as they are. A framework that has been updated past the release's version (from a source, say) is left as it is, whichever manifest format it has. Going back to the previous version does replace it.

An install without a list (one unpacked from a release before the list existed) has its files worked out from its code folders (`loader/`, `docs/`, `modkit/`, `map-tools/`), its launchers and notes at the top of the folder, and the folders of the frameworks the new version ships.

## The swap, and when it stops halfway

1. The new list is saved as `update/swap-files.txt`, and the marker `update/swap.properties` (from, to, source) is written.
2. Every file the swap will replace or delete is copied to `update/backup.part/`. Its own `PATCHBAY-FILES.txt` is written last, which marks the backup complete.
3. Each new file is copied beside its place and moved over it, the control jar last, so the install always starts one version or the other. Files the new version doesn't have are deleted.
4. The backup becomes `update/previous/`, `update/ready/` is deleted, and the marker is removed.

If a file can't be replaced, the backup is put back at once. If the swap stops dead (the computer switches off), the marker is still there the next time Patchbay starts, from the window or the command line. Patchbay then finishes the swap from `update/ready/` when that is still whole; otherwise it puts the backup back. It says which. `update/update.log` records each swap.

## Going back

`update/previous/` holds the version before the last update. **Settings → Updates → Restore Patchbay <version> → Restore…** (shown whenever a previous version is kept) swaps it back in the same way and opens Patchbay again. The version it leaves becomes the previous one.

## The settings folder

Patchbay keeps your settings in a folder of its own (`%LOCALAPPDATA%\Patchbay`, `~/Library/Application Support/Patchbay`, `$XDG_CONFIG_HOME/patchbay` or `~/.config/patchbay`). Versions before 0.37 used the same places named `BML` (`bml` on Linux). Each time Patchbay starts, it makes sure only one copy exists:

- Only the old folder exists: it is renamed to the new name, everything in it included (`mods/`, `traces/` and the rest).
- It can't be renamed (another drive, a file in use, permissions): it is copied into a temporary folder beside the new one, every file is checked against the original, the copy is renamed into place, and the old folder is deleted. If the copy fails or doesn't match, the temporary folder is removed and Patchbay goes on using the old folder.
- Both exist: the new one is the one in use and is kept; the old one is deleted.
- After a move or copy, and when both folders existed, paths into the old folder that mods saved in their settings (Device Folders, panel choices, layouts) are changed to the new one. Only text files are changed (`.json`, `.properties`, `.txt`; not `traces/`), and only where the old folder begins a path: written plainly, with backslashes doubled (JSON, properties), with forward slashes, or as Java's properties writer writes it (`C\:\\...`); case is ignored on Windows. Everything else in a file stays byte for byte.
- A delete that fails is tried again the next time Patchbay starts.

Each step is logged, with what was deleted and each file whose paths were changed, in `settings-move.log` in the new folder. A test install (`config/portable`) keeps its settings in its own folder and is never part of this.

## File names from before 1.0

Patchbay was called BML before 1.0, and its files carried that name:

| Before 1.0 | Now |
|---|---|
| `bml-ui.cmd`, `bml-ui.sh` (the window) | `patchbay.cmd`, `patchbay.sh` |
| `BML.command` (macOS, double-click in Finder) | `Patchbay.command` |
| `patchbay.cmd`, `patchbay.sh` (the command line) | `patchbay-cli.cmd`, `patchbay-cli.sh` |
| `launch-bitwig.cmd`, `launch-bitwig.sh` | `patchbay-launch.cmd`, `patchbay-launch.sh` |
| `loader/app/bml-control.jar` | `loader/app/patchbay.jar` |
| `bml-api.jar`, `bml-modkit.jar` | `patchbay-api.jar`, `patchbay-modkit.jar` |
| `bml.properties` (settings) | `patchbay.properties` |
| `sessions/<id>/bml.log` | `sessions/<id>/patchbay.log` |
| `BML_JAVA`, `BML_PREPARE_THREADS` | `PATCHBAY_JAVA`, `PATCHBAY_PREPARE_THREADS` |

- `bml-ui.cmd` and `bml-ui.sh` are no longer shipped, and an update removes them: start Patchbay with `patchbay.cmd` or `patchbay.sh`, and point shortcuts there. After an update from a version before 1.0, Patchbay doesn't open again by itself: start it with `patchbay.cmd` or `patchbay.sh`. `BML.command` is no longer shipped either: double-click `Patchbay.command`. `patchbay.cmd` and `patchbay.sh` now open the window; the command line is `patchbay-cli` ([command-line.md](command-line.md)).
- `bml.properties` is renamed to `patchbay.properties` when Patchbay starts.
- Older sessions keep their `bml.log`, and the Sessions page still shows it.
- `bml-api.jar` and `bml-modkit.jar` are still shipped, as copies of `patchbay-api.jar` and `patchbay-modkit.jar`, so existing build scripts keep working.
- `BML_JAVA` and `BML_PREPARE_THREADS` are still read.
