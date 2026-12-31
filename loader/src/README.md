# Patchbay core

This is Patchbay without maps, mods or frameworks: the window and the command line, the preparer, the JVMTI agents, the manifest schemas and formats, and the map tools. The Patchbay downloads for Windows, macOS and Linux are built from it.

| Path | What |
|---|---|
| `patchbay.cmd`, `patchbay.sh`, `Patchbay.command` | Open the Patchbay window (Windows, Linux, macOS). |
| `patchbay-cli.cmd`, `patchbay-cli.sh` | The command line. |
| `patchbay-launch.cmd`, `patchbay-launch.sh` | Prepare the ticked mods and start Bitwig, without the window. |
| `loader/` | The app, the agents, the schemas and the manifest formats (`MANIFEST-FORMAT.md`, `MANIFEST-V3.md`). |
| `map-tools/` | Manage map packs from a command line. |

Patchbay runs on the installed Bitwig Studio's own Java, or on a Java 21 or later when that one can't show its window. Mods go in `mods/` and maps in `maps/`; the window's Mods and Maps pages put them there. None of Bitwig's files are included or changed.
