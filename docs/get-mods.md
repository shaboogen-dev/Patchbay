# Getting mods

> This document was initially drafted by an LLM (Claude).

Patchbay installs and updates mods from **sources**: public GitHub repositories that publish mods as release files. Patchbay reads them through GitHub's API without signing in. The same sources can also offer devices, themes, font sets and icon sets: see [Devices](devices.md) and [Themes, fonts and icons](themes.md).

## Using it

- **Mods › Available** lists the mods from every source that is on, with each mod's author, source, version and status. Select a mod for its description, its README, the release notes and **Open on GitHub** (the release it comes from).
- **Statuses:**
  - **Not installed**: **Install** adds it. Mods it needs are installed with it; each is checked against your Bitwig first.
  - **Update 1.0.0 → 1.1.0**: a newer version from the source it was installed from.
  - **Installed**: up to date.
  - **Installed from owner/repo · different build**, **Installed from a link · different build**, **Installed (Non-Patchbay Install) · different build**: this source has its own build of a mod you have from elsewhere. Updates only ever come from the source a mod was installed from; **Replace** installs this build instead, and its updates then come from this source. For a mod added by hand, **Track Updates From…** in its right-click menu on Mods › Installed keeps your copy and takes updates from a source.
  - **Ships with Patchbay**: a framework that comes with Patchbay. A version published by a source is listed but never installed: frameworks are updated with Patchbay.
  - **Not available on Bitwig 6.1.10**: the map for your Bitwig can't translate it, or the mod isn't made for that version.
  - **Not available: there's no map for your Bitwig**: get the map on the Maps page first.
  - **Needs Patchbay 0.38.0**, **Needs …**: it needs a newer Patchbay, or a mod that neither this source nor the built-in one has.
- The dropdown beside **Show** lists one source's mods, or **All sources**; it works together with Show and the search.
- Click the bar at the bottom (not its buttons) to read the whole description; click again or press Escape to close it.
- **Remove Mod…** in a mod's right-click menu on Mods › Installed deletes the mod's folder. Its settings and data stay in the settings folder, so adding it again brings them back. A mod another installed mod needs can't be removed.

## Updates

Updates wait on **Mods › Installed**. The Installed tab shows how many, the Mods entry in the sidebar gets a dot, and each mod with an update shows `1.0.0 → 1.1.0` with its own **Update** button. **Update All** at the top updates every one. Ticks and settings stay; a mod installed for the first time starts ticked when it can load, with what it needs.

## Install from File

**Install from File…** on Mods › Installed (Ctrl/Cmd+O) takes mod ZIPs from this computer, several at once; dropping them on the window does the same. Each ZIP is checked before anything is installed: that it is one mod, that its files are safe, and that it can run on your Bitwig. Devices, Themes, Fonts and Icons each have Install from File… for their own kind, and Maps has **Import Map…**.

## Install from Link

**Install from Link…** on Mods › Installed takes the address of a mod's ZIP file and checks it as **Install from File…** does. A GitHub file page's address (`github.com/owner/repo/blob/…`) is read as the file itself. A mod installed from a link gets no updates, and its row says so; installing it again from a new link replaces it.

## Sources

Sources are in **Settings › Sources**, one list for everything in the Library; **Sources…** on any Available tab goes there. Each source's row says what it gives (its mods, devices, themes, font sets and icon sets), when it was last checked and whether it includes pre-releases; its switch turns it on or off. Right-click a source (or Shift+F10 on its switch) for Check Now, Open on GitHub, Include Pre-releases and Remove Source….

The built-in source is `shaboogen-dev/Mods`. It can be turned off but not removed.

**+ Add Source…**, under the list, takes `owner/repo` or a github.com address. Private repositories can't be sources. Before a source is added Patchbay shows who owns it: mods and devices from a source run inside Bitwig with full access to your computer and your projects, and Patchbay checks that each mod is valid and can run on your Bitwig, and that each device is a real device file, not what they do. Themes, fonts and icons are checked to hold only colours, fonts and pictures. Only add sources from people you trust.

**Check All** checks every source now; **Check Now** in a source's right-click menu checks just that one. A source is checked as soon as it is added or turned on, and its row says **Checking…** meanwhile. The first check of a source reads a few KB of each of its ZIP files, so it takes longer than later ones. A check never downloads a mod: it reads only each mod's mod.json, uses.tsv, README and images out of its ZIP on GitHub. A mod's ZIP is downloaded when you install, update or replace it, and checked against GitHub's checksum then. A ZIP that isn't a mod (a bundle, a map pack) is read once and never again.

For each source you can choose **Include Pre-releases** in its right-click menu; otherwise pre-releases are left out. **Leave Out Pre-releases** turns it off again.

## When Patchbay goes online

- When Patchbay opens, it checks for updates once in the background: Patchbay itself, the maps, and everything your sources offer. **Settings › Updates › Check for updates when Patchbay opens** turns this off.
- **Check All**, **Check Now** and **Settings › Updates › Check Now** check again; so does adding a source, turning one on or changing its Include pre-releases. Going to an Available tab shows what was last read and doesn't check.
- Patchbay never installs anything on its own.
- Each mod file is downloaded once and kept in the settings folder's `sources` folder. Offline, the Available tabs show what was found last, and Settings › Sources says when.
- GitHub allows 60 checks an hour without signing in. A check costs one per source and one for Patchbay and its maps, and a release that hasn't changed costs nothing.

## Publishing mods as a source

Put your mod ZIP (the same ZIP Install from File… takes) on a GitHub release of a public repository, and raise `mod.version` for each new release. That is all:

- Asset names, tags and branches don't matter: Patchbay reads `mod.json` inside each ZIP.
- One release can hold several mod ZIPs. A ZIP that isn't a single mod, such as an "all mods" ZIP, is left out.
- Your newest 100 releases are read (drafts never; pre-releases only for people who include them). Put all your mods in one release, or give each mod its own releases: either way each mod is offered at the highest version any of those releases has.
- GitHub records a checksum for each uploaded file; Patchbay refuses a download that doesn't match it.
