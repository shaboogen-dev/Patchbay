# Using the frameworks

Patchbay has eleven frameworks. Each is a mod that patches one area of Bitwig once, so other mods, themes and devices can add to that area without hooks of their own. This page covers seven of them in some depth; Framework: Browser, Framework: Piano Roll and Framework: Editor Server have a paragraph each here and their own `README.md`. Framework: Shell (`plugin-panels-framework`), which draws shells for plug-ins, is described in its own `README.md`.

**Use the frameworks.** Where a framework covers what a mod does, the mod must go through it, never through hooks of its own: actions and menu items, Settings controls, Inspector blocks, themes and native device registration. Hooks of a mod's own on Bitwig's builders for these are the wrong approach in Patchbay: every such mod patches the same builders again and places its entries its own way, while the framework patches them once for all mods and puts every mod's entries in one consistent order.

Five frameworks take registrations or calls from mods' Java code:

| Framework | Mod ID | Version to compile against | Package | Lets a mod add |
|---|---|---|---|---|
| Framework: Actions and Menus | `action-menu-composition-framework` | `1.0.0` | `bml.actions` | Bitwig actions (shortcuts, Commander) and items in Bitwig's menus |
| Framework: Settings | `preferences-composition-framework` | `1.3.0` | `bml.preferences` | Controls in Bitwig's Settings |
| Framework: Inspector | `inspector-composition-framework` | `1.0.0` | `bml.inspector` | Blocks in Bitwig's Inspector, rows in its Device block |
| Framework: Interface | `panel-management-framework` | `1.0.0` | `bml.panels` | Panels (views) in Bitwig's layout, scales for Bitwig's own panels, layouts of Bitwig's panels, the order of the windows' bars, the radius of Bitwig's frames, and name and value pairs in the status bar |
| Framework: Notifications | `notifications-framework` | `1.0.0` | `bml.notifications` | Toasts, messages and running tasks in Bitwig's notification centre; layouts of its rows, watchers of its entries and a toast handler |

**Framework: Browser** (`browser-framework`, package `bml.browser`, compile against `1.0.0`) lets a mod hide parts of Bitwig's browsers while it is loaded (`Browser.hide`) and has its own options in Settings > Patchbay > Browser to hide the side browser's Quick Sources, filters, search suggestions and details pane (all shown by default), add file kinds, add a widget to every browser search field (`Browser.searchAccessory`), read and select a browser's results (`Results`), show a window's side browser and focus its search field (`SideBrowser.show`, `SideBrowser.focusSearch`; the framework's own action Focus Side Browser Search Bar does the same), and offer a view of the side browser, which may place the results column itself (`View.results`) or show the mod's own widget in the Browser panel, with helpers for previews, inserting at the play cursor, file drags, content locations, searching and listing Bitwig's library (plug-ins and devices included) with inserting and dragging its items as Bitwig's browser does, and listing the open project's tracks, devices and clips. `Feature.SIDE_PANE` is deprecated; `Features` only reads values, nothing is stored. Its `README.md` is the reference.

**Framework: Piano Roll** (`piano-roll-framework`, package `bml.pianoroll`, compile against `1.0.0`) and **Framework: Editor Server** (`editor-server-framework`, package `bml.editor`, compile against `1.0.0`; serves a mod's browser-based editor from inside Bitwig) are also described in their own `README.md`. To tell the user something, a piano roll mod posts a toast with Framework: Notifications.

Two take content that needs no code; they are covered at the end of this page: **Framework: Themes** (`bte-theme-loader`, themes) and **Framework: Nitro Devices** (`custom-device-registrar`, native devices, modulators and Grid modules). Both also have an API for mods: Nitro Devices' is `bml.nitro` (compile against `1.9.0-dev.25`).

These are the versions this page describes. An installed framework may be older: a mod that uses something newer says so with `min_version` in its `requires`, and its `README.md` is the one for the version you have. Use a framework whenever it covers what the mod does: the mod then needs no hooks for it, and its entries sit with other mods' entries in one consistent order. Each framework's `README.md` (in its release ZIP and its installed folder) is the full reference for its API; this page shows the parts every mod uses.

## How a mod registers

The same three steps for Actions and Menus, Settings, Inspector, Interface and Browser, and for Notifications' row layouts, watchers and toast handler (posting a notification needs no registration):

**1. A registration in `mod.json`**, naming the framework as `consumer`:

```json
"registrations": [
  {
    "id": "actions",
    "consumer": "action-menu-composition-framework",
    "descriptor": "actions.properties",
    "jar": "helper.jar"
  }
]
```

No other keys are allowed. `id` is the registration's ID within the mod. `descriptor` and `jar` are paths inside the mod's installed folder. `jar` names the code the framework runs (a provider); a framework that only reads files, such as Nitro Devices, needs none, and a mod with no Java leaves it out. A mod may register with several frameworks: one entry each, with different IDs and descriptors.

**2. The descriptor file**, in the mod's `package/` folder (so it lands next to `mod.json`):

```properties
api.version=1
provider.class=com.example.mymod.MyActions
```

**3. The provider class** in the mod's source: public, with a public no-argument constructor, implementing the framework's provider interface. The framework calls its `declare` method once.

To compile it, put the framework's `helper.jar` on the classpath: in `build.json`, `"classpath_mods": ["<framework-id>@<version>"]`; in a manual build, the jar itself ([building.md](building.md)). A mod using two frameworks lists both, `"classpath_mods": ["preferences-composition-framework@1.3.0", "action-menu-composition-framework@1.0.0"]`, and has two registrations and two descriptors. All providers and any hooks live in the one `helper.jar`.

The registration jar is translated by Patchbay like hook code, so a provider can use Bitwig's classes directly (`bitwig.obf...` with the mod kit).

A framework a mod registers with is one of its prerequisites ([mods.md](mods.md#prerequisites)): ticking the mod in the Patchbay window ticks the framework, and a mod whose framework is turned off or isn't installed is an error that stops Load until it is fixed. To ask for a minimum framework version, add it to the mod's `requires` list.

## Rules every framework follows

- `declare`, and every callback the mod hands in, run on Bitwig's UI thread: keep them short.
- An exception from mod code is logged with the mod's ID and contained: that entry is left out, everything else works.
- A descriptor that is missing or invalid, a provider that can't be loaded or throws in `declare`: the mod's entries are skipped and logged; other mods are unaffected.
- The framework decides only **where** entries go: after Bitwig's own, in a fixed order (alphabetical by label or title, details per framework). What the entries are and how they look is the mod's choice.
- IDs only need to be unique within the mod, except action IDs (below).

## Which part of the status bar?

Bitwig's status bar has two parts, and each has its own API:

- **Description** (left): what is under the pointer, its name and value ("CUTOFF 1.20 kHz"). Bitwig gives the first pair; Framework: Interface's `StatusBar.pairs` adds more (`bml.panels`, below).
- **Hints** (right): what you can do with it, tied to real gestures ("CLICK Browse", "SHIFT+CLICK Arm exclusively"). Bitwig writes the gesture and modifiers in its own words and order. Framework: Actions and Menus' `Clicks` sets them on Bitwig's widgets (`bml.actions`, below); a Nitro Devices custom view answers them itself with `CustomWidget.hint` (Native devices, below).

Rule of thumb: values go in pairs, actions go in hints. Never put an action in pairs or a value in hints.

An example of a view's hints, with what Bitwig shows: Nitro Devices' README, under Making one (custom widgets, custom views and stand-ins).

## Actions and menus (`bml.actions`)

Descriptor `actions.properties`; provider interface `bml.actions.ActionProvider`; `declare(Actions actions)` is called once, after Bitwig has registered its own actions.

```java
import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;

public final class MyActions implements ActionProvider {
    @Override
    public void declare(Actions actions) {
        actions.category("my_mod", "My Mod");
        actions.action("my_mod_tidy", "Tidy Up")           // action ID, label
               .in(Menu.DEVICE, Menu.selectionToolbar("device"))
               .category("my_mod")
               .icon("tidy_icon")                         // a resource ID from mod.json
               .onRun(context -> Tidy.run(context.device()));

        var sub = actions.submenu("notes", "Note Tools")
               .in(Menu.selection("arranger_clip_instrument_note"));
        sub.action("my_mod_merge", "Merge Notes").onRun(context -> Notes.merge(context.selection()));

        actions.bitwigAction("paste_and_push")            // one of Bitwig's own actions, by Bitwig's ID
               .in(Menu.selection("arranger_clip_time_selection"));
    }
}
```

- `action(actionId, label)` creates a real Bitwig action: it can get a shortcut and appears in the Commander. Builder: `.in(Menu...)` (none: shortcut and Commander only), `.onRun(ActionContext -> void)` (required), `.menuLabel(...)`, `.visibleWhen(ActionContext -> boolean)`, `.category(id)`, `.icon(resourceId)`, `.menuOnly()` (a menu row with no Bitwig action), `.bindOn(Class...)` (below).
- **Action IDs are stored by Bitwig** in the user's shortcuts: never change one after release, and prefix it with the mod ID, hyphens turned into underscores (mod `my-mod`: `my_mod_tidy`). The framework refuses a second action with an ID already used.
- Category: use one of Bitwig's (the README lists them) when the action belongs with Bitwig's own there, e.g. `mixer` or `arranger`; declare one of the mod's own with `actions.category(...)` when a mod has several actions that belong together. Bitwig's Settings → Shortcuts page shows which category each of Bitwig's own actions is in; in the jar, the class that declares an action ID names its category ID next to it.
- Menus: `Menu.DEVICE`, `Menu.PARAMETER`, `Menu.SELECTION` / `Menu.selection(kind)`, `Menu.SELECTION_TOOLBAR` / `Menu.selectionToolbar(kind)`, `Menu.CLIP_SLOT`, `Menu.BROWSER_ITEM`, `Menu.BROWSER_LOCATION` (the right-click on a row of the browser's Locations filter; `ActionContext.location()` gives the clicked library location, null for other rows), `Menu.PLAY` (the dropdown beside the transport's Play button, after Bitwig's Play options; `ActionContext` gives only `widget()` there). The selection kind IDs and Bitwig's category IDs are listed in the framework's README.
- `ActionContext` gives what the action was run on: `device()`, `parameter()`, `selectionKind()`, `selection()`, `slot()`, `item()`, `items()`, `location()`, `menu()`, `widget()` (the parent for a dialog); from `0.10.0-dev.4`, for a menu opened on selected Grid modules, `gridModules()` (Bitwig's module objects, in the selection's order) and `gridDevice()` (the Grid device holding them). Getters return `null` when they don't apply, including for shortcuts and the Commander (`items()` and `gridModules()` return an empty list). Bitwig objects come as `Object`; cast them.
- Order in a menu: after Bitwig's entries and a separator; submenus first, then items, each alphabetical by label.
- **Shared keys:** a user can put one key on several actions (Bitwig's own keymap does, and the mod Shortcuts: Share a Key adds an **Add** button to the shortcut dialog for it). Bitwig runs one action per key press, looking outwards from the focused widget, so an action bound on the project window (the default) comes before Bitwig's window-level actions on the same key. An action meant to share a key should use `.bindOn(widgetClass...)`: it is bound only on those Bitwig widgets and their subclasses, and anywhere else the key goes to Bitwig as if the action didn't exist. The framework's README has the details.
- **Modifier clicks** (from `0.9.0-dev.1`): `bml.actions.Clicks` gives one of Bitwig's buttons a Shift-, Ctrl/Cmd- or Alt-click named in the status bar hint, from a mod's own hook on the code that builds the button; no registration. `Clicks.click(id, label, run)` makes a click once; `Clicks.onModifierClick(button, Clicks.Modifier.SHIFT, () -> setting ? a : b)` asks the supplier on every hover and click, so the hint follows a setting at once, and `null` means no entry and no click. `Clicks.hint(widget, text)` sets a plain click's hint; `Clicks.hint(button, () -> ...)` (from `0.9.0-dev.3`) asks for it on every hover, so it can follow a setting, and keeps Bitwig's own plain click. Don't subclass Bitwig's action or click classes for this. The framework's README has the details.
- **Recommended: register only what makes sense on its own.** Patchbay's own mods add an action (a shortcut and Commander entry) or a menu entry only where it is useful without the mod's own window: an action that just opens or drives a control in the mod's window belongs in that window. This keeps Settings > Shortcuts and the Commander clean. It is a convention, not something the framework enforces.

## Settings (`bml.preferences`)

Descriptor `preferences.properties`; provider interface `bml.preferences.PreferenceProvider`; `declare(Preferences preferences)` is called once, when Bitwig first builds its Settings.

```java
import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

public final class MySettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        preferences.checkbox("open_window", "Open plug-in window on insert")
                   .in(Section.of("behaviour/device"))                       // one of Bitwig's sections
                   .value(MyMod::openWindow, MyMod::setOpenWindow);

        Section mine = preferences.section(Page.USER_INTERFACE, "my_mod", "My Mod"); // a new section
        preferences.number("height", "Minimum height", 20, 200).wholeNumbers()
                   .in(mine)
                   .value(MyMod::height, MyMod::setHeight);
    }
}
```

- Controls: `checkbox` (`BooleanSupplier`, `Consumer<Boolean>`), `choice` and `dropdown` (option position from 0: `IntSupplier`, `IntConsumer`), `number` and `slider` (`DoubleSupplier`, `DoubleConsumer`; `.wholeNumbers()` rounds). Every control needs `.in(Section)` and `.value(getter, setter)`. Optional: `.enabled(BooleanSupplier)` greys a control out with Bitwig's own disabled state while it answers false (the control refuses changes), and `.needsRestart()` for an option that applies after a restart.
- Controls whose contents the mod supplies each time they are shown (from 1.1.0): `dropdown(id, label, Supplier<List<String>>)` (the value is the option's text: `Supplier<String>`, `Consumer<String>`), `folders(id, label)` (a folder list as on Bitwig's Locations page: `Supplier<List<Path>>`, `Consumer<List<Path>>`) and `searchList(id, label)` (rows with a search field, as on Bitwig's Plug-ins page, each a checkbox or a dropdown that may end with a file option: `.rows(Supplier<List<SearchList.Row>>)`; `.addFolder(Consumer<Path>)` adds Bitwig's Add Folder button, and a row's `.removable(Runnable)` its ×).
- A button (from 1.1.0-dev.13): `button(id, text, Runnable)` is Bitwig's own Settings text button (as **Connect to JACK** on its Audio page); the action runs on Bitwig's GUI thread when the user clicks it. It keeps no value, so it needs no `.value(...)`; `.label(label)` gives its row a label (without one, the label column stays empty and the button sits under the value controls above it), and `.enabled(...)` greys it out.
- `Preferences.refreshSettings()` shows those controls again from their getters, for example after a folder is added, and has every other control read its enabled state and value again; `Preferences.refreshBitwig()` redraws every window as a Contrast change does, for a value read at paint time; `Preferences.restartNotice(what)` (from 1.1.0-dev.11) shows Bitwig's "Restart Bitwig to apply" notification for a restart-only option the mod changed itself. Call them from a setter (Bitwig's GUI thread).
- Every control except a checkbox is a labelled row. As on Bitwig's own pages, a section's labels share one column, 185 px wide or as wide as its widest label, so the section's widgets line up; on a full page (`fullPage`) every labelled row on the page shares one column.
- **A page several mods share** (from 1.1.0-dev.10): each mod declares the same page ID and label, and places its sections by position: `section(page, id, title, position)`, or `section(page, id, position)` for a section without a heading, whose rows follow the section before it as more of its rows. `divider(page, id, position)` puts Bitwig's line between Settings sections at a position on a full page; it shows only between two sections, once, so each mod declares the dividers its own sections need and either mod alone lays out cleanly. Framework: Themes and Framework: Interface share **Settings > Appearance** this way (positions 100 to 900, listed in Interface's `InterfaceOptions.declare`).
- `.decibels()` on a number field or slider shows the value as Bitwig's decibel fields do, for example `-60.0 dB`; the value is in decibels.
- **The mod keeps its values.** The framework stores nothing: the getter is called whenever Bitwig shows the control, the setter when the user changes it. Store values with `MOD.settings()` ([writing.md](writing.md)), or in a file inside a `preserve` directory resource. The default is whatever the getter returns before anything is stored.
- Places: `Section.of(sectionId)` for one of Bitwig's sections (IDs and headings in the framework's README; open Bitwig's Settings to see what each section already holds, and put a control next to related ones), `preferences.section(page, sectionId, title)` for a new section, `preferences.page(pageId, label)` for a page of the mod's own. Prefix new section and page IDs with the mod ID, hyphens turned into underscores, as for action IDs (`preferences.section(Page.RECORDING, "my_mod", "My Section")`).
- **Recommended: the Patchbay page.** Patchbay's own mods put their options on one page, "Patchbay", below Bitwig's pages in the Settings sidebar, so users find every mod's options in one place. Each mod asks for the page with `preferences.patchbayPage()` (from Framework: Settings 1.2.0-dev.8), then declares a section of its own on it, titled with the mod's name without its area prefix ("Track Settings" for "Arranger: Track Settings"):

  ```java
  Page patchbay = preferences.patchbayPage();          // the page every mod shares
  Section mine = preferences.section(patchbay, "my_mod", "My Mod");
  ```

  Mods built before 1.2.0-dev.8 declare it as `preferences.page("mods", "Mods")`, which is still the same page, shown as Patchbay. This is a convention, not a requirement: Bitwig's own sections, a new section on one of Bitwig's pages, or a page of the mod's own all work the same way.
- A mod can't choose where a new section goes. It can't be placed next to one of Bitwig's sections (e.g. directly below Recording > Auto-arm): new sections always come after all of Bitwig's sections on the page, alphabetical by title.

## Inspector blocks (`bml.inspector`)

Descriptor `inspector-blocks.properties`; provider interface `bml.inspector.InspectorProvider`; `declare(Blocks blocks)` is called once, before the first Inspector panel is built.

```java
import bitwig.obf.dXW; // a vertical or horizontal group of widgets
import bitwig.obf.dwm; // a text label
import bml.inspector.Blocks;
import bml.inspector.Context;
import bml.inspector.InspectorProvider;

public final class MyBlocks implements InspectorProvider {
    @Override
    public void declare(Blocks blocks) {
        blocks.block("summary", "My Summary")             // block ID, title shown in Bitwig's block header
              .in(Context.TRACK, Context.DEVICE)
              .content(context -> {
                  dXW column = dXW.cyM(2);                // a vertical group with room for two widgets
                  column.gs(dwm.gou("First row"));        // add a label
                  column.gs(dwm.gou("Second row"));
                  return column;
              });
        blocks.deviceRows("pages")                        // rows at the end of Bitwig's Device block
              .content(context -> dwm.gou("A row of my own"));
    }
}
```

- `block(blockId, title)`: `.in(Context...)` (required), `.top()` or `.bottom()` (default), `.content(BlockContext -> Object)` (required). `content` returns one of Bitwig's widgets, built each time Bitwig builds the panel; the framework puts it under Bitwig's own block header with `title`.
- Contexts: `TRACK`, `DEVICE`, `ARRANGER_CLIP`, `LAUNCHER_CLIP`, `SLOT`, `SCENE`, `NOTE`, `NOTE_SECTION`, `NOTE_OPERATORS`, `NOTE_EXPRESSIONS`, `MODULE`, `MODULATOR`, `CUE_MARKER`.
- `BlockContext`: `context()` (the `Context` being built) and `panel()` (Bitwig's Inspector panel, as `Object`).
- Order: `top` blocks before Bitwig's, `bottom` blocks after them, each alphabetical by title.
- `bml.inspector.Rows` builds Bitwig's own number fields, dropdowns and buttons bound to values the mod keeps, so a block of simple parameters needs no Bitwig names: `Rows.column(Rows.number(context, "Amount", 0, 100, 50, " %", false, get, set), Rows.button(context, "Apply", run))`. `Rows.when(context, condition, rows...)` shows rows only while a condition holds, asked again whenever a row of the block changes, so a block can show only what the current choice uses. `Rows.button(context, label, onClick, enabled)` greys a button out while `enabled` is false, and `Rows.onUserChange(context, listener)` runs after the user changes any row. The framework's README has the calls.
- `Rows.number(context, label, min, max, resetTo, suffix, signed, get, set)` is a whole-number field; when its range runs from below 0 to above 0, the value is drawn from 0, as Bitwig's Pan and Timbre fields draw from the centre.
- `Rows.steps(context, label, labels, resetTo, get, set)` (and with a final `enabled`) is a number field over an ordered list, `String[] labels`, for values that have an order, such as note lengths: it shows the label at the current place, dragging up moves towards the end of the list, typing a label chooses it (case and spaces ignored), and double-click resets to `resetTo`. `get` and `set` use the place in the list from 0. A list with no order is a `Rows.choice`.
- `Rows.text(context, label, text)` is a read-only line of text (`Supplier<String>`), read again whenever the block's rows are (`Rows.refresh`, or a change in another row); a null `label` gives the text the whole row.
- `blocks.onBlockBuilt(listener)` tells a mod about every block the Inspector builds, Bitwig's own and the mods', for a mod that changes how blocks look or behave. The framework's own option "Minimise blocks" puts fold arrows on blocks this way. The listener gets a `BuiltBlock` right after the block's body is filled, while Bitwig is still building the block:
  - `context()`;
  - `title()`;
  - `bitwigBlock()`;
  - `modId()` and `blockId()`, both null for Bitwig's blocks;
  - `panel()`;
  - `widget()`, Bitwig's widget group with the header first, then the body. The listener may change it.

  Listeners run in mod-ID order each time Bitwig builds a panel. A mod's block is passed only when its content was built.
- The Inspector framework needs Framework: Settings 1.1.0-dev.8.

## Interface (`bml.panels`)

Framework: Interface (ID `panel-management-framework`) lets a mod add its own panels, called **views**, to Bitwig's layout. Each view gets a button in the bottom bar, a **Show** action and a **scale** (75% to 200%, set in Settings or from the button's right-click menu). Its own options (on **Settings > Appearance**, which it shares with Framework: Themes) put the track headers, the Inspector and the Browser panel on either side, scale Bitwig's main panels and choose the bar order and shapes; at their defaults, the framework changes nothing in Bitwig on its own. It needs Framework: Actions and Menus and Framework: Settings.

A view is registered like the other frameworks' entries: a registration with `"consumer": "panel-management-framework"`, a descriptor (`api.version=1`, `provider.class=...`) and a provider class.

```java
import bml.panels.PanelProvider;
import bml.panels.Panels;

public final class MyPanels implements PanelProvider {
    @Override
    public void declare(Panels panels) {
        panels.view("my_view", "My View")
              .icon("my_icon")                                // a resource from mod.json
              .content(context -> MyWidget.create(context));  // one of Bitwig's widgets
    }
}
```

- **Where a view appears:** with a layout mod such as Panel: Streamlined Views, in its view stack; without one, as one more tab of each mode's lower panel.
- **Icons:** required, a resource of the mod: one of Bitwig's SVG icons by reference (`kind: bitwig`) or the mod's own 19 x 19 SVG.
- **Bitwig's own panels:** `panels.bitwigPanel(viewId, label, panelClass)` gives one of Bitwig's panels a scale wherever Bitwig shows it (the framework itself does this for Bitwig's main panels, its Panel scale options).
- **The scale setting:** a view or panel gets a Panel Scale control in Settings unless the mod calls `.scaleSetting(false)` and places it itself; `bml.panels.PanelScale` reads and sets the scale (`choices()`, `get`, `set`), applied at once in every window.
- **Layout mods** declare Bitwig panels they place themselves (`panels.bitwigView(...)`) and a layout policy (`panels.policy(...)`) that builds the view stack or side columns. Only this framework patches Bitwig's display-profile builders.
- **Bars and frames:** `panels.ui()` gives the mod's `Interface`: `barOrder("footer", "main", "header")` orders each window's rows (applied on `Panels.refresh()`), `value("pill.max-height", "24")` gives one of the theme keys below (per key, the user's option in **Settings > Appearance** while its **Appearance options** is Custom, then a mod's value, then the theme's, then Bitwig's), and `frameRule((width, height, radius, scale) -> radius)` sets the corner radius Bitwig's rounded frames are drawn with. A theme gives the same without code, in `interface.properties` in its folder (`bars`, `radius.scale`, `pill.max-height`, `pill.roundness`, `outlines.<row>`, `frame.<style>.radius`, `frame.<style>.corners`, and the sides: `sides.track-headers`, `sides.track-controls`, `sides.track-colour-bar`, `sides.inspector`, `sides.browser`); a mod's values come first. Menus and other popups keep Bitwig's own look: the shape keys and rules don't reach inside them.
- **Status bar pairs:** `bml.panels.StatusBar.pairs(widget, pairs)` adds name and value pairs to the description part of the status bar, after Bitwig's own, for a widget or a drag; `StatusBar.value(widget, value)` gives the first pair's value, and `StatusBar.refresh()` asks for them again. `StatusBar.available()` says whether they can be shown.
- **The From theme / Custom switch, for other frameworks:** the system property `patchbay.interface.options` is `theme` or `custom` while Interface runs (unset otherwise); `bml.panels.OptionsMode.onChange(Runnable)`, reached by reflection, runs a listener on Bitwig's GUI thread after each switch, and `OptionsMode.keepCustom(why)` switches to Custom keeping every value in effect. Framework: Themes' fonts and icons follow it.

The framework's `README.md` is the full reference: `ViewContext`, saved values, `replaces("mixer")`, scales, layout policies, which display profiles show views, and bars and frames (with the frame styles' names).

## Notifications (`bml.notifications`)

Framework: Notifications lets a mod tell the user something the way Bitwig does: a **toast** (Bitwig's transient notification), a **message** in Bitwig's notification centre (the dot at the top right of the window), or a running **task** there with a status line, a progress bar and Cancel. Plain Java, no Bitwig names, safe from any thread. It needs no other mod.

Posting needs no registration: add `{ "id": "notifications-framework", "min_version": "0.3.0-dev.1" }` to the mod's `requires`, compile against the framework's `helper.jar`, and call `bml.notifications.Notifications`.

```java
import bml.notifications.Notifications;
import bml.notifications.Severity;
import bml.notifications.Task;

Notifications.toast("My Mod: nothing selected");                  // a reply to a click
Notifications.message(Severity.ERROR, "Export failed", "The disk is full.")
        .action("Open Folder", () -> openFolder(dir))             // a button; runs on Bitwig's UI thread
        .post();                                                  // or Notifications.post(severity, title, text)

Task task = Notifications.task("Render Stems", () -> job.cancel()); // null instead: no Cancel button
task.status("Rendering drums...");
task.progress(0.25);                                              // 0 to 1; progressUnknown() for the busy bar
task.finish();                                                    // always, however the work ends
```

- Which to use: a toast for a reply to what the user just clicked; a task for a job that takes a while; a message for an outcome to find later (done, failed, needs something installed).
- Messages: `Severity` `INFORMATION`, `WARNING` or `ERROR`; `.closable(boolean)`, `.dismissAfterSeconds(int)` (0, the default, keeps it), `.quiet(boolean)` (a quiet message doesn't open the centre; information is quiet by default). The returned `Message` can `replace(title, text)` and `dismiss()`.
- Tasks: the entry appears at once; while no progress is known it shows Bitwig's busy bar. `status`, `progress`, `progressUnknown` and `finish` return at once; Cancel runs the mod's callback once, and stopping the work is the mod's. Bitwig doesn't show a task that ends within 300 ms. To say how a task ended, post a message after `finish()`.
- Write a toast as "My Mod: what happened". A mod's toast handler may show it another way (Notifications: Adjustments can make it a centre message titled with the text before the colon).
- **Watching the centre:** a provider implementing `bml.notifications.CentreProvider` gets `declare(Centre centre)`; `centre.watch(CentreWatcher)` is told `shown(entry)` and `ended(entry)` for every entry the centre shows, from every mod and from Bitwig (`CentreEntry`: task or message, title, text, severity, cancelled, shown and ended times, `replaced()`). Every watcher is told. Notifications: Adjustments records its history this way.
- **Taking toasts:** `centre.toasts(ToastHandler)` gets every toast before Bitwig shows it, as `Toast(text, fromController)`; return true to take it. One handler is used (the last by mod ID). Notifications: Adjustments uses one to show pop-ups in the centre.
- **Message rows outside the centre:** `Notifications.messageRow(severity, title, text, onClose)` gives Bitwig's own message row (laid out by the styler in use) for a mod's own views, never posted.
- **Row layouts:** a mod can lay out every task and message row in the centre, Bitwig's own included (Notifications: Adjustments lays out task rows). It registers with `"consumer": "notifications-framework"`, provider interface `bml.notifications.RowProvider` (or `CentreProvider`, whose `Centre` extends `Rows`), with a descriptor of its own naming (`notification-centre.properties` in Patchbay's own mods); `declare(Rows rows)` sets `rows.taskRows(...)` and `rows.messageRows(...)`, which get each row as Bitwig built it, with its parts under plain names, to move, replace, hide or add parts. A styler runs on Bitwig's UI thread each time Bitwig builds a row. One styler of each kind is used: when several mods declare one, the last by mod ID wins. A styler that throws is logged and not called again in the session. Without a styler, rows stay as Bitwig draws them.

The framework's `README.md` is the full reference: every call, the parts of a row and the text looks.

## Themes (`bte-theme-loader`)

Framework: Themes recolours Bitwig from a theme in a theme folder the user lists in Bitwig's Settings.

A theme changes Bitwig's colours, and optionally its icons, images and fonts, with no code. Make it a theme of this framework, not a mod with hooks on Bitwig's colours or resources.

- A theme is a `.bte` file in one of the user's theme folders (**Settings > Appearance > Theme folders**), or a folder there holding one `.bte` file and optionally `overlays/`, a `fonts.properties` (fonts, applied when Bitwig starts), an `interface.properties` (Framework: Interface's bars, shapes and sides) and a `contrast.properties` (Bitwig's own Contrast settings). The framework names it after the file or folder. Nothing else is needed.
- A folder with no `.bte` file but a `fonts.properties` is a **font set**, and one with an `overlays/` folder an **icon set** (or both), laid out as inside a theme: listed under **Fonts** or **Icons and images**, not under **Theme**.
- A folder can hold a `mod.json` to set the theme's name and where its files are. Renaming a theme with no `mod.json` makes it a new theme.
- Its colours are a `.bte` file in the format of Berikai's [Bitwig Theme Editor](https://github.com/Berikai/bitwig-theme-editor): one `<Bitwig colour name>: <colour>` per line.
- Optional overlays replace Bitwig's icons and images by path (`overlays/icons/browser/device_instrument.svg` replaces Bitwig's file of that path). Use your own artwork: never ship copies of Bitwig's files, edited or not.
- One theme is active at a time, or Original (Bitwig's own look), chosen under **Settings > Appearance > Theme** and applied at once: its colours, and the folder other frameworks read their files from. Icons and images (**Icons and images**, themes with `overlays/`) and fonts (**Fonts**, themes with `fonts.properties`) are each chosen apart and apply when Bitwig starts. Original is where every option starts, so the framework can stay ticked.
- Choosing a theme also writes Bitwig's own Contrast settings (**Settings > User Interface > Contrast**), whatever the From theme / Custom switch says: the keys `midtones`, `black_level`, `timeline_background` (0 to 100), `beat_grid_colour` (`black` or `white`) and `beat_grid_lines` (0 to 100) from the theme's `contrast.properties`; rows it leaves out, and every row for a theme without the file, stay as they are. Original writes Bitwig's defaults for all five. They are written only when a theme is chosen, never at start, and stay Bitwig's own settings: a hand edit stays until a theme that sets that row, or Original, is chosen, and unticking the framework leaves them as they are.

**For other frameworks.** While Themes runs, the system property `patchbay.themes.colours` names the theme in use (the Theme option) and `patchbay.themes.folder` is its folder's absolute path (each `""` when Original is chosen, and the folder also `""` for a `.bte` file with no folder of its own). `bml.themes.ThemeEvents.onChange(Runnable)`, reached by reflection so that neither needs the other, registers a listener: listeners run on Bitwig's GUI thread after a switch is applied, in the order they were added. Nothing fires for the theme Bitwig starts with, so read the properties at start. In the other direction, Themes follows Framework: Interface's From theme / Custom switch (`patchbay.interface.options`, `bml.panels.OptionsMode`, by reflection): From theme, its Fonts and Icons and images follow the Theme, greyed out; without Interface they are always the user's.

**For editors** (from 0.17.0-dev.1). A theme editor, such as Designer: Themes, reaches six more static methods on the same `ThemeEvents` class, by reflection: `folders()` (the theme folders), `themes()` (every theme, font set and icon set, with its files), `colours()` (every colour name Bitwig has registered, with Bitwig's own value as packed ARGB) read; `preview(String bte)` (shows `.bte` text as the chosen theme's colours without touching its file), `reapply()` (reads the chosen theme's files again) and `choose(String name)` (makes a theme Bitwig's Theme) change what Bitwig shows, on Bitwig's GUI thread. The framework's `README.md` lists them. From 0.18.0-dev.1, four more for the Contrast settings: `contrast()` reads the rows and their values in Bitwig; `previewContrast(String properties)` writes `contrast.properties` text to Bitwig, keeping the values from before the first preview, `endContrastPreview()` writes those back, and `applyContrast()` writes the chosen theme's rows as choosing it does.

The framework's `README.md` has the optional manifest, the `.bte` keys it supports and how overlays are matched.

### components/

Patchbay doesn't read `components/`: it passes the folder to the mods by its path (`bml.api.Bml.componentsFolder()`), and each mod decides what is in it. A framework that offers a choice (as Themes and Framework: Shell do) lists the folder as one of its own folders and makes the choice inside Bitwig. A manifest's old `component_groups` is ignored.

## Native devices (`custom-device-registrar`)

Framework: Nitro Devices makes Bitwig load native devices, modulators and Grid modules that don't ship with Bitwig (`.bwdevice`, `.bwmodulator`, `.bwmodule`), so they appear in Bitwig's browser like its own. It needs no code: the user lists the folders that hold them.

- The folders are chosen in Patchbay's Settings › **Device folders**. At each start the framework scans them (and their subfolders), reads each file's UUID with Bitwig's own reader and registers it under its file name. A device author ships the files; nothing else is needed.
- The list is kept in `mods/custom-device-registrar/config.json` in the settings folder (**Settings › Troubleshooting › Settings folder** in Patchbay shows where), as `"folders"`. An update of the framework leaves it alone. The older `directories` and `registrations` keys still work but are deprecated.
- A listed folder that is missing or unreadable is an error on Patchbay's Errors page and stops Load.
- New or changed files are picked up while Bitwig runs: **Check for New Devices** (in the Commander, a browser item's right-click and the Locations right-click) registers them and reindexes their folders. A mod that writes files calls `bml.nitro.NitroDevices.refresh()`, which does the same and returns per-kind counts. Removing a listed folder, or renaming a file under the same UUID, still needs a restart.
- A file whose compiled Nitro code doesn't decode on the running Bitwig (made for another version) isn't registered, and loading it is refused with that reason.
- A file's metadata `device_description` is shown as its description in the Inspector and the browser (Bitwig's own text wins for Bitwig's names).
- A mod can ship files: a registration `{"id": "devices", "consumer": "custom-device-registrar", "descriptor": "nitro-content.json"}` (no `jar` needed, so the mod can have no Java at all; loader 0.36.0-dev.20 or later) and the descriptor `{"schema_version": 1, "folders": ["modules"]}`, folders relative to the descriptor's folder. They are scanned after the user's folders and come and go with the mod. A mod with no Java has an empty `"targets": {}` and `"hooks": []`, no `helper`, and `src/` holds whatever it is built from; `build_mod.py` then ships no `helper.jar`.
- The user also chooses where mods save the devices, modules and modulators they make (**Devices folder**, **Modules folder** and **Modulators folder** in the same section). These three folders are scanned first, whether or not they are listed.

### The Java API (`bml.nitro`)

Compile against the framework's `helper.jar` and add it to the mod's `requires`. Everything below is a static method of `bml.nitro.NitroDevices`; `kind` is `"device"`, `"modulator"` or `"module"`.

| Call | What it does |
|---|---|
| `refresh()` | Checks the folders again and applies what changed while Bitwig runs. Returns a `CompletableFuture<Result>`: `added()`, `devices()`, `modulators()`, `modules()`, `rescanned()`, `problems()`, `restartNeeded()`. Any thread. |
| `files(kind)` | The files the framework registered, as a `Map<UUID, Path>`. |
| `outputFolder(kind)` | The folder where mods save files of that kind. Ask at each save: the user can change it. |
| `outputFile(modId, kind, fileName)` | Where the mod may save that file. Throws `FileAlreadyExistsException` when the name is taken by a file this mod didn't save, or one changed since. |
| `outputWritten(modId, file)` | Records the file just saved. Call it after writing, then `refresh()`. |
| `outputFiles(modId)`, `removeOutput(modId, file)` | The files the mod saved that are still there; deletes one, only if it is unchanged since the mod saved it. |
| `itemKinds()` | The panel item kinds in use, each with the ID of the mod that registers it. |
| `moduleViews(moduleType)`, `item(kind, settings, panel)` | The views mods offer for a Grid module type, and the widget of one, for tools that place module views. |
| `customViews()`, `view(kind, settings, source, owner)` | The custom views mods offer, and the widget of one, for hosts that supply a view's data themselves. |
| `preview(kind, settings, values, surface, width, height, unit)` | Paints a kind's widget once, outside Bitwig's panels. Returns null when painted, else why not. |

### Panel items, module views and custom views

A **panel item** is a display or control of a mod's own that a device, modulator or module file can place in its panel. The file holds an empty group whose help ID is `nitro.item:<kind> key=value ...`; when Bitwig builds the panel, the framework puts the mod's widget in the group's place. Without the framework or the mod, the group stays empty and the file still loads and plays.

A mod offers its kinds in a registration with `"consumer": "custom-device-registrar"` and `"jar": "helper.jar"`. The descriptor is JSON:

```json
{
  "schema_version": 1,
  "panel_items": { "my-scope": "com.example.mymod.MyScope$Factory" },
  "module_views": {
    "<module type UUID>": [ { "kind": "my-scope", "label": "Scope", "w": 21, "h": 21, "grows": "wh" } ]
  },
  "custom_views": [
    { "kind": "my-scope", "label": "Scope", "width": 160, "height": 60, "levels": ["output"], "roles": [ { "name": "Attack", "hint": "continuous" } ] }
  ]
}
```

- `panel_items` names each kind's factory: a public class with a public no-argument constructor that implements `bml.nitro.PanelItem`. `create(Place)` returns one of Bitwig's widgets, or null for the empty group. Two ticked mods that register one kind are an error that blocks Load.
- `module_views` offers a kind as an extra view of a Grid module type. With `"replaces"`, the user can choose it in place of that module's own display under **Settings > Grid Views**.
- `custom_views` offers a kind to any host that supplies its data, such as Framework: Shell. `roles` are the parameters it reads and `levels` the audio levels.
- The package `bml.nitro.widget` draws an item without naming any of Bitwig's classes: extend `CustomWidget` (drawing on a `Canvas`, with the mouse and keys) and make the factory a `WidgetItem`. `CustomWidget.hint` names its gestures in the status bar.

Nitro: Displays, in the Mods repository, is an example of a mod that only offers panel items.

The framework's `README.md` is the full reference: the config format, what the framework does with each file, every key of the descriptor, the widget classes, testing a widget without Bitwig, and hot reload.
