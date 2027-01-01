# Changelog

Patchbay was called BML before 1.0; old file names are listed in [Updating](docs/updating.md#file-names-from-before-10).

Changes to Patchbay Mod Loader, newest first. Mods have their own notes on the [Mods releases page](https://github.com/shaboogen-dev/Mods/releases). Versions before 0.36.0-dev.13 were test builds; their notes are on the [releases page](https://github.com/shaboogen-dev/Patchbay/releases).

## 1.0.1 (1 Jan 2027)

### Added

- **Framework: Shell** 1.0.1: an item on a shell can be shown, or usable, only while the plug-in's parameters are at certain values, such as a note value knob that shows while the delay syncs. Hidden, it leaves its place empty and nothing else moves; not usable, it is greyed out and still shows its value ([Conditions](frameworks/plugin-panels-framework/README.md)). Designer: Shell 1.0.1 sets them, and needs this version.

### Fixed

- **macOS:** Cmd+C, Cmd+X, Cmd+V and Cmd+A work in Patchbay's text fields and lists; only Ctrl did. Option and Cmd with the arrow keys move by word and by line, as elsewhere on a Mac.

## 1.0.0 (31 Dec 2026)

Everything since 0.36.0-dev.32, and the changes of 0.36.0-dev.20 to dev.31 that had no notes of their own.

### Added

- **Getting mods inside Patchbay:** **Mods › Available** lists the mods your sources publish and installs them with what they need. A source is a public GitHub repository with releases; [Mods](https://github.com/shaboogen-dev/Mods) is built in, and **Settings › Sources** adds others. Updates wait on **Mods › Installed**, with **Update** and **Update All**. Every download is checked against GitHub's checksum. Nothing is installed without your click ([Getting mods](docs/get-mods.md)).
- **Devices, Themes, Fonts and Icons** have pages of their own, each with what is installed and what your sources offer ([Devices](docs/devices.md), [Themes, fonts and icons](docs/themes.md)).
- **Install from Link…** beside **Install from File…** (which was Add Mod…), on every one of these pages, and **Remove Mod…** in a mod's right-click menu.
- **Maps come from GitHub:** the Maps page says whether your Bitwig version has its map, and **Get Map** or **Update Map** downloads it. Maps are no longer in Patchbay's download.
- **Patchbay updates itself:** **Update available** in the sidebar downloads the new version and installs it now or when you close Patchbay, in the same folder. **Settings › Updates** can go back to the version before ([Updating Patchbay](docs/updating.md)).
- **Framework: Shell** ships with Patchbay: it draws shells for plug-ins from Bitwig's own controls. That makes eleven frameworks.
- **Skins:** the window's colours can be changed, or follow your Bitwig theme, in **Settings › Appearance** ([Skins](docs/skins.md)).
- **Favourites:** a star in front of each mod, and **Favourites** in **Show**.
- **Folders for devices:** **Settings › Device folders** has a folder each for devices, modules and modulators, whether you install them with Patchbay or make them with mods, and the other folders to look in. When you choose another folder, Patchbay offers to move what it installed, and everything in the old one still loads ([Devices](docs/devices.md#settings--device-folders)).
- **How Bitwig closed:** each session's log says whether Bitwig closed normally or crashed.
- **Acknowledgements:** **Settings › About › Acknowledgements…** shows who helped make Patchbay. The text is `ACKNOWLEDGEMENTS.md` in Patchbay's folder.
- **A command line** for tools that drive Patchbay: listing, ticking and disabling mods, device folders, maps, checking and launching, with JSON output ([The command line](docs/command-line.md)).

### Changed

- **The name:** BML is now Patchbay everywhere. The window is `patchbay.cmd`, `patchbay.sh` or `Patchbay.command`; `bml-ui.cmd`, `bml-ui.sh` and `BML.command` are gone, so point shortcuts at the new files. The settings folder is renamed from `BML` to `Patchbay` with everything in it. Old and new names: [Updating Patchbay](docs/updating.md#file-names-from-before-10).
- **A mod's error stays out of Bitwig:** when a mod's hook fails, Bitwig carries on as without that hook wherever it can, and the error is in the log with the mod's name.
- **Later Loads are faster on Bitwig versions a mod wasn't written for:** its translation is kept until something it depends on changes.
- **Load says what is wrong before it starts:** a Bitwig version without a map, a modified `bitwig.jar`, a mod that calls something its framework no longer has, or another Bitwig already running is named in words.
- A mod installed for the first time starts ticked when it can load, with what it needs. A tick box in the list's header ticks or unticks every mod.
- Panels and themes are no longer chosen in Patchbay: the frameworks that use them have their choices in Bitwig's settings.
- On Windows, choosing a file or folder uses the system's current dialog.
- Settings that point into Patchbay's own folders keep working when Patchbay is moved.
- Bitwig's crash reports name Patchbay, its map and the mods that were loaded.
- With Bitwig 6.2, whose Java lacks what the window needs, Patchbay says that it needs a Java 21 or later of its own.
- Mods that reference Bitwig's licensing or activation code are refused. No setting turns this off.
- Replacing a framework that ships with Patchbay by hand asks first.

### Fixed

- **Windows:** after Bitwig was forced to quit, Patchbay could refuse to start it again ("already running") while Windows still listed the ended process. Such a process no longer counts.
- A mod whose code hands Bitwig a lambda or method reference could end Bitwig with an `AbstractMethodError` on a version it wasn't written for. Its name is now translated too.
- **Delete Patchbay's settings** now says that devices installed with Patchbay, and devices that mods saved in its settings folder, are deleted too.

### For modders

- **Hooks for some Bitwig versions:** `@ForVersions` (`"bitwig_versions"` in the manifest) applies a hook only on the versions it names; on others the rest of the mod still loads. `Bml.bitwigVersion()` and `Bml.forVersions(from, before)` ask at runtime.
- **One mod for Bitwig versions that differ a lot:** a mod can have parts, each written against its own Bitwig version, beside code they share. Beta versions such as `6.2-b1` can be named.
- `WRAP_RETURN` works on methods that return arrays. A hook can declare the exceptions it means to pass on to Bitwig (`throwing`).
- A mod can hold files only (no Java), such as devices for Framework: Nitro Devices.
- `bml.api.Paths` saves a path so that it still works after Patchbay or its settings folder moves.
- `build_mod.py` writes the oldest Patchbay a mod runs on into its manifest. It warns about Bitwig class names in strings, which no map translates, and refuses a stylesheet that names a file the package doesn't have.
- **Building mods on Linux and macOS:** `build_mod.py` and the mod kit run there too, and the guide has the steps for `sh` ([Building](docs/sdk/building.md#build-on-linux-and-macos)). By sgorpi.
- The jars are `patchbay-api.jar` and `patchbay-modkit.jar`; `bml-api.jar` and `bml-modkit.jar` still ship as copies. The Java package is still `bml.api`.
- `AUTO_INSTANCE` in a manifest is refused: name the opcode instead.
- `component_groups` in a manifest is no longer read: a mod reads the `components` folder itself.

## 0.36.0-dev.32 (5 Dec 2026)

### Changed

- **Faster Load:** preparing mods is about five times faster when Patchbay has to prepare from scratch (51 mods on Bitwig 6.1.10: 40 s to 8 s on the first Load, 12 s to 4 s after ticking a mod). Patchbay now runs its preparation tools side by side, at most four at a time, and reads Bitwig's classes and each map only once per Load. What it prepares is unchanged, byte for byte. Prepare speed-ups ported from fatyzzz's fast-prepare branch.
- **For troubleshooting:** set the environment variable `BML_PREPARE_THREADS=1` to prepare one step at a time, as before.

## 0.36.0-dev.19 (24 Nov 2026)

### Changed

- **Framework: Themes 0.10.0-dev.3:** it no longer needs a theme chosen. Its Themes choice in Patchbay can be **None** (the default), and Bitwig then keeps its own look, so the framework never has to be unticked. Grid module, wavetable, impulse and curve previews now follow the theme, and go back to stock straight away when you choose None.
- **For modders:** a single-choice component group can declare `"minimum": 0`, meaning none or one.

## 0.36.0-dev.18 (24 Nov 2026)

### Added

- **For modders:** a mod can be a library: a helper jar with no hooks, which mods that require it call directly. `helper.class` is now needed only when the mod has hooks. A mod with no hooks, trace targets, registrations or helper jar is still refused.
- **Framework: Editor Server 0.1.0-dev.1** (new, a library mod): serves a mod's browser-based editor from inside Bitwig on a private local address, opened in your browser.
- **Framework: Plug-in Panels 0.3.0-dev.3:** right-click a plug-in and choose **Edit Panel** to open the panel builder with that plug-in's parameters already listed; **Save** in the builder writes the panel straight into `components`.

## 0.36.0-dev.17 (20 Nov 2026)

### Added

- **Framework: Actions and Menus 0.9.0-dev.4:** `bml.actions.Clicks` lets a mod give a button Shift-, Ctrl/Cmd- or Alt-click actions with their own text in the status bar hint, change that text as a setting changes, and set the text of the button's plain click. Clicks keep working as Bitwig's own.
- **For modders:** a hook can run at every return of its method, not only the last one: `"returns": "all"` in the manifest, or `@Hook(..., allReturns = true)` with the mod kit (0.1.0-dev.2). Hooks without it work exactly as before. The modder guide now says exactly which return each hook acts on.

## 0.36.0-dev.16 (15 Nov 2026)

### Fixed

- **macOS:** Load no longer fails with `Invalid map package directory: …/maps/.DS_Store`. Finder creates that hidden file when you open the `maps` folder (for example with **Open Folder** on the Maps page). Patchbay now ignores hidden files and system files (`.DS_Store`, `._` files, `Thumbs.db`, `desktop.ini`) in `maps`, when preparing, on the Maps page and in **Import Map…**. A changed `.DS_Store` also no longer makes Patchbay prepare again.
- **Windows:** with many mods ticked, preparing could fail with `CreateProcess error=206` (the command line got too long). Patchbay now passes the list in a file instead.
- The map tools in `map-tools/` skip the same hidden files.

## 0.36.0-dev.14 (14 Nov 2026)

### Fixed

- **Windows:** Patchbay starts even when Windows' own folders are missing from PATH. Before, it stopped with `'findstr' is not recognized` and then said no Java was found.

## 0.36.0-dev.13 (14 Nov 2026)

### Added

- **Add Mod…** on the Mods page installs mod ZIPs, several at once (also Ctrl+O / Cmd+O, or drag ZIPs onto the window). Each ZIP is checked before anything is written, and a bad one is refused with the reason. Adding a newer version of an installed mod asks first, and keeps its tick and settings.
- **Disable Mod:** right-click a mod to set it aside without deleting it. **Show → Disabled** lists it again.

### Changed

- **Patchbay ships without mods.** The download holds the loader and the ten frameworks. Each mod is its own ZIP on the Mods releases page, along with a ZIP of every mod.
