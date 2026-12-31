# Themes, fonts and icons

> This document was initially drafted by an LLM (Claude).

**Themes**, **Fonts** and **Icons** in the sidebar list what Framework: Themes uses: themes (a theme's colours, in a `.bte` file), font sets and icon sets. Each has an **Installed** tab, for what is in Framework: Themes' theme folders, and an **Available** tab, for what your sources offer. The pages need Framework: Themes.

Patchbay installs, updates and removes them. It never chooses one: that stays in Bitwig, under **Settings › Appearance** (see the framework's README).

## Which page lists what

- **Themes**: a `.bte` file, or a folder with one `.bte` file.
- **Fonts**: a folder with a `fonts.properties`.
- **Icons**: a folder with an `overlays/` folder.

These are Framework: Themes' own rules; its README has the full layout of each. A theme with fonts or icons of its own is listed on Fonts or Icons as well, as Bitwig's Fonts and Icons options list it: its row there says the fonts or icons are a theme's.

## Installed

Everything in Framework: Themes' theme folders, sorted by name, with its description, version, author and where it came from: a source, a link, a file, or **Non-Patchbay Install** for one Patchbay didn't install (its detail bar shows where it is). The description and author come from its `mod.json`, or else from its source's `patchbay-themes.json`; a font set's author is the designer its fonts name. When two folders hold one of the same name, Framework: Themes uses the first; the others are marked **not used**.

- **Update** on a row, or **Update All**, installs the newer copy from its source.
- **Remove…** deletes one Patchbay installed. A Non-Patchbay Install is never changed.
- **Install from File…** and **Install from Link…**: see below.

A row's right-click menu (also Shift+F10) has the same actions as the bar below the list.

Patchbay installs into the components folder, Framework: Themes' first theme folder unless you removed it from the list. If you did, the page says so: add the components folder again under Bitwig's **Settings › Appearance › Theme folders** to use what Patchbay installs. Each goes in as `<name>.bte` or `<name>/`, and the settings folder's `themes/installed.json` records its source, release and the release files it came from. Something of yours with the same name is never replaced: rename or remove it first.

## Available

What your sources offer, with the same statuses as devices: **Not installed**, **Update**, **Installed**, **Installed from … · different copy** (you have one of that name from a link, a file or another source; **Replace** installs this one), **Non-Patchbay Install** (a copy Patchbay didn't install comes first), and **Needs …**.

## Checks

Everything is checked before it goes in, whether it comes from a source, a link or a file:

- A `.bte` file must hold only colours (`Name: #rgb`, `#rgba`, `#rrggbb` or `#rrggbbaa`), comments (`//`) and the `Gradient:` flag, with at least one colour. Anything else, with its line number, is refused.
- A font must be a TrueType or OpenType file (`.ttf`, `.otf`, or the first font of a `.ttc`) that can be read. A font without all of A–Z, a–z or 0–9 is installed with a warning: Bitwig draws what it lacks with its own font.
- A `fonts.properties` may name only Bitwig's font families (`Light`, `Regular`, `Medium`, `Semibold`, `Italic`, `Numbers`, `Code`) and their `.size`, and each font it names must be in the folder.
- An icon set's `overlays/` folder must hold files under `icons/` or `images/`.
- A folder with a `mod.json` must be a theme's (`component.parent` is `bte-theme-loader`).
- Anything that is none of these is refused, and so is a mod's ZIP.

Nothing in a theme runs: these are colours, fonts and pictures.

## Fonts from font files

A font family is often published as font files only (`Inter-Regular.ttf`, `Inter-Light.ttf` …). Patchbay makes a font set of them: it sorts the files into Bitwig's families by the weight in their names (Light, Regular, Medium, Semibold (else Bold), Italic; a monospaced font's regular goes to Numbers and Code), shows that, and lets you change any family or the set's name before installing. A family left at **Bitwig's own** keeps Bitwig's font. Patchbay writes the `fonts.properties` and copies a licence file it finds beside the fonts (`LICENSE`, `OFL.txt` …).

An update of such a set keeps the families you chose, by file name.

## Install from File and Install from Link

**Install from File…** takes, from this computer:

- a ZIP of themes, font sets or icon sets (several at once are fine);
- a `.bte` file;
- font files, several at once.

**Install from Link…** takes the address of the same: a ZIP, a `.bte` file or a font file, or its GitHub file page (`github.com/owner/repo/blob/…`). Whatever is in it is installed, on whichever page you started from: a ZIP with a theme and a font set installs both. Installed from a file or a link, they get no updates; installing one of the same name again replaces it.

## Publishing themes, fonts and icons as a source

They come from a source's releases, as mods and devices do; the repository's files are never read.

- Put on a release: `.bte` files, font files, or ZIPs of themes, font sets and icon sets laid out as Framework: Themes reads them (in folders or not). A ZIP with a mod's `mod.json` is a mod.
- Loose font files on one release are one font set, named after the family their names share. A licence file beside them (`LICENSE`, `OFL.txt` …) goes with it.
- The release's tag is the version. With version tags (`v1.2.0`, `1.2.0`), a later version is an update. A tag that isn't a version can be reused: a changed file (GitHub's checksum of it) is then the update.
- Your newest 100 releases are read; each theme, font set and icon set (by its name) is offered at the highest version.
- GitHub records a checksum for each uploaded file; Patchbay refuses a download that doesn't match it.

### patchbay-themes.json

Optional, as a file on the same release. It is keyed by the name Patchbay lists (or the file name), and adds what the files can't say:

```json
{
  "Dark Neon": {
    "description": "A dark theme with neon accents",
    "author": "Neon Studio",
    "preview": "dark-neon.png",
    "requires": [{ "id": "bte-theme-loader", "min_version": "0.18.0" }]
  },
  "fonts": {
    "name": "Clean Sans",
    "fonts": { "Numbers": "CleanMono-Regular.ttf" }
  }
}
```

- `description` and `author`: shown on Available. Once it is installed, its own `mod.json` comes first.
- `preview`: a picture, as a file name on the same release or an `https://` address, opened by **Preview**.
- `requires`: mods (by ID, with the lowest version) it needs; without them its status is **Needs …**.
- For the release's loose font files, the key `fonts`: `name` names the set, and `fonts` sets a family's file (the rest are sorted by name as above).
