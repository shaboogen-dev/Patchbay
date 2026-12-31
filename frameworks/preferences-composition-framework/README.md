# Framework: Settings

Like most of Patchbay's framework mods, Framework: Settings doesn't do a great deal on its own. Framework: Settings provides an API that can be used by a modder to place options within Bitwig's existing Settings sections, in new sections on existing pages, or on entirely new Settings pages.

If you're a standard user who has no interest in writing their own mods, you can probably close this readme right now and go on with your day. If you're a modder, the rest of this will talk about the specific capabilities of the framework and how you can take advantage of them for your own mods.

It has no options of its own. The options that mods add with it are in Bitwig's Settings, most of them on the **Patchbay** page in the sidebar, which shows once a mod has put something on it.

![Bitwig's Settings window](images/settings-window.png)

- Mod ID: `preferences-composition-framework`. Java package: `bml.preferences`.
- Built against Bitwig 6.1.4 (Windows x64). Will map to all Bitwig versions Patchbay supports on Windows, macOS and Linux.
- Needs Patchbay 0.36.0-dev.17 or later.

## Adding a control

Controls are the input paradigm of the Settings page. They are not recreations of native functions that look and act a bit like their counterparts, but are specifically exactly the same. This means that if you create a control within an existing menu, it will fit in with the rest of the controls around it.

A mod adds controls in three steps.

**1. Register with the framework in `mod.json`:**

```json
"registrations": [
  {
    "id": "preferences",
    "consumer": "preferences-composition-framework",
    "descriptor": "preferences.properties",
    "jar": "helper.jar"
  }
]
```

**2. Add the descriptor** (`preferences.properties`) to the mod's `package/` folder, so it lands next to `mod.json`:

```properties
api.version=1
provider.class=com.example.mymod.MySettings
```

**3. Write the provider** in the mod's helper jar. Compile against the framework's helper jar (`"classpath_mods": ["preferences-composition-framework@<version>"]` in `build.json`).

```java
package com.example.mymod;

import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

public final class MySettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        // In one of Bitwig's sections, below Bitwig's own controls.
        preferences.checkbox("open_window", "Open plug-in window on insert")
                   .in(Section.of("behaviour/device"))
                   .value(MyMod::openWindow, MyMod::setOpenWindow);

        // In a new section on one of Bitwig's pages.
        Section mine = preferences.section(Page.USER_INTERFACE, "my_mod", "My Mod");
        preferences.number("track_height", "Minimum track height", 20, 200).wholeNumbers()
                   .in(mine)
                   .value(MyMod::trackHeight, MyMod::setTrackHeight);

        // On a page of the mod's own.
        Page page = preferences.page("my_mod", "My Mod");
        Section general = preferences.section(page, "general", "General");
        preferences.choice("count_in", "Count-in", "None", "1 bar", "2 bars").in(general)
                   .value(MyMod::countIn, MyMod::setCountIn);
    }
}
```

The provider class must be public with a public no-argument constructor. The framework calls `declare` once, when Bitwig first builds its Settings.

## What controls can I access?

| Call                                     | Bitwig's widget                                                    | Value                                                                      |
| ---------------------------------------- | ------------------------------------------------------------------ | -------------------------------------------------------------------------- |
| `checkbox(controlId, label)`             | A checkbox with its label, as in Bitwig's own sections             | `.value(BooleanSupplier, Consumer<Boolean>)`                               |
| `choice(controlId, label, options...)`   | A row of option buttons, one selected (as Bitwig's Pre-roll)       | `.value(IntSupplier, IntConsumer)`: the selected option's position, from 0 |
| `dropdown(controlId, label, options...)` | A dropdown list, one selected                                      | as `choice`                                                                |
| `number(controlId, label, min, max)`     | A number field, dragged or typed (as Bitwig's New track volume)    | `.value(DoubleSupplier, DoubleConsumer)`                                   |
| `slider(controlId, label, min, max)`     | A slider with a number field beside it (as Bitwig's Contrast rows) | as `number`                                                                |
| `steps(controlId, label, steps...)`      | A row drawn as Bitwig's Block size row (Settings > Audio): a thin track with a marker snapping to the steps, left to right, and the step's name under it, in one frame. `.button(label, position)` adds Bitwig's toggle button on its left, as Block size's auto | `.value(IntSupplier, IntConsumer)`: the step's position, from 0, or `Steps.OWN` |
| `dropdown(controlId, label, Supplier<List<String>>)` | A dropdown list whose options are read each time it is shown | `.value(Supplier<String>, Consumer<String>)`: the selected option's text |
| `folders(controlId, label)`              | A list of folders built as Bitwig's Locations lists: the label in the label column, the list across the value column, each folder's path on its own row with Bitwig's × at its end, and a full-width **Add Folder** button under it that opens Bitwig's folder chooser | `.value(Supplier<List<Path>>, Consumer<List<Path>>)`: the whole list, in order |
| `button(controlId, text, Runnable)`      | Bitwig's own text button, as **Connect to JACK** on its Audio page, at Bitwig's Settings control height across the value column. No label by default: the label column stays empty, so the button sits under the value controls above it. `.label(label)` gives the row a label | none: the `Runnable` runs on Bitwig's GUI thread when the user clicks it |
| `searchList(controlId, label)`           | Bitwig's search field over a framed list of rows, as Bitwig's Plug-ins page lists plug-ins, laid out as the folder lists (`label` in the label column), or across the page's whole width with `.fullWidth()` (`label` as a heading above the field), or with no label with `.noLabel()`: each row one line, a checkbox (`SearchList.Toggle`) or a label with its dropdown (`SearchList.Pick`). Without columns, the dropdown sits in the row's right half and the detail follows the label in Bitwig's subtle text. With `.columns(headings…)`, the rows are a table on the page's background (no list frame) under a header row in Bitwig's table heading and Bitwig's section divider: the label, each of the row's cells, the dropdown, then the row's note | `.rows(Supplier<List<SearchList.Row>>)`; each row has a label, a detail (or `""`), cells and a note (both optional) and its own getter and setter |

<!-- image: one section with each control type (checkbox, option buttons, dropdown, number field, slider), labels in one column -->

Every control needs an `.in(Section)`, and every control except a button a `.value(...)`.

- `number` and `slider` take `.wholeNumbers()`: the value is rounded and shown without decimals, between the smallest whole number at or above `min` and the largest at or below `max`.
- `steps` takes `.button(label, position)`. With `position` a step, the button is a shortcut to it: lit while the marker is on that step; clicking it moves there. With `Steps.OWN`, it is a value of its own that isn't a step, such as "Original" where the stock look isn't on the scale: while it is on, the value is `Steps.OWN`, the text under the track reads the button's label and the marker sits at `.ownStep(step)` (the first step without it). Moving the marker to another step turns it off; clicking it while it is on returns to the step chosen last. The value changes only when the marker reaches another step, so a mod's setter runs once per step, not once per pixel. A typed step name in the field moves to that step.
- `number` and `slider` take `.decibels()`: the value is shown as Bitwig's decibel fields show theirs, for example `-60.0 dB`. The value you read and write is in decibels.
- `checkbox`, `choice`, both kinds of `dropdown`, `number`, `slider` and `steps` take `.needsRestart()` for an option that takes effect only after Bitwig restarts. End its label with "(needs restart)", as Bitwig's own such options do. When the user changes the value, Bitwig's transient notification says "Restart Bitwig to apply" and the label without "(needs restart)", for example "Restart Bitwig to apply Fonts". Nothing is shown when the user sets the value back to the one Bitwig started with.
- `checkbox`, `choice`, `dropdown`, `number`, `slider`, `steps`, `button` and a dropdown with live options take `.enabled(BooleanSupplier)` for an option the user can't change at the moment, for example while another option decides it. While it answers false the control is greyed out with Bitwig's own disabled state, as Bitwig greys its own unavailable options, and refuses changes (a button's click does nothing). The label stays as it is, as on Bitwig's own pages. It is read when Settings builds the page and again at `Preferences.refreshSettings()`, which also shows each control's value again if the mod changed it.
- The same controls, except `button`, take `.hint(String)`: one line saying what the option does, shown as Bitwig's own hover tooltip wherever the mouse rests on the row (its label and its control). Sentence case, no full stop at the end.
- Every control except a checkbox is a labelled row: the label on the left, the widget on the right (a button's label is empty unless declared). As on Bitwig's own pages, labels take a column 185 px wide. When a label is wider, that section's label column widens to it, so the section's widgets still start at one x.

It's important to understand that values are stored within your mod and not in the framework. The framework only provides a mechanism for you to show the value to a user and give them a way to alter it. Bitwig calls the getter whenever it shows the control, and the setter when the user changes it. Keep the value where the mod keeps its other settings (normally `MOD.settings()`), so it lasts across restarts.

- A `number` or `slider` value is kept between `min` and `max`. A `choice`, `dropdown` or `steps` getter that returns a position out of range shows the first option.
- Options are shown as written. Their positions are what the mod stores, so add new options at the end.
- `controlId` only needs to be unique within the mod; it names the control in the log.
- A value the mod changes elsewhere while Settings is open shows when Bitwig next redraws the control or rebuilds the page.

## Controls the mod fills when they are shown

A dropdown with a `Supplier` of options, a folder list and a search list read what they show from the mod each time they are shown: when Bitwig builds the Settings page, and again when the mod calls `Preferences.refreshSettings()`.

- A dropdown's value is the option's text. A value the options no longer hold is shown first, as `<value> (missing)`, until the user chooses another. Blank and repeated options are left out.
- A folder list's setter gets the whole new list after a folder is added (at the end) or removed. A folder already in the list isn't added twice.
- A search list's rows are `new SearchList.Toggle(label, detail, get, set)` (a `BooleanSupplier` and a `Consumer<Boolean>`) and `new SearchList.Pick(label, detail, options, get, set, fileOption, file)` (a `List<String>`, a `Supplier<String>`, a `Consumer<String>`, then the file option's text and a `Consumer<Path>`, both null for none). Each has a longer form with `cells` (a `List<String>`) and `note` after `detail`.
- A search list's field matches each row's label, detail and cells, ignoring case, as the user types. `.empty(text)` sets what is shown when there are no rows.
- With `.columnWidths(widths…)` (one per heading, in Bitwig's layout units), every column has that fixed width in the header and every row, whatever the content and the window; a longer text is shortened (…), and the rest of the row stays empty. A window narrower than the table cuts it off at the right, as Bitwig's own Settings rows are at their minimum width.
- With `.noLabel()`, a list in a section beside its title takes the section's whole width, from where other controls' labels start. The label is still the title of its folder chooser and its name in the log, so give it one.
- With `.detailColumn()` (a list without columns), the rows' details line up in a column before the dropdowns, as wide as the widest one shown, up to 240 px. The label takes the width that is left, all of it while no row shown has a detail.
- With `.shortenStart()`, a label that doesn't fit loses its start instead of its end. Use it for paths, whose end says which folder it is.
- A row's `.removable(Runnable)` returns the row with Bitwig's × at its end, in a list without columns: pressing it runs the `Runnable`. `.addFolder(Consumer<Path>)` adds Bitwig's **Add Folder** button under the list, which opens Bitwig's folder chooser and hands over the chosen folder, also when the list has it already. The rows are read again after either, and the search text stays.
- A `Pick` row's `.hint(String)` returns the row with Bitwig's hover tooltip on its dropdown, for a list where nothing else says what the dropdown sets.
- With `.dropdownWidth(width)` (a list without columns, in Bitwig's layout units), every row's dropdown has that width and the label is shortened (…) to make room.
- Without `.columnWidths`, a table's label and cell columns are each as wide as their widest text, heading included, measured as Bitwig lays them out: labels up to 480 px, cells up to 320 px, so they show in full first. The dropdown column takes all the width that is left, so its width never depends on what is selected. As the page narrows, the dropdowns give up width first, down to 130 px (room for a short option and the arrow); only then does the label column, down to 100 px, with its texts shortened (…). A note column (up to 200 px) follows the dropdowns only when a row has a note. Every row is Bitwig's Settings control height (21 px), with 3 px between rows and its dropdown at that height, as the rows on Bitwig's Recording page; the columns are 8 px apart.
- A `Pick` row's dropdown works as a live dropdown. With a `fileOption` (its text, such as "Choose file…") it ends the list: choosing it opens Bitwig's file chooser and hands the file to the row's file consumer; the value's setter isn't called.
- `Preferences.refreshSettings()` shows these controls again on the open Settings page, for example so a dropdown lists what is in a folder just added. Called from a setter or a button's action, it runs once that returns.
- `Preferences.refreshBitwig()` redraws every Bitwig window as a Contrast change does, dropping cached images of widgets, so a value the mod reads at paint time shows at once.
- `Preferences.restartNotice(what)` shows Bitwig's transient notification "Restart Bitwig to apply <what>", as a `needsRestart()` control does, for a restart-only option the mod changed itself (for example one that follows another option).
- Call these on Bitwig's GUI thread; setters run there.

## Sections and Pages

![Settings: pages in the sidebar, sections on each page](images/settings-pages-and-sections.png)

- `Section.of(sectionId)` is one of Bitwig's sections, by its ID below, or a section any mod declared. `id()` gives its ID and `page()` the page it is on.
- `preferences.section(page, sectionId, title)` declares a new section on a page, headed by `title`. Its ID is `<page ID>/<sectionId>`.
- `preferences.section(page, sectionId, title, description)` also shows a short description under the heading, in Bitwig's description text.
- `preferences.page(pageId, label)` declares a page in the Settings sidebar, shown with `label` as written. `Page.of(pageId)` is a page any mod declared.
- `preferences.patchbayPage()` is the **Patchbay** page: the page every mod shares for its options, each mod in a section of its own. Use it for a mod's options unless they belong on one of Bitwig's pages. `preferences.page("mods", label)` and `preferences.page("patchbay", label)` are the same page: the sidebar says Patchbay whatever `label` is given.
- `preferences.fullPage(pageId, label)` declares a page laid out as Bitwig's Plug-ins page: no label column, each section's heading above its controls at the page's left margin, its description under it, 15 px between sections. Folder lists and search lists run the page's whole width under their section's heading, without their own label, so give each its own section. Other controls keep Bitwig's labelled rows. A full page with a search list of fixed column widths (`.columnWidths`) is as wide as that table, so its folder lists, buttons, search fields and the table all end on one right edge at any window size.
- `preferences.section(page, sectionId, title, position)` places a section on its page by `position`: sections with a position come first, lowest first, then the others alphabetically by title. Mods that share a page agree on the positions, so their sections interleave in a set order.
- `preferences.section(page, sectionId, position)` declares a section without a heading, placed by position. On a full page its controls follow the section before it as more of its rows: the rows' own 7 px gap, no 15 px gap, and the page's one label column. On other pages it is its controls without the heading column.
- `preferences.divider(page, dividerId, position)` puts Bitwig's divider (the line between Bitwig's Settings sections) at a position among a full page's sections. It is shown only between two shown sections, and only once where dividers meet, so each mod that shares a page declares the dividers its own sections need, and the page lays out cleanly whichever of the mods are loaded. The same `dividerId` on a page is one divider. Other pages already have Bitwig's divider between every section, so a divider isn't shown there.
- `preferences.divider(section, dividerId)` puts Bitwig's divider inside a section, after the rows declared in it so far. It spans the section's rows only, from the labels' left edge to the controls' right edge, so beside a preview it stops where the rows do and the gap to the preview stays clear. Its ID shares the mod's control IDs. A divider before the section's first row or after its last isn't shown.
- `preferences.preview(section, Supplier<?>)` puts a preview beside a section's rows: one widget that shows what the section's options do, such as a small panel of Bitwig's own knobs and buttons drawn with their effect. The supplier returns a Bitwig widget (`dve`, passed as `Object`). Settings asks for a new one each time it builds the page and whenever one of the section's values changes, so a preview can simply draw from the values. The preview sits at the right end of the section's rows, as wide as it asks and as tall as the rows, which keep Bitwig's row height. The rows stretch to fill the width up to it, as Bitwig's rows stretch to the page's right edge, so the preview ends on that same edge. While none of the section's controls can be changed (each greyed out by its `.enabled`), the preview is greyed out too: Bitwig's disabled state on it and every widget in it. One preview per section. A preview that fails or isn't a widget is left out, logged once.
- On a full page, every labelled row shares one label column, so rows from different sections and mods line up.

Page and section IDs are shared by all mods in Patchbay. A page is identified by its page ID, and a section by its page ID and section ID together (written page/section), so the same section ID can be used on different pages. However many times an ID is declared, the framework resolves it as one page or one section, and any mod can add controls to it. IDs are letters, digits, `_`, `.` and `-`, starting with a letter.

Bitwig's pages: `Page.USER_INTERFACE` (`user-interface`), `BEHAVIOUR` (`behaviour`), `AUDIO` (`audio`), `RECORDING` (`recording`), `CONTROLLERS` (`controllers`), `SYNCHRONIZATION` (`synchronization`), `LOCATIONS` (`locations`), `PLUGINS` (`plugins`), `SHORTCUTS` (`shortcuts`).

Bitwig's sections (the heading is what Bitwig shows in English):

| Page            | Section ID                               | Heading                                                                     |
| --------------- | ---------------------------------------- | --------------------------------------------------------------------------- |
| User Interface  | `user-interface/language`                | Language                                                                    |
|                 | `user-interface/display-profile`         | Display Profile                                                             |
|                 | `user-interface/contrast`                | Contrast                                                                    |
|                 | `user-interface/view`                    | View                                                                        |
|                 | `user-interface/mouse`                   | Mouse                                                                       |
|                 | `user-interface/transport`               | Transport                                                                   |
| Behaviour       | `behaviour/update-notifications`         | Update notifications                                                        |
|                 | `behaviour/open-on-start`                | Open on start                                                               |
|                 | `behaviour/template`                     | Template                                                                    |
|                 | `behaviour/audio-import`                 | Audio Import and Preview                                                    |
|                 | `behaviour/defaults`                     | Defaults                                                                    |
|                 | `behaviour/fades`                        | Fades                                                                       |
|                 | `behaviour/sequencer`                    | Sequencer                                                                   |
|                 | `behaviour/device`                       | Device                                                                      |
|                 | `behaviour/solo`                         | Solo                                                                        |
|                 | `behaviour/select-tracks`                | Select tracks when                                                          |
|                 | `behaviour/play-start-marker`            | Move the Play Start Marker                                                  |
|                 | `behaviour/resume-playback`              | Resume Playback                                                             |
|                 | `behaviour/usage-data`                   | Help improve Bitwig Studio                                                  |
| Recording       | `recording/recording`                    | Recording                                                                   |
|                 | `recording/arranger-parameter-recording` | Arranger Parameter Recording                                                |
|                 | `recording/auto-arm`                     | Auto-arm                                                                    |
|                 | `recording/pre-roll`                     | Pre-roll                                                                    |
|                 | `recording/record-quantization`          | Record quantization                                                         |
|                 | `recording/created-audio`                | Created Audio                                                               |
| Controllers     | `controllers/takeover-mode`              | Takeover mode                                                               |
|                 | `controllers/controllers`                | Controllers (mod controls sit under the heading, above the controller list) |
| Synchronization | `synchronization/transport-sync`         | Transport Sync (IN)                                                         |
|                 | `synchronization/midi-sync`              | MIDI Sync (OUT)                                                             |
| Locations       | `locations/downloaded-packages`          | Downloaded Packages                                                         |
|                 | `locations/analysis-cache`               | Audio Analysis Cache                                                        |
| Plug-ins        | `plugins/interface-scaling`              | Plug-in Interface Scaling                                                   |
| Shortcuts       | `shortcuts/edit-shortcuts-for`           | Edit shortcuts for                                                          |

The Audio page has no section a mod can add to; new sections work on every page, Audio included.

## Where controls appear

As the Settings menu is a common area that multiple mods will attempt to add controls to, the framework decides position according to the following rules:

- **In a section**, mod controls come after Bitwig's own. They are first grouped by mod name (alphabetical order) then by mod ID in the case of a name match. Each mod's controls keep the order it declared them.

- **New sections** are added below Bitwig's existing sections on the page after a divider. Sections declared with a position come first, lowest first; the others are sorted alphabetically by the section's label.

- **Mod pages** are added after Bitwig's pages in the sidebar. These are sorted alphabetically by the page's label. Sections within new pages follow the same order as new sections.

- A new section or page is shown only when at least one control is in it.

- A new section can't be placed between Bitwig's sections.

## Behaviour and failures

- `declare`, getters and setters run on Bitwig's UI thread so it's important to keep them short. While Settings is open, getters run whenever Bitwig redraws a control. While Settings is closed, the framework does nothing.
- A registration whose descriptor is missing or invalid, a provider class that can't be loaded or a provider that throws is logged (`[preferences-composition-framework] ...`) and that mod's controls are skipped. Other mods are unaffected.
- A control without `.in(...)` or `.value(...)`, with an ID the mod already used, or a whole-number control with no whole number between `min` and `max` is logged and skipped. A control in a section or page nobody declared is logged and not shown.
- A section or page ID declared twice with different titles uses the first (by mod ID), logged. A new section can't take the ID of one of Bitwig's sections, nor a new page one of Bitwig's pages.
- A getter that throws is logged and shows `false`, the first option or the lowest value; a setter that throws is logged and the control shows the getter's value; a button's action that throws is logged. A control whose widget can't be built is left out of that section.
- If the framework can't add to one of Bitwig's sections on the installed version, that section is shown as Bitwig builds it and everything else works.
- Turning the framework off removes the controls. As a mod's values are not stored in the framework, they will still work but the control to set them will not be drawn.
- Nothing is written into projects meaning this framework has no impact on compatibility with non-modded versions of Bitwig.
