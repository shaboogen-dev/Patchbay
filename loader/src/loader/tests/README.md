# The window

`PatchbayScreenshot.java` renders each page of the Patchbay window to PNG (Mods, Maps, Errors,
Sessions, Settings, a selection bar, the README reader) without starting Bitwig. Compile it against
a built `patchbay.jar` and run it with the install to show:

```
javac -cp patchbay.jar -d tests-classes loader/tests/PatchbayScreenshot.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.PatchbayScreenshot <install> <out folder> [width height]
```

A folder without `loader/app/patchbay.jar` keeps its settings in its own `config/` and `state/`,
so pointing it at a scratch copy of `mods/`, `maps/` and `components/` touches nothing of the
user's. `java -jar patchbay.jar --self-test` checks the window's data side (ticks, sessions,
manifests, tools, settings folder, components).

`PatchbayDisabledSmoke.java` drives Disable Mod, the Show dropdown's Disabled choice and Enable Mod through the window's
own code over a test install (one with `config/portable`), and checks that a ticked mod's
prerequisite can't be disabled and that ticking a mod enables its disabled prerequisite again. It also
checks that Framework: Nitro Devices' bar and right-click menu are every mod's (Device Folders… is on
Devices › Installed). It
adds a mod with an error for the run and removes it after; prints `DISABLE_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/PatchbayDisabledSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.PatchbayDisabledSmoke <test install> [png folder]
```

`AcknowledgementsSmoke.java` checks Settings > About > Acknowledgements… over a test install: the reader shows
`ACKNOWLEDGEMENTS.md` as written, from its top and without its title line, and scrolls to its end; a file that isn't
UTF-8 or is missing is said in words. It puts the file back; prints `ACKNOWLEDGEMENTS_SMOKE_OK`:

```
javac -encoding UTF-8 -cp patchbay.jar -d tests-classes loader/tests/AcknowledgementsSmoke.java loader/tests/PatchbayScreenshot.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.AcknowledgementsSmoke <test install> [png folder]
```

`SkinsSmoke.java` checks Settings > Look over a test install: it writes a probe skin with a different colour for
every key and checks that no Original colour is left on any page, switches live to Original, Light and Match my
Bitwig theme (checking that the Look menu is greyed out meanwhile) and back and compares with the first render, and checks the Match theme mapping with a temporary
theme. It restores the look and the Themes settings; prints `SKINS_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/SkinsSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.SkinsSmoke <test install> [png folder]
```

`FolderTargetsSmoke.java` checks Device Folders' save folders (0.37.0-dev.51) in a scratch install with Framework: Nitro
Devices' manifest: one folder per kind (device, module, modulator) kept as `"save_to"`, apart from the folder list
(choosing one adds nothing to the list; adding or removing a listed folder leaves them alone), portable where it can be,
and back to the framework's own `generated/<kind>s` when cleared; prints `FOLDER_TARGETS_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/FolderTargetsSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.FolderTargetsSmoke frameworks/custom-device-registrar/mod.json
```

`PathsSmoke.java` checks that the mod API's `bml.api.Paths` and the loader's `PortablePaths` (Device folders) agree:
the same saved form (`${settings}/...`, `${components}/...`, `${install}/...` or absolute) for each path, the same full
path for each saved form (old absolute and plain relative entries included), and null for what can't be used; prints
`PATHS_SMOKE_OK`:

```
javac -cp "patchbay.jar;patchbay-api.jar" -d tests-classes loader/tests/PathsSmoke.java
java -cp "patchbay.jar;patchbay-api.jar;tests-classes" patchbay.loader.PathsSmoke
```

`SourcesSmoke.java` checks Mods › Available without GitHub: a stand-in for GitHub's API on 127.0.0.1 (jdk.httpserver) serves
a source's releases. It checks Add Source's parsing and public check, which ZIPs are listed (an "all mods" ZIP, a
non-ZIP and a pre-release left out, a checksum mismatch refused and not fetched again), the statuses and install
plans, an install with its origin, ETags (an unchanged release is a 304, nothing downloaded twice), updates only
from the mod's own source, pre-releases, Track Updates From… and Remove Mod (settings kept), then renders Mods › Available
and Settings › Sources (Sources… on Available).
The mods are made from a real mod ZIP and removed after; prints `SOURCES_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/SourcesSmoke.java loader/tests/PatchbayScreenshot.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.SourcesSmoke <test install> <a mod ZIP> [png folder]
```

`DevicesSmoke.java` checks Devices without GitHub, in a folder of its own: the header reader (a device file's meta
block, a file that isn't one, an encrypted file named after its file, and optionally a folder of real files), a source's
release (a loose device file, a ZIP of devices read in parts and never whole, a mod's ZIP left out, patchbay-devices.json),
install with its record, an update when a reused tag's file changes, Device Folders order (the first copy used),
Remove, Install from Link (a file, a ZIP; a mod's ZIP and other files refused; a new link replaces the device),
Install from File (a device file on this computer) and a server that sends whole files only; prints `DEVICES_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/DevicesSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.DevicesSmoke [a folder of device files]
```

`DeviceInstallFoldersSmoke.java` checks where installed devices go in throwaway installs: a ZIP of all three
kinds, chosen and default folders, all kinds in one folder, the same file name from two sources, changed and foreign files,
a chosen folder that isn't there, moving, declining, a move stopped part-way, links and junctions, devices installed in the
settings folder's `devices/`, and the folder used before (still checked, no stray entry); prints `DEVICE_INSTALL_FOLDERS_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/DevicesSmoke.java loader/tests/DeviceInstallFoldersSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.DeviceInstallFoldersSmoke
```

`ThemesSmoke.java` checks Library › Themes, Fonts and Icons without GitHub, in a folder of its own: the `.bte` check
(colours, comments and the Gradient flag only), a ZIP sorted as Framework: Themes reads folders (a theme with overlays,
a font set, an icon set, a loose `.bte`, a theme `mod.json`, loose font files under `static/` with their licence, a
mod's ZIP left out), font files sorted into Bitwig's families (Adobe's `It` names too), a source's release read in
parts (a ZIP, a loose `.bte`, loose fonts, `patchbay-themes.json`), install and update (loose fonts keep the families
chosen), the framework's saved theme folders and their order, the user's own copy never replaced, Install from File
and Link with their refusals (a broken `.bte`, an empty ZIP, a mod's ZIP, a broken font) and Remove; prints
`THEMES_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/ThemesSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.ThemesSmoke
```

`MapsReleaseSmoke.java` checks Patchbay's own releases without GitHub: a stand-in serves a newer release, a
pre-release and the `maps` release. It checks which release counts as newer, the sidebar's version and Update
available line, and the Maps page's states: the installed Bitwig needs its map (Get Map; a download not matching
GitHub's checksum is refused), no map published, and supported after Get Map; then Debug Mode's list of the
release's maps, and another version's installed map under Other maps installed. It takes the installed Bitwig's
real map ZIP and another version's; the install's own map is moved aside for the run and put back; prints
`MAPS_RELEASE_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/MapsReleaseSmoke.java loader/tests/SourcesSmoke.java loader/tests/PatchbayScreenshot.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.MapsReleaseSmoke <test install> <map ZIP> <other map ZIP> [png folder]
```

`PatchbayUpdateSmoke.java` checks Patchbay's update in place on synthetic installs in a temporary folder: an
update and Restore previous version; a swap stopped halfway, finished from the update and put back when the
update is damaged, and stopped before its first file; an install without `PATCHBAY-FILES.txt`; a framework
updated past the release's; a file the update ships that the install had but didn't list; a file that can't be
replaced (put back at once); Bitwig running (the swap waits); and downloads that don't match their own list or
GitHub's checksum. People's files (other mods, maps, settings, sessions, what Bitwig writes) must come through
every case. With a folder it also renders the update dialogs; prints `PATCHBAY_UPDATE_SMOKE_OK`:

```
javac -cp patchbay.jar -d tests-classes loader/tests/PatchbayUpdateSmoke.java
java -cp "patchbay.jar;tests-classes" patchbay.loader.PatchbayUpdateSmoke [png folder]
```

`dev38_update_smoke.py` checks an update in place from 0.37.0-dev.38, the last release named BML, with dev.38's
own updater code (`Dev38UpdateDriver.java`, compiled against and run from a copy of its `bml-control.jar`). On a
copy of a dev.38 test install it stages the new release and swaps; dev.38 reopens the window through `bml-ui.cmd`,
which releases no longer ship, so the test starts `patchbay.cmd` as a person would. It checks that the install's files are exactly the new release's, that the old names are
gone, that people's files and an old session's `bml.log` are untouched, that the window starts from `patchbay.jar`
and renames `config/bml.properties` to `patchbay.properties`, and that `patchbay-cli.cmd version` reports the new
version. Windows only; prints `DEV38_UPDATE_SMOKE_OK`:

```
python tools/patchbay_build.py suite 6.1.10 --out <dev.38 install> --loader loader/releases/BML-0.37.0-dev.38-core.zip --mods <a few>
python tools/patchbay_build.py test-release --loader loader/releases/Patchbay-<version>-core.zip --out <release folder>
python loader/src/loader/tests/dev38_update_smoke.py <dev.38 install> <release folder>/Patchbay-<version>-windows.zip <work folder>
```

---

# Preparer and tool smoke tests

The `smoke_*.py` scripts run from a release folder (or an unpacked core ZIP) without an installed Bitwig
Studio: they test that release's `loader/app/patchbay.jar` and `loader/tools/*.jar` on synthetic classes
built in temporary folders. Nothing proprietary is created, and no installation is modified.

A test that runs the preparer does it on a temporary install with `config/portable`, so it keeps its
settings in its own folders and never touches the per-user one (`%LOCALAPPDATA%\Patchbay`,
`~/Library/Application Support/Patchbay`, `~/.config/patchbay`). That install's build table and remap
(`loader/compatibility/builds.json`, `remap/*.tsv.gz`, laid out as in a map pack) are synthetic too;
`smoke_java_preparer.py` holds the shared fixture (`install`, `bitwig`, `builds`, `remap`).

Each script exits 0 when it passes. Run them with JDK 21+ (`javac`, `jar`, `java`, `javap` on `PATH`)
and Python 3, from anywhere:

```
python3 loader/tests/smoke_java_preparer.py
python3 loader/tests/smoke_add_field.py
```

The tests that run the preparer copy the JDK that `java` on `PATH` belongs to as the stand-in Bitwig's `jre/`, so
put the JDK's own `bin` first on `PATH` (on Windows, not Oracle's `javapath` shortcut folder).

`smoke_windows_launcher_wait.py` also runs the launcher's PowerShell wait on Windows.

`smoke_framework_calls.py` checks, through the command line on a synthetic install, that a ticked mod calling a
method, field or class its framework no longer has is a blocking `FRAMEWORK_MEMBER_MISSING` entry (inherited and kept
members are not), that unticking clears it, and that a newly found mod that can load starts ticked.

`smoke_for_versions.py` tests `bitwig_versions` (`@ForVersions`): on a synthetic Bitwig 6.0, hooks for 6.1 and later
are left out (`HOOK_SKIPPED_FOR_VERSION` in the output and the transform report, `SKIPPED_FOR_VERSION` in
`target-resolution.tsv`), their `uses.tsv` rows marked `from=6.1` aren't needed, and the rest of the mod runs; on
6.1.10 they apply and the 6.0 alternative is left out. A hook or row that should apply but can't be translated still
makes the mod unavailable, and malformed ranges are refused.

`smoke_wrap_array_return.py` tests `WRAP_OBJECT_RETURN` on methods returning `double[]` and `String[][]`, at the
final return and at every return, under `-Xverify:all`, and through the preparer with the hook guard: a throwing
hook gives Bitwig's own array back, logged once. A primitive return is still refused.

`smoke_lambda_interface_remap.py` tests lambdas and method references on a renamed interface method: the helper
remapper translates the name in each `invokedynamic` to `LambdaMetafactory` (metafactory and altMetafactory, with a
marker interface, bridges for a generic parent and a Serializable lambda, which also warns), including a method
declared on a parent interface and a mod interface extending the renamed one. The target classes are compiled alone
and every call runs under `-Xverify:all`; the untranslated helper still runs on the source classes.

`smoke_command_line.py` runs every command of Patchbay's command line through the release's `patchbay-cli.cmd`
(Windows) or `patchbay-cli.sh` (`CLI_SMOKE_SH=1` runs `patchbay-cli.sh` on Windows too, with Git Bash's `sh`), on a
temporary install whose path has spaces and brackets, with a stand-in Bitwig, a synthetic map pack and synthetic
mods: the JSON of each command, the exit codes 0-5, refusals that change nothing, a blocking error refusing
`prepare --check` and `launch`, `prepare --check` through the preparer, and plain text in the console's code page.
Its helper `CliSmokeHelper.java` (compiled against the release's jar) holds Patchbay's install locks and records a
running session. `launch` is checked only where it refuses
before anything starts; nothing starts Bitwig.

`smoke_dead_bitwig.py` (Windows) checks that a Bitwig that was forced to quit but is still in Windows' process list, with
no threads, doesn't stop a new launch (by the session Patchbay recorded, by `active-session.txt`, and in
`patchbay-agent.cmd`), and that a running one does, also when it hangs or has only just started. A copy of `PING.EXE`
stands in for Bitwig, which never starts; its helper is `DeadBitwigDriver.java`.

`smoke_prepare_exit_status.py` runs `loader/prepare-mod.sh` with a stand-in `java` (`PATCHBAY_JAVA`) and checks that it
exits 0 only when `PREPARE_OK` was printed, whatever Java's exit status (Bitwig's own Java on Linux reports 0 even
when the preparer exits with 1), keeps Java's own failure status, and leaves no temporary files. It needs `sh`
(Git Bash's on Windows) and prints `SKIP` without it.

These tests don't prove Windows runtime behaviour, native agent integration or cross-version compatibility
with a real Bitwig. Synthetic patched-class execution isn't a Bitwig runtime acceptance.
