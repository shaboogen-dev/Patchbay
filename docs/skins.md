# Patchbay skins

> This document was initially drafted by an LLM (Claude).

A skin changes the colours of the Patchbay window. It changes nothing else: no fonts, sizes, images or layout.

## Choosing a look

**Look** in Settings › Appearance has a menu with **Original** (Patchbay's own colours) and one entry per skin file in the skins folder.

Below it, the **Match my Bitwig theme** switch uses the colours of the theme chosen in Framework: Themes instead (Bitwig's own colours when none is chosen). While it is on the Look row is greyed out; turn it off and the chosen skin applies again.

The change shows at once. Patchbay also re-reads the chosen skin each time its window comes to the front, so an edit to the file shows as soon as you switch back to Patchbay.

## Where skins go

**Skins folder › Open** in Settings › Appearance opens the folder, and creates it the first time. It is the `skins` folder in Patchbay's settings folder (`%LOCALAPPDATA%\Patchbay\skins` on Windows; a test install keeps it in its own `config\skins`). Patchbay ships one example, **Light**. A file of yours with the same name is used instead of it.

## The format

A skin is a text file named `<name>.properties`. The file name is the name Settings shows. Each line is `key = #RRGGBB`:

- `:` works in place of `=`, and the `#` before the colour is optional.
- Keys ignore case, and spaces, `_`, `-` and `.` are all the same (`accent text`, `accent_text` and `Accent-Text` are one key).
- Lines starting with `#`, `!` or `//` are comments.
- A key the file leaves out keeps the Original colour.
- Lines it can't read are listed on Errors as warnings, and the Look row's line turns red with the first of them (the Match my Bitwig theme row's, while that is on).

## The keys

This is the Original look written as a skin. Copy it as a starting point.

```properties
# Surfaces
background = #1C1D20
panel = #26282B
header = #313337
footer = #17181A
well = #121315

# Lines
line = #3B3D42
hairline = #25262A
shadow = #000000

# Text
text = #E4E5E7
muted = #9C9FA5
dim = #63666C
log text = #C9CBCF

# Accent
accent = #2EC4B6
accent text = #06201D
accent selected = #1E3836

# Buttons and menus
control = #2E3034
control hover = #36383D

# Problems
fault = #F0524A
fault background = #2E1A19
fault text = #1F0F0E
caution = #E8B33C
caution background = #2E2717
caution text = #211904
```

| Key | Where it shows |
|---|---|
| `background` | The page area and lists. |
| `panel` | Cards, the sidebar, table headings, the toolbar under the page title, open menus and the selected mod's details. |
| `header` | The page title bar, the reader's heading and the selected page in the sidebar. |
| `footer` | The bottom bar and the background of the window's icon. |
| `well` | Text fields and the log. |
| `line` | Borders. |
| `hairline` | Faint separators between rows. |
| `shadow` | The dark edges of bars, the sidebar and dialogs. |
| `text` | Normal text. |
| `muted` | Secondary text, such as descriptions. |
| `dim` | Quiet text, such as hints and disabled controls. |
| `log text` | Text in the log and Reader. |
| `accent` | The Load button, ticks, the selected page and links. |
| `accent text` | Text on the accent colour. |
| `accent selected` | The selected row. |
| `control` | Buttons and menus. |
| `control hover` | Buttons and menus under the mouse. |
| `fault` | Errors and their markers. |
| `fault background` | Behind error messages. |
| `fault text` | Text on the fault colour. |
| `caution` | Warnings (what doesn't block Load) and their markers. |
| `caution background` | Behind a selected warning. |
| `caution text` | Text on the caution colour. |

A skin that leaves out `caution background` or `caution text` gets them mixed for its own background, as Match my Bitwig theme does (Bitwig's themes have no warning yellow, so it uses Patchbay's `caution`).

The window's title bar follows the look: dark for a dark background, light for a light one.

## Match my Bitwig theme

Patchbay reads the theme Framework: Themes has chosen and takes its greys for the surfaces, its accent for the accent and its warning colour for problems. The other colours are mixed from those. When the theme's text colour doesn't read well on its background, Patchbay uses its own text colour, or dark text if that doesn't read either.
