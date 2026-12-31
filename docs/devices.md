# Devices

> This document was initially drafted by an LLM (Claude).

**Devices** in the sidebar lists Bitwig device files (`.bwdevice`, `.bwmodule`, `.bwmodulator`): the ones in your device folders, and the ones your sources offer. Framework: Nitro Devices registers device files with Bitwig, so the Devices pages need it.

**Projects that use custom devices or modules need Patchbay.** Opening one in Bitwig without Patchbay crashes Bitwig.

## Devices › Installed

Every device file in your device folders (the three save folders, then the additional ones: see Device folders, below): what you installed with Patchbay, what you made with mods, and your own. They are sorted by name, and named as mods are, kind first ("Device: Beat Oscilloscope", "Module: Pitches+"), with its description, version, author and where it came from: a source, a link, a file, or **Non-Patchbay Install** for one of your own. Patchbay reads each file's header for its name, category, description and creator; a file whose header can't be read (an encrypted one) is named after its file. A row's right-click menu (also Shift+F10) has the same actions as the bar below the list.

When two folders hold the same device (the same UUID), or two devices of one kind have the same name, Framework: Nitro Devices uses the first one found. The others are marked **not used**, and the selected row says which copy comes first.

- **Update** on a row, or **Update All**, installs the newer copy from the device's source.
- **Remove…** deletes a device Patchbay installed, unless its file was changed since: that one stays, and Patchbay says so. Any other device is a Non-Patchbay Install, which Patchbay never changes; it has no source, so no updates.
- **Device Folders…** opens Settings at its Device folders section.

## Settings › Device folders

The section sits after Sources. Framework: Nitro Devices registers with Bitwig every `.bwdevice`, `.bwmodulator` and `.bwmodule` file in these folders and their subfolders each time Bitwig starts, while it is ticked; a change is used from the next Load. While it isn't ticked, the section says so.

- **Devices folder**, **Modules folder** and **Modulators folder** are where devices, modules and modulators go: the ones you install with Patchbay, each source in a subfolder of its own, and the ones mods make (a device builder's devices, for example). Each shows where it is, from the Patchbay folder when it is inside it, with its full path in the tooltip. Until another is chosen with **Browse…**, it is the Nitro Devices folder: `generated/devices`, `generated/modules` or `generated/modulators` in Framework: Nitro Devices' folder in the settings folder. **Use Nitro Devices folder** goes back to it. One folder can take all three. Right-click any folder's row (or Shift+F10 on its button) to open the folder.
- **Additional folders to check** are the other folders with devices: your own, and any save folder you used before that still has devices in it, which Patchbay adds when you choose another. **+ Add Folder…** adds one; **Remove** on its row removes it. Removing one doesn't change the save folders, and choosing a save folder doesn't add it here.

The save folders are checked first, then the additional folders in their order, each folder once. When two folders hold the same device (the same UUID), or two devices of one kind have the same name, the first one found is used.

### Choosing another folder

Nothing stops loading. If the old folder still has devices in it, Patchbay adds it to the additional folders. The entry goes when you choose that folder again, when another folder covers it, or when Patchbay moves or removes its last device. A folder you added yourself stays.

When devices you installed are in another folder, Patchbay says how many and where, and asks whether to move them. Close Bitwig first: while it runs, they stay where they are.

- **Move Them** copies each one, checks the copy, and only then deletes the original. Subfolders Patchbay made go when they are empty.
- **Leave Them** changes nothing: they still load, and are still listed, updated and removed. An update puts the new version in the folder you chose, and removes the old one. To move them later, right-click the folder's row and choose **Move Installed Devices Here…**.

Patchbay only moves files it installed that haven't changed since. Devices made with mods, and your own, stay in the old folder and still load.

### A folder that isn't there

A chosen folder that isn't there (a drive not connected) is shown in red. Until it is back, or you choose another:

- Installing or updating anything that goes there is refused, and nothing is written. Patchbay never makes the folder. A ZIP with several kinds is installed whole or not at all.
- Its devices don't load, and aren't listed.
- Mods save what they make in the Nitro Devices folder.

### Files Patchbay leaves alone

Patchbay replaces, moves and deletes only files it installed that still have the checksum it recorded. If a file was changed, or another file has the same name in the same place, it stays, and Patchbay says which file is in the way. Patchbay never writes or deletes through a subfolder that is a link to another place.

The choices are kept in Framework: Nitro Devices' `config.json`: the additional folders as `"folders"`, the save folders as `"save_to": {"device": "<folder>", "module": ..., "modulator": ...}`. `"kept_folders"` marks the additional folders that Patchbay added.

## Devices › Available

The devices your sources offer, with much the same statuses as mods: **Not installed**, **Update**, **Installed**, **Installed from … · different copy** (you have it from a link, a file or another source; **Replace** installs this one), **Non-Patchbay Install** (a copy Patchbay didn't install comes first), **Needs …** and **Not available on Bitwig …**. A device saved with a later Bitwig than yours needs that Bitwig.

An installed device goes in the folder for its kind (Settings › Device folders), in a subfolder named after its source, `<owner>~<repo>`. A release or ZIP can hold several kinds: each file goes to its own kind's folder. `devices/installed.json` in the settings folder records each file's place, source, release, checksum and the release file it came from. Changes are used from the next Load.

## Install from File

**Install from File…** on Devices › Installed takes device files, or ZIPs of them, from this computer, several at once. They are checked as a link's are (below), go in the `files` subfolder of their kind's folder, and get no updates; installing the same device from a file again replaces it.

## Install from Link

**Install from Link…** on Devices › Installed takes:

- the address of a device file;
- a GitHub file page (`github.com/owner/repo/blob/…`), read as the file itself;
- the address of a ZIP of device files.

Every device file is checked to be a real Bitwig device file (its header), and anything else is refused, as is a mod's ZIP (use Mods › Install from Link…). Devices from links go in the `links` subfolder of their kind's folder and get no updates; installing the same device from a new link replaces it.

## Publishing devices as a source

Devices come from a source's releases, as mods do; the repository's files are never read.

- Put each device file on a release, or a ZIP of device files (in folders or not). A ZIP with a `mod.json` is a mod, not devices.
- The release's tag is the version. With version tags (`v1.2.0`, `1.2.0`), a later version is an update. A tag that isn't a version (such as `downloads`) can be reused: a changed file (GitHub's checksum of it) is then the update.
- Your newest 100 releases are read; each device (by its UUID) is offered at the highest version.
- GitHub records a checksum for each uploaded file; Patchbay refuses a download that doesn't match it.

### patchbay-devices.json

Optional, as a file on the same release. It is keyed by the device's file name and adds what the file can't say:

```json
{
  "Pitches+.bwmodule": {
    "requires": [{ "id": "nitro-panel-items", "min_version": "1.0.0" }],
    "bitwig": { "min": "6.1", "max": "6.2" },
    "description": "Shown when the device's own description is empty",
    "preview": "pitches-plus.png"
  }
}
```

- `requires`: mods (by ID, with the lowest version) the device needs; without them its status is **Needs …**.
- `bitwig`: the Bitwig versions it is for (`min`, `max`, both optional); outside them it is **Not available on Bitwig …**.
- `description`: used when the file's own description is empty.
- `preview`: a picture, as a file name on the same release or an `https://` address, opened by **Preview**.

What Patchbay knows about a device comes from its file first, then from this manifest, then from the file name.
