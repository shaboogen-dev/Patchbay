# Framework: Nitro Devices

If you only install it: choose the folders that hold your devices in Patchbay ([Choosing your folders](#choosing-your-folders)), and they are in Bitwig's browser the next time it starts. Its two sets of options in Bitwig's settings are **Settings > Patchbay > Nitro Devices** (Hot reload, for developers, off by default) and **Settings > Grid Views** (a different view for a Grid module's display, where a mod offers one).

It lets Bitwig Studio load native (Nitro) devices, modulators and Grid modules that don't ship with Bitwig: `.bwdevice`, `.bwmodulator` and `.bwmodule` files kept in folders of your own, or shipped by a mod. They appear in Bitwig's browser and behave like Bitwig's own, with the description from their own file. Bitwig's own library folders stay as they are.

It also lets these files place panel items in their panels without any code: widgets that other mods register, such as the piano roll and oscilloscope of Nitro: Displays (see "Panel items").

- Mod ID: `custom-device-registrar`
- Author: shaboogen
- Built against Bitwig 6.1.4 (Windows x64). Will map to all Bitwig versions Patchbay supports on Windows, macOS and Linux.
- Needs Patchbay 0.37.0-dev.47 or later.
- Needs Framework: Actions and Menus 0.10.0-dev.1 or later and Framework: Notifications 0.3.0-dev.1 or later, for **Check for New Devices**.
- Needs Framework: Settings 1.1.0-dev.6 or later, for the **Hot reload** option in Settings > Patchbay.

## Choosing your folders

In Patchbay, open Settings › **Device folders** (also **Device Folders…** on the Devices page), add the folders that hold your devices under **Additional folders to check**, and press Load. The framework registers every `.bwdevice`, `.bwmodulator` and `.bwmodule` file in them and their subfolders each time Bitwig starts.

Above them, **Devices folder**, **Modules folder** and **Modulators folder** are where mods save the devices, modules and modulators they make. Until you choose one with **Browse…**, each is the Nitro Devices folder: `generated/devices`, `generated/modules` or `generated/modulators` in the framework's folder in Patchbay's settings folder. **Use Nitro Devices folder** goes back to it. These three are scanned too, whether or not they are listed, and a chosen one that isn't there gives way to the Nitro Devices folder until it is back.

What is scanned: the three save folders first, then the additional folders in their order, then folders mods ship (below), each folder once. When two files have the same UUID, or two of a kind the same name, the first one found is used. Remove a folder and press Load, and its devices are gone from Bitwig. Devices you add, change, move or delete inside a listed folder are picked up by **Check for New Devices** (below), or by a restart of Bitwig.

A listed folder that is gone, isn't responding or can't be read is an error on Patchbay's Errors page while the framework is ticked, and Load refuses until you fix it: reconnect or restore the folder, or remove it from Additional folders to check. Folders under `directories`, below, aren't checked.

The list is kept in the framework's config file, `mods/custom-device-registrar/config.json` in Patchbay's settings folder (**Settings > Settings Folder** in Patchbay's window shows where). An update of the framework leaves the file alone. You can also edit it by hand:

```json
{
  "schema_version": 1,
  "folders": ["D:\\Nitro", "E:\\Shared devices"]
}
```

A folder inside Patchbay's settings folder, its `components` folder or the Patchbay folder itself is saved relative to it (`${settings}/...`, `${components}/...`, `${install}/...`), so the list keeps working when Patchbay moves to another folder or computer. A folder saved as a full path is written that way the next time the list changes. A folder written as a plain relative path, such as `nitro/oscilloscope`, is read from Patchbay's `components` folder: that is how a ready-made Patchbay download lists the devices it ships.

## Devices that mods ship

A mod can ship its own devices, modulators and Grid modules (see "For mod authors"). They load while the mod is ticked and are gone when it isn't, with nothing to add in Settings › Device folders. The framework scans the mods' folders after yours, in the order of the mods' IDs.

## What the framework does at each start

It goes through each listed folder and its subfolders, then each mod's folders, skipping hidden folders and `auto-backups` as Bitwig's own library scan does, and reads the UUID, name and description in the metadata of every `.bwdevice`, `.bwmodulator` and `.bwmodule` file with Bitwig's own reader. A folder may mix all three kinds. Then, for each file:

- It registers the file in Bitwig's native device registry under its UUID, kind and name. The name is the file name without its extension.
- When Bitwig reopens a project and looks up the registered UUID, it uses the exact file found by the scan, including its subfolder.
- It enables it, as Bitwig's own devices are.
- It gives it its name as a search keyword in the browser when Bitwig has none for it.
- It shows the file's description (below).

Each folder becomes an extra native library, next to Bitwig's own, for each kind it holds.

The devices in these folders are listed in the browser's **Device** filter with Bitwig's own, by category. A device's preset button opens its presets with the device selected there, and it can be cleared there. A device or folder added while Bitwig runs is listed there at once.

The rest is logged once in the session's mod log, and the framework itself never stops Bitwig from starting:

- A folder that doesn't exist at this point, or a file that can't be read, is skipped.
- A folder inside another listed folder is skipped, since the outer one already covers it.
- Of two files with the same UUID, or the same kind and name, the first wins: the three save folders, then your folders in the listed order, then the mods' folders, then by path within a folder.
- A file with a UUID Bitwig already has, such as a copy of one of its own devices, is not registered. Bitwig's own entry stays.
- Links are followed; a link that loops back is skipped. Subfolders are followed 32 levels deep.

The scan stops after 10 seconds and keeps what it has found. It takes well under a second on an ordinary device folder, so keep the listed folders to where your devices are rather than a whole drive.

A config that can't be read registers nothing from your folders; the mods' folders still load. The reason is in the session's mod log.

## Descriptions

Bitwig shows a description under a device's, modulator's or Grid module's name in the Inspector and in the browser. For its own, the text comes from Bitwig's translation files, looked up by the name in the file's metadata; a file of your own or a mod's has no entry there. For a file the framework registered, it shows the file's own description instead: the `device_description` in its metadata, looked up by the metadata's name (`device_name`), which can differ from the file name.

- Bitwig's own text always wins: a file named like one of Bitwig's devices shows Bitwig's description.
- Of two registered files of the same kind with the same metadata name, the first one's description is shown.
- A file without a description shows none.
- **Check for New Devices** picks up changed descriptions.

## Check for New Devices

While Bitwig runs, **Check for New Devices** goes through the listed folders and the mods' folders again and applies what changed, with no restart:

- A new file is registered and loads unlocked, as the files found at start-up do.
- A listed folder that gets its first device, modulator or module becomes a library, so the browser shows it.
- A folder that gained, changed or lost files is reindexed, as Bitwig's own **Reindex location** does.
- A changed file is read again the next time it is inserted.

It is in the Commander, in the right-click menu of an item in the browser's results, and in the right-click menu of a location in the browser's Locations filter, next to Bitwig's own **Reindex location**. A short notification says what it registered, by kind: for example "2 new devices registered", "1 new device, 1 modulator and 1 Grid module registered", or "No new devices, modulators or Grid modules".

The folder list is read again as well, so a folder added to the config by hand is picked up. Two changes still need a restart of Bitwig, and the check says so:

- A folder removed from the list keeps its devices until the restart.
- A file renamed, or replaced by one with another name, under a UUID that is already registered keeps its old name until the restart.

A device already in a project that loaded locked, because its file wasn't registered yet, is checked again when the check registers it.

## Projects with your own devices: keep the files

**A project that uses a device, modulator or Grid module of your own whose file can't be found opens with that item missing**, and a notification names the first one. Its place says that it is missing. The missing item keeps what was saved with it, also when you save the project again, so the project can be rescued: put the file back in a listed folder and reopen the project, or delete the missing item and save.

Without Patchbay, Bitwig crashes when it opens such a project, even with the files in place: without this framework Bitwig doesn't know your devices. This is a bug in Bitwig (seen in 6.1.7).

- Keep your device, modulator and module files in a listed folder for as long as a project, device or preset uses them.
- Open those projects with Patchbay and this framework.
- Back such projects up together with the files they use.

When a project opens, Bitwig changes two things in a device that keeps its modules in a Grid of its own: it switches off the fourth module's **AFFECT_VOICE_LIFETIME** and, in a device named Polymer, connects two modules. Both are meant for Bitwig's own devices, and a device with fewer modules can't be opened that way. The framework leaves your own devices as they were saved, so they open with any number of modules.

## Files made for another version of Bitwig

A device, modulator or Grid module keeps its Nitro programs either as source text or compiled. Bitwig compiles source text when it loads the file, so that works on any version. Compiled programs only work on Bitwig versions that use the same encoding: Bitwig 6.1.7 can't read what 6.1.4 and earlier compiled, and earlier versions can't read what 6.1.7 compiled. Inserting such a file would stop Bitwig's audio engine.

The framework checks every file's embedded programs with Bitwig's own reader and decoder:

- A file with a program this Bitwig can't decode isn't registered. **Check for New Devices** says so, for example "SHAPER wasn't loaded: it was made for another version of Bitwig and can't run on this one", and the mod log has the details.
- The browser still lists the file, since it lists everything in a listed folder. Inserting it fails as a file Bitwig can't read does, with the same reason, and the audio engine is never involved. A project or Grid patch that uses it is then a project with a missing file (see above).
- Programs Bitwig loads from its own library by path aren't checked: they always match the installed Bitwig.
- Each file is checked the first time it is loaded or found by a check, and again only when it changes. Checking reads the file once more, which can add a moment to its first load.

Ask the file's author for a version made with your Bitwig version, or one that keeps its programs as source text.

## Data arrays too large for the audio engine

A data array is a list of floats a device, modulator or Grid module keeps in its file, and the audio engine stops as soon as a file with one that is too large is added. The framework checks every file's data arrays with the same check as its programs, and refuses a file with an array of more than 4096 floats in the same way: it isn't registered, **Check for New Devices** says so, for example "Big Table wasn't loaded: its data array TABLE holds 8208 values, more than the 4096 Bitwig's audio engine can take", and any read of it by Bitwig, such as inserting it from the browser, fails with that reason before the audio engine is involved. The browser still lists it. Editing an array never changes its size. Ask the file's author for a version with smaller arrays.

## For mod authors

### Shipping devices with a mod

Put the files in a folder of the mod and declare a registration with this framework as its consumer. In `mod.json`:

```json
"registrations": [
  { "id": "devices", "consumer": "custom-device-registrar", "descriptor": "nitro-content.json" }
],
"requires": [
  { "id": "custom-device-registrar", "min_version": "1.5.0-dev.1" }
]
```

The descriptor, `nitro-content.json`:

```json
{
  "schema_version": 1,
  "folders": ["modules"]
}
```

| Key | Required | What it is |
|---|---|---|
| `schema_version` | no | `1` (the default). |
| `folders` | yes | Folders relative to the descriptor's folder (the mod's folder when the descriptor is at the mod's root). Each must stay inside it: an absolute folder, or one that leads out with `..`, is skipped. |

The framework scans these folders like the additional folders, with the same rules, after them. A descriptor that can't be read is skipped, with the reason in the mod log. Patchbay passes on only the registrations of ticked mods, so the files come and go with the mod.

The registration needs no `jar`, so a mod that only ships files has no Java at all: no `helper`, `"targets": {}` and `"hooks": []` in its `mod.json`. A mod with Java can name its `helper.jar` there.

Give each file a description in its metadata (`device_description`) to have it shown in the Inspector and the browser.

### Adding files while Bitwig runs

A mod that writes device files into a listed folder (a device builder, for example) calls `bml.nitro.NitroDevices.refresh()` afterwards. It does what **Check for New Devices** does, without the notification, and returns a `CompletableFuture<NitroDevices.Result>`: the number of files registered (in all, and per kind: `devices()`, `modulators()`, `modules()`), the number of libraries added or reindexed, the problems in words for the user, and whether a restart is needed. It can be called from any thread; refreshes run one at a time.

### Where a mod saves what it makes

Devices, Grid modules and modulators that mods generate (a device builder's devices, a merger's modules) go in one folder per kind, the same for every mod, as Bitwig's library keeps its own (`devices/*.bwdevice`, `modules/*.bwmodule`, `modulators/*.bwmodulator`). The user chooses each in Patchbay's Settings › Device folders (Devices folder, Modules folder, Modulators folder; kept as `"save_to"` in the config, absolute or `${settings}/...`). With none chosen, it is the framework's own `generated/devices`, `generated/modules` or `generated/modulators` in its folder in Patchbay's settings folder; a chosen folder that isn't there falls back to it. The three save folders are scanned whether or not they are listed, before the listed folders: when two files have the same UUID, or two of a kind the same name, the one in a save folder wins, then the listed folders in order.

- `bml.nitro.NitroDevices.outputFolder(kind)`, with `kind` `"device"`, `"modulator"` or `"module"`: that folder, created. Ask at each save: the user can change it.
- `outputFile(modId, kind, fileName)`: where the mod may save `fileName` (with the kind's extension) in it. Files go straight into the folder, so two mods can pick the same name: a name already there is refused (`FileAlreadyExistsException`) unless this mod saved that file and it is unchanged since. Pick another name, or tell the user.
- `outputWritten(modId, path)`: records the file just saved, with its SHA-256 (`written.json` in the framework's folder). Then call `refresh()`.
- `outputFiles(modId)`: the files the mod saved that are still there, in any folder.
- `removeOutput(modId, path)`: deletes the file only if this mod saved it and it is unchanged since (an older copy left in a folder chosen before); otherwise leaves it and returns false. A file the user changed, copied over, or another tool wrote is never removed.

All of these need 1.9.0-dev.22 or later.

### Modulations inside a file

A Grid module or modulator can modulate its own parameters with its own modulation sources, but Bitwig keeps a modulation in the project, not in the file. A file can name the ones each new module or modulator should start with, and the framework makes them when it is put into a Grid or a device, in the same undo step. From then on they are Bitwig's own: the user can change or clear them, and a copy or a saved project keeps what the user left. The project opens without the framework too, with its modulations; only a new one added from the file starts without them.

They are named on the parameter they move, in its list of the modulation sources it refuses (field 3826, names separated by commas), as a name no source has:

```
@<source>;<amount>;<enabled>;<curve>;<scale>
```

| Part | What it is |
|---|---|
| `source` | The name of the modulation source in the file (3640). |
| `amount` | The amount, as Bitwig keeps it in a patch (3634). |
| `enabled` | `1` or `0`: Bitwig's `modulation_enabled` (11579). |
| `curve` | Bitwig's number for the transfer curve (11340); `0` is a straight line. |
| `scale` | The name of the source in the file that scales it (11564), or nothing. |

`bml.nitro.OwnModulation` writes and reads them: `addTo(refused)` gives the list with one more, `of(parameter, refused)` the ones named there. A name with a comma or a semicolon can't be written. The parameter must not refuse the source itself: Bitwig doesn't allow a source to modulate what it depends on.

A mod that puts in a module it made from a file and gives it modulations itself calls `NitroDevices.withoutFileModulations(module)` first. A hot reload keeps what each module had.

The framework also takes a module's own modulations off before Bitwig moves, copies or removes it, and puts them back after: Bitwig refuses to put in a module that has any, so Undo of a delete failed, also for its own ADSR with its envelope on one of its parameters.

These need 1.9.0-dev.35 or later.

### The files the framework registered

`bml.nitro.NitroDevices.files(kind)`, with `kind` `"device"`, `"modulator"` or `"module"`, returns the files the framework registered of that kind, as a `Map<UUID, Path>` in registration order: for each UUID, the file Bitwig loads for it now, from Device folders or a mod. The map is an unmodifiable snapshot; a later refresh can change what the next call returns. It is empty until the framework's scan has run, early in Bitwig's start. A file that wasn't registered (a UUID Bitwig already has, a duplicate, a refused file) isn't in it. Any other kind throws `IllegalArgumentException`.

Require this framework at the version that has what you use (`refresh()`: 1.4.0-dev.1; `files()` and shipping devices: 1.5.0-dev.1; module views: 1.8.0-dev.1; custom views: 1.9.0-dev.1; testing a widget without Bitwig: 1.9.0-dev.2; save folders: 1.9.0-dev.22; a module's wavetables by name: 1.9.0-dev.25; modulations inside a file: 1.9.0-dev.35) and compile against its helper jar (`"classpath_mods": ["custom-device-registrar@<version>"]` in `build.json`).

## Panel items

Bitwig builds a file's panels from its own library of panel items: knobs, buttons, step rows, displays. The framework lets mods add kinds of their own to that library. A file places one where it wants it, and the framework has the mod that registered the kind build it there. The file holds no code. The framework itself ships no items: Nitro: Displays provides `piano-roll` and `scope`.

### Placing an item

In any panel of a device, modulator or Grid module, place an **empty group** (`grid_panel_item`, class 1681) where the item should go. Set its **help ID** (field 10543) to:

```
nitro.item:<kind> <key>=<value> <key>=<value> ...
```

The kind, then settings separated by spaces. A value can't contain a space. The keys `module`, `mouse`, `scope` and those that start with `scope.` are reserved: item kinds must not use them for settings of their own. `scope` names the inner module an item came from in a module fused from several (see "ModuleContext").

The group's place and size in the panel are the item's: lay it out like any other item. The settings name the file's own parameters, arrays and observers by their IDs. The framework looks each ID up in the panel's owner: the module's contents, or the device's or modulator's contents, where parameters sit under `CONTENTS/<ID>`.

**Only shown:** with `mouse=off` the item is drawn as always, but clicks, drags, the wheel and right-clicks pass it by and go to what is behind it. Designer: Grid places a display so in a modulator's slot view, where a click opens the expanded view. The setting works for every kind; a kind needs nothing for it.

**In a module fused from several** (Designer: Grid makes them), the marker carries `scope`, and `place.find(id, type)` then gives the inner module's own parameter, array or observer for the name as the item's module wrote it: never another inner module's. Where an object's name in the fused file isn't `<scope>_<ID>`, the marker says what it is (`scope.<ID>=<name>`). For components a marker can't name, ask `place.components(type)`: the item's own module's, in the file's order. `place.owner()` holds every inner module's components, so don't walk it for one's own.

Without the framework, the group stays what it is, an empty area, and the file still loads and plays. The same happens with the framework when:
- no enabled mod registers the kind, or two do (see "Registering kinds");
- a required ID isn't found;
- building the item fails (logged once in the session's mod log).

Items aren't built in Bitwig's help view or panel editor, which show the empty group.

### Registering kinds

A mod adds kinds with a registration whose consumer is this framework. Its descriptor, a JSON file in the mod's folder, names each kind's factory class:

```json
{
  "schema_version": 1,
  "panel_items": {
    "piano-roll": "com.example.items.PianoRoll$Factory",
    "scope": "com.example.items.Scope$Factory"
  }
}
```

and the mod's `mod.json` lists it:

```json
"registrations": [
  { "id": "panel-items", "consumer": "custom-device-registrar", "descriptor": "panel-items.json", "jar": "helper.jar" }
]
```

The same descriptor may also list `folders` (see "Shipping devices with a mod").

A kind is a plain name: letters, digits, `-`, `_` and `.`. The framework reads every enabled mod's kinds once, when Bitwig builds the first panel that holds a marker, before any item is built.

**A kind that two enabled mods register is refused for both.** Neither mod's item is built; the markers of that kind keep Bitwig's empty group. The framework logs it and shows a notification naming the kind and both mods, until only one of them is enabled. No mod replaces another's item, whatever the mods are called or the order they load in. A factory that can't be made is refused the same way.

### The factory

A factory is a public class with a public no-argument constructor, in the mod's helper jar, implementing `bml.nitro.PanelItem`:

```java
public interface PanelItem {
    Object create(Place place) throws Exception;   // one of Bitwig's widgets (dve), or null for the empty group

    interface Place {
        String kind();
        Map<String, String> settings();                 // key=value after the kind, in order
        String setting(String key, String fallback);
        <T> List<T> components(Class<T> type);         // the item's own module's components of this type, in order (since 1.9.0)
        <T> T find(String id, Class<T> type);           // the file's object with this ID, of this type, or null
        Object owner();                                  // the module's, device's or modulator's contents
        Object panel();                                  // the panel being built (Bitwig's dfh)
        void trace(String what);                         // a line in Patchbay's Debug Mode
        default ViewSource viewSource();                 // a custom view's data in another host; null for a marker
        default Object original();                       // Bitwig's own widget, for a view standing in for it; else null
    }
}
```

`create` runs on Bitwig's UI thread each time Bitwig builds a panel holding the marker, so the same file can show the item in several places at once. `find` looks the ID up as described in "Placing an item". The widget is one of Bitwig's own (`dve`), usually Bitwig's plain pane (`dtS`) with its own painting and mouse handling. The interface names no Bitwig class (the widget and panel are typed `Object`), so a mod compiles against it whichever Bitwig version it is built for. A throw is logged once and gives the empty group.

### What it costs

Bitwig builds every panel item through one factory call. The framework hooks that call once, for every mod's kinds, and for every item that isn't a marker it adds one check: does the help ID Bitwig already holds start with `nitro.item:`? No lookup, no allocation, and nothing at all while panels are only drawn or used.

### Rules for the programs behind an item

Two things a file must not do, whatever it shows. Both break Bitwig's audio engine.

- **Don't wire a decimal parameter into a Nitro value input.** It crashes the engine. Integer, boolean and choice parameters, data arrays and the transport are fine in value inputs. Decimal parameters go into audio inputs.
- **Don't have a program read a parameter it also sets.** Bitwig refuses the feedback and drops the module's network. A program may read and rewrite a data array: Pitches+' ↑ and ↓ do.

## Wavetable displays

A device's or modulator's panel can show the wavetable display of a Wavetable module in its Grid patch: Bitwig's own wavetable panel item (`wavetable_panel_item`, class 3767), with its data_model bound to the module's `WAVETABLE` and its table_index to the module's `TABLE_INDEX`, both by relative reference. The file can't bind the item's third input, the module's voice observer `WTOBS`, because the observer only exists once the patch runs. Without it, Bitwig draws the table but never moves the highlighted frame.

The framework fills that in. When Bitwig builds a wavetable item that has a data_model and no observer, the framework looks for `WTOBS` beside the data_model and gives it to the item, before Bitwig builds the display. The display then follows the table position and shows each playing voice's position, as in the module's own panel. When no observer is found, the display redraws when its table_index changes. The file stays as it is, and Bitwig without the framework opens it, with a display that doesn't move.

Cost: one check for every wavetable item Bitwig builds, and for one without an observer, one lookup when it is built. Drawing is Bitwig's own.

## Module views

A mod can offer one of its panel item kinds as an extra view of an existing Grid module: a different way to show that module, for tools that place module views in a device panel. Designer: Grid lists them in a slot's **View** list, next to the module's own displays. Nitro: Displays offers a 2D wavetable for the Wavetable module.

The mod declares its views in the same descriptor as its kinds, under `module_views`: per Grid module type (its UUID), the views it offers.

```json
{
  "schema_version": 1,
  "panel_items": { "wavetable-2d": "com.example.items.Wavetable2D$Factory" },
  "module_views": {
    "<module type UUID>": [
      { "kind": "wavetable-2d", "label": "2D wavetable", "w": 21, "h": 21, "grows": "" }
    ]
  }
}
```

- `kind`: one of the mod's own kinds. A view of a kind the mod doesn't register, or of a refused kind, is left out and logged.
- `label`: what tools call the view.
- `w`, `h`: its own size in grid cells.
- `grows`: the directions it stretches in, `w`, `h`, both or neither.

Tools read them with `NitroDevices.moduleViews(moduleType)` and build one with `NitroDevices.item(kind, settings, panel)`, giving the module's panel being built. The widget is built exactly as for a `nitro.item:` marker in that panel: the same factory, with the module's contents as its owner, so `find`, `owner()` and the widget layer's `ModuleContext` work unchanged. Call it on Bitwig's UI thread. When the kind isn't in use, `item` returns null and the tool shows the module's own display instead.

`NitroDevices.itemKinds()` gives every kind in use with the ID of the mod that registers it, for tools that let the user place an item.

### Standing in for Bitwig's own displays

A view of one of Bitwig's own modules can add `replaces`: the item of the module's own panel it can stand in for. The view is then also offered on Bitwig's **Settings > Grid Views** page, laid out as its Plug-ins page: a table with a search field, one row per module display that an enabled mod offers a view for, with the module, the display and a dropdown of views. The dropdown's first option, the default, is **Original**: Bitwig's own item. Rows with a view chosen come first. A mod can't turn it on: the user picks the view, and can go back.

```json
"module_views": {
  "19749bf6-0974-4356-9bce-6ab3b5a1af04": [
    { "kind": "wt-editor", "label": "Wavetable editor", "w": 21, "h": 21, "grows": "wh",
      "replaces": { "item": "float_core.wavetable_panel_item", "name": "Wavetable display", "module": "Wavetable" } }
  ]
}
```

- The item, by exactly one of `item`, its document class name (`float_core.wavetable_panel_item`, `float_core.knob_panel_item`...), or `help`, its help ID (`wavetable.index`). Not every item has a help ID: Wavetable's table display has none. In Debug Mode the framework logs the items of the modules that have such views, with both. With neither or both, the view is offered without `replaces`, and that is logged.
- `name`: the display, as the Display column shows it. Views of several mods for the same item share one row, named by the first.
- `module`: the module's name, as the Module column shows it (Bitwig gives no name for a module type before one is added): "Grid module" when no view of the item gives one.

A picked view stands in wherever Bitwig builds that item in that module: in the Grid and in device slots, in every project. A choice shows at once: the open panels that hold the item, and only those, are built again.

- It takes the item's place and size in the panel: `w`, `h` and `grows` are for tools that place views.
- Bitwig's own widget is still built: the kind gets it as `Place.original()`, and the framework keeps it as a hidden child of the view's widget. A `WidgetItem`'s widget gets its default action as `ModuleContext.originalAction()`: for the wavetable display, opening Bitwig's wavetable browser for the module.
- Never in the help view or the panel editor. When the view can't be made or bound, or the mod is disabled, Bitwig's own item shows.
- The status bar: the view names its gestures in the hints part (right) with `CustomWidget.hint`, and what is under the pointer in the description part (left) with `target` and `valueText` (see Custom views). Bitwig's own item's hints aren't carried over: a view that keeps the item's click (`originalAction()`) names it too, as Bitwig does (the wavetable display's click is "Browse").
- Nothing is written into projects or presets. The choice is kept in the framework's settings, also while the mod is disabled.
- Cost: nothing but a check per item Bitwig builds while no enabled mod offers such a view. Otherwise a few map lookups per item (by help ID, and by class name when some view uses one); the module type is read only on a match.

### Custom views

A mod can also offer a kind as a **custom view**: a view any host can supply with data, not tied to a Grid module type. Designer: Shell offers them in its **Custom view** dropdown. The view declares what it reads, under `custom_views` in the same descriptor:

```json
"custom_views": [
  { "kind": "adsr", "label": "ADSR", "width": 160, "height": 60, "levels": ["output"],
    "roles": [ { "name": "Attack", "hint": "continuous" }, { "name": "Decay" }, { "name": "Sustain" }, { "name": "Release" } ] },
  { "kind": "eq-3-band", "label": "EQ: 3 bands", "width": 220, "height": 110,
    "roles": [ { "name": "Low gain", "unit": "dB", "min": -24, "max": 24, "scale": "linear" },
               { "name": "Split 1", "unit": "Hz", "min": 20, "max": 20000, "scale": "log" } ] }
]
```

- `kind`: one of the mod's own kinds, a `WidgetItem`. As for module views, a view of a kind the mod doesn't register, or of a refused kind, is left out and logged; a kind two mods register is refused for both, so is its view.
- `label`: what tools call the view. `width`, `height`: its size in layout units (120 x 60 when not given).
- `levels`: the audio levels it reads, `input` and `output`. The host supplies them; they need no assignment.
- `roles`: its parameter roles, in order, each a name or `{name, hint}` with `hint` `continuous`, `stepped` or `toggle` (a suggestion for the host's picker). The host assigns each role to one of its parameters, or to none.
- Real units, for a role the view draws in real units (dB, Hz): `min` and `max` (both, numbers that differ), the values at 0 and 1; `scale`, `linear` (the default) or `log` (equal steps per octave; min and max above 0); `unit`, a label for tools. These are the view's defaults: a host may give its own per assignment (Framework: Shell: per shell), for a parameter that covers another range. A declaration with bad units is refused and logged, as other bad declarations are.

The view is an ordinary `CustomWidget`. In a host its `ModuleContext` reads the roles by name (`normalized`, `modulated`, `has`, `observe`, `setNormalized`, `text`, `parameterName`), normalised 0..1, and a role assigned to nothing reads as missing. `real(role, fallback)` reads a role in its real units and `setReal(role, value)` writes one; `units(role)` gives the map in use (the host's over the declared, field by field), or null when there is none, and `real` then gives the fallback. `begin(roles...)` and `end(roles...)` reach the host: in Framework: Shell, one undo step and one automation touch per role, as a knob's drag. A host passes the layout's background for the view, if it has one, as the setting `background` (`config("background", "")`: a theme colour's name or `#rrggbb(aa)`, read with `interfaceColor`). A view that fills its box should paint it in place of its own fill; the host also fills behind the view, for one that doesn't. `reset(role)` sets the role's parameter to its default, as a double-click on its knob does (in Framework: Shell, the plug-in's default, one undo step); false when the host can't, or outside a view. The status bar's description part shows the role under the pointer (`target`) by its role name, with `valueText`, or the parameter's own text.

`level(which)` and `levelPeak(which)` give the levels, linear (1 = 0 dBFS), NaN when not supplied; `isView()` tells it which host it is in. A host lists the views with `NitroDevices.customViews()` and builds one with `NitroDevices.view(kind, settings, source, owner)`, giving a `bml.nitro.widget.ViewSource` that supplies the roles and levels. A paint failure drops the view: it draws nothing after, and the failure is logged once.

The idea of mods adding their own views and widgets to Bitwig's panels is panamatsu's: module views build on his widget layer (`bml.nitro.widget`, "Custom widgets" below).

## Custom widgets

A panel item can be a widget the mod draws itself: a display, a pad, a button of its own. The package `bml.nitro.widget` (designed by panamatsu) does the Bitwig side, so the mod only draws and answers the mouse and keys. The framework gives the widget what a Bitwig control has:
- the module's parameters, read, observed and set by name, with their own range and curve;
- one undo step per gesture, with the knobs showing they're being touched;
- the parameter's name and value in the status bar, on hover and while dragging. With Framework: Interface 0.4.0-dev.20 or later, every parameter under the pointer shows: a handle that sets two parameters shows both, the dragged one first. Without it, the status bar shows one parameter at a time. Nitro Devices doesn't require Interface;
- modulation mapping: with a modulator's arrow active, a drag on the widget sets that modulator's amount, as on a knob;
- keyboard focus after a press, until a press lands elsewhere;
- the module's colour, as chosen in the inspector.

It works the same with the Grid in the device panel and with the Grid opened in its own window. The mod names no Bitwig class: it compiles against the framework alone.

### Making one

A kind is a `WidgetItem` that returns a new widget for each place. Register it in `panel-items.json` like any other factory (see "Registering kinds"):

```java
public final class HoldItem extends WidgetItem {
    @Override protected CustomWidget widget(PanelItem.Place place) { return new HoldButton(); }
}
```

and place it with a marker, as any item:

```
nitro.item:my-hold param=STOP on=1 off=0 w=8 h=8
```

The settings reach the widget as `ctx.config(...)`. `w` and `h` give its preferred size in layout units (a panel cell is 4), default 16 × 12.

The widget extends `CustomWidget` and overrides what it needs:

| Method | What it does |
|---|---|
| `paint(Canvas g)` | Draws the widget. Required. |
| `attach(ModuleContext ctx)` / `detach()` | Before the first paint / when the widget goes for good. Call `super.attach` to keep `ctx`. |
| `takes(Pointer p)` | Whether a press here is the widget's; else the panel gets it. Default: the main button. Asked while hovering too: no side effects. |
| `press(Pointer p)` | The press, once it really happens. Returns the `Drag` that gets the moves and then one end, `release` or `cancel` (see "The end of a drag"), or null. `p.clicks()` is 1 for a single press, 2 for the second press of a double-click (where Bitwig's knobs set their default) and 3 for a triple-click, by Bitwig's own timing and distance. |
| `hover(x, y)` | The pointer moved over the widget, or left it (both NaN). For a look of its own, such as a handle that lights up: repaint when that changes. Not called during a drag. |
| `target(x, y)`, `target(x, y, axis)` | The parameter under a point, or null. Gives the status bar its text and modulation mapping its parameter. The axis (1 horizontal, 2 vertical) lets one handle set two parameters. |
| `valueText(name)` | The value as the status bar shows it ("1.00 s"), or null for a plain number. |
| `mappingScale(name, axis)`, `mapping(name)` | During a modulation mapping drag: the amount per pixel (default: as a knob), and which parameter is being mapped (null when it ends). |
| `key(Key k)` | A key while the widget has the focus, pressed (`k.down()`) or released. True if used; else Bitwig's shortcuts get it. `k.is("return", "escape")` compares its name, `k.typed()` gives the character it types (a US layout), `k.modifierOnly()` is a modifier on its own. |
| `cursor(x, y)` | The mouse cursor over a point the widget takes, and while dragging from it: `"hand"`, `"move"`, `"crosshair"`, `"text"`, `"resize-horizontal"`, `"resize-vertical"`, `"resize-diagonal"` (top left to bottom right), `"resize-antidiagonal"`; null (the default) for Bitwig's usual one. |
| `hint(Pointer p, Gesture gesture)` | What a gesture at a point does, for Bitwig's status bar hint ("Browse"), or null (the default) for none. `gesture` is `CLICK`, `DOUBLE_CLICK` or `DRAG`, with the modifiers in `p`. Bitwig writes the gesture and modifiers before it, in its own words and order ("CLICK Browse", "SHIFT+CLICK Open in a window"), and leaves out an entry that reads the same as one with fewer modifiers. `DOUBLE_CLICK` shows as "DOUBLE-CLICK" from 1.9.0-dev.31 (as "LONG-CLICK" before). Asked on every mouse move, and only for presses the widget `takes`: no side effects. |

The status bar has two parts. `target` and `valueText` fill the description part (left): the parameter under the pointer, its name and value, with more pairs through Framework: Interface's `StatusBar.pairs`. `hint` fills the hints part (right): what a gesture does. Rule of thumb: values go in pairs, actions go in hints. Never put an action in pairs or a value in hints.

For example, a stand-in for the wavetable display whose click opens Bitwig's browser and whose Shift-click opens a window:

```java
@Override public String hint(Pointer p, Gesture gesture) {
    if (gesture != Gesture.CLICK || (p.modifiers() & ~1) != 0) return null;   // only a plain or Shift click
    return p.shift() ? "Open in a window" : "Browse";
}
```

Bitwig lists every gesture at once on the right of its status bar, the same while a modifier is held:

![The status bar's hints: CLICK Browse, SHIFT+CLICK Open in a window](images/status-bar-hints.png)

A small one: a button that holds a parameter while pressed.

```java
public final class HoldButton extends CustomWidget {
    private boolean down;
    private String param() { return ctx.config("param", ""); }

    @Override public void attach(ModuleContext c) { super.attach(c); c.watch(param()); }   // repaint when it changes

    @Override public void paint(Canvas g) {
        boolean on = down || ctx.number(param(), 0) >= 0.5;
        g.fillRect(0, 0, g.width(), g.height(), on ? ctx.moduleColor(0xFFFF6FA3) : 0xFF2B2C31);
    }

    @Override public String target(double x, double y) { return param(); }

    @Override public Drag press(Pointer p) {
        set(true);
        return new Drag() {
            @Override public void release(double x, double y) { set(false); }
            @Override public void cancel() { set(false); }
        };
    }

    private void set(boolean on) {
        down = on;
        ctx.begin(param());                                                    // one undo step
        ctx.setNormalized(param(), ctx.config(on ? "on" : "off", on ? 1 : 0));
        ctx.end(param());
        ctx.repaint();
    }
}
```

### Canvas

What a widget draws with, in its own pixels. Colours are `0xAARRGGBB` ints.
- Paths: `begin()`, then `moveTo`, `lineTo`, `rect`, `circle`, then `color` (or `gradient`), `lineWidth`, and `fill` or `stroke`. `fillRect` and `line` do it in one call.
- `text(x, y, s, color)` with its baseline at y, and `textWidth(s)`, `textAscent()`, `textHeight()`. The font follows Bitwig's interface scale, so measure instead of using fixed offsets: `top + textAscent()` is the baseline of a text whose top is at `top`.
- `save()` / `restore()`, and `sub(x, y, w, h)`: a canvas for a part of this one. It doesn't clip.
- `width()`, `height()`, and `unit()`: pixels per layout unit, so a widget scales with the panel.
- Helpers: `rgb`, `argb`, `alpha`, `mix`.

### ModuleContext

The widget's `ctx`: its module, by the names the module's parameters have.

- **Reading:** `number(name, fallback)`, `get(name)`, `normalized(name, fallback)` (0..1, as the knob shows it), `range(name)`, `has(name)`, `text(name)` (its value as text), `hasScope()` (whether the widget found its module).
- **Writing:** `setNormalized(name, n)` (as moving the knob would) and `set(name, value)`. Numbers outside the parameter's range are clamped; NaN and infinity are refused (`false`). Wrap a gesture in `begin(names...)` and `end(names...)`: one undo step, and the knobs show they're being touched.
- **Following:** `watch(names...)` repaints when a value changes; `observe(name, runnable)` calls back on the UI thread. Listeners are removed when the widget goes.
- **Modulation:** `modulated(name, fallback)` (the value with its modulation, as the knob's ring), `modulationAmounts(name)` (one per routing, in the parameter's units), `mappingActive(name)` (a modulator's arrow is active: tint what can be mapped).
- **Engine data:** `observer(index)`, `observerVoices(index)`, `observerValue(index, voice, lane)` read the module's value observers, in the order they appear in the module (`OBSERVER_LANES` floats per voice). The engine sends them only while something listens; the context listens for the widget.
- **Data arrays:** `array(id)` gives one of the module's data arrays (the float arrays a Nitro program reads as `f32[N]`), by its ID, or null. On it: `capacity()`, `get(i)`, `values()`; `edit(() -> { a.set(i, v); ... })` is one undo step and the program reads the values at once (or `begin()`, `set`, `commit()` / `cancel()`; `apply()` lets the program hear an open edit and keeps it open, for a long gesture); `watch()` repaints when the array changes (undo, a preset, another view). A table, curve or step editor keeps its data there: it is saved with the project and presets and copied with the module. An edit, undo or redo writes the array's values but never changes its size, which is set in the module's file. The framework refuses a file with an array of more than 4096 floats (see "Data arrays too large for the audio engine"): take several arrays for more.
- **Files:** `projectFolder()` gives a supplier of the folder of the project the module is in (a temporary one until the project is first saved; read it when you write, on the UI thread). Files the project should keep go there. Files of the mod's own go in its data folder, which Patchbay gives: declare a `preserve` resource and ask `Bml.mod(id).resource(name)`.
- **Wavetable:** for a module that holds Bitwig's wavetable component (its Wavetable module, reached by a view of it): `hasWavetable()`, `currentWavetable()` (the file it plays now; follows the browser, presets and undo), `loadWavetable(file)` (as choosing it in the browser: one undo step). `loadWavetable` returns null, or what went wrong. A widget that shows more than one of a module's wavetables names each by its component's name in the file: `currentWavetable(component)` gives its file, and `wavetableSwitch(component, name, fallback)` one of its switches (`remove_dc`, `remove_f0`: Remove Fundamental, `disable_index_interpolation`). All are for the UI thread, and give null, or the fallback, for what isn't there. Bitwig keeps a table by its path: write an edited table as a new file each time, in `projectFolder()`. `originalAction()` on a view standing in for its display opens Bitwig's wavetable browser, with its preview and one undo step, from the widget.
- **Fused modules:** in a module fused from several (Designer: Grid makes them), a widget copied from an inner module has the setting `scope`, such as `M4`, and `scope()` returns it (null otherwise). Its parameters, arrays and observers are then looked up under that module's prefix first (`POSITION` is `M4_POSITION`), and the wavetable calls mean that inner module's wavetable, never another's, so a widget needs no code for it. A component's name given to `currentWavetable(component)` or `wavetableSwitch` is read as it stands.
- **Bitwig's browser:** `browse("wavetables", browsing)` opens Bitwig's own browser from the widget, as a module's browse button does (search, folders, preview). `browsing.preview(file)` on each selection, `chosen(file)` on confirm, `cancelled()` otherwise; the browser closes after either. To audition into a data array as one undo step: `begin()` once, `set` and `apply()` on each preview, `commit()` on chosen, `cancel()` on cancelled. False offline or for an unknown kind.
- **A window:** `openWindow(title, content, w, h, closed)` opens a floating window over Bitwig's window, centred on the widget: a title bar (drag it to move the window; its cross or Escape closes it), edges and corners that resize it, and `content` below the bar, a `CustomWidget` of the same module with a context of its own. The window is drawn in the colours of Bitwig's theme, those of Bitwig's own pop-out panels, and follows a change of theme. `w` and `h` are the content's size in panel cells, as a recipe's pop-out gives it (200 × 120 is about 800 × 480 pixels at 100 %). For a big editor of a small display, on any module the widget is on, Bitwig's own included, with no panel in the module's file. It returns a `Window` (`close()`, `isOpen()`), or null offline. It closes with the widget that opened it (the module removed, its panel closed); `closed` runs then or when the user closes it.
- **Look:** `interfaceColor(name, fallback)`, a colour of Bitwig's interface by its theme name (`Display Background`, `Accent (default)`, `Automation Color`, any colour a theme file names), as the current theme has it, or one written out (`#rrggbb`, `#rrggbbaa` with the alpha last); the fallback offline or for a name the theme doesn't have. For a view that should look like Bitwig's own displays in any theme. `moduleColor(fallback)`, the colour chosen in the inspector, as Bitwig's theme draws it. `themeColor(name, fallback)`, a colour of Bitwig's palette (the one modules are coloured with) as the theme draws it, for a widget that keeps its colour whatever the module's: `red`, `orange`, `yellow`, `lime`, `green`, `mint`, `turquoise`, `blue`, `purple`, `white`, `black`, `light_grey`, `grey`, `dark_grey`.
- **Drawing again:** a widget on screen is redrawn on every display frame, as Bitwig's knobs are, so modulation and engine data need nothing more. Keep `paint` light. `repaint()` (any thread; coalesced) asks for one between frames.
- `config()`, `config(key, fallback)`: the marker's settings. `log(line)`: the session's mod log, in Debug Mode.

### Threads and errors

Everything is called on Bitwig's UI thread. `repaint()` and `ModuleContext.ui(runnable)` may be called from any thread. A throw in `paint`, `press`, a drag, `key` or `target` is caught and logged; it never reaches Bitwig. A widget that fails to paint stays blank, and the rest of the panel works.

### The end of a drag

After its moves, a `Drag` gets exactly one of two calls, in the device panel and in the Grid's own window alike:
- `release(x, y)`: the mouse button was let go, also for a click that never moved, and also outside the widget. Keep the change.
- `cancel()`: the drag was broken off by Escape, by Bitwig's window losing the focus, or by the widget going away. Put back what isn't settled yet.

Close what the press opened (`end(names...)`, `commit()` or `cancel()` of a data array) in both. Before 1.9.0-dev.30 every drag got its release at the press, before the moves, and a cancel at the end: a widget that acts on the release needs `min_version` 1.9.0-dev.30.

`tests/WidgetTest.java` runs a widget outside Bitwig: an offline module context and a recording canvas. `tests/DragRouteTest.java` sends it Bitwig's own mouse events through the framework's drag handler. `tests/HintWordsTest.java` reads the finished words of its hints, from Bitwig's own code for a mouse move.

### Testing a widget without Bitwig

A widget can be tested outside Bitwig, as a plain Java program: give it an offline context and paint it on a surface of your own.

```java
Map<String, Object> values = new HashMap<>(Map.of("LEVEL", 2.5));          // the module's values, in their own units
ModuleContext ctx = ModuleContext.offline(new ModuleContext.Offline() {
    public Map<String, Object> values() { return values; }                 // the widget's writes land here
    public double[] range(String name) { return new double[]{0, 10}; }
    public float[] observer(int index) { return null; }
    public int observerVoices(int index) { return 0; }
    public int accent() { return 0xFFFFD36B; }
}, Map.of("param", "LEVEL"), System.out::println);                        // the marker's settings; where ctx.log goes
MyWidget w = new MyWidget();
w.attach(ctx);
w.paint(Canvas.on(mySurface, 160, 48, 8));                                 // a Canvas.Surface of your own: an image, a recorder
CustomWidget.Drag d = w.press(new CustomWidget.Pointer(10, 10, 1, 0, 1));
d.move(120, 10); d.release(120, 10);                                       // then check values, paint again
```

`Offline`'s other methods have defaults, so a test gives only those its widget uses: `themeColor`, `interfaceColor`, `array`, `projectFolder`, `hasWavetable`, `currentWavetable`, `loadWavetable` and `wavetableSwitch`.

A custom view is tested the same way with `ModuleContext.offlineView(source, settings)`: `source` is a `ViewSource` of the test's own, which gives the roles' values and real units and hears `setNormalized`, `begin` and `end`. Nitro: Displays' `tests/EqViewTest.java` is an example.

Tools can paint a kind's widget the same way without the mod's classes: `NitroDevices.preview(kind, settings, values, surface, width, height, unit)`
makes the widget with the kind's factory (a `WidgetItem`), gives it an offline context answered by `values` and paints it once on `surface`, `width` x
`height` pixels at `unit` pixels per layout unit. It returns null, or why it couldn't (the kind isn't in use, isn't a custom widget, or the widget threw).
Designer: Grid's editor shows module views this way.

`Canvas.Surface` is the list of drawing operations a canvas needs (paths, fills, text and its width). In the offline context
`repaint()` does nothing, and gestures, modulation and the status bar are inert: the test drives the widget and checks what it
painted and set. `tests/OfflineApiTest.java` is a complete example that uses only these public classes.

## Hot reload (for developers)

For developing Grid modules and panel items without restarting Bitwig. Turn it on in Bitwig's **Settings > Patchbay > Nitro Devices**: **Hot reload (for module developers)**, off by default. It takes effect at once, with no restart: turning it on starts watching the folders below, and turning it off stops watching them and lets go of them. With it off, nothing below runs, and Check for New Devices works as described above.

**Grid modules.** While hot reload is on, the framework watches the device folders: write, change or delete a device, modulator or module file there and, half a second later, it is applied as by Check for New Devices, with nothing to press. A changed `.bwmodule` also swaps every inserted instance of it for the new file, where it is: its cables stay, and its knobs, menus and switches keep their values when the new file has a value of the same name and kind (the rest take the file's default; the mod log names them). Each swap is one step of Undo. A module that was deleted and is only kept by the undo history is left alone. The framework finds a module through its Grid, which it notes when Bitwig builds the panels in it, so a module counts once its Grid has been on screen.

A folder made inside a listed folder is watched from the next change in the folders on. Check for New Devices still works, and does the same.

**Panel items.** The framework watches the folder `hot-reload`, next to its config file. Compile the item's classes into `hot-reload/classes` (package folders), then create or touch the file `hot-reload/reload`:

1. Each class there named as a kind's factory in a mod's `panel_items` is loaded with a new class loader that prefers that folder, and becomes the kind's factory. The widget classes next to it come from the same folder.
2. A check for new devices runs, and the inserted Grid modules whose files place one of those kinds are swapped as above, so their panels are built again with the new classes.

A touch of `reload` with no classes is just a check for new devices.

- Classes in `bml.`, `com.bitwig.` and `bitwig.` always come from Bitwig and the mods, never from the folder: a reloaded item uses the same widget API as everybody.
- Patchbay translates Bitwig's names only in the classes it loads, so a reloaded class may use the framework's API (`bml.nitro`) and Java, not Bitwig's classes. Widgets made with `bml.nitro.widget` need nothing else.
- What is reloaded lasts until Bitwig restarts; then the mod's own classes load again. Install the mod to keep a change.

## Entries written by hand (deprecated)

These keys still work, but are deprecated: list your folders in Settings › Device folders instead. The config also accepts folders per kind and explicit entries, for a package with its own search keywords or one kept outside a scanned folder. Patchbay's tool leaves these keys as they are, and doesn't list them.

```json
{
  "schema_version": 1,
  "folders": [],
  "directories": {
    "device": ["D:\\Nitro\\Devices"],
    "modulator": ["D:\\Nitro\\Modulators"],
    "module": ["D:\\Nitro\\Modules"]
  },
  "registrations": [
    { "uuid": "11111111-2222-3333-4444-555555555555", "display_name": "MY DEVICE", "type": "DEVICE", "keywords": ["my device", "distortion"] }
  ]
}
```

| Key | Required | What it is |
|---|---|---|
| `schema_version` | no | `1` (the default). |
| `folders` | no | Folders to scan, as above. |
| `directories.device`, `.modulator`, `.module` | no | Library folders of one kind each, not scanned. If `directories` is present, all three are required. A folder that doesn't exist, or is Bitwig's own, is skipped. |
| `registrations[]` | no | One entry per package file. These come before anything a scan finds, and their UUIDs and names must be unique. |
| `registrations[].uuid` | yes | The package's UUID. |
| `registrations[].display_name` | yes | The package's name: its file name without the extension (`MY DEVICE` for `MY DEVICE.bwdevice`). |
| `registrations[].type` | yes | `DEVICE`, `MODULATOR` or `MODULE`. |
| `registrations[].keywords` | no | Search keywords, used when Bitwig has none for the package. |

Nothing is shipped: until you choose folders in Settings › Device folders there is no config file, and the framework registers only what ticked mods ship.

When a hand-written entry matches a scanned file by UUID and kind, it keeps its configured name and keywords and uses the file found by the scan.
