# Framework: Shell

Replaces the generic parameter page of a VST2, VST3 or CLAP plug-in in the device chain with a layout of Bitwig's own widgets: knobs, dropdowns, toggles, value text, parameter rows, output meters and envelope displays. A layout is a small JSON file that names the plug-in and lists its controls. Plug-ins without a layout keep Bitwig's page.

Framework: Shell is the runtime: it draws shells and Shell controls in Bitwig, and serves the Shell-control kit (the shell format, its checks, the preview and the controls' Inspector, in `builder/`) that Designer: Shell and Designer: Grid both use; Designer: Shell is the editor you design a shell in.

- Mod ID: `plugin-panels-framework`
- Built against Bitwig 6.1.4 (Windows x64). Will map to all Bitwig versions Patchbay supports on Windows, macOS and Linux.
- Needs Framework: Browser 0.4.0-dev.2 (for the list of plug-ins on the Shells page), Framework: Editor Server 0.1.0-dev.45 (serves the Shell-control kit to the designers), Framework: Settings 1.1.0-dev.5 (for the Shells page in Bitwig's Settings), Framework: Nitro Devices 1.9.0-dev.17 (for custom views), Framework: Interface 0.5.0-dev.8 (for the values in the status bar) and Patchbay 0.37.0-dev.47, or later.

## Contents

- [What it changes](#what-it-changes): the toolbar, the height, the controls
- [Edit Shell](#edit-shell), [Parameter sheet](#parameter-sheet) and [Generate Theme Sheet](#generate-theme-sheet)
- [Layout files](#layout-files): shell folders, choosing a shell, and the layout format
- [Schema summary](#schema-summary): every key
- [Java API](#java-api): for a mod that edits shells
- [Credits](#credits) and [Limitations](#limitations)

## What it changes

When a plug-in is loaded, Bitwig shows a toolbar over the plug-in's parameter list: the Parameters and Programs tabs (the Programs tab only for a plug-in with programs), the sidechain and outputs buttons (only when the plug-in has a sidechain input or several outputs), a parameter search field, and at the right the **container button** (the arrow), which shows the plug-in's own FX container, where other plug-ins and devices can be stored inside it. With a matching layout, the **Parameters** tab shows the layout instead of the list, at the top of the device body, and the device takes the layout's width. Typing in the search field shows Bitwig's own list, filtered, in place of the layout, and clearing the text brings the layout back.

**toolbar** (on the layout) chooses which toolbar pieces stay:

- `true` or absent: Bitwig's whole toolbar.
- An object, each key `true` (default) or `false`: `pages` (the Parameters and Programs tabs; without them the device always shows the layout), `sidechain` (the button that opens the sidechain input page), `outputs` (the button that opens the outputs page), `search` (the search field; without it Bitwig's list can't be shown). No other keys. The toolbar row stays, the container button at its right.
- **The Parameters tab stays while `sidechain` or `outputs` stays.** Those buttons open pages of the same page switcher as the Parameters tab, so `"pages": false` with either of them kept would leave no way back to the shell: the Parameters tab is then kept (and the log says so once); only the Programs tab goes. To remove the Parameters tab, set `"pages": false, "sidechain": false, "outputs": false`. (The sidechain and outputs buttons show only for a plug-in with a sidechain input or several outputs; the rule holds either way.)
- `false`: no toolbar row, every piece above left out; the container button moves to the right end of the shell's title line (the line with the plug-in's name and the page chooser). When the layout has no title line (`"title": false` and one page), a line is made for the button alone. The shell then starts at the top like a native device.
- `"search": false` on the layout also leaves the search field out (the same as `"toolbar": { "search": false }`).
- `page_pieces` in the object: the layout's own page buttons in the toolbar, a list in the order they show, from `previous` and `next` (Bitwig's stepper arrows: the previous or next page; nothing on the first or last page, unless `page_wrap`), `tabs` (a toggle button per page, lit while it shows) and `menu` (Bitwig's dropdown of the page names), e.g. `"page_pieces": ["previous", "tabs", "next"]`. In the row they sit as one group after Bitwig's buttons, where the search field begins. In a right-hand bar the tabs show page numbers (the name is the tooltip), the arrows take the bar's `style` as a push button style of the same name, else that name with " button" (`Borderless` gives `Borderless button`, drawn without a frame like the tabs), `order` places the group with its `page_pieces` entry (after `layout` when left out), and `menu` is an error. In the row they show only with the layout's shell; in the right-hand bar they stay beside every page, like its other buttons. The shell, its page buttons and the pieces turn the same page, which a new device body starts at the first. Not the same as `pages`, which keeps Bitwig's Parameters and Programs tabs.
- `"position": "right"` in the object: the buttons go in a bar down the right edge of the device body instead of the row, and the shell gets the row's height back. The bar holds Bitwig's own buttons, working as in the row: the Parameters tab, the Programs tab (shown only for a plug-in with programs), the sidechain and outputs buttons (shown only when the plug-in has them), top down, and the container button at the bottom, always. `pages`, `sidechain` and `outputs` choose them as above (the Parameters-tab rule included). There is no search field: `"search": true` (in `toolbar` or on the layout) is an error with `"right"`; `false` is accepted. Further keys, only with `"right"`:
  - `style`: a theme button style for the bar's buttons (default `Borderless`, as Bitwig's device strip on the left);
  - `size`: the buttons' width and height, 12 to 60 layout units (default 21, Bitwig's toolbar buttons);
  - `gap`: the space between buttons, above the first and under the last, and between the shell and the bar, 0 to 20 (default 2);
  - `background`: the bar's own background colour (a theme colour name or `#rrggbb` / `#rrggbbaa`); without it, `Device Header`, the colour of Bitwig's device title bar;
  - `divider`: `true` draws Bitwig's separator line between the shell and the bar (default `false`);
  - `list`: `true` turns the bar into **mode buttons**: **Layout** (Bitwig's Parameters icon: the layout), **List** (Bitwig's list icon: Bitwig's own full parameter list, with Bitwig's search field above it to filter it) and Bitwig's own Programs, sidechain and outputs buttons. They act as one set of radio buttons: exactly one is lit, clicking one shows it, and switching back works any number of times. Layout and List are two views of Bitwig's Parameters page; the search field shows in List mode only. A device starts in Layout mode whenever its body is built (loading the project or the plug-in): the mode isn't saved. Without `list`, the bar has Bitwig's own Parameters tab and no search field;
  - `order`: the bar's entries from the top, any of `layout` (the Layout button: with `list` ours, without it Bitwig's Parameters tab), `list` (the List button; only with `"list": true`), `programs` (Bitwig's Programs tab, shown only for a plug-in with programs), `sidechain`, `outputs` (shown only when the plug-in has them), `container`, `spacer`, `page_pieces` (the layout's page pieces, above); `pages` is short for `layout`, `programs`. Each at most once, except `spacer`, which takes spare height (several share it). Default `["layout", "list", "programs", "sidechain", "outputs", "spacer", "container"]`: the mode buttons at the top, the container button at the bottom. A button left out of `order` isn't shown, except: the container button, always shown (at the end when left out, logged); and the Layout button, put first (logged) when it is left out while another page or the list can show, so there is always a way back to the layout. `pages`, `sidechain` and `outputs` set to `false` hide those buttons as in the row (`pages` hides the Programs tab). Hidden buttons take no space;
  - `align`: `top` (default), `center` or `bottom`: where the stack sits, for an `order` without a `spacer` (an error otherwise; the default order has one).
  The bar adds `size` + `gap` (and with `divider`, 1 + `gap`) to the device's width (on top of the layout's `width`, or of the width from its columns). It stays beside every page (Programs, sidechain, outputs), so the Parameters tab is always one click away, and it follows the layout even for a body opened on another page.
- `"position": "top"` (default): the row. `style`, `size` and `gap` are an error with `"top"`.

**The container button is never removed**: no layout option leaves it out, because it is how Bitwig reaches the plug-in's FX container, which is key to working with plug-ins in Bitwig (presets that hold other devices). Without the search field a filler takes its space, so the button stays at the right.

The toolbar follows the layout only when Bitwig builds the plug-in's body with the layout's shell on the Parameters page. A body opened on another page (Programs, sidechain or outputs, as saved in the project) keeps Bitwig's whole toolbar, so a device is never stuck on a page without its tabs: choose Parameters there to see the shell (the toolbar is then Bitwig's until the body is rebuilt, e.g. when the project is reopened on Parameters).

**Height**: every device in the chain has the same height. A layout that needs more is zoomed down to fit, and zoomed back up when it has room again. Bitwig's zoom goes in steps that depend on the UI scale (100%: 75%; 125%: 80, 60%; 150%: 83, 67%; 200%: 88, 75, 63%), and the layout gets the largest step at which it fits, so it can end above the bottom. Below the last step of at least 60% its bottom is cut off. Bitwig's log has one line per shell with the height available and the height the layout needs, in layout units (`height available N units, needed M`): design to the available height for a layout at 100%. `"title": false` leaves out the plug-in's name line. The other tabs, and Bitwig's pages for a missing, loading or crashed plug-in, are unchanged.

The controls are Bitwig's own, bound to the plug-in's parameter objects, so dragging, undo, automation recording and modulation work as on Bitwig's own plug-in controls. A double-click on a knob resets the parameter to the plug-in's default, as one undo step; Ctrl-click opens value entry: type a value and press Enter; how it is read is the control's `typing` (below). The value text under a knob is the plug-in's own, asked again shortly after each change when the control's `refresh` is `"settle"`. Dropdowns and toggles use Bitwig's dropdown and toggle button; a change is one adjusting gesture, as a controller makes it.

When a layout can't be used (no match, a parameter the plug-in doesn't have, a file that isn't valid JSON, or any error while building), Bitwig's own page is shown and one line is written to the log.

## Edit Shell

**Edit Shell**, in a plug-in device's right-click menu, is Designer: Shell's (`designer-shell`): see its README. It saves the plug-in's parameter sheet (below), and its Save Shell checks the shell as this framework reads shells and saves it in a shell folder.

## Parameter sheet

**Edit Shell** (Designer: Shell) saves a JSON **parameter sheet** of the plug-in, for writing a layout by hand or in another designer, as `<plug-in> <format>.parameters.json` in the `sheets` folder of the framework's folder in Patchbay's settings folder (`mods/plugin-panels-framework/sheets/`; **Settings > Settings Folder** in Patchbay shows where). It is the sheet the designer opens with.

```json
{
  "sheet": "plugin-panels-parameter-sheet", "version": 1,
  "plugin": { "name": "ValhallaVintageVerb", "vendor": "Valhalla DSP, LLC", "format": "VST3", "id": "...", "category": "Reverb" },
  "parameters": [
    { "index": 1, "id": "PID0", "name": "Mix", "value": 0.663, "text": "66.3 %", "steps": 0, "step_names": [], "min_text": "0.0 %", "max_text": "100.0 %" }
  ]
}
```

- `plugin`: what a layout's `match` compares (`name`, `vendor`, `format`); `id` is the format's own plug-in ID.
- Per parameter: `index` (for `#N` references), `id` (for `id:` references), `name`; `value`, the current normalised value (0 to 1), and `text`, the plug-in's text for it; `steps` (0: continuous) and `step_names`; `min_text` and `max_text`, the plug-in's texts at 0 and 1 (`null` when it didn't answer). Some plug-ins (those built on JUCE's older parameter API, for one) give their current text whatever value they are asked about; a parameter whose texts at 0 and 1 both equal its `text` gets `"texts": "current_only"`, with `min_text` and `max_text` `null`, and when every parameter does, the sheet has `"texts": "current_only"` at the top too. How a parameter behaves beyond that (whether its text follows the value at once, whether typed values work) is checked in Bitwig and set per control in the layout (below).

## Generate Theme Sheet

Designer: Shell's right-click row, with the sheet made here. **A developer tool**, shown only in Patchbay's Debug Mode: it regenerates Designer: Shell's default theme (Bitwig's own) after a Bitwig update. Other themes reach the designer as BTE theme files.

Right-click a plug-in device and choose **Generate Theme Sheet**. It copies a JSON **theme sheet** of the current theme to the clipboard, for a designer that draws shells as Bitwig will: every font, colour, knob size, knob style and button style a layout can name, resolved as the framework resolves them when it builds a shell, with Bitwig's standard sizes and the framework's own spacing. It is saved as `theme.sheet.json`, where parameter sheets are saved.

```json
{
  "sheet": "plugin-panels-theme-sheet", "version": 1,
  "bitwig": "6.1.4",
  "ui_scale": 1.5,
  "fonts": {
    "Default": { "typeface": "Lato-Regular.ttf", "family": "Lato", "weight": "regular", "style": "normal", "size": 11, "ascent": 10.4, "descent": 2.7, "height": 13.3 }
  },
  "colors": { "Grey 1": "#1e1e1eff", "Display Background": "#161616ff" },
  "knob_sizes": {
    "small": { "inner_radius": 12, "arc_radius": 17, "arc_width": 2, "center_area_radius": 3, "knob_width": 37, "knob_height": 37, "text_distance": 8 }
  },
  "knob_styles": {
    "default": { "stroke_color": "#...", "fill_color": "#...", "dot_color": "#...", "emboss_highlight_color": "#...", "emboss_shadow_color": "#...", "value_background_color": "#...", "value_color": "#...", "gradient_amount": 0.5, "use_color_for_line": false }
  },
  "button_styles": ["Borderless", "Borderless Bold"],
  "text_colors": { "text": "#...", "separator": "#..." },
  "bitwig_sizes": { "standard": [17, 21, 25, 29, 37, 41], "row_height": 21, "body_width": 170 },
  "framework": { "padding": 4, "layout_gap": 4, "row_gap": 4, "column_gap": 2, "page_gap": 3, "title_gap": 8, "line_gap": 1, "tab_gap": 2, "background_padding": 2, "icon_size": 17, "divider_width": 1, "bar": [13, 56], "level": [4, 56], "envelope": [120, 50], "min_zoom": 0.6 }
}
```

(Values here are examples; the sheet has the theme's own.) Sizes are in Bitwig's layout units unless stated; pixels = units x `ui_scale`.

- `sheet`, `version`: this format, version 1. `bitwig`: the running Bitwig's version ("" when unknown). `ui_scale`: pixels per layout unit at the moment of copying (Bitwig's UI scale).
- `fonts`: every font of the theme's font table, by the name a layout uses (`"font": "Bold"`). `typeface`: Bitwig's typeface file; `family`, `weight` (`light`, `regular`, `medium`, `semibold`, `bold`) and `style` (`normal`, `italic`) are read from that file name. `size`: the theme's size, in the units `"<name> <size>"` takes (`"Bold 16"` is this typeface at 16). `ascent`, `descent`, `height` (line height): measured as Bitwig draws the font, in layout units; `null` when it couldn't be measured. A font at another size (`"Bold 10"`) is the same typeface: scale `ascent`, `descent` and `height` by the size.
- `colors`: every colour of the theme's colour table, by the name a layout uses (`"background": "Grey 2"`), as `"#rrggbbaa"` (`null` when it couldn't be resolved). A layout can also give any `#rrggbb` / `#rrggbbaa` itself.
- `knob_sizes`: the knob geometry for each knob `size` name (`tiny`, `small`, `normal`, `large`, `huge`; `null` when the theme has none), by Bitwig's own field names: `inner_radius`, `arc_radius` (the value arc), `arc_width`, `center_area_radius`, `knob_width` and `knob_height` (the knob's box), `text_distance`. A knob with a number `size` scales `small`'s proportions to that box.
- `knob_styles`: every knob style a layout can name (`knob_style`), with its colours as `"#rrggbbaa"` by Bitwig's field names, `gradient_amount` and `use_color_for_line`.
- `button_styles`: every button style a layout can name (a toggle's `style`, the toolbar bar's `style`).
- `dropdown_styles`: every dropdown style a layout can name (a dropdown's `style`).
- `option_styles`: every style an option list can name (its `style`), each with the space between its buttons.
- `text_colors`: `text`, a label's default text colour (the envelope's fallback line colour too); `separator`, a divider's colour.
- `bitwig_sizes`: `standard`, Bitwig's control sizes (17 to 41); `row_height`, the height of toggles, page tabs and Bitwig's toolbar row; `body_width`, Bitwig's own plug-in body width.
- `framework`: the framework's defaults: `padding` around the shell; `layout_gap` between columns and footer items; `row_gap` between a row's items; `column_gap` between a column's items; `page_gap` under the title line; `title_gap` between the name and the page chooser; `line_gap` between a control's label, control and value text; `tab_gap` between page tabs; `background_padding` around a column with a `background`; `icon_size`, an icon label's default size; `divider_width`; `bar` and `level` meters' and the `envelope`'s default [width, height]; `min_zoom`: a layout too tall gets no zoom step below it.

Not in the sheet: the natural heights of Bitwig's dropdown and text labels, which follow their font (a label is its font's `height`); measure them in Bitwig's log (`height available N units, needed M`) or give items a `height`.

## Layout files

A shell is one `*.json` file in a **shell folder**. The framework ships no shells.

- **Settings > Shells** in Bitwig is laid out as Bitwig's Plug-ins page, across the window's width. It lists the shell folders (**Add Folder** picks one, the × beside a folder removes it; your own shell folder, `panels/` in Patchbay's per-user settings folder for this mod, is there until you remove it; shells in a folder's subfolders, one level down, are found too), and, under **Plug-ins**, every plug-in Bitwig's plug-in scan found, as a table with a search field above it: **Plug-in**, **Vendor**, **Format** and **Shell**, one line each, in columns of fixed width (a longer name is shortened with …). The search field matches the name, vendor and format. Plug-ins with a matching shell or a choice come first. Each plug-in's shell is a dropdown: **None (original)**, then the shells that match it, best match first, then **Choose file…** for any shell file. A folder or chosen file inside Patchbay's own folders (such as your `panels/` folder) is saved relative to them, so it is still found when Patchbay moves to another folder or computer.
- Until you choose, a plug-in uses its best matching shell, so a shell dropped into a folder just works. Once chosen, the choice stays, None included. Choices are kept by the plug-in's format and ID in the framework's settings, never in a project. A chosen file that is gone or can't be read falls back to the best match, and the plug-in's dropdown shows the shell it falls back to with "(chosen shell unavailable)" after it (the reason is in Patchbay's log).
- From a chosen file, its first layout that matches the plug-in is used, else its first layout.
- Symbolic links aren't followed. A choice, a change to the folders and a saved shell apply at once: the Shells page lists the shells again, and an open plug-in device whose shell changed shows the new one. A shell file added, edited or removed outside Bitwig is listed the next time the Shells page is opened, and shows on a device the next time Bitwig builds the plug-in's page (reload the plug-in or reopen the project), or at once when you next make a choice or change the folders. No restart is needed.
- `"name"` (optional, at the top of the file): the shell's name, as the Shells page lists it. Without it, the file's name.
- **Save Shell** in Designer: Shell (opened with Edit Shell) saves the shell as `<name>.json` (the shell's `name`, else the plug-in name it matches). It checks the shell first and says why one can't be used. A shell file of that name in any shell folder is replaced, so saving an edited shell again updates it; a new one goes in your own shell folder (`panels/`, above), which nothing Patchbay installs or updates writes to. If you have removed that folder from the list, the message says to add it back to use the shell.
- **The best match**, when several shells match a plug-in: a layout with the plug-in's `id`, then one with name, vendor and format, then name with vendor or format, then name alone, then `"*"`. Between equally specific layouts, the shell whose name comes first (alphabetically, ignoring case), then the file name.
- A file holds one layout, or `{"name": ..., "layouts": [ ... ]}`.

```json
{
  "match": { "vendor": "Vendor Name", "name": "Plug-in Name", "format": "CLAP" },
  "width": 300,
  "background": "Grey 1",
  "title_font": "Title",
  "label_font": "Small",
  "columns": [
    {
      "header": "FILTER",
      "header_font": "Uppercase header",
      "background": "Grey 2",
      "items": [
        { "row": [
          { "knob": "Cutoff", "size": "large", "font": "Bold", "value_font": "Number display" },
          { "knob": "id:PID4", "size": "small", "label": "RES" },
          { "knob": "Width", "size": "small", "label": { "icon": "icons/device/stereo.svg", "text": "Stereo width" } }
        ], "gap": 8 },
        { "dropdown": "Mode" },
        { "toggle": "Bypass", "height": 25, "style": "Borderless Bold", "align": "right" },
        { "value": "Drive" },
        { "slider": "#7" }
      ]
    },
    {
      "header": "OUTPUT",
      "divider": true,
      "gap": 6,
      "items": [ { "meter": "output", "style": "bar" } ]
    }
  ]
}
```

**match**: `name` is required: the plug-in's name as Bitwig shows it, compared without regard to case; `"*"` matches every plug-in. `vendor` and `format` (`VST2`, `VST3`, `CLAP`) are optional. Vendor and name are the same for a plug-in's VST3 and CLAP versions, so one layout covers both. `id` is optional: the format's own plug-in ID, as the parameter sheet's `plugin.id` gives it (the VST3 class ID, the CLAP ID or the VST2 unique ID). With an `id` the layout matches that plug-in only, whatever its name, vendor or format say, and it wins over layouts that match by name. Designer: Shell's **Match the loaded sheet** fills it in.

**width**: optional, the device body's width in Bitwig's layout units (Bitwig's own is 170). Default: when every column has a `width`, their sum with the gaps and the padding; otherwise the content's own width, taken once the shell is on screen and then kept. The device keeps its width on every page (Bitwig's Programs, sidechain and outputs pages are laid out within it), so the chain doesn't jump when switching; a page of Bitwig's that needs more than that width is narrowed to it. A width smaller than the content squeezes it: labels then shorten to "Abc...". The height is the device chain's, the same for every device: a layout must fit it, so put controls side by side in rows to keep it short.

**background**: optional, on the layout (the whole device body, toolbar included), a column or any item: one of the theme's colour names (as in a theme's `.bte` file, e.g. `Grey 1` … `Grey 6`, `Panel body`), so it follows the user's theme; or `#rrggbb` / `#rrggbbaa` for a fixed colour. An unknown colour is logged and left out. On an item it fills the item's own box and takes no room; on a column it adds 2 units on every side.

**columns**: left to right; each has an optional `header`, `header_font`, `background`, `width`, `padding` and `divider` (`true`: Bitwig's separator line in the gap before the column), and a list of `items`, top to bottom. `"dividers": true` on the layout puts a line between all columns. When any column of a page has a header, every column of that page gets a header line (empty where it has none), so the labels under them line up. A column with a `width` is exactly that wide whatever its items show, and centres its items. Every shell starts with a line showing the plug-in's name, unless the layout says `"title": false`.

**footer**: a list of items in one row under the columns (on a layout, or on each page of a layout with pages), e.g. mode dropdowns. `footer_gap` is the space above it; Bitwig's own spacing of 2 comes on top, between the columns and the footer, and with a `footer_gap` both above and below it (so `footer_gap` 3 is 7 in all).

**Fonts**: names from the theme's font table, so they follow the user's theme: `Default`, `Small`, `Tiny`, `Bold`, `Bold Smaller`, `Italic`, `Italic Smaller`, `Light Large`, `Section Header`, `Uppercase header`, `Title`, `Title large`, `Number display`, `Menu`, `Tree`, `Console`, `Alert Regular`, `Alert Medium`, `Alert Bold` and others. A size after the name (`"Bold 16"`) uses that font's typeface at that size, so any size is possible; weights and styles come from the theme's typefaces (regular, bold, medium, light, italic). On the layout: `title_font` (the plug-in's name line), `header_font` (column headers), `label_font` and `value_font` (defaults for every item). On a column: `header_font`. On an item: `font` (its label, or a `text` item's text) and `value_font`. An unknown name is logged and Bitwig's default font is used.

**Value text** (`value_format` on a knob or a value item; display only, the plug-in keeps its own values, and Bitwig's own popups still show the plug-in's text):
- `"percent"`: 0 to 100%;
- `{ "range": [0, 200], "decimals": 1, "unit": "%" }`: the value mapped to that range, in a straight line; with `"curve"` (`"linear"`, `"log"` or `"exp"`, or `{"pow": k}`) along that curve, as a control's `values` take it (log needs both ends above 0), e.g. `{ "range": [25, 500], "curve": "log", "unit": "Hz" }`; or `"points": [[display, normalised], ...]` in place of `range` and `curve`;
- `{ "map": [[0, "Dry"], [0.5, "Even"], [1, "Wet"]] }`: the text of the nearest listed value;
- `{ "text": "plugin", "suffix": " Hz" }` (and `"prefix"`): the plug-in's own text with that text after or before it, exactly as written, spaces included ("29" shows as "29 Hz"); `prefix` and `suffix` go only with `"text": "plugin"`;
- without it, the plug-in's own text.
Values in a layout are normalised, 0 to 1.

**Pages**: instead of `columns`, a layout can have `"pages": [ { "name": "Main", "columns": [ ... ] }, { "name": "Mod", "columns": [ ... ] } ]`. One page shows at a time; every page is built with the shell, and a shell starts on the first page. The pages are turned by:
- **Page buttons**, items anywhere in the layout: `{"page": "previous"}`, `{"page": "next"}` (Bitwig's push buttons with its stepper arrows; nothing on the first or last page, unless `page_wrap`) or `{"page": 2}` (Bitwig's toggle button for that page, counted from 1, lit while it shows; its text is the page's name, or its number for a page without one). `label` gives a text of its own (on previous and next, in place of the arrow), `label: {"icon": ...}` one of Bitwig's icons, `style` a theme button style; `width` and `height` as on other items. A page number the layout doesn't have is an error.
- **Toolbar page pieces**: `"toolbar": {"page_pieces": [...]}` (above).
- **Wrap round**: `"page_wrap": true` makes every previous and next arrow (page buttons and toolbar pieces) go from the last page to the first and from the first to the last. Default `false`: nothing at the ends.
- **The chooser on the title line**: `"page_chooser": "tabs"` (Bitwig's toggle buttons), `"dropdown"` or `"none"`. Left out, the title line has tabs only when the layout has no page buttons and no page pieces; `tabs` or `dropdown` written out shows the chooser alongside them.

**Alternatives**: a knob, slider, value, toggle, button or dropdown can show another parameter while other parameters are at certain values (a delay's time knob that shows the note value when the delay syncs to tempo, and milliseconds otherwise):

```json
{ "knob": "Delay_Ms", "label": "DELAY",
  "alternatives": [ { "when": { "param": "DelaySync", "values": ["Note", "Dotted", "Triplet"] }, "bind": "DelayNote" } ] }
```

- Each alternative has `when` and `bind`, both naming parameters as any item does (not `auto:`). The control is bound to `bind` while `when` holds; the first alternative that holds wins, and with none the control shows its own parameter.
- `when` has `param` and one of these: `values`, the options of `param` by name, or `range`, `[lo, hi]` of `param`'s normalised value (0 to 1, both ends included). The option names are the `choices` of the first `dropdown` or `options` on `param` in the layout, else its step names; a `values` condition on a parameter with neither makes the layout fall back. Which option `param` is at: its current text from the plug-in when that is one of the option names (compared without regard to case), so options needn't be evenly spaced; otherwise, by value, the nearest of the choices, or its step. For a plug-in without step names (one that reports only its current text, for one), define the options as a dropdown's `choices`, with values inside each option's range, or use `range`.
- The control follows live: a change from automation, the plug-in's own window, a preset or undo rebinds it in place, with nothing laid out again. Dragging, typed values, double-click reset, automation and modulation act on the parameter it shows.
- The control's `value_format`, `values`, `typing` and `choices` apply to its own parameter. On an alternative it shows the plug-in's text, and a dropdown shows the alternative's step names.
- An alternative can carry its own `values`, `typing` (knob) and `choices` (knob or dropdown), with the same meaning as on a control, used while it is active. Without them, a knob takes typed values through the plug-in, and a dropdown needs a stepped alternative. On a knob, `choices` are names to type: typed text that names one picks its value before the alternative's `typing` is tried. A name matches without regard to case or spaces, and with a sync suffix (`.`, `d`, `dotted`, `t`, `triplet`) taken off after a number, so `1/8T`, `1/8.` and `1/8` all pick `1/8`, whichever sync the plug-in shows. For a plug-in that can't turn text into a value:

```json
{ "when": { "param": "DelaySync", "values": ["Note", "Dotted", "Triplet"] }, "bind": "DelayNote",
  "choices": [ ["1/16", 0.25], ["1/8", 0.375], ["1/4", 0.5] ] }
```
- Without a `label`, the control shows the name of the parameter it shows. Give it a `label` to keep the name, and its width, fixed.
- A `bind` parameter counts as used, so `auto:` items don't take it. An alternative whose parameters the plug-in doesn't have is left out (logged); alternatives don't count towards `min_resolved`.

**Conditions**: an item can be shown, or usable, only while the plug-in's parameters are at certain values (a note value knob that shows while the delay syncs, a depth knob that greys out while its modulation is off):

```json
{ "knob": "DelayNote", "visible_if": { "all": [ { "param": "DelaySync", "is": "Note" } ] } },
{ "knob": "ModDepth", "enabled_if": { "any": [ { "param": "ModOn", "on": true }, { "param": "ModRate", "above": 0.5 } ] } }
```

- `visible_if` hides the item while it doesn't hold. Its place stays empty and nothing else moves; the mouse goes through to what is under it, so two items on a canvas can stand in one place and show in turn.
- `enabled_if` greys the item out while it doesn't hold: Bitwig's own disabled look, with the value still shown and followed, and nothing in it can be used from the shell. Automation, Remote Controls and the plug-in's own window work as always.
- Both go on any item except a `spacer`: controls, displays, `view`, `text`, `box`, `line`, `row` and `canvas`, and on a column of `columns`. What is in a row, canvas or column follows it: an item shows, or is usable, only while its own conditions and those of everything it is in hold.
- A rule is an object with one key: `all` (every condition holds) or `any` (one is enough), a list of conditions. A condition is an object with `param`, a parameter named as any item does (not `auto:`), and one comparison:

| Comparison | Holds while the parameter is |
|---|---|
| `"on"`: `true` or `false` | on (0.5 or above), or off |
| `"is"`, `"is_not"`: an option's name or a number | at that value, or at any other |
| `"above"`, `"below"`, `"at_least"`, `"at_most"`: a number | on that side of it |
| `"between"`: `[from, to]` | from one to the other, both included |

- Numbers are the parameter's normalised value, 0 to 1. Option names are found as for alternatives (the `choices` of the first `dropdown` or `options` on the parameter, else its step names), compared without regard to case.
- They follow live: automation, the plug-in's own window, a preset and undo all count, with nothing laid out again. A condition reads parameters and never sets one.
- They work beside `alternatives` (a condition reads the parameter it names, whichever one the control shows), mode colours and pages.
- A rule that can't be read, or that names a parameter or an option the plug-in doesn't have, is left out (logged): the item shows and works as without it. Conditions don't count towards `min_resolved`, and a parameter named only in a condition doesn't count as used by `auto:`.

**Stripe**: `"stripe": true` on the layout draws an accent line along the shell's top edge, across its whole width (under Bitwig's toolbar, or at the top when `"toolbar": false`), 2 layout units thick, in the theme's `Knob Value Color` (the knobs' value arc colour). `{ "color": "Panel Orange", "height": 3 }` sets its colour (a theme colour name or `#rrggbb` / `#rrggbbaa`) and height (1 to 20 layout units); each key is optional, no other keys. The stripe sits above the layout's top `padding` and counts in the shell's height. `false` or no `stripe`: none.

**Mode colours**: a colour for each mode of a parameter (a reverb's mode, a compressor's character), shown live on the parts the layout names:

```json
"mode_colors": { "param": "ReverbMode",
                 "map": { "Concert Hall": "#E8A33D", "Plate": "#4FA3E0" },
                 "apply": ["stripe", "knob_arc", "header", "divider", "background_tint"] }
```

- `param` (required): a parameter reference, as for any item (not `auto:`). A parameter the plug-in doesn't have makes the layout fall back, unless `min_resolved` is under 100: then there are no mode colours (logged). It doesn't count towards `min_resolved`.
- **Which mode**: the name of the parameter's current value: the nearest of the `choices` of the first `dropdown` or `options` on the same parameter in the layout (any page or footer), else the parameter's step name. Never the plug-in's value text. A parameter with neither makes the layout fall back.
- `map` (required, not empty): mode name -> its colour, a theme colour name or `#rrggbb` / `#rrggbbaa`, for every target in `apply`; or an object of colours per target, e.g. `"Plate": { "toolbar": "#000000", "knob_arc": "#4FA3E0", "stripe": "#4FA3E0" }` (keys from `apply`'s list, each in `apply`; a target the object leaves out keeps its own colour in that mode). Names match without regard to case. A mode not in the map shows the parts' own colours.
- `mix` (optional): per target in `apply`, the mode colour's share mixed into the part's own colour, 0 to 1 (1: exactly the mode colour), e.g. `"mix": { "toolbar": 1.0 }` to make the bar exactly each mode's colour. Defaults: `background_tint` 0.12, `toolbar` 0.25, every other target 1. A name that isn't one of the modes is logged and never shown; an unknown colour is logged and left out.
- `apply`: the parts that take the mode colour, any of:
  - `stripe`: the stripe (needs the layout's `stripe`);
  - `knob_arc`: every knob's value arc (its other colours stay its `knob_style`'s);
  - `header`: the column header texts;
  - `divider`: the lines between columns;
  - `background_tint`: the layout's `background`, and every band's, column's and row's background in `sections`, with 12% of the mode colour mixed in (needs one of them);
  - `envelope`: the envelope's line and dots (and its default fill, the line colour faint);
  - `toolbar`: the right-hand bar's `background` with 25% of the mode colour mixed in (needs `"position": "right"`).
  Default: `["stripe", "knob_arc"]` with a stripe, `["knob_arc"]` without. Other names are an error.
- A mode change repaints those parts only; nothing moves or is laid out again.

**Text colours**: `title_color`, `header_color`, `label_color`, `value_color` on the layout, `header_color` on a column, `color` and `value_color` on an item: a theme colour name or `#rrggbb`. Labels always show their whole text.

**fill_height**: `true` on the layout makes the columns as tall as the device body has room for: every column, with its `background` and the dividers between columns, runs from under the title line (or the top) down to the bottom of the body, or down to the `footer`, which stays under the columns at the bottom. The free height goes into each column: under its content, or as the column's `valign` says (`top`, the default: content at the top; `center`; `bottom`: content at the bottom). It changes nothing in the height fit: a layout taller than the chain is still zoomed down, and its columns fill what that zoom step leaves free. With pages, the shown page fills. Default `false`: columns end at their content.

**Stacking**: a column stacks its items top to bottom, a row puts its items side by side, and rows can hold rows. So a section with two rows of knobs and a row of buttons under them is a column with three rows. Items stack without overlapping; only on a `canvas` do they stand at positions of their own.

**Placement**:
- `align` on a column (`left`, `center`, `right`): all its items. `valign` on a row (`top`, `center`, `bottom`): all its items.
- `align` on an item in a column, `valign` on an item in a row: that item only.
- `gap`: the space between items, in layout units, 0 or more: on a row (between its items), a column (between its items, default 2) or the layout (between columns and between footer items, default 4).
- `padding` on the layout: the space around the shell, one number or `[left, right, top, bottom]` (default 4).
- `padding` on a column or a row (also a row in a `footer`): the space inside its edges, in the same form (default 0). Not on other items: put an item in a row to pad it. It sits **inside** the column's or row's `width`: a column with `"width": 120, "padding": [6, 6, 2, 4]` stays 120 wide, its header and items get 108, and a fixed-width row's equal cells share its width minus its left and right padding. Without a `width`, the padding adds to the content's own size. A row without a `width` in a fixed-width column takes the column's inner width as its width, then its own padding inside that. With a `background`, the colour fills the padding too.
- Knobs in a row line up by themselves: their labels sit on one line and the knobs' centres on one line, whatever the label fonts and knob sizes (the framework measures the row once it is on screen and evens it out). `"align_knobs": false` on a row turns that off.

**Free placement**: a `canvas` holds items at fixed positions. It goes wherever a row does; a fully free shell is one column holding one canvas. Rows and other canvases can stand on it.

```json
{ "canvas": [
    { "box": true, "x": 0, "y": 0, "width": 200, "height": 120, "background": "Grey 2", "frame": "Grey 5", "radius": 4 },
    { "text": "FILTER", "x": 0, "y": 4, "width": 200, "height": 16, "font": "Bold" },
    { "line": "horizontal", "x": 8, "y": 22, "width": 184 },
    { "knob": "Cutoff", "x": 10, "y": 30, "size": 50, "width": 70 },
    { "toggle": "Bypass", "x": 100, "y": 40, "width": 60 }
  ], "width": 200, "height": 120 }
```

- `width` and `height` (both required): the canvas's size, whatever is on it.
- Every item on it needs `x` and `y`: its top left corner, in layout units from the canvas's. Without a `width` and `height` an item takes its natural size, and grows to the right and down when its text does: give a knob a number `size` and a `width` (a knob cell), and a dropdown a `width`, to keep its place next to others. A control with a label above it is placed by the label's corner.
- Later items are drawn over earlier ones and get clicks before them. A part that takes no clicks (a text, a box, a line, a value) lets them through to what is under it.
- What runs outside the canvas isn't shown and takes no clicks; the log names it once.
- A `text` with a `width` or `height` is centred in them, or placed by its `align` and `valign`. On other items of a canvas `align` and `valign` do nothing. A `background` on an item fills the item's own box, behind it, and takes no room.
- `box`: `true`, with `width` and `height`, and a `background` (its fill) or a `frame` (its colour), or both; `frame_width` (default 1, inside the edge) and `radius` (rounded corners, default 0).
- `line`: `"horizontal"` with a `width`, or `"vertical"` with a `height`; the other one is its thickness (default 1). `color`: default the theme's separator colour, which follows the mode colours' `divider` as the lines between columns do.
- `sections` (optional): Designer: Shell's columns and rows on the canvas, `{"columns": [{"size": 1, "rows": [1, 1], "pin": 120, "pins": [null, 40], "row_dividers": [false, true], "divider": true}, ...], "lines": false}`. They are guides: they place nothing. A column with `"divider": true` gets Bitwig's separator line (1 unit, the theme's separator colour, following `mode_colors` as dividers do) along its left edge, the full height of the canvas (of its band, with bands), behind the items; `"dividers": true` on the layout gives every column after the first one; `row_dividers`, a list beside `rows`, draws the same line along the top of each row whose entry is `true`, across that column only (never above the first row; entries left out are false), taking no room; `"lines": true` draws every line between columns and between a column's rows. The lines stand where the designer draws them: a column with `pin` (or a row with its entry in `pins`) is that many units, the others share the rest by `size` (and `rows`) as weights, 1 when left out, cut at whole units, halves up.
  - **Bands**: in place of `columns`, `"bands": [{"columns": [...], "size": 1, "pin": 40, "divider": true}, ...]` stacks bands down the canvas, each with columns of its own (left out: one column). Bands share the canvas height as columns share its width (`pin` in units, else by `size`); inside a band the columns cut the full width and the rows share the band's height. A band with `"divider": true` gets the separator line along its top, the full width of the canvas (not on the first band); `"lines": true` draws the lines between bands too. The layout's `dividers` applies to columns only.
  - **Backgrounds**: `background` on a band (with two bands or more) or a column, and `row_backgrounds` on a column (a list beside `rows`, one colour or `null` per row), each a theme colour name or `#rrggbb` / `#rrggbbaa`. It fills its section whole, padding included, under the lines and every item, and takes no room; a row's is over its column's, a column's over its band's. On a page that is one canvas, the plug-in body paints them: a background whose section touches the layout's edge runs on through the layout's padding and Bitwig's own edge to the edge of the device body on that side, its items staying where they are. At the top it doesn't run over a title line, and stops at the shell under Bitwig's toolbar row; at the right it stops at the shell beside a right-hand bar; at the bottom it doesn't run over a footer.
- Boxes and lines are only for a canvas. No spacers and no `fill_height` on a canvas, and knobs don't line up by themselves there.

**Sizes**: `width` and `height` on any item, in Bitwig's layout units (they scale with Bitwig's UI scale), exactly: a dropdown with a width keeps it whatever name it shows. For a knob of a theme size they size the knob, for a bar meter the meter. Bitwig's own controls use 17, 21, 25, 29, 37 and 41.

**Knob cells**: a knob whose `size` is a number is a cell of fixed size: its label, Bitwig's knob at exactly that size, and the value text under it. The cell is as wide as its column (`width` on the column), its share of a row with a fixed width, or its own `width`; the label and value lines are that wide, with the text centred, so a value that gets longer never moves anything. `label_height` and `value_height` on the layout fix the height of those lines, `header_height` the column header line.

**Items**: exactly one kind key, plus optional keys:

| Kind | Shows |
|---|---|
| `knob` | The label, Bitwig's plug-in knob and the plug-in's value text. `size`: a number (a knob cell, above) or one of the theme's knob sizes, `tiny`, `small` (Bitwig's plug-in knob default), `normal`, `large`, `huge`. `knob_style`: one of the theme's knob styles, `default`, `Lighter`, `Lightest`, `Darkest`, `Direct Monitoring`. On a stepped parameter the knob snaps to its steps and the value text shows the step's name; there are no tick marks |
| `dropdown` | The label and Bitwig's dropdown. `style`: one of the theme's dropdown styles (`Default`, `Borderless`, `Borderless (accent)`, `Plain`, `Underline`, `Flat`, ...; Generate Theme Sheet lists them as `dropdown_styles`; not the button styles); the shown value's font and colour come from the style. `choices`: presets, `[["Subtle", 0.2], ["Wide", 1.0]]` (normalised values; picking one sets it, one undo step). Without `choices`: the parameter's step names, or, when the plug-in gives none, its own text for each step. A continuous parameter needs `choices` |
| `options` | An option list: the label and Bitwig's own button group chooser, the stacked or side-by-side mode buttons of its devices. One button per option, the current one lit; a click chooses it (one undo step). `direction`: `"vertical"` (default, stacked) or `"horizontal"`. The options are the dropdown's: `choices`, else the parameter's step names, else the plug-in's own text for each step; a continuous parameter needs `choices`. `width` and `height` are the whole list's, shared equally by its buttons; without them a button is Bitwig's row height along a stack and 40 units wide. `style`: one of the theme's button group chooser styles (`Default Button Group Chooser`, the default: Bitwig's Default buttons sharing their borders; `Borderless Big`, `Rounded flat`, `Solid when selected`, `Display Button Group Chooser`, ...; Generate Theme Sheet lists them as `option_styles`, each with the space between its buttons) |
| `toggle` | Bitwig's text toggle button, lit when the parameter is at 0.5 or above; a click sets 0 or 1 (meant for on/off parameters). `style`: one of the theme's button styles (e.g. `Borderless`, `Borderless Bold`) |
| `button` | Bitwig's push button, never lit, that sets the parameter; for a plug-in's trigger, such as a Clear. `press`: `"flip"` (the default), each click sets the other of 0 and 1 (1 when the parameter is below 0.5, else 0), one undo step; or `"momentary"`, 1 while the button is held and 0 when it is let go, the whole press one undo step and one automation touch. Moving the pointer off the button, or anything that ends the press without a release (a menu, another window), lets go too. Its text is the label, else the parameter's name; `label: {"icon": ...}` puts one of Bitwig's icons on it instead, `false` leaves it empty. `style`: one of the theme's push button styles. Takes no `choices`, `values`, `typing`, `value_format`, `refresh`, `size` or `knob_style` |
| `value` | The label and the plug-in's value text |
| `number` | The label and Bitwig's number field: drag it, or double-click to type a value; the text is the plug-in's (or `value_format`), in `value_font`, which can be any theme font and size. `look`: `white` (default, the white box Bitwig's own fields use), `normal` (a display box) or `display` (no box, for inside a display); `normal` and `display` draw the text in the theme's accent colour. `bar`: `true` (default) draws the value bar, `false` leaves it out. `bar_edge`: the edge the bar runs along, `bottom` (default), `top`, or `left` (Bitwig's own bar, an upright strip; the text moves 4 units right to make room). A Grid module's number always has Bitwig's bar at the left, and keeps the theme's value font; its `value_format`, `snap`, `typing`, `values` and `choices` apply as on a plug-in's. `text_align`: `left`, `center` or `right` (default). `snap`, `typing`, `values` and `choices` as on a knob |
| `slider` | `direction`: `"horizontal"` (default), Bitwig's own parameter row from its list: name, slider and value; `"vertical"`, a vertical fader: the label, Bitwig's slider standing up (its `height` sets the fader's length) and the value text, with `snap` as on a knob. On another device's parameters (a Grid device's region), Bitwig's own slider for a decimal or whole-number value, upright or lying, with the label and value text; `snap` and alternatives are for plug-in parameters |
| `meter` | `"output"`: the device's output level; `"input"`: the level going into the plug-in (the output of the last active device before it, else its chain's input, as Bitwig meters them; empty for a plug-in that takes no audio). In a region of another device (a Grid device's), the device's own levels, when its mod passes the device's contents; the pictures Bitwig's browser draws of a module file, which has no device, leave the meter's place empty. `style`: `bar` (default, Bitwig's VU meter) or `level` (Bitwig's meter widget, one per channel). A `needle` style is drawn as the bar, at the bar's own size, and the designer changes it to the bar when it opens the file. |
| `view` | A **custom view** another mod offers through Framework: Nitro Devices (`custom_views`, Nitro Devices 1.9.0 and later): `"view"` names it, and `roles` assigns each of its parameter roles to one of the plug-in's parameters (a reference, as for a control) or to none (`null`, or left out). A role the view reads in real units (dB, Hz) may take the shell's own map instead of the view's: `{"param": <reference or null>, "min": ..., "max": ..., "scale": "linear" or "log"}`, any of the three, for a plug-in whose parameter covers another range. The audio levels it reads (input, output) are supplied by the shell. `background` is passed to the view, and a view that fills its box (as Nitro: Displays' EQ: 3 bands does) paints it in place of its own display colour; the shell also fills behind the view, for one that doesn't. `width` and `height` default to the view's own size; that size is a default, not a minimum, and the view is drawn at whatever size the layout gives it. In the designer, **Custom view** lists the views the enabled mods offer (they come with the parameter sheet Edit Shell sends). A view is added at its own size: a column fitted to what stands in it widens for it, and in a fixed width it is made no wider than its section. The inspector has one row per role, with min, max and scale under each role in real units (empty: the view's own), and its width and height. Nitro: Displays' EQ: 3 bands is drawn in the preview as Bitwig draws it, at the sheet's values; other views show their place and roles. A view whose mod is off is shown greyed as "missing", and the rest of the shell works; a view that fails to draw is dropped. Nothing is saved in the project. |
| `text` | Text of the layout's own: `{ "text": "MODULATION", "font": "Bold", "color": "Panel Orange" }` |
| `envelope` | An envelope shape drawn from the plug-in's parameters, read-only (below) |
| `spacer` | `{ "spacer": true }` (no other keys): empty space that takes the spare height of its column, or the spare width of its row; several spacers share it equally; without spare space it takes nothing. With `fill_height`, a column `[knob, knob, spacer, toggle]` has the knobs at the top and the toggle at the bottom (a column with spacers ignores its `valign`). In a row, spare width exists when the row is wider than its items (a row `width`, or a fixed-width column); spacers don't count as cells when a fixed-width row shares its width into equal cells |
| `row` | A list of items, laid out side by side: `{ "row": [ ... ] }`; `gap`, `valign`, `width`, `padding`, `align_knobs` |
| `canvas` | A list of items at positions of their own (free placement, above): `{ "canvas": [ ... ], "width": 200, "height": 120 }` |
| `box` | On a canvas: a rectangle behind (or between) other items; `background`, `frame`, `frame_width`, `radius` |
| `line` | On a canvas: a horizontal or vertical line; `color` |

**Per-control behaviour** (on a knob; the same keys on the layout set the default for all its controls):

| Key | Values | Default |
|---|---|---|
| `refresh` | `"none"`: the plug-in's value text as Bitwig gets it. `"settle"`: also asked again 150, 500 and 1000 ms after each change, for a plug-in whose text lags or drifts | `"none"` |
| `typing` | `"plugin"`: typed text goes to the plug-in's own text-to-value (Bitwig's own path). `"mapping"`: read in display units and converted by the control's `values`, nothing asked of the plug-in. `"normalised"`: a number from 0 to 1 | `"mapping"` when the control has `values`, else `"plugin"` |

**values** (on a knob): the value mapping for typed values, from the parameter's normalised value (0 to 1) to the value the plug-in displays:

```json
{ "knob": "Decay", "size": 34, "values": { "min": 0.2, "max": 70, "unit": "s", "curve": "log" } }
```

- `min`, `max`: the displayed value at 0 and at 1.
- `unit`: the display unit (`%`, `ms`, `s`, `Hz`, `dB`, `X`, ...). Typed values may leave it out or use a related unit: ms and s convert into each other, Hz and kHz too, and `k` multiplies by 1000 ("8k" is 8000 Hz).
- `curve`: `"linear"` (default); `"log"` or `"exp"` (geometric: value = min x (max / min)^n, for frequencies and times; min and max above 0); `{ "pow": 2 }` (value = min + (max - min) x n^2, any exponent).
- `points`: `[[0, 0], [10, 0.5], [100, 1]]`, pairs of [display, normalised] for any other taper, interpolated between them; instead of `min`, `max` and `curve`.
- `steps`: the number of steps; the typed value snaps to the nearest.
- `normalised`: `true` to also take a bare number from 0 to 1 as a normalised value (otherwise "0.5" is 0.5 in display units).

A typed value outside the range is clamped to it. To find a mapping, read the plug-in's own window at known normalised values (type 0, 0.25, 0.5, 0.75 and 1 with `"typing": "normalised"`); `min_text` and `max_text` in the parameter sheet give the ends.

**Envelopes**: an `envelope` item draws the shape of an envelope from the plug-in's parameters, in the look of Bitwig's own envelope displays, and redraws whenever one of them changes (in the plug-in's window, on a knob, from automation or a preset). It is read-only: change the shape with the parameters' own controls.

```json
{ "envelope": {
    "attack":  { "param": "Amp Attack", "values": { "min": 1, "max": 10000, "unit": "ms", "curve": "log" } },
    "decay":   { "param": "Amp Decay",  "values": { "min": 1, "max": 10000, "unit": "ms", "curve": "log" } },
    "sustain": "Amp Sustain",
    "release": { "param": "Amp Release", "values": { "min": 1, "max": 10000, "unit": "ms", "curve": "log" } }
  }, "scale": "log", "width": 120, "height": 50 }
```

- **Keys** of the `envelope` object, drawn in this order: `delay` (flat at 0), `attack` (rising to full level), `hold` (flat at full level), `decay` (falling to the sustain level, or to 0 without `sustain`), `sustain` (the level held), `release` (falling to 0). `attack` is required. `sustain` needs `decay`; `release` after a `decay` needs `sustain`. So ADSR, AHDSR, DAHDSR, ADS, AD, AHD and AR (`attack` and `release`: held at full level between them) all work. No other keys.
- **Each key** is a parameter reference (as for any item; not `auto:`), or `{ "param": <reference>, "values": <value mapping> }` for a time key (every key but `sustain`). `param` and `values` are its only keys.
- **Widths**: without `values`, a segment is as wide as its parameter's normalised value (0 to 1) relative to the others. With `values` (the same mapping as a knob's, its `unit` `ms` or `s`), it is as wide as its time. Either every time key has `values` or none has. The shape always fills the item's width: segments are scaled to it together.
- **Sustain**: the level is the parameter's normalised value (0 to 1, the item's height); `sustain` takes no `values`. The held level (sustain, or the full level of an AR shape) takes a fifth of the width (all of it when every time is 0).
- `scale`: `"linear"` (default) or `"log"`: each segment as wide as log10(1 + its time in ms), so short times stay visible next to long ones. `"log"` needs `values` on every time key.
- `points`: `false` leaves out the dots on the breakpoints (default `true`).
- Colours, each a theme colour name or `#rrggbb` / `#rrggbbaa`: `color` (the line and dots; default the theme's `Display Waveform`), `fill_color` (the area under the line; default the line colour, faint), `display_color` (the display's background; default the theme's `Display Background`; `"none"` for no background). `background` is as on any item, a box around the display.
- `width` and `height`: the display's size, exactly (default 120 x 50); the shape never changes the shell's size.
- A reference that matches nothing makes the whole layout fall back to Bitwig's page, as for any item, unless the layout sets `min_resolved` (the envelope's references count towards it, one each): then the envelope keeps its size and is drawn empty (its display background only), and the log names the missing references once.

**label**: text that replaces the parameter's name (`"label": "RES"`), `false` for no label, or `{ "icon": "<path>", "text": "<tooltip>", "size": 17 }` to show one of Bitwig's own icons instead (`size` in layout units, default 17), by its path in Bitwig's resources (`icons/device/stereo.svg`); the text becomes its tooltip. Icons are always Bitwig's files, referenced, never copied. On a toggle or a `button`, the icon goes on the button.

**Parameter references**:
- a name, as in the parameter sheet (without regard to case; when nothing matches exactly, spaces, underscores and hyphens are ignored too, so `PreDelay` finds "Pre Delay");
- several references separated by `|` (`"Dry / Wet|Mix"`): the first that matches is used, for names that differ between formats or plug-in versions;
- `id:<ID>` or the ID itself (`PID…`, from the parameter sheet). IDs differ between formats (VST2, VST3 and CLAP number parameters differently); names usually don't;
- `#N`: the Nth parameter in the parameter sheet (`index`);
- `auto:knob`, `auto:list`, `auto:toggle`: the next parameter the layout doesn't already show that is continuous, has three or more step names, or has two steps. An automatic item with no parameter left is left out (logged); every other reference that matches nothing makes the whole layout fall back to Bitwig's page, unless the layout sets `min_resolved`: the share of its references (percent) that must match. Then the items whose parameter is missing are left out (logged), and the layout falls back only when fewer match.

## Schema summary

For a shell designer: every key a layout file can hold. A file holds one layout, or `{"layouts": [ ... ]}`; either may start with `name` (text: the shell's name).

| Level | Keys |
|---|---|
| Layout | `match` (`name` required, `vendor`, `format`, `id`); `columns` and `footer`, or `pages`; `width`, `padding`, `gap`, `dividers`, `background`; `title`, `toolbar` (`true`, `false` or `{pages, sidechain, outputs, search, position, style, size, gap, background, divider, list, order, align, page_pieces}`), `search`, `page_chooser` (`tabs`, `dropdown`, `none`), `page_wrap`; `title_font`, `header_font`, `label_font`, `value_font` and their `_color`; `header_height`, `label_height`, `value_height`, `footer_gap`, `fill_height`; `min_resolved`; `refresh`, `typing` (defaults for every control); `stripe`, `mode_colors` |
| Page (in `pages`) | `name`, `columns`, `footer` |
| Column | `items`; `header`, `header_font`, `header_color`; `width`, `padding`, `gap`, `align`, `valign` (with `fill_height`), `divider`, `background`; `visible_if`, `enabled_if` |
| Item | one kind: `knob`, `dropdown`, `options` (with `direction`), `toggle`, `value`, `number` (with `look`, `bar`, `text_align`), `slider` (with `direction`), `meter`, `text`, `row`, `envelope`, `spacer` (`true`, alone), `canvas`, `view` (with `roles`), `page` (`"previous"`, `"next"` or a page number from 1), `button` (a parameter, with `press`: `flip` or `momentary`), and on a canvas `box` and `line`; on a canvas also `x` and `y` (required); then `label` (text, `{icon, text, size}` or `false`), `font`, `color`, `value_font`, `value_color`, `value_format`; `size` (theme size or a number), `knob_style`, `style`; `choices`; `values`, `refresh`, `typing`; `alternatives` (knob, dropdown, options, toggle, value, number, slider, button); `width`, `height`, `background`, `align`, `valign`; `visible_if`, `enabled_if` (every kind but `spacer`) |
| Row | `row` (items), `gap`, `valign`, `width`, `padding`, `align_knobs`, `background`; `visible_if`, `enabled_if` |
| Canvas | `canvas` (items, each with `x` and `y`), `width`, `height` (both required), `background`, `align`, `valign`, `sections` (`columns`: [{`size`, `rows`, `pin`, `pins`, `divider`, `row_dividers`, `background`, `row_backgrounds`}], or `bands`: [{`columns`, `size`, `pin`, `divider`, `background`}]; `lines`); `visible_if`, `enabled_if` |
| Box, line | `box` (`true`), `width`, `height`, `background`, `frame`, `frame_width`, `radius`; `line` (`"horizontal"`, `"vertical"`), `width`, `height`, `color`; both: `visible_if`, `enabled_if` |
| `alternatives` | [{`when`: {`param`, and `values` ([option names]) or `range` ([lo, hi], 0..1)}, `bind`, and optionally `values`, `typing` (knob) and `choices` (knob, dropdown, options), as on a control}], in order; `typing` defaults to `mapping` with `values`, else `plugin` |
| `visible_if`, `enabled_if` | {`all`: [conditions]} or {`any`: [conditions]}; a condition is {`param`, and one of `on` (`true`, `false`), `is`, `is_not` (an option name or a number), `above`, `below`, `at_least`, `at_most` (a number), `between` ([from, to])}, numbers 0..1 |
| `stripe` | `true`, `false`, or `{color, height}` (height 1 to 20, default 2; colour default the theme's `Knob Value Color`) |
| `mode_colors` | `param` (required), `map` (required: mode name -> colour, or -> {target: colour}), `mix` ({target: 0..1}), `apply` (`stripe`, `knob_arc`, `header`, `divider`, `background_tint`, `envelope`, `toolbar`; default `stripe` (with a stripe) and `knob_arc`) |
| `padding` | on the layout, a column or a row: a number (every side) or `[left, right, top, bottom]`, each 0 to 200; inside `width` |
| `values` | `min`, `max`, `unit`, `curve` (`"linear"`, `"log"`, `"exp"`, `{"pow": k}`), `points`, `steps`, `normalised` |
| Envelope item | `envelope` (object: `delay`, `attack` (required), `hold`, `decay`, `sustain`, `release`; each a reference, or `{param, values}` on a time key); `scale` (`"linear"`, `"log"`), `points`, `color`, `fill_color`, `display_color` (also `"none"`); `width`, `height`, `background`, `align`, `valign` |

## Java API

`bml.pluginpanels.Shells` is for a mod that edits shells, as Designer: Shell does. Require this framework in the mod's manifest, and call every method on Bitwig's UI thread.

| Method | What it does |
|---|---|
| `isPlugin(Object device)` | Whether the device is a VST2, VST3 or CLAP plug-in, which can have a shell. |
| `edit(Object device, String what, Consumer<Edit> then)` | Makes the plug-in's parameter sheet, saves it in the `sheets` folder, and hands it to `then` on Bitwig's UI thread a moment later (up to 3 seconds). `what` names the action in the log when it fails; `then` isn't called in that case. |
| `save(String panelJson, String source, String subject)` | Checks a shell as the framework reads it and saves it as `<name>.json`, as **Save Shell** does (above). Devices that use it show it at once. `source` says in the log where it came from; `subject` starts the message when the shell isn't valid. Returns `Saved`. |
| `themeSheetOffered()` | Whether the theme sheet is offered: in Patchbay's Debug Mode. |
| `themeSheet(Object widget)` | Copies the theme sheet of the widget's theme to the clipboard and saves it in the `sheets` folder. |
| `notify(String message)` | Shows a Bitwig notification, or logs the message when it can't. |

- `Edit`: `plugin` (the plug-in's name), `sheet` (the parameter sheet, as JSON), `panel` and `panelFile` (the shell the framework uses for the plug-in and its file; both `null` when there is none).
- `Saved`: `ok` (whether it was saved), `message` (what to tell whoever pressed Save) and `fileName`.

## Credits

Several parts of this framework are adapted from adoxe (Daniil)'s plug-in cards in "Design: Device Panels", with thanks: knob cells of fixed size with Bitwig's knob at an exact size, double-click reset, the value text that asks the plug-in again after a change, pages shown and hidden in one shell, the shell beside Bitwig's list with search, the shell's top alignment and width from its columns, the accent stripe, and mode colours (from the card tints: a theme colour that answers the current mode, and a knob style with a tinted arc).

## Limitations

- Shells come from the shell folders and chosen files only; a mod can't register one.
- A newly saved shell is used at once only by a plug-in with no choice (or whose choice is that file): for a plug-in with another choice, choose the new shell on the Shells page.
- Bitwig's full list shows only while text is typed in the search field (or with the layout's file removed).
- The status bar says what a knob, value, number or fader with a `value_format` shows (through Framework: Interface) while it is hovered or dragged. Automation lanes and Bitwig's typed entry (Ctrl+click on a value) keep the parameter's own value text.
- Double-click on a knob resets to the plug-in's own default. A layout can't set another default; use a preset dropdown for chosen values.
- A layout must fit the device chain's height; it doesn't scroll.
- A layout file added or removed outside Bitwig while a plug-in is open changes the toolbar only when Bitwig rebuilds the plug-in's body, e.g. after reloading the plug-in.
- The container button can't be removed (by design, above).
- Parameters the plug-in hides or doesn't publish can't be shown.
- A meter on `"input"` finds its source when the shell is built: a device added, moved or switched off before the plug-in is followed once Bitwig rebuilds the plug-in's body.
- Envelopes are read-only, drawn with straight segments (no curve shapes), and show no playing position: a plug-in doesn't report where its envelope is.
- Some plug-ins report their value text late or approximately (ValhallaVintageVerb does, in Bitwig's own list too): give their controls `"refresh": "settle"`.
- Some plug-ins don't convert typed text (ValhallaVintageVerb doesn't, in Bitwig's own list either) or read it only as a normalised number: give their controls `values` (and `"typing": "mapping"`, the default with `values`).
