# Patchbay's Java application

`patchbay.jar` holds Patchbay's window, its command line and its preparer. It uses the standard Java APIs only.

| Part | Main classes |
|---|---|
| The window | `BmlControlApp` (the jar's main class), `PatchbayWindow`, `AppText` (its texts), `PatchbayStyle`, `SettingsRows`, `ReaderPanel` |
| The command line | `PatchbayCli` |
| What both share | `ModsState` (the mods, the ticks, what blocks Load), `BmlService` (preparing, launching, sessions), `MapPacks`, `MapPackImporter`, `DeviceFoldersTool` |
| The preparer | `JavaPreparer`: resolves the Bitwig build and each mod's targets, binds resources, translates and composes the helper jars, plans and runs the transforms, and verifies the patched classes |
| Library pages and updates | `Sources`, `Devices`, `Themes`, `GitHub`, `ModInstaller`, `PatchbayReleases`, `PatchbayUpdate` |
| Platforms | `PlatformOps` and its implementations |

The tools that rewrite classes (`../tools/src`) are separate jars, and replacing Bitwig's classes as it starts is the work of the native JVMTI agent (`../jvmti`).

What the window does is described in the loader's README (`loader/README.md` in the repository) and in [the guides](https://github.com/shaboogen-dev/Patchbay/tree/main/docs); the command line in `docs/command-line.md`.

## Tracing

Tracing is opt-in, with **Debug Mode** in the window's footer or `launch --debug`. It is off each time Patchbay opens.

Every launch with mods starts the JVMTI agent, because replacing classes and adding the helper jar need it while Bitwig starts. Without Debug Mode the agent only does that: it makes no trace report, installs no trace targets, and doesn't ask for breakpoints or method-exit events. With Debug Mode, the agent writes the session's trace report, and the preparer and the launcher log more.

## Sessions

Each launch has a folder in `sessions/` with its log, its details (`session.json`) and, with Debug Mode, its traces. `state/current-session.properties` records the Bitwig that Patchbay started last, by its process ID and the time the process started, so the window and the command line know whether it still runs. A session is packed as a ZIP only when **ZIP Session** is chosen.

## Platform boundary

`PlatformOps` contains host-specific behaviour: Bitwig process discovery and a normal main-window close request. `WindowsPlatformOps` closes the main window through PowerShell; `LinuxPlatformOps` finds the JVM running `com.bitwig.flt.app.BitwigStudioMain` and sends its X11 windows WM_DELETE_WINDOW (`X11WindowClose`, which speaks the X11 protocol itself; `java -cp patchbay.jar patchbay.loader.X11WindowClose --list` shows the windows it sees). `MacPlatformOps` tracks the child that Bitwig's executable starts as `BitwigStudio --launch` (the JVM runs inside it) and asks Bitwig to quit as Cmd+Q does, with the standard quit Apple event (`osascript`; the first time, macOS asks whether Terminal may control Bitwig Studio). Almost everything else uses standard Java APIs; the exceptions are `DarkTitleBar` and `WindowsFileDialog`, which call Windows itself.

## Build

`python loader/build.py`, from the repository's root, builds the whole loader, this jar included. It compiles for Java 21, except the two classes that call Windows, which are compiled for Java 22.
