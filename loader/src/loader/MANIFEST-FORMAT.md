# Patchbay manifest v2

Manifest v2 is the format for mods. Patchbay also accepts v3, which is v2 with a few additions ([MANIFEST-V3.md](MANIFEST-V3.md)). Version 1 manifests aren't supported.

Patchbay refuses a mod whose code or manifest targets reference Bitwig's licensing or activation code (`LICENSING_CODE`, a blocking error; `LICENSING_CODE_REFUSED` from the preparer). No setting turns this off.

## Core rule

A mod declares mod-local target IDs plus the concrete Bitwig JVM targets it was built against. Patchbay translates those source physical identities to the active supported Bitwig build when compatibility data is available.

A target ID is the mod's own name for a target, chosen for readability; Patchbay treats it as an ordinary mod-local ID with no meaning across mods, and the physical `built_against` declaration remains the runtime contract.

A mod may also own package-local resources/data. Resources remain outside Bitwig's installed files and are exposed to helper code through Patchbay's generated mod bindings.

## Stable IDs

`mod.id`, hook IDs, target IDs, resource IDs, and trace IDs must match:

```text
^[A-Za-z][A-Za-z0-9_.-]*$
```

These IDs are machine-facing and should remain stable when display names change.

## Top-level sections

Required:

- `manifest_version`: must be `2`.
- `mod`: `id`, `name`, `version`, `author`, `description`.
- `built_against`: `bitwig_version`, `platform`, `architecture`.
- `targets`: local Bitwig target declarations.
- `hooks`: transform declarations. May be empty when the mod has `trace_targets`, `registrations` or a `helper` (below).

Conditionally required:

- `helper`: `{"jar": "<path>", "class": "<class>"}`. Required when `hooks` is non-empty; `class` is the class holding every hook method. A mod with a `helper` and no hooks, trace targets or registrations is a **library**: an API other mods call, such as a framework that needs no hook of its own. `class` is then optional. A library's jar is merged and translated like hook code, so it can use Bitwig's classes, and mods that require it call it directly.

A mod with none of `hooks`, `trace_targets`, `registrations` or `helper` is refused.

- `registrations`: each `{"id", "consumer", "descriptor", "jar"}`, `jar` optional. `descriptor` and `jar` are files inside the mod folder. `jar` is the code the consumer framework runs, merged and translated as the mod's one code jar; a registration without it hands the framework only its descriptor (a mod with no Java: no `helper`, empty `hooks` and `targets`).
- `registration_keys` (for a framework, loader 0.36.0-dev.26 or later): `[{"member": "<name>", "name": "<what one is called>"}]`. In every registration whose `consumer` is this framework, the keys of the JSON object at the descriptor's top-level `member` are names only one mod may register. Two ticked mods registering one name are a blocking error before launch (`REGISTRATION_CLASH`, naming both mods), and the preparer refuses them too. Patchbay reads only those names; what they mean stays the framework's. Example: `{"member": "panel_items", "name": "panel item kind"}` for Framework: Nitro Devices.

Optional:

- `resources`: mod-owned files/directories.
- `bml_tools`: tools in Patchbay's window that edit one of the mod's resources. `"device-folders": { "resource": "<resource ID>", "key": "<top-level key>" }` gives **Settings › Device folders** in Patchbay a list of folders to keep under that key of the JSON resource; everything else in the file is left as it is. With `"paths": "portable"` added (for a mod that reads the list through `bml.api.Paths`, loader 0.37.0-dev.47 or later), a folder inside Patchbay's settings, components or install folder is saved relative to it (`${settings}/...`), and every entry is written that way at each save; without it, folders are saved absolute. Mark the resource `"persistence": "created"` (or `"preserve"`, with a starting file), so the list survives updates and a change to it needs no new preparation. While the mod is ticked, each listed folder that is missing, not responding within 2 seconds or not readable is an error on Patchbay's Errors page, and Load refuses until the folder is back or removed from the list.
- `trace_targets`: diagnostic targets.
- `opens`: non-public Bitwig classes and members the helper uses directly.
- `fields`: instance fields Patchbay adds to Bitwig classes.
- `version_specific` (loader 0.36.0-dev.30 or later): what the helper uses only on some Bitwig versions, written by the mod kit from `@ForVersions` (see "For some Bitwig versions only" below). `"opens": {"<target ID>": <range>}` names `opens` entries needed only on those versions; each is also listed in `opens`, so an older loader opens it everywhere. `"classes": {"<helper class>": <range>}` names the helper classes used only on those versions, for tools that read the mod's `uses.tsv`.
- `loader` (read by loader 0.37.0-dev.1 or later): `{"min_version": "<semver>"}`, the oldest Patchbay the mod runs on. An older Patchbay that reads it refuses the mod in words (`LOADER_TOO_OLD`: `Needs Patchbay 0.37.0 or later; this is Patchbay 0.36.0.`, a blocking error) and reads nothing else of its manifest. `build_mod.py` writes it into every release, from the features the mod uses. Loaders before 0.37.0-dev.1 ignore it; for them, see `requires` and `patchbay`.
- `common` (loader 0.37.0-dev.1 or later): `{"jar": "common.jar"}`, code that names no Bitwig class, shared by the main part and every part (see "Parts built against other Bitwig versions" below).
- `parts` (loader 0.37.0-dev.1 or later): the mod's parts built against other Bitwig builds (below).
- `requires`: other mods this mod needs, each `{ "id": "<mod-id>", "min_version": "<semver>" }` (`min_version` optional). The ID `patchbay` is reserved: an entry for it is Patchbay itself, a minimum loader version as `loader` is (loader 0.37.0-dev.1 or later reads the newer of the two). Older loaders find no mod by that ID and refuse the mod in words (`Needs patchbay 0.37.0-dev.1 or later, which isn't installed.`), so `build_mod.py` adds it to a mod that needs 0.37.0-dev.1 or later (parts, `common`, a pre-release version in a range): such a mod must not load on a loader that would leave its parts out. No mod may have the ID `patchbay`. Together with every registration's `consumer` these are the mod's prerequisites: one not installed, older than `min_version`, with blocking issues of its own or turned off while the mod is turned on is an error of the mod, and preparation refuses until it is fixed; one not available on this Bitwig version makes the mod not available either (an error too while the mod is turned on).

A package with no hooks, trace targets, registrations or `helper` is invalid.

## Source build

Example:

```json
"built_against": {
  "bitwig_version": "6.1.3",
  "platform": "windows",
  "architecture": "x64"
}
```

Every physical Bitwig target declared by the mod is interpreted in this source-build context.

## Physical target forms

Use JVM internal class names (`com/example/Foo`) for packaged classes. Patchbay also accepts dotted class names and normalizes them internally.

```json
"targets": {
  "panel_class": {
    "kind": "class",
    "class": "abc"
  },

  "pointer_dispatch": {
    "kind": "method",
    "owner": "abc",
    "name": "xyz",
    "descriptor": "(Ljava/lang/Object;)V"
  },

  "selection_field": {
    "kind": "field",
    "owner": "abc",
    "name": "f1",
    "descriptor": "Ldef;"
  }
}
```

A physical Bitwig dependency should normally be declared once and referenced elsewhere by its local target ID.

## Target resolution

For every declared target Patchbay records one of these successful states:

- `EXACT`: the active Bitwig build equals `built_against`; the source physical target is used directly.
- `MAPPED`: Patchbay found the equivalent physical target for the active supported build.

If a cross-build equivalent is unknown, the target is `UNMAPPED`. A mod that needs it (for a hook, an `opens` entry or a field) isn't available on that Bitwig version, and preparation refuses it while it is enabled; `docs/maps.md`, "When a name doesn't translate", has every case. A target that only hooks for other Bitwig versions use is `SKIPPED_FOR_VERSION`.

Same-build use does not require the target to exist in Patchbay compatibility data. This lets a third-party author target the exact Bitwig build they developed against without depending on Patchbay's private reverse-engineering catalogue.

Debug preparation writes:

```text
loader/mod-runtime/target-resolution.tsv
```

## Unified mod bindings

Patchbay writes targets and resources to:

```text
loader/mod-runtime/mod-bindings.properties
```

and exposes its path to helper code through:

```text
BML_MOD_CONFIG
```

Bindings are namespaced by mod ID and local ID.

Every enabled mod also gets its display name from `mod.name`, so frameworks can show or order contributions by name without repeating it in code:

```text
mod.example-mod.name=Example Mod
```

Target example:

```text
mod.example-mod.target.selection_field.kind=field
mod.example-mod.target.selection_field.owner=abc
mod.example-mod.target.selection_field.name=f1
mod.example-mod.target.selection_field.descriptor=Ldef;
mod.example-mod.target.selection_field.status=MAPPED
```

Resource example:

```text
mod.example-mod.resource.menu_icon.kind=file
mod.example-mod.resource.menu_icon.path=C:/.../mods/example-mod/resources/icons/action.svg
mod.example-mod.resource.menu_icon.uri=file:///C:/.../mods/example-mod/resources/icons/action.svg
mod.example-mod.resource.menu_icon.persistence=replaceable
mod.example-mod.resource.menu_icon.media_type=image/svg+xml
```

## Mod-owned resources

A Manifest v2 resource is a **mod-owned package-local file or directory whose validated runtime location Patchbay exposes through `BML_MOD_CONFIG`**.

Resources may contain:

- immutable/distribution assets such as icons, images, SVGs, themes and templates; or
- mod-managed mutable data such as portable configuration and persistent state.

Patchbay validates ownership/location and lifecycle metadata but does not interpret the resource's feature semantics.

Example:

```json
"resources": {
  "menu_icon": {
    "kind": "file",
    "path": "resources/icons/action.svg",
    "media_type": "image/svg+xml"
  },

  "alias_config_directory": {
    "kind": "directory",
    "path": "resources/config",
    "persistence": "preserve"
  }
}
```

Supported kinds:

```text
file        a file of the mod's own
directory   a folder of the mod's own
bitwig      one of Bitwig's own files, referenced by its path in the installed Bitwig's resources folder
```

`kind` describes where the resource is and its filesystem shape only. It does not mean icon/theme/config/state/etc.

A `bitwig` resource lets a mod use one of Bitwig's files (an icon, for example) without copying it into the mod: Bitwig's files are Bitwig's, and mods never ship them. Its `path` is relative to the `resources` folder of the Bitwig installation (`icons/action/insert_silence.svg` is `<Bitwig>/resources/icons/action/insert_silence.svg`); it must exist as a file in the installed Bitwig when the mod is prepared, or preparation fails, like a missing file of the mod's own. It has no `persistence`. Loader 0.34.0-dev.7 or later.

```json
"resources": {
  "paste_icon": { "kind": "bitwig", "path": "icons/action/insert_silence.svg" },
  "own_icon":   { "kind": "file",   "path": "resources/icons/my-action.svg", "media_type": "image/svg+xml" }
}
```

Optional lifecycle property:

```text
persistence: replaceable | preserve | created
```

If omitted, Patchbay uses:

```text
replaceable
```

Semantics:

- `replaceable`: distribution/package material that future install/update/cleanup operations may replace or regenerate as part of the mod package.
- `preserve`: the resource holds user or mod-created state. It lives in the mod's data folder, `mods/<mod-id>/<last part of the declared path>` in Patchbay's per-user settings folder (`docs/sdk/mods.md`), not in the mod's folder. The declared path says what the mod ships to start it from: each time the mod is prepared, Patchbay copies across each file it hasn't copied before and never overwrites one that is there. `seeded-files.txt` in the data folder records them, so a shipped file in a `directory` resource that the user deleted stays deleted. A `file` resource that is deleted comes back from what the mod ships. The contents are not part of what decides whether a mod needs preparing again. Two `preserve` resources of a mod can't end in the same name, and one can't be called `settings.properties` (the mod's settings, `Bml.mod(id).settings()`) or `seeded-files.txt`.
- `created` (loader 0.36.0-dev.11 or later): a file or folder the mod writes itself in its data folder, with nothing shipped to start it from. Its `path` is the plain name it has there (`"config.json"`, no folders). A `file` may not exist until the mod, or a Patchbay tool such as Device Folders, writes it, so the mod treats a missing file as empty; a `directory` is made, empty, when the mod is prepared. Patchbay never copies, replaces or deletes it. It shares the data folder's names with `preserve` resources: no two can end in the same name, and none can be called `settings.properties` or `seeded-files.txt`. `bitwig` resources have no `created`.

`persistence` describes Patchbay lifecycle semantics, not whether the filesystem object is technically writable.

`media_type` remains optional metadata.

Resource paths:

- must be package-relative (for `bitwig`: relative to Bitwig's resources folder);
- must exist in the mod's folder when the mod is prepared (a `preserve` resource too: it is what the data folder starts from), except a `created` one, which is never in the mod's folder;
- must remain below the mod directory (for `bitwig`: below Bitwig's resources folder) after normalization;
- must match the declared file/directory kind;
- must not traverse filesystem reparse points/symlinks.

For a configuration file that doesn't exist until the mod or a tool writes it, declare it `persistence: created`; ship a `preserve` file only when there is a real starting content.

Patchbay writes:

```text
loader/mod-runtime/resource-resolution.tsv
```

and exports, for each mod, `mod.<mod-id>.data.path` (its data folder), and for each resource:

```text
mod.<mod-id>.resource.<resource-id>.kind
mod.<mod-id>.resource.<resource-id>.path
mod.<mod-id>.resource.<resource-id>.uri
mod.<mod-id>.resource.<resource-id>.persistence
```

plus `media_type` when declared, and for a `bitwig` resource `bitwig_path` (its declared path inside Bitwig's resources folder; `path` is the file in the installed Bitwig).

Mods read these through `bml.api.Bml`: `Bml.mod(id).resource(resourceId)` (the path) and `bitwigResource(resourceId)` (the declared Bitwig path, or `null` for the mod's own files). For a `preserve` or `created` resource, `path` is the place in the data folder. `Bml.componentsFolder()` is the components folder (`loader.components.path`, `MANIFEST-V3.md`).

Resources do **not** mean "replace this Bitwig resource". A theme's overlays (Framework: Themes) do that.

## Hooks

Supported transforms:

- `INSERT_BEFORE_FINAL_RETURN`
- `INSERT_AT_ENTRY`
- `WRAP_OBJECT_RETURN`
- `REPLACE_INVOKE`
- `ADD_METHOD`

Normal hook `target` values reference a local `kind: method` target.

### Exceptions a hook throws on purpose: `throwing`

Every hook call goes through a guard in the patched class that catches what the hook throws, logs it once (repeats counted) and does what Bitwig does without the hook: return, return the value Bitwig was returning (`WRAP_OBJECT_RETURN`), or make Bitwig's original call (`REPLACE_INVOKE`). Where there is nothing to fall back to (`ADD_METHOD` with `CALL_STATIC_ONLY`, a `REPLACE_INVOKE` the guard can't replay, such as `INVOKESPECIAL`) the exception is logged and thrown on.

`"throwing"` (loader 0.37.0-dev.2 or later) lists exceptions the hook throws on purpose, to stop what Bitwig is doing:

```json
"throwing": ["java.io.IOException"]
```

- Valid on `INSERT_AT_ENTRY`, `REPLACE_INVOKE` and `ADD_METHOD` with `CALL_STATIC_ONLY`, which run before Bitwig does the work; preparation stops for any other hook that has it.
- Each entry is a class name (dotted or internal). A Bitwig class is translated to the running build like the bridge descriptor's classes.
- An exception that is an instance of a listed type is logged once ("stopped Bitwig with ...") and thrown on to Bitwig's code; a `REPLACE_INVOKE` hook doesn't replay the call then. Anything else is caught as usual. The types are fixed when Bitwig is prepared: no cost per call.
- The first caught exception of an `INSERT_AT_ENTRY` or `REPLACE_INVOKE` hook without `throwing` logs a hint to declare it.
- List only types the callers of the hooked method catch: an exception no caller expects can crash Bitwig (`docs/sdk/writing.md`, Stopping Bitwig from a hook).

### Final return or every return

`INSERT_BEFORE_FINAL_RETURN` and `WRAP_OBJECT_RETURN` act on the target method's final return: the last instruction of its bytecode, which must be `RETURN` (for `INSERT_BEFORE_FINAL_RETURN`, a `void` method) or `ARETURN` (for `WRAP_OBJECT_RETURN`, a method that returns an object or an array, such as `double[]`; loader 0.36.0-dev.30 or later for arrays). The bridge takes and returns the method's return type. Any other return instruction in the method (an early return from a branch, a `switch` case) is left as it is, so the method leaves there without the bridge. For example, a getter that returns a cached value early and builds a new one at the end is wrapped only when it builds.

`"returns": "all"` on one of these two hooks runs the bridge at every return instead:

```json
{
  "id": "button-label",
  "target": "button_label",
  "transform": "WRAP_OBJECT_RETURN",
  "returns": "all",
  "bridge": { "method": "label", "descriptor": "(Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/String;", "args": ["this"] }
}
```

- `"returns"` is `"final"` (the same as leaving it out) or `"all"`, and is valid only on `INSERT_BEFORE_FINAL_RETURN` and `WRAP_OBJECT_RETURN`.
- With `"all"`, the method's body moves unchanged into a new private synthetic method of the same class and descriptor, `bml$returns$<name>` (with `$2`, `$3`, ... when that name is taken), and the method itself calls it with `this` and its parameters, then runs the bridge, then returns. Every return of the body, of whatever count, ends there. Stack traces through the method show both methods.
- The bridge's `this` and `argN` are then the object and the parameters the method was called with, even when the body assigns a parameter before it returns. Each `argN` must be the slot of an object or array parameter; other locals of the body don't exist where the bridge runs, and preparation stops if one is named.
- A constructor (`<init>`) or static initializer (`<clinit>`) can't take `"all"`.
- On a class, `"all"` hooks are applied after its other hooks, so the others patch the body where they expect it. Several `"all"` hooks on one method each move the method as they find it: the first applied runs first.

### For some Bitwig versions only

`"bitwig_versions"` on a hook (loader 0.36.0-dev.30 or later) applies it only on those Bitwig versions:

```json
{
  "id": "tuner-shader-colours",
  "target": "shader_source",
  "transform": "WRAP_OBJECT_RETURN",
  "bitwig_versions": { "from": "6.1" },
  "bridge": { "method": "tunerShader", "descriptor": "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "args": ["arg0"] }
}
```

- `from` is the first version it applies to; `before` is the first it no longer applies to. Either may be left out, not both. A version like `6.1` means 6.1.0, and versions compare number by number (6.0.11 is before 6.1). The range must include at least one version.
- Pre-releases (loader 0.37.0-dev.1 or later): a version may carry a label, `-a<n>` (alpha), `-b<n>` (beta) or `-rc<n>` (release candidate): `6.2-b1` is Bitwig 6.2 Beta 1, which Bitwig itself calls "6.2 Beta 1". The order is 6.1.10 < 6.2-a1 < 6.2-b1 < 6.2-b2 < 6.2-rc1 < 6.2. A bound without a label includes its pre-releases: `"from": "6.2"` includes 6.2 Beta 1, and `"before": "6.2"` leaves it out. A bound with a label is that pre-release exactly: `"from": "6.2-rc1"` starts at the first release candidate. The same rule holds for `@ForVersions`, `Bml.forVersions`, parts' ranges and map packs' builds.
- On a version outside the range the hook is left out and the rest of the mod loads. Preparation prints `HOOK_SKIPPED_FOR_VERSION <mod>::<hook>: for Bitwig from 6.1, not 6.0` and writes the same to the transform report. Targets and `uses.tsv` rows only that hook uses don't need to translate there.
- On a version inside the range the hook is like any other: if it can't be translated, the mod isn't available on that version.
- Two hooks with ranges that don't overlap can be alternatives for the same place, one for older Bitwig versions and one for newer.
- An older loader ignores `bitwig_versions` and applies every hook, so on a version where such a hook can't be translated the mod isn't available there, as before.

The helper can ask too: `bml.api.Bml.bitwigVersion()` is the installed version, and `Bml.forVersions(from, before)` whether it is in a range.

### Parts built against other Bitwig versions

When Bitwig changes a method a mod hooks (its types change, or it is split or merged), the map pack can't translate the hook: translation renames, it doesn't adapt. The mod can then carry a **part** (loader 0.37.0-dev.1 or later): the code for that change, written and compiled against the Bitwig build it is for, loaded only on the versions it names. The rest of the mod stays as it is, written against its own `built_against`.

```json
{
  "manifest_version": 2,
  "mod": { "id": "pitch-expression-pointer", "...": "..." },
  "built_against": { "bitwig_version": "6.1.4", "platform": "windows", "architecture": "x64" },
  "helper": { "jar": "helper.jar", "class": "patchbay.mods.pitch_expression_pointer.PitchExpressionPointer" },
  "targets": { "...": "..." },
  "hooks": [ { "id": "selected-expression", "bitwig_versions": { "before": "6.2" }, "...": "..." } ],
  "common": { "jar": "common.jar" },
  "parts": [
    {
      "id": "bitwig-6.2",
      "bitwig_versions": { "from": "6.2" },
      "built_against": { "bitwig_version": "6.2-b1", "platform": "windows", "architecture": "x64" },
      "helper": { "jar": "parts/bitwig-6.2/helper.jar", "class": "patchbay.mods.pitch_expression_pointer.v62.Hooks62" },
      "targets": { "...": "..." },
      "hooks": [ { "id": "selected-expression-62", "...": "..." } ]
    }
  ],
  "loader": { "min_version": "0.37.0-dev.1" },
  "requires": [ { "id": "patchbay", "min_version": "0.37.0-dev.1" } ]
}
```

- **The main part** is the top level, as in every mod. It may have its own `bitwig_versions` (a top-level range); without one it is for every version. When the mod has parts and the main part has no hooks, registrations or helper, it is left out.
- **A part** has an `id` (`[a-z0-9][a-z0-9.-]*`, up to 40 characters, unique in the mod; `bitwig-6.2` by convention), a required `bitwig_versions` range and a required `built_against`, which must be inside that range. It may have `helper`, `targets`, `hooks`, `fields`, `opens`, `version_specific`, `registrations` and `provides`, each as at the top level, and `uses` (default `parts/<id>/uses.tsv`). `mod`, `resources`, `requires` and the rest belong to the mod and stay at the top level.
- **Which parts load:** every part (the main part included) whose range includes the installed Bitwig version, each translated from its own `built_against` by its own remap in the map pack, or used as written when it was built against the installed build. Parts' ranges may overlap: the main part usually covers every version, and a part adds or replaces a few hooks from a version on, while the main part marks its own versions of those hooks `"before"` that version. A part whose range leaves the installed version out prints `PART_SKIPPED_FOR_VERSION <mod>#<part>: for Bitwig from 6.2, not 6.1.10`.
- **Not available:** a loaded part that can't be translated makes the whole mod unavailable on that version, the reason naming it (`its 6.2 part is made for Bitwig 6.2-b1, and ...`). A mod whose parts all leave the installed version out isn't available there: `it has no part for Bitwig 6.1.10`.
- **IDs:** hook and target IDs are unique across the mod, parts included. `build_mod.py` renames a part's generated target ID that another part already uses to `<part id>.<target id>`.
- **`common`:** `common.jar` holds what the parts share: state (a flag one part's hook sets and another reads), interfaces, logic. It must name no Bitwig class or member, so it loads on every version; `build_mod.py` compiles it against `patchbay-api.jar` alone and refuses Bitwig names in it. It is merged with the parts' jars into the one class path, so every part calls it directly. Parts don't see each other: they meet only through `common`.
- **`provides`:** `{"<interface>": "<class>"}` on a part: the part's class implementing an interface from `common`. `bml.api.Bml.part(<interface>.class)` returns an instance from whichever loaded part provides it (an error when none or more than one does), so code in the main part or `common` can call version-specific code without naming it. Preparation writes `part.provides.<interface>=<class>` and `mod.<mod id>.part.<part id>=loaded` to the mod bindings.
- **Files:** each part's files live under `parts/<id>/` in the mod folder: `helper.jar` and `uses.tsv`; `common.jar` at the top. `SHA256SUMS.txt` covers them. The source ships too: `common/` and `parts/<id>/src/` beside `src/`.
- **Older loaders:** a loader before 0.37.0-dev.1 would load the main part alone, without `common.jar`, so a mod with parts carries `requires` `patchbay` (above), which those loaders refuse in words.

### Composable `INSERT_AT_ENTRY`

Multiple active `INSERT_AT_ENTRY` hooks may target the same physical Bitwig method.

If no ordering constraints are declared, Patchbay gives them a deterministic execution order:

```text
mod.id lexical order
then hook.id lexical order
```

This is deliberately independent of mod installation/filesystem enumeration order.

A hook may declare optional relative ordering:

```json
"ordering": {
  "after": [
    { "mod": "other-mod", "hook": "capture-context" }
  ],
  "before": [
    { "mod": "third-mod", "hook": "observe-state" }
  ]
}
```

Rules:

- `ordering` is currently valid only for `INSERT_AT_ENTRY`.
- A referenced hook that is not active is ignored.
- If a referenced hook is active, it must also be `INSERT_AT_ENTRY` on the same resolved physical method.
- Cyclic constraints fail closed before launch.
- Unconstrained hooks are tie-broken deterministically by mod ID and hook ID.

Patchbay resolves an execution order first and then applies the entry patches in the reverse patching order required by the current prepend-style typed-local patcher. `composition-report.tsv` records both the patch/application sequence and the resulting entry execution order.

A mod author should declare ordering only when feature semantics actually require it. Independent entry hooks need no ordering metadata.

### REPLACE_INVOKE

For a Bitwig call, `match.target` should reference a local method target so Patchbay can translate it:

```json
"match": {
  "opcode": "INVOKEVIRTUAL",
  "target": "native_gate",
  "occurrence": 1
}
```

`occurrence` picks one of the target method's matching calls, counting from 1 (the default is 1). Within a mod, it counts the calls left after that mod's earlier hooks on the same call, in manifest order: `occurrence: 1` twice means the first two calls. Other mods' hooks don't change the count, so each mod numbers against Bitwig's original method. Hooks whose `bitwig_versions` don't overlap are alternatives and don't count against each other.

Two mods can reach the same call. Patchbay chains their bridges, in application order, when all of these hold: the call is `INVOKESTATIC`; its return type is a reference type and is also its last parameter's type; each bridge returns exactly that type and takes the call's arguments, each the same type or `java.lang.Object` for a reference; and the hooks are adjacent in the class's application order. Otherwise preparation stops and names both hooks and the method. An occurrence beyond the method's matching calls also stops preparation.

A raw `owner` / `name` / `descriptor` match remains available for deliberately fixed non-Bitwig JVM calls such as JDK methods.

Raw Bitwig matches should not be used because Patchbay cannot translate them.

### ADD_METHOD

`ADD_METHOD` requires an explicit class target for the receiving class and a separate method target for the inherited/existing method identity:

```json
{
  "id": "local-override",
  "target": "panel_class",
  "transform": "ADD_METHOD",

  "method": {
    "from_target": "inherited_paint"
  },

  "body": {
    "template": "CALL_SUPER_THEN_STATIC"
  },

  "bridge": {
    "method": "afterPaint",
    "descriptor": "(Ljava/lang/Object;)V",
    "args": ["this"]
  }
}
```

Supported body templates:

```text
CALL_SUPER_THEN_STATIC
CALL_STATIC_THEN_SUPER
CALL_STATIC_ONLY
```

An optional `method.descriptor` is an assertion and must match the descriptor resolved from `method.from_target`.

## Bridge arguments

Bridge args currently use:

```text
this
arg0
arg1
arg2
...
```

`argN` is a raw JVM local slot. Patchbay's typed-local entry path derives the correct load opcode from the target descriptor and fails on incompatible bridge types.

Do not assume all parameters are object references or occupy one JVM local slot.

For a hook with `"returns": "all"`, `argN` must be a parameter's slot (see Final return or every return).

## Opens

A helper that uses a non-public Bitwig class, field or method directly (not by reflection) lists it in `opens`, by local target ID:

```json
"targets": {
  "listener": { "kind": "class", "class": "cNI" },
  "listener.panel": { "kind": "field", "owner": "cNI", "name": "vhT", "descriptor": "LcNF;" }
},
"opens": ["listener", "listener.panel"]
```

Patchbay translates each target like any other and makes it public in the prepared runtime. Only access flags change; Bitwig's code is not touched. A field or method target names the class that declares it.

A non-public instance method is refused, and preparation fails, when making it public would change which method Bitwig calls: when a supertype declares the same name and descriptor, or a subclass does (for a package-private method, only classes outside its package count). Reach such a method by reflection instead.

The Patchbay mod kit writes `opens` automatically (`modkit/README.md`).

## Fields

`fields` adds instance fields to Bitwig classes:

```json
"targets": {
  "renderer": { "kind": "class", "class": "btY" },
  "colour": { "kind": "class", "class": "VJL" }
},
"fields": [
  { "id": "context", "owner": "renderer", "name": "my_mod$context", "descriptor": "Ljava/lang/Object;" },
  { "id": "last-colour", "owner": "renderer", "name": "my_mod$lastColour", "descriptor": "LVJL;" },
  { "id": "marked", "owner": "renderer", "name": "my_mod$marked", "descriptor": "Z" }
]
```

- `owner`: a local class target, translated like any other. The mod isn't available on a build its map can't translate it to.
- `name`: the mod's ID with every character but letters and digits as `_`, then `$`, then a name of letters, digits, `_` and `$`. It's the mod's own name, not a Bitwig one, so a map has no row for it and it stays the same on every build.
- `descriptor`: a primitive, a JDK class (`java/...`), a Bitwig class declared as a class target, or an array of those. A Bitwig class is translated through its target. A mod's own type is refused: use `Ljava/lang/Object;` and cast.

The field is public, transient and synthetic, and starts at zero or null. Helpers reach it through a `VarHandle`; a `getfield` in a helper is refused at build by the mod kit, and `mod_uses.py` reports it as missing.

Preparation refuses, and Load with it, when:

- the owner is an interface, record or enum, or is `Serializable` through any supertype;
- the owner, a supertype or a subclass already has a field of that name, whatever its type;
- two ticked mods declare that name on one class, or on a class and its supertype (it names both).

Fields are checked before any class is patched, so a refusal leaves no prepared class. They are added after the class's hooks and before its `opens`, and they don't affect either. A prepared class without declared fields is not touched by any of this.

## Trace targets

A Bitwig trace target should reference a local method target:

```json
{
  "id": "dispatch",
  "target": "pointer_dispatch"
}
```

A raw `class` / `method` / `descriptor` trace remains available for a mod's own helper classes or other deliberately fixed non-Bitwig classes.

A diagnostic target may opt into version-tolerant omission using `"optional": true`:

```json
{
  "id": "native-optional-debug",
  "target": "optional_debug_method",
  "optional": true
}
```

An optional trace that has no mapping on the installed build is omitted from `targets.tsv` and reported as `OPTIONAL_TRACE_UNMAPPED`; its declaration remains `UNMAPPED` in target-resolution diagnostics. Missing local declarations are still errors. Omitting `optional` (or setting it to `false`) preserves fail-closed behavior. This option **does not apply to hooks, invocation-match targets or helper bindings**.

A trace-only package is valid with:

```text
0 hooks
1+ trace_targets
```

## Helper JAR boundary

Helper JARs contain mod code, not Bitwig/vendor classes.

Patchbay rejects helper JAR entries that shadow classes present in `bitwig.jar`, and rejects helper-entry collisions between active mods.

Compile-time Bitwig stubs must not be packaged into `helper.jar`.

## Public compatibility data

The map packs hold only what translation needs: each source build's names and their counterparts in the target build. `docs/maps.md` describes the format. A mod built against the installed build (`EXACT`) is used as written, without the map's remaps.

---

## Optional `mod` metadata: area, homepage, documentation, tags

Four **optional** fields inside the `mod` object (v2, and v3 `package_type: mod`)
describe the mod to the window:

- `area`: the part of Bitwig the mod belongs to, 1 to 60 characters. The window
  groups mods by area (ignoring case), then by name. Without it the area is the
  `"Area: "` prefix of `mod.name`, else `Other`; frameworks use `Framework`. When
  the name starts with `"<area>: "`, the rest of the name is shown beside the
  muted area. An invalid value is a warning and is ignored.
- `homepage`: an `http://` or `https://` address of a web page about the mod. The
  window offers "Open on the Web" for it and asks before opening it. Another
  scheme is a warning and is ignored.
- `documentation` and `tags`, below.

```json
{
  "mod": {
    "id": "example",
    "name": "Example",
    "version": "1.0",
    "author": "Author",
    "description": "Example mod",
    "area": "Arranger",
    "homepage": "https://example.org/example-mod",
    "documentation": "readme",
    "tags": ["Editing", "Workflow"]
  },
  "resources": {
    "readme": { "kind": "file", "path": "README.md", "media_type": "text/markdown" }
  }
}
```

This is an **illustrative fragment**, not a full valid manifest. The
`mod.documentation` value is a resource ID referring to a declared package-local
Markdown `file`; `.md` or `media_type: text/markdown` is expected. Absence of a
documentation declaration is normal. An optional missing documentation file
is a non-blocking warning and is not bound to the helper;
unsafe resource paths remain blocking. The window shows the README's
headings, lists, quotes, code, links (it asks before opening one) and images: PNG,
JPEG or GIF, by a relative path inside the mod's folder. Nothing is loaded from
the network; any other image shows as its alt text. `mod.tags` is a list of simple nonblank labels (max 80 characters per
label), which the window's search finds, compared case-insensitively.

The schema for v2 is `loader/mod.schema.json`.
