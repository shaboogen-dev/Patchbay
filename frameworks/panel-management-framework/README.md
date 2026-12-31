# Framework: Interface

If you only install it, Framework: Interface gives you options in Bitwig's **Settings > Appearance**: which side the Inspector, the Browser panel and the track headers are on, where the transport and status bars go, how round and shaded the interface is, more readable text, and a scale for each main panel. See [Options](#options).

For mods, it lets them add their own panels, called **views**, to Bitwig's layout. Each view gets a button in the bottom bar, a **Show** action (shortcut, Commander) and a **scale**, and the framework puts it in its place. Mods can also give Bitwig's own panels a scale, and layout mods can rearrange Bitwig's panels. Beyond panels, mods and themes can set the order of each window's bars and the corner radius of Bitwig's frames (see [Bars and frames](#bars-and-frames)). Its own options put Bitwig's panels and track headers on either side, scale Bitwig's main panels and choose the bars and shapes (see [Options](#options)).

With its options at their defaults, the framework changes nothing in Bitwig on its own: everything else comes from the views, panels, layouts and values that mods and the chosen theme give it. Its ID is `panel-management-framework` and its Java package `bml.panels`.

## Options

On **Settings > Appearance**, a page the framework shares with Framework: Themes: **Appearance options** under the theme, then, after the fonts and icons, Readable text in a section of its own, then three groups between dividers, and last the panel scales: the window (Transport, Status bar, their order, Inspector side, Browser panel side), the tracks (Track headers side, Track controls side, Track colour bar side), and the looks beside a preview card: the shapes and outlines (Corner roundness, Pill buttons, Outline weight, Transport bar outlines, Bottom bar outlines), a line, then the shading (Panel shading, Pressed-in buttons, Button shading, Knob shading, Ring thickness). The options with two choices are a row of buttons, as Bitwig's Pre-roll; the scales (Corner roundness, Pill buttons and the looks) are a track of steps drawn as Bitwig's Block size row, with the step's name under it. Values ascend left to right. Each applies at once, when the marker reaches a new step. Rest the mouse on an option for a line on what it does.

The first option, **Appearance options**, decides where the sides, bars and shapes come from, and, with Framework: Themes, the fonts and the icons and images too:

- **From theme** (the default): each follows the active theme (its `interface.properties`, see [The theme's `interface.properties`](#the-themes-interfaceproperties)), or a mod that sets it, and is Bitwig's own where neither does. The options show the values in effect, greyed out. Choosing another theme, or none, applies its values at once. With Framework: Themes, **Fonts** and **Icons and images** follow the theme too (Original where it has none), greyed out, and apply when Bitwig restarts; a notification says so when they change.
- **Custom**: the options can be changed, and your values apply whatever the theme. Choosing Custom starts from the values in effect, so nothing moves until you change one. With Framework: Themes, Fonts and Icons and images can be chosen again too, keeping what they were.

With no theme and no mod setting them, From theme is Bitwig's own look and layout.

### Bars

Where the transport bar and the status bar (the bottom bar with ARRANGE / MIX / EDIT) go:

- **Transport**: Top (Bitwig's) or Bottom.
- **Status bar**: Top or Bottom (Bitwig's).
- **Transport / status bar order**: Original (the transport above the status bar) or Flipped, when both are on the same side. It is greyed out while they are on different sides.

From theme, they show the theme's or a mod's order (`bars`, `barOrder`), or Bitwig's. A change rebuilds the windows. The touch layout, where the status bar is a side column, keeps Bitwig's order.

### Sides

- **Track headers side**: Left (Bitwig's layout) or Right. On the right, the Arranger's track headers sit at the window's right edge and the clip launcher and timeline mirror around them.
- **Track controls side**: Right (Bitwig's) or Left: on the left, each header's meter and its Arm, Solo and Mute (over the volume) come before its name.
- **Track colour bar side**: Left (Bitwig's) or Right: on the right, the colour bar comes after the header, and a group's nesting strip after its children.
- **Inspector side**: Left (Bitwig's layout) or Right.
- **Browser panel side**: Left or Right (Bitwig's layout). The Browser panel is the panel area with the Browser, Project, Studio I/O and Mappings tabs.

Each panel's buttons in the bottom bar follow it: a panel on the left has its buttons at the bar's left end, and a panel on the right at its right end. A change rebuilds the window, as when a display profile is chosen in Settings, and open plug-in windows close and open again. The four layouts, left to right:

| Inspector | Browser panel | Window |
|---|---|---|
| Left | Right | Inspector, main area, Browser panel (Bitwig's layout) |
| Right | Left | Browser panel, main area, Inspector |
| Right | Right | main area, Browser panel, Inspector |
| Left | Left | Inspector, Browser panel, main area |

- **Every display profile** follows the options, in every window that has an Inspector or a Browser panel beside the main area.
- **One panel for both:** where the Inspector is a tab in the Browser panel (Single Small Monitor, Tablet, and some windows of the dual and triple monitor profiles), it follows the Browser panel side.
- **Panel widths** stay with their panels: a project's saved Inspector width is still the Inspector's width on the other side.
- **With Panel: Streamlined Views' stacked browser panels**, the columns follow the Browser panel side as one, mirrored: the Browser stays at the window's edge.
- At Bitwig's sides nothing is changed, and nothing is saved in projects. If a display profile isn't laid out as expected, it stays as Bitwig builds it and the log says so.

### Shapes

- **Corner roundness**: how round every rounded corner is: Square, 50%, 75%, 100% (the default, Bitwig's own), 125%, 150%, 200%, 250% or 300% (`radius.scale`). Up to 100% every radius is Bitwig's times the choice. Above it, large surfaces take the whole increase and small controls less: a radius of 8 interface units or more (dialogs, popups, large rounded areas) is multiplied by the choice, one of 4 or less (buttons, fields, panel bodies) by half the increase (300% makes it 2 times), and those between are blended. A corner then grows to at most 30% of the frame's shorter side, but never less than Bitwig's own radius. Square frames stay square.
- **Pill buttons**: Off (the default), 40%, 55%, 70%, 85% or Full: rounds Bitwig's buttons and fields into pills, Full being round at both ends (`pill.roundness`). Off turns pills off, also when the theme has them. On, it applies to rounded frames up to 24 interface units tall (`pill.max-height` 24): every button height Bitwig has is between 16 and 20 units, so one height reaches them all and taller frames (panels, dialogs) are left alone. The steps start at 40%: below about 30% a pill's radius is no more than Bitwig's own on its buttons, so nothing would change. A saved roundness loads at the nearest step.
- **Transport bar outlines** and **Bottom bar outlines**: Off or On (the default). Off leaves out the outlines of the buttons in that bar; their fill stays (`outlines.header`, `outlines.footer`). Greyed out while Outline weight is None, which leaves no outlines; their choice is kept for when it isn't.

Single frame styles (dialogs, track headers and so on) have no option: a theme sets them.

### Looks

The shading rows, after the shapes and outlines and a line that ends at the controls' edge, before the panel scales. Bitwig's own look, the default, is the 100% step of each scale, so the steps are percentages of it; Panel shading's is its 0% step, since Bitwig's panels are flat; its percentages are of Bitwig's button shading. Beside these rows and the shapes and outlines is one preview card made of Bitwig's own widgets, drawn as Bitwig draws them now, so it changes at once as the options do: a knob above a toggle button and a button in the style of the toolbar's menu buttons (click either to see both states), on a Panel Sink inside a Main panel, with a mock transport bar (Play, Record) above the panel and a mock status bar (Arrange, Mix) below it. Their buttons follow Transport bar outlines and Bottom bar outlines as the real bars' buttons do, and every button follows Corner roundness, Pill buttons and Outline weight. With **From theme** the card is greyed out with the options, still drawn with the theme's look. The Main panel's outline shows Outline weight, since the panel styles Bitwig shades have no outline.

- **Knob shading**: 0%, 25%, 50%, 75%, 100% (Bitwig's own), 150%, 200%, 300%, 400% or 500%: the shading of every knob's body (`knob.gradient`: 0 to 1 in those shares of Bitwig's 0.2).
- **Ring thickness**: 50%, 75%, 100% (Bitwig's own), 125%, 150%, 175% or 200%: the value arc of every knob size, that much of Bitwig's own width (`knob.arc-width-scale`). A thicker arc grows inward (see [Knobs](#knobs)).
- **Pressed-in buttons**: Off (the default) or On. On applies Button shading the other way up, the same amount lit from below, so buttons look pressed in (a negative `buttons.gradient`).
- **Button shading**: 0%, 25%, 50%, 75%, 100% (Bitwig's own), 150%, 200%, 300% or 400%: the shading of Bitwig's buttons, the toolbar's menu buttons included (`buttons.gradient`: those shares of 0.235, 400% being 0.941; Bitwig shades them white over black at 60/255, a gradient of 0.235). Pressed buttons keep Bitwig's own shading so they still look pressed, except at 0%.
- **Panel shading**: 0% (Bitwig's own), 25%, 50%, 75%, 100%, 150%, 200% or 300%: the shading of Bitwig's panel bodies, Panel Sink, Panel Body and Group Panel Item. Bitwig draws them flat, so the percentages are of Bitwig's button shading instead: at 100% the panels are shaded as strongly as Bitwig shades its buttons (`panels.gradient`: Bitwig's own, then those shares of 0.235).
- **Outline weight**: None, 100% (Original), 200% or 300%: the outline of every outlined frame, 0, 1, 2 or 3 times Bitwig's own width, at most 6 units (`outline.scale`). Bitwig draws outlines in whole interface units, so steps between these would draw as the one below. The panels' own outline is 2 units: 200% makes it 4 and 300% 6. None takes every outline off, the panels' too, so the focused panel doesn't show. Buttons, sliders and text fields (`groove` frames) draw a fixed 1-unit outline whatever the width; None makes it transparent and the frame keeps its size. Above None they keep their own outline. Menus and tooltips keep Bitwig's.

As the other options, the looks follow the theme while **Appearance options** is From theme, greyed out, and are yours while it is Custom: then the theme's and mods' keys for that look, its own and those of single styles, are set aside.

### Readable text

**Readable text**: Off (the default) or On. It is an accessibility option, so it is yours alone: it can be changed whatever **Appearance options** says, and no theme or mod turns it on or off. On, text and tinted icons that are hard to read on the colour behind them are drawn in a readable one, as Bitwig paints them:

- **Grey, black and white** text gets lighter or darker only as far as it needs, and a little further the stronger it was. Where no grey on its side can be read, such as white on a bright clip, it changes sides: ordinary text becomes black or white, and dimmed text a grey.
- **Dimmed text stays dimmed:** active text still stands out more than dimmed text, and dimmed more than disabled.
- **Coloured** text keeps its hue and gets lighter or darker, as little as it takes.
- **Left as they are:** text that is comfortably readable already (a contrast of 7, or the most its side allows), light grey text on an ordinary dark panel, tinted or not (dimmed on purpose, like Bitwig's secondary labels) unless a tinted one hides it, and anything disabled or deactivated.

Readable means a contrast ratio of at least 4.5 for grey text, and 3 for coloured text and icons, as the web's accessibility guidelines (WCAG) measure it. The colour behind is the one on screen: the theme's colours, clip and track colours, see-through fills, the shading of buttons, and Bitwig's own Contrast settings (Midtones and Black level change backgrounds, not text) all count. So names on clips, scenes and selected track headers are covered, and text Bitwig draws itself, such as in rulers and editors.

Where the colour behind isn't one plain colour, the text keeps Bitwig's colour rather than a guess: on images, strong gradients and shapes that aren't rectangles (a waveform, a knob), across the edge between two different colours (a value over a half-filled bar), in rotated drawings, and in parts Bitwig draws as a see-through layer. Icons with colours of their own stay too; only icons Bitwig tints follow.

It applies at once, in every window, and nothing is saved in projects. On, it can slow drawing slightly, since every fill is noted and every text looked up; Off, nothing is noted.

### Panel scale

The last rows of **Settings > Appearance**, one per panel (**Tracks scale**, **Detail editor scale** and so on), or right-click the panel's button in the bottom bar (for example the Detail Editor, Devices and Mixer buttons of a mode's lower panel, or the Inspector and Browser buttons): a scale for each of Bitwig's main panels, 75%, 100%, 125%, 150%, 175% or 200%, a row of buttons: a change can rebuild the windows, so each is one click. 100% is the default. There are no finer steps: Bitwig's scaled container draws at whole quarters of the window's pixel scale, so a step between these would round onto one of them.

- **The panels:** **Tracks** (the arranger), the **Detail editor**, the **Mixer** (the big mixer and the small one), the **Device panel**, the **Inspector**, each panel of the browser side on its own (**Browser panel**, **Project panel**, **Studio monitoring panel**, **Mappings panel**), and the **On-screen keyboard**.
- The browser side's panels share the side's width, so a panel at a larger scale shows less of itself in the same width. The Project panel's own tabs (Settings, Info and the others) follow its scale. Larger keyboard keys mean fewer fit in its width; its lowest note stays where it is.
- A larger device panel gets taller, and a larger Inspector wider, as far as their content needs. The pop-up browser (the "+" in a device chain) is its own window and keeps Bitwig's scale.
- At 100% a panel is built exactly as Bitwig builds it. A change to or from 100% rebuilds the windows, as the sides options do; between other scales it applies at once.
- How a scale works, and what follows it, is under [Scale](#scale).

## Scale

A view, or one of Bitwig's panels a mod declares, can have its own scale: 75%, 100% (the default), 125%, 150%, 175% or 200%. The framework gives Bitwig's main panels theirs (see [Panel scale](#panel-scale)).

- **Where to set it:** in Settings (**Settings > User Interface > Panel Scale**, or wherever the mod puts the setting; see `scaleSetting` below), or right-click the panel's button in the bottom bar.
- **Where it applies:** the same setting wherever the panel is shown: as a mode's main content, as a lower-panel tab, as a panel beside the main area, as a tab of the browser side, or in a view stack or a side column.
- **When it applies:** at once, in every window.
- **How it scales:** relative to Bitwig's own UI scale, in quarter steps. With Bitwig at 100% every choice is exact; with Bitwig at 125%, a panel at 125% shows at 150%.
- **What follows it:** everything in the panel: text, icons, knobs and their hit areas. Menus, tooltips and pop-up windows opened from a scaled panel appear at Bitwig's own scale.
- **Where it is kept:** in the framework's settings (per install), never in projects.

Built against Bitwig 6.1.4 (Windows x64). Will map to all Bitwig versions Patchbay supports on Windows, macOS and Linux. Needs **Framework: Actions and Menus** 0.8.0-dev.1 or later, **Framework: Settings** 1.3.0-dev.5 or later and Patchbay 0.36.0-dev.30 or later.

## Where a view appears

**With Panel: Streamlined Views** (recommended), views are part of one **view stack** that replaces ARRANGE / MIX / EDIT in Single Large Monitor:
- Each view can be shown alone or added to the split. Click its button for the view alone; Cmd/Ctrl-click to add it to the split or remove it.
- Its size and visibility are saved with the project.
- Right-click a view's button for its scale and **Equalise View Sizes**.

**On the browser side**, if the mod asks for it (`side("browser")`, see [The browser side](#the-browser-side)), a view is a tab of the browser side or a column beside it, with or without a view stack.

**Without a view stack**, a view is one more tab of each mode's **lower panel** (or, in MIX, can take the mixer's place; see `replaces` below). In Single Large Monitor that is the panel under the arranger, mixer or Detail Editor that holds the Detail Editor, Devices and Mixer tabs.
- **Its button** sits in the bottom bar next to Bitwig's own buttons for that panel, after them. A click shows the view in the lower panel, or closes the panel if the view is already shown, as Bitwig's own tabs do.
- **Saved state:** each mode remembers its own lower panel, saved with the project.
- **Limits:**
  - Views are shown one at a time, like Bitwig's tabs. A view can't be shown alone or beside another view.
  - Display profiles and modes without such a lower panel don't show views: Tablet, Dual Monitor Arranger/Mixer, Triple Monitor, and some windows of the dual-monitor profiles. The log says so once per profile. A view that replaces the mixer still takes turns with it wherever the mixer is the main content (below).

## Registering a view

As with the other frameworks: a registration in `mod.json`, a descriptor, and a provider class.

```json
"registrations": [
  { "id": "panels", "consumer": "panel-management-framework", "descriptor": "panels.properties", "jar": "helper.jar" }
],
"resources": {
  "my_icon": { "kind": "file", "path": "resources/my-mod/my-view.svg", "media_type": "image/svg+xml" }
}
```

`panels.properties`:

```properties
api.version=1
provider.class=com.example.mymod.MyPanels
```

The provider:

```java
import bml.panels.PanelProvider;
import bml.panels.Panels;

public final class MyPanels implements PanelProvider {
    @Override
    public void declare(Panels panels) {
        panels.view("my_view", "My View")        // view ID (unique in the mod), label
              .icon("my_icon")                    // required: a resource from mod.json
              .content(context -> MyWidget.create(context)) // required: one of Bitwig's widgets
              .savedText("notes", "")             // optional: a saved value of the view's own
              .scale(true);                       // a scale (default true)
    }
}
```

- **When it runs:** `declare` runs once, before the first display profile is built.
- **`.content(...)`** is called each time Bitwig builds a window's panel for the view, once for every place the view is in (each mode's tab, or the stack). It returns one of Bitwig's widgets (`dve`). The framework puts it in Bitwig's scaled container (Panel Scale) inside Bitwig's panel widget.
- **`ViewContext`:**
  - `window()`: the window's project view (`aBW`).
  - `shown()`: whether the view is shown there. In a stack this is its own "is shown"; as a tab it is true while attached.
  - `savedKey(key)`: the full key of a saved value, to read it from the window's view settings (`RDJ().OzW().cfM(key)`).
- **`.scale(boolean)`** (default true): whether the view has a scale. **`.scaleSetting(false)`** keeps the scale but leaves its setting to the mod: the framework lists it in no Settings section, and the mod places its own control with `bml.panels.PanelScale` (`choices()`, `defaultChoice()`, `get(modId, viewId)`, `set(modId, viewId, choice)`; a change applies at once, as from the framework's own setting).
- **`.replaces("mixer")`:** without a view stack, in a mode whose main content is the mixer (MIX), the view takes turns with the mixer as the main content instead of being a lower-panel tab there. The same holds in a window whose own main content is the mixer outside any mode switch: the second window of Triple Monitor and of Dual Monitor Arranger/Mixer.
  - The mode's row in the bottom bar gets a Mixer and a view button, one shown at a time, the mixer by default. In a window's own mixer, the two buttons go in the bottom bar's left group.
  - Bitwig's own Toggle Mixer Panel chooses the mixer again.
  - The mixer keeps its saved settings, and the choice is saved per mode (or per window) with the project.
  - Other modes keep the view as a lower-panel tab.
- **`.side("browser")`**, with **`.sideColumn(true)`** or **`.sideColumnShare(share)`:** the view goes on the browser side instead of the main area. See [The browser side](#the-browser-side).
- **`.savedText(key, default)`:** a text value kept with the project's view settings (per display profile), never in the project. There is one value per profile, shared by every place the view is in.
- **Icons:** the icon is required and is a resource from the mod's manifest.
  - `"kind": "bitwig"`: one of Bitwig's SVG icons, by its path under `icons/`. The framework checks that the file exists.
  - `"kind": "file"`: the mod's own SVG, 19 × 19, one colour on a transparent background.

  Bitwig tints the icon with the theme: only its shape counts. A view whose icon can't be used is logged and left out; there is no fallback icon.
- **Failures:** a view with an invalid ID, no label, no content or no usable icon is logged and left out. A provider that can't be loaded or throws in `declare` leaves out that mod's views. Other mods are unaffected.
- **Bitwig objects** come as `Object`, as in the other frameworks' APIs. A mod's code reaches Bitwig through the mod kit; the framework's own classes are translated separately, so they can't be extended across mods.

## The browser side

A view can go on the **browser side** instead of the main area: the tab group of the Browser, Project, Studio I/O and Mappings panels.

**No minimum width beside it.** Whenever the framework is loaded, the main area beside the browser side's tab group has no minimum width, on either side of the window and in every display profile, with or without views or layout mods. The browser side can be dragged as wide as the window allows, and a width it is given (by a drag, or by a mod) applies in full. The main area is then narrower, down to nothing; its content keeps its own minimum size and is cut off from its left edge, and the divider can still be dragged back to widen it. The window's own minimum width no longer includes the main area's.

```java
panels.view("my_view", "My View")
      .icon("my_icon")
      .content(context -> MyWidget.create(context))
      .side("browser")     // on the browser side, not in the main area
      .sideColumn(true);   // optional: a column of its own beside it, not a tab
                           // or .sideColumnShare(0.4): a column whose width is a share
```

**As a tab** (`side("browser")`):
- **Where:** one more tab of each window's browser side, after Bitwig's own tabs.
- **Its button** sits with theirs in the bottom bar, after them, and works as theirs do: a click shows the view on the browser side, or closes the side if the view is already shown there.
- **Show <label>** does what a click on the button does.
- **Saved state:** which tab the browser side shows is Bitwig's own choice, saved with the project's view settings.

**As a column** (`side("browser")` and `sideColumn(true)`):
- **Where:** a full-height column between the main area and the browser side. It is a side column (see `sideColumns` below), so it behaves as the other side columns do.
- **Width:** its own, taken from the main area when it is shown and given back when it is hidden. The width is saved with the project, as is whether it is shown. It is shown by default. Like every side column, it never makes the window wider.
- **Width as a share:** with `sideColumnShare(share)` in place of `sideColumn(true)`, the column's width is a share of the width it shares with the main area (the column and everything between it and the main area's far edge, not the browser side). `share` is above 0 and below 1: `0.4` starts the column at 40% and the main area at 60%. The column keeps its share when the window is resized, and dragging its divider changes the share. The share is saved with the project under a name of its own, so a width in pixels saved for the same view isn't read as a share. A share outside that range is logged and ignored. Everything else is as `sideColumn(true)`.
- **Its button** goes in the bottom bar's group with the browser side's buttons, in Bitwig's order (the order of the panels on screen), so it sits on the main-area side of them. The mods' column buttons sit together, set apart from the browser side's by one divider, as the On-Screen Keyboard's button is set apart, whichever side the browser side is on. A click shows the column alone, or hides it if it is already shown alone. Cmd/Ctrl-click adds it to the columns shown or removes it. Right-click gives its scale.
- **Actions:** **Show <label>** shows it alone. **Add or Remove <label> in the Split** adds or removes it.
- **When the browser side moves** to the other side of the window (the framework's **Browser panel side** option), the column moves with it and stays beside it.

**Both ways:**
- **Nowhere else:** a browser-side view is not a tab of the modes' lower panels and not a view of the main view stack. `replaces` doesn't apply to it.
- **With Panel: Streamlined Views' Browser panel type on Stacked,** the browser side's panels are side columns, so each browser-side view is one more of those columns, after Bitwig's (towards the main area). A column view is shown by default; a tab view is hidden by default, as a tab not chosen. It changes only the first window of each display profile; other windows keep the tab group.
- **Several views** go in the views' order (see [Order](#order)).
- **Limits:** a window without a browser side doesn't show the view; the log says so once per profile. If the browser side isn't beside the main area in a left/right split, a column view becomes a tab there (logged).
- **Without the mod:** the view's saved values (its width, whether it is shown, the browser side's choice of tab) are view settings Bitwig doesn't know. A project saved with them still opens in Bitwig without mods.

## Layout policies (layout mods)

A layout mod, such as Panel: Streamlined Views, declares Bitwig panels it places itself and a layout policy:

```java
panels.bitwigView("tracks", "Tracks").icon("tracks_icon"); // one of Bitwig's panels, for the stack
panels.bitwigView("devices", "Device panel");              // outside the stack: only its scale
panels.policy(new MyLayout(), true);                        // a bml.panels.LayoutPolicy; true: it builds a view stack
```

**The order of work.** Only this framework patches Bitwig's display-profile builders. For every profile Bitwig builds, it runs, in order:
1. every policy's `layout(Layout)`, by mod ID;
2. the views: into the profile's stack if a policy made one, otherwise as tabs; then the browser-side views;
3. every policy's `arrange(Layout)`;
4. the side columns are put beside their edge, wherever `arrange` moved it.

**`Layout` gives the policy:**
- `profile()`.
- `bind(bitwigViewId, node)`: the panel node the policy built.
- `stack(name, bitwigViewIds...)`: builds the view stack, returning its layout node for the policy to put in place. It holds those Bitwig views in that order, then every registered view for the main area (not the browser-side views). One per profile; its buttons replace the mode chooser.
- `sideColumns(splitter, replaced, bitwigViewIds...)`: builds **side columns** in one of Bitwig's left/right splitters: those Bitwig panels side by side, each a full-height column with its own width. The first takes the place of `replaced` (one of the splitter's two parts) at the window's edge; the others follow towards the splitter's other part (the main area). Panel: Streamlined Views uses it for the Browser Panel, Project Panel, Studio Monitoring Panel and Mappings Panel, in place of the browser side's tab group. When the columns hold the Browser panel, the mods' browser-side views follow as more columns.
  - Showing a column takes width from the main area and hiding it gives the width back; the other columns keep theirs. Each column's width is saved with the project; the splitter's own saved width becomes the first column's, and the main area keeps its saved values. A column opened for the first time starts at the first column's width.
  - A column always opens when asked, and never makes the window wider: columns have no minimum width. The main area beside them has no minimum width either. When room runs out, the columns and the main area get narrower, down to nothing; nothing is closed. A panel's content, and the main area's, keeps its own minimum size and is cut off by a part narrower than it (the main area from its left edge). A narrow part's divider can still be dragged to widen it. While a window has side columns, its own minimum width no longer includes the main area's, so the window itself can be made narrower than Bitwig otherwise allows. The main area beside the browser side's own tab group, without columns, has no minimum width either (see [The browser side](#the-browser-side)).
  - Each panel keeps Bitwig's own button in the bottom bar, with the clicks of a view button: click shows it alone, a click on the panel already shown alone hides it, Cmd/Ctrl-click adds it or removes it, right-click gives its scale. Each column keeps its own width (there is no Equalise for columns). All may be hidden.
  - A panel is in one stack or set of columns at most.
  - If a policy's `arrange` moves the first column to the other side of the splitter (as the framework's **Browser panel side** option does), the framework moves the other columns with it, so they stay beside it. It does the same when the windows are rebuilt after such a move.
- `hasStack()`: whether the profile has a view stack.
- `showOnly(viewSettings, modId, viewId)`: shows only that view of its stack, for presets.
- `isStackView(node)`: whether the node is in one of the profile's stacks.

**Applying a change at once: `Panels.refresh()`.** When a setting changes what a policy's `arrange` does (Panel: Streamlined Views' device panel), the mod calls `bml.panels.Panels.refresh()`. After the current event, every policy's `arrange` runs again on every display profile, the side columns are put beside their edge, and Bitwig rebuilds its windows, as it does when a display profile is chosen in Settings: the documents' updates are held and open plug-in windows and undocked views are hidden and shown again around it. Every call before it runs gives one rebuild, so several settings changed together rebuild once. It is safe from a Settings setter. The project's view settings stay, so sizes and shown panels stay as they were. Because `arrange` runs again on the same profile, it must give the same result when run twice. What a policy builds in `layout` isn't built again: the profiles are built once, when Bitwig starts. An open project's view settings hold a saved value (a divider's position, whether a panel is shown) only for the parts that were in the layout when it was opened, and Bitwig can't build every part without one. So before rebuilding, the framework checks the arranged layout against every open project's settings; if `arrange` added a part a project has no value for, it puts the layout back exactly as it was (every splitter's parts and sizing, every mode's content, every panel's button flags) and skips the rebuild, and the log says the change applies when Bitwig restarts. A skipped refresh changes nothing, so an `arrange` step should keep no state of its own that the layout doesn't show. A refresh takes a moment and may flicker, so call it after a change the user made, not often. Patchbay's log says how long it took.

## Bars and frames

### The bars

Each window has three rows, top to bottom: the **header** (the transport and the toolbar), the **main** row (the display profile's panels) and the **footer** (the bottom bar: the panels' buttons, ARRANGE / MIX / EDIT and the hints). Their order can be changed:

- **By a theme:** `bars = footer, main, header` in the theme's `interface.properties` (below).
- **By a mod:** `panels.ui().barOrder("footer", "main", "header")` (`Interface.HEADER`, `MAIN`, `FOOTER`), for example from a setting. Call `Panels.refresh()` after a change; no rows withdraws the mod's order.
- **Which wins:** the user's **Transport** and **Status bar** options while **Appearance options** is Custom; otherwise a mod's order, then the theme's; between mods, the first by mod ID (the others are named in the log). A row left out keeps its place after the named ones.
- **When it applies:** when the windows are built: at start, on `Panels.refresh()`, and when the theme changes. No restart. Bitwig builds the rows once per window, so nothing is moved while a window is shown.
- **Not reordered:** the touch layout, where the bottom bar is a column at the side.

### Frames

Bitwig draws its buttons, menus, dialogs, sections and similar shapes as **frames**: each comes from a named **frame style** with a corner radius, four corners that can be round, a border type, an outline width and a highlight and shadow colour. A style with radius 0 is drawn square.

- **One style, by a theme:** `frame.<style>.radius` (in interface units) and `frame.<style>.corners` (`top-left, top-right, bottom-left, bottom-right` or `none`). Without `corners`, a style keeps its own; a square style given a radius gets all four. Applied to Bitwig's own style, so it costs nothing at paint time.
- **Border, outline and gradient of one style, by a theme:**
  - `frame.<style>.border`: how Bitwig draws the frame. `solid` is an outline; `groove` a fill from the highlight colour at the top to the shadow colour at the bottom, inside a thin outline; `raised` that fill with no outline; `underline` a line under the frame. Bitwig also names `flat`, `sunken` and `ridge`, which it draws like `solid`.
  - `frame.<style>.outline-width` (0 to 99, in interface units): the width of a `solid` outline or an `underline`. A `groove` outline is always one pixel wide.
  - `frame.<style>.gradient` (-1 to 1): the fill of a `groove` or `raised` frame becomes white at the top and black at the bottom, each at that opacity, over the frame's own colour. Bitwig's own Button is about `0.24`. A negative amount turns it upside down, which looks pressed in. On a `solid` frame the gradient isn't drawn: give it `border = groove` or `raised` as well.
  - The outline's colour stays the theme's (Framework: Themes). Applied to Bitwig's own style, so it costs nothing at paint time.
- **Families of styles, by a theme** (as the [Looks](#looks) options): `buttons.gradient` (-1 to 1) for Bitwig's buttons (`Button`, `Rubber button`, `Inspector Style`, `Inspector Style / Normal Toggle Border`, `Rounder Button`; their pressed and selected styles only at 0), `panels.gradient` (-1 to 1) for `Panel Sink`, `Panel Body` and `Group Panel Item`, and `outline.scale` (0 to 10) multiplying the outline width of every outlined style except menus and tooltips, kept between 0 and 4. A style's own key beats these.
- **Every rounded frame, by a theme:** `radius.scale` multiplies every radius (default 1); `pill.max-height` (in interface units, default 0: off) makes every rounded frame no taller than that a pill, its radius half its height times `pill.roundness` (0 to 1, default 0.8). Square frames stay square.
- **Menus and other popups:** keep Bitwig's own shape. Inside a popup window (menus, lists, tooltips), Corner roundness, pills and mods' rules don't apply, and the `radius` and `corners` keys for Bitwig's menu styles (`frame.Menu`, `frame.Selected menu item`, `frame.Unselected menu item`) are ignored; their `border`, `outline-width` and `gradient` keys apply. A theme's other `frame.<style>` keys apply wherever Bitwig uses that style, popups included.
- **Outlines in a row, by a theme:** `outlines.header = false` (or `outlines.main`, `outlines.footer`) leaves out the outline of every frame in that row of each window, for example the toolbar buttons. Their fill stays.
- **A theme's value, by a mod:** `panels.ui().value("pill.max-height", "24")` or `panels.ui().value("frame.Button.gradient", "0.4")` gives any of the keys below (not `bars`, which is `barOrder`) in the theme file's format, for example from a setting; null withdraws it. Per key, the user's option (Settings > Appearance) comes first while **Appearance options** is Custom; then a mod's value, then the theme's, then Bitwig's own; between mods, the first by mod ID. Applied at once: Bitwig is redrawn.
- **By a mod:** `panels.ui().frameRule((width, height, radius, scale) -> ...)` returns the radius to draw with, in pixels; it runs after the theme's keys, the mods' rules by mod ID, at paint time, so keep it cheap. Null withdraws it. `width` is NaN where Bitwig only gives the height (when it works out which areas to repaint, which the framework keeps matched to the radius drawn).
- **Paint cost:** none when no rule or key is set (Bitwig's radius is used at once); otherwise a few arithmetic steps per frame drawn. Each window frame Bitwig paints notes whether the window is a popup: one check per frame, not per widget. With `outlines.<row> = false`, each outline drawn also walks up its widget's parents to find its row.
- **Limits:** a radius is limited to half the frame's height and width. The frame styles in Bitwig 6.1.4 are: `Time Selection Standby Stroke`, `Dialog`, `Dialog (focused)`, `Main panel`, `Side panel`, `Main panel (focused)`, `Main panel (without stroke)`, `Panel Body`, `Rounded (Large)`, `Dark Rounded Frame`, `Track Header`, `Track Group Header`, `Panel Sink`, `Button`, `Pressed Button`, `Rounder Button`, `Pressed Rounder Button`, `View Button`, `Pressed View Button`, `Circular outlined and embossed`, `Underline Button`, `Underline button (pressed)`, `Underline button (selected)`, `Text entry`, `Display Frame`, `Menu`, `Transparent Border`, `Selected menu item`, `Unselected menu item`, `Slider`, `Scrollbar handle`, `Scrollbar sink`, `Tooltip Stroke`, `Rectangular`, `Circular`, `Rounded`, `Rounded (dark stroke)`, `Rounded (Inner)`, `Pill`, `Module Palette`, `Strokeless Button`, `Action button`, `Inspector Section`, `Popup insert (inner)`, `Popup insert (outer)`, `Activation Status Red`, `Activation Status Yellow`, `Activation Status Green`, `Toolbar button`. A name the theme gives that Bitwig doesn't have is named in the log. Not every style is drawn: Bitwig 6.1 draws nothing with `Track Header`, so its keys change nothing.

### Knobs

Bitwig draws each knob from a **knob style** and a **knob size**. The knob style holds the knob's colours and a gradient amount; the knob size holds the body's radius and the value arc's radius and width. Most knobs use the style `default` with the size `normal` or `small`.

- **By a theme:**
  - `knob.<style>.gradient` (-1 to 1): the shading of the knob's body, lighter at the top. Bitwig's own is `0.2`. A larger amount looks more three-dimensional; a negative amount is darker at the top.
  - `knob.<size>.body-radius` (0 to 50, in interface units): the radius of the knob's body.
  - `knob.<size>.arc-radius` (0 to 50) and `knob.<size>.arc-width` (0 to 20): the radius and width of the value arc round the body.
  - `knob.gradient` (-1 to 1) for every knob style, and `knob.arc-width-scale` (0 to 4) multiplying every knob size's arc width, as the [Looks](#looks) options. A style's or size's own key beats these.
- **By a mod:** the same keys through `panels.ui().value()`, as for frames.
- **Colours** (body, stroke, dot, emboss highlight and shadow, value arc) stay the theme's (Framework: Themes): the `Knob ...` colours.
- **Names:** the knob styles are `default`, `Lighter`, `Lightest`, `Darkest` and `Direct Monitoring`; the knob sizes `normal`, `small`, `tiny`, `large` and `huge`. A key naming a style or size Bitwig doesn't have is named in the log, with Bitwig's names.
- **Limits:** a knob is drawn within its own size, and Bitwig's own value arc nearly fills it. So a thicker or larger arc keeps the outer edge of Bitwig's arc and grows inward, and the body stays inside the arc (with its 1-unit emboss ring); the log says when values were fitted. The emboss ring's width and the shadow under the body are fixed.
- **Paint cost:** none. The values are set on Bitwig's own knob styles and sizes. Bitwig keeps each knob's drawing as an image; when a value changes, those images are dropped once and Bitwig draws its knobs again. A change applies at once and Bitwig's values return when the key is removed.

### The theme's `interface.properties`

A theme folder (Framework: Themes) can hold `interface.properties` beside its `.bte` file. Framework: Themes names the active theme's folder; with no theme, or no file, Bitwig's own order, sides and shapes stay. A theme change applies at once, while the user's **Appearance options** is From theme (the default).

Besides the bars, frames and knobs keys above, a theme can set the sides, each `left` or `right` (Bitwig's in brackets): `sides.track-headers` (left), `sides.track-controls` (right), `sides.track-colour-bar` (left), `sides.inspector` (left) and `sides.browser` (right). A mod can give them with `value()` too. A change of side rebuilds the windows. The file is Java properties (UTF-8): in a style name, write each space as `\ `.

```
bars = footer, main, header
pill.max-height = 32
pill.roundness = 0.8
frame.Dialog.radius = 16
frame.Inspector\ Section.radius = 12
frame.Inspector\ Section.corners = top-left, bottom-left
frame.Button.gradient = 0.4
frame.Text\ entry.border = solid
frame.Text\ entry.outline-width = 2
knob.default.gradient = 0.4
knob.normal.arc-width = 3.5
outlines.header = false
sides.inspector = right
```

### The From theme / Custom switch, for other frameworks

While the framework runs, the system property `patchbay.interface.options` is `theme` (From theme) or `custom`; it is unset when the framework isn't running. `bml.panels.OptionsMode.onChange(Runnable)`, reached by reflection so that neither framework needs the other, registers a listener that runs on Bitwig's GUI thread after each switch, with the property already set (loading the class sets it). `OptionsMode.keepCustom(why)` switches to Custom keeping every value in effect, for a framework whose user had made choices of their own before it followed the switch. Framework: Themes uses these for its fonts and icons.

## Status bar pairs

Bitwig's status bar shows one name and one value for the widget under the mouse, or for a drag. A mod can give a widget or a drag more pairs, shown after Bitwig's own in its styling: the name in bold capitals, the value beside it, spaced as Bitwig spaces its own pair and its hints.

Pairs fill the status bar's description part (left): what is under the pointer. What a click, modifier click or drag does goes in the hints part (right), through Framework: Actions and Menus' `Clicks`. Rule of thumb: values go in pairs, actions go in hints. Never put an action in pairs or a value in hints.

- **`StatusBar.pairs(widgetOrDrag, pairs)`:** `widgetOrDrag` is one of Bitwig's widgets (`dve`) or a drag (`drX`). A widget's pairs also show for the widgets inside it, unless one of those has pairs of its own, and when Bitwig's status bar describes a container (a device parameter with its label, say), the pairs of the one widget inside it that has them show; `pairs` is a `StatusPairs`, which returns a list of `StatusPair(name, value)`, or null for none. Null instead of `pairs` takes them away. The framework keeps them as long as the widget or drag exists, and asks for them whenever the status bar shows it. Any thread.
- **`StatusBar.refresh()`:** asks every status bar for its pairs again after the current event, for example when a value changed while the widget is under the mouse. During a drag Bitwig updates the status bar on every move, so a drag's pairs follow by themselves.
- **`StatusBar.available()`:** true once Bitwig has built a status bar with the framework's row for the extra pairs.
- **The first pair stays Bitwig's:** the widget's or drag's own name and value (a mod can give the value its own text: below). Give the most important pair there, so it still shows where the extra pairs can't.
- **Versions:** extra pairs for a widget show on every version the framework runs on. For a drag, from Bitwig 6.1: in 6.0 a drag hands the status bar its text differently, and the framework doesn't follow it there.
- **Paint cost:** none. The extra labels are made only when what the status bar shows, or its pairs, change. `pairs()` is called then, on Bitwig's UI thread, so keep it cheap.

### The first pair's value

A control that draws its parameter's value its own way (a range, steps, a unit, names for values) can have the status bar say the same, in place of Bitwig's raw value: "STAGES 6" rather than "STAGES 16.0 %". The name stays Bitwig's.

- **`StatusBar.value(widget, value)`:** `widget` is one of Bitwig's widgets (`dve`), found as pairs are (itself, a widget it is in, or the one widget inside a container Bitwig describes). `value` is a `StatusValue`: `text()` returns the text, or null for Bitwig's own. Null instead of `value` takes it away. Kept as long as the widget exists. Any thread.
- **While it shows:** the status bar shows the widget's value while it describes that widget, and through a drag that started on it. `text()` is asked then, and again on `StatusBar.refresh()`.
- **Following the value:** `StatusValue.onChange(changed)` is called when the status bar starts showing the widget; run `changed` (any thread) whenever `text()` would say something else, and return a handle the framework closes when the status bar moves on. The default watches nothing.
- **Fallback:** no value given, `text()` returning null, or any exception (logged once) shows Bitwig's own value. A widget that is gone, or a pointer that has left, takes the value with it: Bitwig's status bar moves on, and the framework with it.
- **Scope:** the status bar only. Automation lanes, Bitwig's typed entry (Ctrl+click on a value) and Bitwig's other value texts stay Bitwig's.
- **Paint cost:** none. The value's label is set only when what the status bar shows, or the value, changes; the value is watched only while its widget shows.

## Scaling Bitwig's own panels

Any mod can give one of Bitwig's panels a scale, matched by the panel's class wherever Bitwig shows it:

```java
panels.bitwigPanel("tracks", "Tracks", bitwig.obf.ajv.class) // ID, label, a subclass of Bitwig's panel (akQ)
      .scaleSetting(false);                                  // optional: the mod places the setting itself
```

The panel gets Bitwig's scaled container, a right-click scale menu on its button and, unless `scaleSetting(false)`, a setting in the framework's Panel Scale section. A panel matching several declarations follows the first, by mod ID and then declaration order; a Bitwig view a layout mod binds with a scale of its own comes first. The framework itself declares Tracks, the Detail Editor, the Mixer, the device panel, the Inspector, the four browser-side panels and the On-Screen Keyboard this way (its Panel scale options), so a mod's own declaration of one of these classes is matched only if its mod ID sorts before `panel-management-framework`.

**Stack paths.** Each view's saved path in a stack is flat (`<stack>.<view>`), and each divider is named by the view above it. Adding or removing a mod's view moves nothing else's saved values.

**`viewStack`.** Bitwig registers actions before it builds any display profile, so the policy says up front whether it builds a view stack (`Layout.stack`). Only then do the mods' views get **Add or Remove ... in the Split** and is there an **Equalise View Sizes** action. A policy that only moves panels or builds side columns passes `false`. `panels.policy(policy)` is deprecated: it counts as building a stack when the mod declares a Bitwig view with an icon.

**Optional policy callbacks:**
- `nothingShown`: a project opens with no stack view shown.
- `showAlone`: a view of the policy's own is to be shown alone. Streamlined Views does this by choosing its mode.

**For a layout mod's own hooks:** `bml.panels.Stacks.layout(profile)` returns the profile's `Layout`, and `Stacks.scaleMenu(button, modId, viewId)` gives a button the scale menu.

## Arranging your own views

A mod that builds layouts of its own (a mode of its own, another window's layout, a view shown full screen) can place its views there itself, with `bml.panels.Views`:

- **`Views.newNode(modId, viewId)`:** a new panel node (`akQ`) of one of the mod's declared views, to put where Bitwig would put a panel.
  - Every call gives a new node, since each place in a layout needs its own.
  - The node is a plain panel, as the view is as a tab: it has no "is shown" of its own and shows wherever it is placed.
  - It gets the view's content (built for each window that shows it), icon, label, button and scale. The view's saved values (`savedText`) are one per display profile, shared by all its nodes there.
  - Its button's click shows it in the tab group holding it, as the framework's tabs do. Anywhere else, the mod decides how it is shown. The view's **Show** action doesn't act on it.
  - Call it while a display profile is built: from a layout policy, or from the mod's own hook on profile building.
  - It returns null (logged) when the mod declared no such view or the view was left out.
- **`Views.nodes(window, modId, viewId)`:** the nodes the view has in a window (`aBW`) now, as a list.
  - It includes the nodes outside the window's main areas (on the browser side, in side columns or in a view stack) and those in the window's current mode, whether the framework placed them or the mod did.
  - Each window, and each mode, has nodes of its own.
  - The list is in layout order: each splitter's first part (left or top) comes before its second. A mod that put the view in several places tells them apart by their parents (`uva()`).
  - It is empty when the view isn't in the window's layout now.
  - A node's "is shown" in a window, where it has one (a side column or a stack view), is `node.cfM(window.RDJ())`. A side column's width (its share, with `sideColumnShare`) is its parent splitter's saved position in the same view settings.
- **`Views.icon(modId, resourceId)`:** the icon name a window loads for one of the mod's icon resources, for a button the mod builds itself. The resource follows the rules for a view's icon: a `"kind": "bitwig"` resource gives that Bitwig icon's name, and the mod's own SVG gives a name the framework loads from the mod's file, tinted as Bitwig's icons are. It returns null (logged) when the resource can't be used.

## What every view gets

- **Its button** in the bottom bar, in Bitwig's own style, lit while the view is shown. Right-click it to choose the view's scale; in a stack, also **Equalise View Sizes**.
- **Actions** in Bitwig's Panel Management category. In IDs, the mod ID has hyphens turned into underscores.
  - **Show <label>**, `<mod_id>_show_<view_id>`. In a stack (or side columns) it shows the view alone; as a tab it does what a click on the button does, in the current mode or on the browser side.
  - **Add or Remove <label> in the Split**, `<mod_id>_split_<view_id>`, and once **Equalise View Sizes**, `panel_management_framework_equalise`. For the mods' views and Equalise, these exist only when a layout mod that builds a view stack is on (`viewStack`); a browser-side view gets the split action only as a column. A layout mod's own Bitwig views get Show and the split action whenever that mod is on, since they are in its stack or side columns.
- **Its scale:** in **Settings > User Interface > Panel Scale**, one setting per view labelled with the view's label (unless the mod places it itself, `scaleSetting(false)`), and in the right-click menu. A layout mod's Bitwig views follow a panel declared by class (for example the framework's own Panel scale entries) unless the mod gives them a scale of their own.

## Order

The framework decides only where views go.
- **In a lower panel:** after Bitwig's own tabs.
- **On the browser side:** after Bitwig's own tabs; as columns, after Bitwig's panels, towards the main area.
- **In a stack:** after the layout mod's own Bitwig views, in the order it gives them.
- **In Settings:** Panel Scale is a section after Bitwig's own on the User Interface page, only while something is listed in it: Bitwig panels declared by class first, then layout mods' Bitwig views with a scale of their own, then the views.

Among themselves, views are alphabetical by label, then by mod ID and view ID.

## Credits

Readable text follows cimmmusic's Legible, from their Minimal Dark theme, with their permission: the idea of following the colour behind each widget, the contrast it aims for, and what it leaves alone.
