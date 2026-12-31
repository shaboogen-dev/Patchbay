# Framework: Themes

Lets a theme change how Bitwig Studio looks: its colours, in the `.bte` format of Berikai's [Bitwig Theme Editor](https://github.com/Berikai/bitwig-theme-editor), and optionally its icons, images, fonts and Bitwig's own Contrast settings. A theme author writes no code. Bitwig's files are never changed: disable the framework and restart, and Bitwig looks as before, except for the Contrast settings, which are Bitwig's own and stay as the last theme chosen left them (see [Contrast](#contrast)).

- Mod ID: `bte-theme-loader`
- Built against Bitwig 6.1.4 (Windows x64). Will map to all Bitwig versions Patchbay supports on Windows, macOS and Linux.
- Needs Framework: Settings 1.1.0-dev.12 or later and Patchbay 0.37.0-dev.47 or later.
- Ships no theme. Choose one in Bitwig, under **Settings > Appearance**: one at a time, or **Original**, where Bitwig keeps its own look. Original is where it starts, so the framework can stay ticked.

## Choosing a theme

The framework's four options are on **Settings > Appearance**, a page it shares with Framework: Interface: the theme folders at the top, the theme under them, then, after Interface's **Appearance options** (when it is loaded) and a divider, the fonts and the icons and images:

- **Theme folders**: the folders your themes are in. Patchbay's `components/` folder is there to start with, so themes dropped in it just work; remove it if you keep themes elsewhere. **Add Folder** picks a folder with Bitwig's folder chooser; the × beside a folder removes it. A theme in a folder listed earlier wins over one of the same name further down. A folder inside Patchbay's own folders (its settings folder, `components/` or the Patchbay folder) is saved relative to it, so the list keeps working when Patchbay moves to another folder or computer.
- **Theme**: the theme whose colours Bitwig uses, and whose folder other frameworks read their files from (such as Framework: Interface's `interface.properties`). It changes at once, with no restart. Previews Bitwig has already drawn (Grid modules, wavetables, impulses, curves) change when their device is shown again. A theme's previews are kept in a folder of their own in Bitwig's preview cache (`patchbay-themes`), so Bitwig's own aren't touched. A few shades Bitwig works out from a theme colour in ways the framework can't repeat keep their old value until Bitwig restarts; Patchbay's log names the colours they come from.
- **Fonts (needs restart)**: the fonts Bitwig uses, chosen apart from the rest, since fonts change how much text fits in labels and menus. Themes with a `fonts.properties` file are listed, and font sets (see [Adding a theme](#adding-a-theme)). **Original**, where it starts, keeps Bitwig's fonts. Restart Bitwig after changing it; a notification reminds you.
- **Icons and images (needs restart)**: the icons and images Bitwig uses, chosen apart from the colours. Themes with an `overlays/` folder are listed, and icon sets. Restart Bitwig after changing it; a notification reminds you.

With Framework: Interface loaded, its **Appearance options** switch decides the fonts and the icons and images too. At **From theme**, both follow the Theme (Original where the theme has no `fonts.properties` or no `overlays/`), greyed out; font sets and icon sets are chosen at **Custom**; when choosing a theme changes them, the restart notification shows. At **Custom**, you choose them, starting from what they were. Without Interface, they are always yours to choose. The first time the two run together, fonts or icons you had chosen apart from your theme are kept: the switch starts at Custom.

A theme chosen before is listed as missing when it is no longer in the theme folders, and Bitwig keeps its own look for that part until you choose another.

## Adding a theme

Put it in one of your theme folders. Either of these works, with nothing else to write:

- **A `.bte` file**, directly in the folder: `Dark Neon.bte`. This is what Bitwig Theme Editor saves.
- **A folder** holding one `.bte` file, and optionally `overlays/` for icons and images, a `fonts.properties` with the font files it names, an `interface.properties` that sets Framework: Interface's bars, shapes and sides, and a `contrast.properties` that sets Bitwig's Contrast settings: `Dark Neon/my-theme.bte`, `Dark Neon/overlays/icons/…`, `Dark Neon/fonts.properties`, `Dark Neon/interface.properties`, `Dark Neon/contrast.properties`.

The theme is listed by the file or folder's name, the next time the Themes options are shown.

**Font sets and icon sets.** Fonts and icons don't need a theme. A folder with no `.bte` file is a **font set** when it holds a `fonts.properties` (with its font files, or sizes only), and an **icon set** when it holds an `overlays/` folder; with both it is both. A font set is listed under **Fonts** and an icon set under **Icons and images**, by the folder's name; neither is listed under **Theme**. The files are laid out exactly as inside a theme, so a theme's fonts or overlays can be lifted out into a folder of their own as they are: `Clean Type/fonts.properties` with its font files, `Line Icons/overlays/icons/…`. Themes, font sets and icon sets share one list of names: a name already taken further up is left out.

- A folder with two `.bte` files is left out, and the log names it: keep one, or give each its own folder.
- Other files and folders are left alone, so a theme folder can hold other things too. Symbolic links aren't followed.
- Your choice follows the theme's name. Rename its file or folder and choose it again.
- A changed `.bte` file is read when you choose the theme again; changed overlays and fonts when Bitwig starts.

## The `.bte` file

One entry per line; other lines are ignored. The file is UTF-8 text.

```
// comments start with //
Gradient: false
Window background: #2B2D30
Selection: #E68E4366   // #rgb, #rgba, #rrggbb or #rrggbbaa
```

## Contrast

A theme folder can hold a `contrast.properties` setting Bitwig's own Contrast settings, **Settings > User Interface > Contrast**:

```
# a key left out stays as it is
midtones = 60
black_level = 40
timeline_background = 20
beat_grid_colour = white
beat_grid_lines = 70
```

| Key | Bitwig's row | Values | Bitwig's default |
|---|---|---|---|
| `midtones` | Midtones | 0 to 100 | 50 |
| `black_level` | Black level | 0 to 100 | 50 |
| `timeline_background` | Timeline Background | 0 to 100 | 0 |
| `beat_grid_colour` | Beat Grid Color | `black` or `white` | `black` |
| `beat_grid_lines` | Beat Grid Lines | 0 to 100 | 50 |

- **Choosing a theme writes the keys it sets** to Bitwig's settings, whatever Framework: Interface's **Appearance options** says; the rows it leaves out stay as they are. A theme with no `contrast.properties` and a single `.bte` theme change none. **Original** writes Bitwig's defaults for all five. They change at once, as when you move them on the Contrast page.
- **They are written only when a theme is chosen**, never when Bitwig starts. They are Bitwig's own settings, so Bitwig keeps them after a restart; a change you make on the Contrast page stays until you choose a theme that sets that row, or Original.
- **Unticking the framework leaves them as they are.** Set them on the Contrast page, or choose Original first, to go back to Bitwig's defaults.
- A number outside 0 to 100 is limited to it; a value that isn't a number (or `black` / `white`) and an unknown key are left out. Patchbay's log names each.

## Overlays

Files under the overlay folder's (a theme's or an icon set's) `icons/` and `images/` folders replace Bitwig's own file with the same path in its `resources/` folder: `overlays/icons/browser/device_instrument.svg` replaces `resources/icons/browser/device_instrument.svg`. A more specific path wins over a shorter one. Use your own artwork: a theme must not ship copies of Bitwig's files.

## Fonts

A theme folder, or a font set, can hold a `fonts.properties` naming a font file for each of Bitwig's font families, and a size for each. Bitwig uses them from the next start, when the theme is chosen under **Fonts**.

```
# paths inside the theme's folder; a family left out keeps Bitwig's font
Regular = fonts/MySans-Regular.ttf
Light = fonts/MySans-Light.ttf
Italic = fonts/MySans-Italic.ttf
Medium = fonts/MySans-Medium.ttf
Semibold = fonts/MySans-SemiBold.ttf
Numbers = fonts/MyMono-Regular.ttf
Regular.size = 1.05
```

| Family | Bitwig's font | Used for |
|---|---|---|
| `Light` | Lato Light | light text |
| `Regular` | Lato Regular | most text |
| `Medium` | Lato Medium | medium-weight labels |
| `Semibold` | Lato Semibold | bold text |
| `Italic` | Lato Italic | italic text |
| `Numbers` | CP Mono | the beat grid and other numbers |
| `Code` | Source Code Pro | the console and code |

- A font is a TrueType or OpenType file (`.ttf`, `.otf`; of a collection, `.ttc`, the first font), inside the theme's folder.
- `<Family>.size` multiplies the family's text size; `1` is Bitwig's. Sizes are optional, with or without a font of the theme's. A size must be from `0.5` to `2`, because Bitwig lays out its interface around its own text size and sizes outside that break it: a size outside the range is limited to it, and Patchbay's log says so.
- A family's font is used for the characters it has. Any other character is drawn as Bitwig draws it: by Bitwig's own font for that family, then its fallback fonts for symbols and other scripts.
- Bitwig lays out much of its interface at fixed heights: a font that is taller than Lato, or a larger size, can be cut off. Check each family at the sizes you choose.
- Bitwig doesn't shape text (no ligatures), whatever the font.
- Text inside icons, and on controller displays, keeps Bitwig's font.
- Ship only fonts whose licence lets you redistribute them (the SIL Open Font License, for example), with their licence file. Never ship Bitwig's font files.

## Giving a theme a name, author and description

A folder can hold a `mod.json`, which then decides the theme's name and where its files are. A theme doesn't need one. The framework reads `component.parent` (it must be `bte-theme-loader`), `component.name`, and the `path` of the `theme` and `overlays` resources, each inside the folder (a manifest with no `theme` makes the folder a font set or icon set); the other fields are for the theme's readers.

```json
{
  "manifest_version": 3,
  "package_type": "component",
  "component": {
    "id": "dark-neon",
    "name": "Dark Neon",
    "version": "1.0.0",
    "author": "Example",
    "description": "A dark theme with neon accents.",
    "parent": "bte-theme-loader",
    "group": "themes",
    "interface_version": "1",
    "documentation": "readme"
  },
  "resources": {
    "theme": { "kind": "file", "path": "resources/dark-neon.bte" },
    "overlays": { "kind": "directory", "path": "resources/overlays" },
    "readme": { "kind": "file", "path": "README.md", "media_type": "text/markdown" }
  }
}
```

| Resource | Kind | Required | What it is |
|---|---|---|---|
| `theme` | file | for a theme | The `.bte` file. Without it the folder is a font set or an icon set. |
| `overlays` | directory | no | Icons and images that replace Bitwig's own. |

## What a theme can set

| Entry | Effect |
|---|---|
| `<Bitwig colour name>: <colour>` | Replaces Bitwig's colour of that name when Bitwig creates it. Names are Bitwig Theme Editor's (Bitwig's own colour names). A colour the theme leaves out keeps Bitwig's value. |
| `Gradient: true \| false` | `false` turns off the shades Bitwig derives from a colour (lighter, darker, more or less saturated): the colour itself is used instead. Default `true`. |
| `EQ Band 1` … `EQ Band 8` | The EQ's band colours, by pitch (lowest band 1). With `Gradient: false` the curve uses `EQ Curve Line` instead. |
| `EQ Curve Line` | The EQ curve when `Gradient: false`. |
| `Note FX Chain 1` … `Note FX Chain 32` | The colours of a Note FX container's chains, by position. |
| `Knob Body` | The bodies of device knobs, which Bitwig otherwise works out from the panel behind them, and anything else Bitwig styles "Same as background", as in Bitwig Theme Editor. A value with no alpha (`#00000000`, what a theme exported with every key holds) keeps Bitwig's own. |
| `Top Level Timeline Background`, `Dark Timeline Background`, `Light Timeline Background`, `Irrelevant Timeline Background`, `Timeline Background Pattern` | The arranger timeline's colours, which Bitwig 6 otherwise all takes from `Grey 2` (and follows it when the theme leaves them out). |
| `Dark Timeline Background`, else `Light Timeline Background` | Also the arranger's background, in place of the shade Bitwig blends from `Grey 2` to `Grey 4` by its arranger brightness setting. `#262626`, Bitwig Theme Editor's default, keeps Bitwig's blend. |
| `Timeline Primary Grid`, `Timeline Secondary Grid` | The timeline's colours for its grid lines, which Bitwig 6 otherwise takes from `Grid Line (Primary)` and `Grid Line (Secondary)`. Also the grid lines the arranger's lanes and rulers draw, in place of Bitwig's black or white from its grid preferences: bar lines and other strong lines take `Timeline Primary Grid`, weaker lines `Timeline Secondary Grid`, the weakest at half its alpha. `#000000` and `#00000050`, Bitwig Theme Editor's defaults, keep Bitwig's lines. |
| `Grey 4` | Also scenes without a colour of their own (Bitwig's grey there is `Grey 5`'s value). |
| `Accent (hitech)` | Also the bar above the arranger's track headers, which Bitwig paints a fixed blue, at once. The tempo track's automation takes it when a project is opened. |
| `Dynamics Background` | The Dynamics device's display background. |
| `Dynamics Grid Line`, `Dynamics Center Line`, `Dynamics Input Line`, `Dynamics Meter Line` | The Dynamics display's grid lines, its centre line, the input trace and the gain-reduction trace. |
| `Tuner Background`, `Tuner Tick (Dim)`, `Tuner Tick (Bright)`, `Tuner In Tune`, `Tuner Close`, `Tuner Far` | The Tuner's display: its background, its ticks, and the in-tune, close and far colours of the meter and the history. Bitwig 6.1 and later (6.0 has no Tuner). A Tuner already showing keeps the colours it was drawn with when you switch theme; add a new Tuner (or delete it and undo) or restart Bitwig to see the new colours. |
| `Piano Roll White Key`, `Piano Roll Black Key` | The piano roll keyboard's keys; the black keys' colour also draws the lines between white keys, as Bitwig does. |
| `Sampler White Key (Active)`, `(Inactive)`, `(Pressed)`; `Sampler Black Key (Active)`, `(Inactive)`, `(Pressed)` | The Sampler keyboard's keys: inside a key zone, outside one, and held. A theme without a Pressed key uses its Active key there, then Bitwig's colour. |
| `Sampler Octave Text` | The Sampler keyboard's octave labels. |
| `Deactivated Overlay` | The tint of deactivated and bypassed devices, deactivated tracks' headers and their clips. Bitwig greys their colours and blends them towards a dark grey of its own; with this key it blends them towards the key's colour, as strongly as its alpha says (`00` not at all, `FF` all the way). Deactivated and bypassed devices then look the same, as in Bitwig Theme Editor. `#26262680`, Bitwig Theme Editor's default, means Bitwig's own tint. |

The EQ, Note FX, Knob Body and area keys (the rows from the timeline down) are Bitwig Theme Editor 2.4.0's and 2.5.0's, so its themes work unchanged. A key the theme leaves out keeps Bitwig's own colour there exactly. A named colour that Bitwig resolves for a relative style, or against the background of a device panel's control (`Display Background`, `Knob Value Background`, `Button background`), also takes the theme's value for that name; there, as in Bitwig Theme Editor, a value with no alpha counts as not set.

**Themes made for Bitwig 4 or 5:** colour names that Bitwig 6 renamed are translated when the theme is read, with Bitwig Theme Editor 2.4.0's table: `On` → `Accent (default)`, `Hitech on` → `Accent (hitech)`, `Hole (dark)` → `Grey 0`, `Dark Timeline Background` → `Grey 1`, `Light Timeline Background` → `Grey 2`, `Hole (medium)` → `Grey 3`, `Panel body` → `Grey 5`, `Selected Panel body` → `Grey 6`, `Active Panel stroke` → `Panel Stroke (focused)`, `Selection` → `White Selection`, `Standby selection` → `White Selection (standby)`, `Timeline Header Primary Grid` or `Timeline Primary Grid` → `Grid Line (Primary)`, and the same for `Secondary`. A theme that sets both names keeps its value for the new one. The old names still count as keys of their own where they are one (the timeline colours above). Patchbay's log says how many names it translated.

## For other mods: which theme is on?

While the framework runs, two Java system properties describe the theme in use (**Settings > Appearance > Theme**). When the framework isn't running, they aren't set.

- `patchbay.themes.colours`: the theme's name, as the Theme option lists it, or `""` when Original is chosen (also when the chosen theme can't be read).
- `patchbay.themes.folder`: the theme's own folder, where it may keep files of its own for other frameworks, or `""` when Original is chosen or the theme is a `.bte` file with no folder of its own.

```java
String theme = System.getProperty("patchbay.themes.colours"); // null: Themes isn't running
boolean themed = theme != null && !theme.isEmpty();
```

No dependency on the framework is needed. Read them when you need the answer rather than once at class load: the framework sets them when Bitwig first builds its colours, and again as soon as the user chooses another theme. What a mod does with the answer is up to it.

To hear when the user chooses another theme, register a `Runnable`, by reflection so that your mod still runs without the framework:

```java
try {
    Class.forName("bml.themes.ThemeEvents")
         .getMethod("onChange", Runnable.class).invoke(null, (Runnable) MyMod::themeChanged);
} catch (ReflectiveOperationException e) {
    // Framework: Themes isn't running
}
```

It runs on Bitwig's GUI thread after each switch is applied: the colours are set and both properties name the new theme, and Bitwig is redrawn afterwards. Listeners run in the order they were added; one that throws is logged and the others still run. Nothing is called for the theme in use at start: read the properties then.

## For editors: the entry points

A theme editor (such as Designer: Themes) reaches these on the same `ThemeEvents` class, by reflection, so it still runs without the framework. The first three read; the others read or change Bitwig's settings or what it shows, so call them on Bitwig's GUI thread.

| Method | What it does |
|---|---|
| `List<Path> folders()` | The theme folders, in order. |
| `List<Map<String, String>> themes()` | Every theme, font set and icon set, as Settings lists them: `name`; `bte`, `folder`, `overlays` (absolute paths, or `""`); `fonts` (`"true"` with a `fonts.properties`); `in` (its theme folder). |
| `Map<String, Integer> colours()` | Every colour name this Bitwig has registered, with Bitwig's own value as packed ARGB, whatever the theme. |
| `void preview(String bte)` | Shows the colours of this `.bte` text as the chosen theme's, without touching its file, until `reapply()` or another switch. Listeners aren't told, and the preview caches keep their folders. Throws `IllegalStateException` when no theme with colours is chosen. |
| `void reapply()` | Reads the chosen theme's files again and applies them, as choosing it again would; listeners are told, so Framework: Interface reads its `interface.properties` again too. |
| `boolean choose(String name)` | Makes that theme Bitwig's Theme, as the Theme option does (`""` for Original), with its Contrast settings; `false` when no theme with colours has that name. |
| `List<Map<String, Object>> contrast()` | Bitwig's Contrast rows: `key` (as in `contrast.properties`), `label`, `type` (`number` or `colour`), `default`, `min` and `max` for numbers, and `now`, the value in Bitwig. |
| `void previewContrast(String properties)` | Writes these Contrast values (`contrast.properties` text; a key left out shows the value from before the first preview) to Bitwig's settings, keeping the values from before the first preview in memory. |
| `boolean endContrastPreview()` | Writes back the values from before the first preview; `false` when nothing was previewed. |
| `void applyContrast()` | Writes the Contrast rows the chosen theme sets (Bitwig's defaults for Original), as choosing it does, and ends a preview: for an editor's Save. |

```java
Class<?> events = Class.forName("bml.themes.ThemeEvents");
events.getMethod("preview", String.class).invoke(null, "Window background: #202020\n");
```

## Credits

The colour keys follow Berikai's Bitwig Theme Editor (MIT licence), whose research this framework builds on. The table of renamed colour names is Bitwig Theme Editor 2.4.0's and the area keys are its 2.4.0's and 2.5.0's; the code that applies them is this framework's own.
