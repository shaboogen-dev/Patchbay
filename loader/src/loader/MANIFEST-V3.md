# Patchbay manifest v3

Manifest v3 is v2 ([MANIFEST-FORMAT.md](MANIFEST-FORMAT.md)) with a `package_type` and the optional `diagnostics` section below. Everything else in a v2 manifest means the same in v3. A mod that needs neither uses v2.

## A v3 mod

A v3 mod has `"manifest_version": 3` and `"package_type": "mod"`, and otherwise the same content as a v2 manifest (its `mod` object takes the same optional `area`, `homepage`, `documentation` and `tags`). It sits in `mods/<package>/mod.json` like any mod, and is ticked when it is first found, as a v2 mod is. `mod` is the only `package_type` a mod may have. The schema is `loader/mod-v3.schema.json`; v2's is `loader/mod.schema.json`.

## components/

Patchbay doesn't read `components/`. Whatever is in it (files, folders, a folder's own `mod.json`) is passed to the mods as it is: the folder's path is bound as `loader.components.path` in `mod-bindings.properties`, and a mod reads it with `bml.api.Bml.componentsFolder()`. Each mod decides what the content means, and offers any choice inside Bitwig. Nothing there is checked, listed in Errors, or blocks Load, and a change there needs no new preparation.

Patchbay ignores a manifest's `component_groups` and any `mod.json` inside `components/`; they aren't errors, and the schema doesn't list them. An old `selected-components.properties` file is deleted when found.

## Diagnostics outputs

A v3 mod may name files or folders it writes for diagnosis:

```json
"diagnostics": { "outputs": { "runtime": { "kind": "file", "path": "runtime.log" } } }
```

- `outputs` is the only key of `diagnostics`, and can't be empty. Each output has exactly `kind` (`file` or `directory`) and `path`.
- Outputs are destinations, not packaged resources: they needn't exist, and a missing one is no warning.
- Paths are relative, with `/` separators, at most 220 characters, with no `.` or `..` parts and no names Windows reserves. Two outputs can't have the same ID or path (ignoring case), and none can be inside a `file` output.

In a launch with Debug Mode on, each enabled mod, v2 or v3, gets these keys in `BML_MOD_CONFIG` (`loader/mod-runtime/mod-bindings.properties`), for its own folder in that launch's session:

- `mod.<mod-id>.diagnostics.enabled`, `.root.path` and `.root.uri`;
- `mod.<mod-id>.diagnostics.output.<output-id>.kind`, `.path` and `.uri`, for each declared output.

A period in an ID is written as `%2E` in these keys. Other launches leave the keys out, so a mod writes nothing then.
