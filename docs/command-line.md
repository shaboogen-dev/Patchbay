# Patchbay's command line

> This document was initially drafted by an LLM (Claude).

Other tools, such as front ends, can drive Patchbay through its command line instead of reading its files. The command line does what the Patchbay window does, with the window's own code, so the two can't disagree.

## The basics

- **One entry script per install,** in the install folder beside the window's `patchbay.cmd` / `patchbay.sh`: `patchbay-cli.cmd` on Windows, `patchbay-cli.sh` on macOS and Linux (run it with `sh`). It acts on the install it is in. Install paths with spaces work.
- **It runs on Bitwig's own Java,** found as the window's is (`PATCHBAY_JAVA`, the chosen Bitwig, Bitwig in its default place, `JAVA_HOME`, `PATH`). Bitwig 6.2 and later ship a Java without what Patchbay needs, so with those it needs a Java 21 or later of its own (`JAVA_NEEDED` otherwise).
- **Output:** plain text by default, in the console's encoding: the console's code page on Windows (also when PowerShell captures or pipes it), UTF-8 on macOS and Linux. With `--json`, stdout holds one JSON object and nothing else, as UTF-8 on every platform, carrying `"format": 1`. Fields may be added within format 1; none are removed or renamed without a new format number. `version` reports the format, so a tool can tell whether the command line is there.
- **Errors:** one line on stderr. With `--json`, also `{"format": 1, "error": {"code": "...", "message": "..."}}` on stdout. Codes are stable words; messages are for people and may change.
- **Which Bitwig:** the one chosen in Patchbay's Settings, or `--bitwig <path>` on any command (`Bitwig Studio.exe`, `Bitwig Studio.app`, or Linux's `bitwig-studio`). `--bitwig` doesn't change the saved choice.
- **Internal files stay internal:** the tick list, the settings folder's layout and the prepared runtime aren't part of this. Tools use the commands, so these can change without breaking anyone.
- **The window and the command line together:** changes made on the command line show in an open window when it next comes to the front.

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Done. |
| 1 | Refused, with the reason: a mod that isn't installed, isn't available or is needed by a ticked mod, an invalid map ZIP, or an error that blocks Load. |
| 2 | Usage: an unknown command or option, or a missing argument. |
| 3 | Bitwig not found, or not supported by the installed maps (the message says which version and what to do); or no Java that can run Patchbay. |
| 4 | Bitwig is running, for a command that needs it closed (`prepare --check`, `launch`). |
| 5 | Busy: the Patchbay window or another command is preparing mods for this install. Try again. |

## Commands

`--help` lists them.

| Command | What it does | `--json` output |
|---|---|---|
| `version` | Patchbay's version. | `version`, `platform` (`windows`, `macos` or `linux`), `format` |
| `status` | The chosen Bitwig, its version, whether a map supports it, whether a Patchbay-launched Bitwig is running, and whether the Patchbay window is open. | `root`; `bitwig`: `path`, `found`, `version`, `supported`; `map`: null, or `id`, `version`; `session`: null, or `id`, `pid`, `mods[]`, `debug`; `window`: `open`; `preparing` |
| `mods list` | Every installed mod, disabled ones included. | `mods[]` (below); `issues[]`: issues not tied to a mod, such as `BITWIG_UNSUPPORTED`; `load_blocked` |
| `mods tick <id>...` | Ticks mods, as the tick boxes do. Ticking also ticks the mods it needs, and enables a disabled one it needs. | `changed[]`: `id`, `name`, `ticked`, `disabled`; `load_blocked` |
| `mods untick <id>...` | Unticks mods, as the tick boxes do. Unticking a mod a ticked mod needs is allowed, as in the window, and Load is then blocked until it's ticked again or the other is unticked. | as `tick`, plus, when a ticked mod needs one of them, `needed[]`: `id`, `needed_by[]` |
| `mods disable <id>...` | Disable Mod: the mod is hidden in the window's list, never loaded, and its issues don't block Load. A mod a ticked mod needs can't be disabled. | as `tick` |
| `mods enable <id>...` | Enable Mod: the mod comes back ticked, with what it needs, when it can load. | as `tick` |
| `devices folders list` | The folders under **Additional folders to check** in Settings › Device folders (not the three save folders): each folder's full path, and how it is saved when that differs. | `mod` (the framework holding the list), `folders[]`: `path` (the full path), `saved` (the entry as written in the file: absolute, or relative to one of Patchbay's folders as `${settings}/...`, `${components}/...` or `${install}/...`), `state` (`ok`, `missing` or `unreadable`) |
| `devices folders add <folder>...` | Adds folders. A folder inside Patchbay's settings, components or install folder is stored relative to it when the framework reads that form (Framework: Nitro Devices from 1.9.0-dev.14), so the list still works after Patchbay moves; then every entry is written that way. Otherwise folders are stored as absolute paths. A folder that is listed already, in any form, is left as it is. Other keys in the file stay as they are. | as `list` |
| `devices folders remove <folder>...` | Removes folders (also ones that are gone), named by their full path or as saved. | as `list` |
| `maps list` | Installed map packs, and which one the chosen Bitwig uses. | `maps[]`: `id`, `version`, `bitwig`, `platform`, `loads`, `in_use`, `problem` |
| `maps import <zip>` | Import Map: the same checks, and the replaced pack is kept as the backup. | `id`, `version`, `replaced`, `unchanged` |
| `prepare --check` | Prepares the ticked mods for the chosen Bitwig without starting it, and reports whether Load would work. Bitwig must be closed. | `ok`, `mods[]` (the IDs prepared), `errors[]`, `warnings[]` |
| `launch [--debug]` | Load: checks, prepares, starts Bitwig and returns once Bitwig is running. It doesn't wait for Bitwig to close (`status` says whether it still runs). `--debug` is Debug Mode. | `session`: `id`, `pid`, `mods[]`, `debug` |

Changes made by `tick`, `untick`, `disable`, `enable` and the device folder commands work while Bitwig is running and are used from the next Load.

A refusal changes nothing: when one mod in a command can't be changed, none are.

### A mod in `mods list`

`id`, `name`, `version`, `author`, `area`, `description`, `folder`, `ticked`, `disabled`, `favourite`, `available` (false on a Bitwig version the mod isn't made for), `unavailable_reason` (null when available), `loadable`, `requires[]` (`id`, `min_version` or null), `note` (the window's row note, or null), `issues[]`.

Each issue has `code`, `severity` (`blocking`, `warning` or `info`), `message` and `remedy`. A blocking issue on a ticked mod stops Load.

### `prepare --check` and `launch`

Both check first what Load checks: Bitwig and its map (exit 3, `BITWIG_NOT_FOUND` or `BITWIG_UNSUPPORTED`), then every error that blocks Load (exit 1). The error's `code` is the first blocking issue's, and `errors[]` lists them all, as the Errors page does. `prepare --check` changes nothing.

## Error codes

| Code | From |
|---|---|
| `USAGE` | Exit 2. |
| `MOD_NOT_FOUND` | No installed mod has that ID. |
| `MOD_DISABLED` | Ticking a disabled mod: enable it first. |
| `MOD_NOT_AVAILABLE` | Ticking a mod that isn't available on this Bitwig version. |
| `MOD_CANT_LOAD` | Ticking a mod with an error of its own. |
| `MOD_NEEDED` | Disabling a mod a ticked mod needs. |
| `DEVICE_FOLDERS_UNAVAILABLE` | No installed mod keeps a Device Folders list. |
| `DEVICE_FOLDERS_UNREADABLE` | `devices folders list`: the Device Folders file can't be read; it is left as it is. |
| `FOLDER_NOT_FOUND` | Adding a folder that isn't there. |
| `FOLDER_NOT_LISTED` | Removing a folder that isn't listed. |
| `MAP_INVALID` | A map ZIP Import Map refuses. |
| `BITWIG_NOT_FOUND`, `BITWIG_UNSUPPORTED` | Exit 3. |
| `BITWIG_RUNNING` | Exit 4. `prepare --check`: this install's Bitwig is running (another Bitwig doesn't count). `launch`: any Bitwig is running, since Bitwig runs one copy at a time. |
| `BITWIG_REFUSED` | Exit 4. `launch`: another Bitwig Studio started during the launch, and Bitwig brought that one to the front instead. |
| `BUSY` | Exit 5. |
| Any Errors page code | `prepare --check` and `launch` refused by an error that blocks Load, such as `PREREQUISITE_OFF`, `NOT_AVAILABLE_ON_VERSION`, `REGISTRATION_CLASH`, `FRAMEWORK_MEMBER_MISSING`, `DEVICE_FOLDER_MISSING`. |
| `PREPARE_FAILED` | `prepare --check`: the preparer refused; the message is the preparer's. |
| `LAUNCH_FAILED` | `launch`: preparing or starting Bitwig failed; the message says why. |
| `LAUNCH_UNSUPPORTED` | `launch` on a platform Load doesn't support. |
| `INSTALL_BROKEN` | The entry script can't find Patchbay's application in its install. |
| `JAVA_NEEDED` | Exit 3. Bitwig's own Java (Bitwig 6.2 and later) lacks what Patchbay needs, and no other Java 21 or later was found: install one, or set `PATCHBAY_JAVA`. |
| `FAILED` | Exit 1. Anything else that went wrong; the message says what. |

## What it doesn't do

- **Installing and removing mods.** These are file operations. A mod is one folder, `mods/<id>/`, holding the mod's ZIP unpacked ([sdk/mods.md](sdk/mods.md)); deleting the folder removes it. This layout is stable. Patchbay picks up changes the next time it reads the mods folder.
- **Themes and other components.** They are files: Patchbay passes its `components/` folder to the mods, and the choice is made inside Bitwig.
