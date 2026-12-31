# Patchbay Mod Kit

The mod kit lets a mod declare its hooks as Java annotations and call Bitwig in plain Java. It generates the mod's `mod.json` from the compiled classes. The manifest stays the contract: the loader reads only `mod.json`, and a hand-written manifest works just as well. The kit is optional.

It has two parts:

| Jar | What it is |
|---|---|
| `patchbay-api.jar` | The annotations (`bml.api.Hook`, `At`, `This`, `Arg`, `Return`, `AddField`, `ForVersions`) and the runtime classes `bml.api.Bml`, `bml.api.Settings` and `bml.api.Paths`. Mods compile against it and don't ship it: the annotations are removed from the shipped classes, and the loader (0.34.0-dev.5 or later) provides them at runtime. Its source is the loader's, `loader/src/loader/api/src`. |
| `patchbay-modkit.jar` | The build tool: `compile-jar` and `finish`, and `jar-diff` for porting a modified Bitwig jar. Needs JDK 25. |

## Building a mod with the kit

1. **Compile jar.** `java -jar patchbay-modkit.jar compile-jar <bitwig.jar> <out.jar>` writes the jar mods compile against. It is made from your own Bitwig install and is never shipped: method bodies are removed, every class and member is public, and Bitwig's classes that have no package are moved to the package `bitwig.obf`, because Java code in a named package can't refer to classes without one.
2. **Compile** the mod with `javac`, with the compile jar, Bitwig's `libs` jar and `patchbay-api.jar` on the classpath.
3. **Finish.** `java -jar patchbay-modkit.jar finish <classes dir> <hooks.json> <bitwig.jar> [<libs.jar> ...]` checks every `@Hook` against the real Bitwig jar, writes the hooks to `hooks.json`, and rewrites the classes in place: `bitwig.obf.X` becomes `X` again, and the kit's annotations are removed. Code and stack maps are left exactly as javac wrote them; the annotations' names stay behind as unused strings in the class's constant pool.
4. **Manifest.** Add the hooks to your `mod.json`. In the Patchbay repository, `tools/build_mod.py` does steps 1–4 for a mod whose `build.json` has `"kit": true` (see `README.md` in the Mods repository).

## Comparing a modified Bitwig jar

`java -jar patchbay-modkit.jar jar-diff <official bitwig.jar> <modified bitwig.jar>` lists every difference between a Bitwig jar someone has modified and the official jar of the same Bitwig version and platform, each sorted into what it becomes in a Patchbay mod. It reads both jars and writes nothing.

| Line | Meaning |
|---|---|
| `ADDED_CLASS <class>` | A class of the mod's helper jar (in a package of its own). |
| `ADDED_RESOURCE` / `CHANGED_RESOURCE` / `REMOVED_*` | A resource of the mod's own, or no Patchbay equivalent. |
| `CLASS <class>` | A changed class; the lines under it are its changes. |
| `OPEN <member>` | Access widened: nothing to port; `finish` opens what the helper uses. |
| `CHANGED_METHOD <method> -> ENTRY / BEFORE_RETURN / WRAP_RETURN / REPLACE_CALL` | The `@Hook` that replaces the edit: the annotation (suggested `id`, method with descriptor), the hook method's typed signature, and its imports, one per line. Parameters are the values the inserted code loaded where that can be read, else all of the method's. |
| `CHANGED_METHOD <method> -> INSERT_MID / REWRITE` | No single hook fits; the line says what to do and shows the removed and inserted instructions. |
| `ADDED_OVERRIDE <method>` | A new override of an inherited method: an `OVERRIDE_*` hook. |
| `ADDED_METHOD` | Move into the helper (a static method). |
| `ADDED_FIELD` | `@AddField`, or a weak-key identity map in the helper when the value can't reach its owner (`docs/sdk/writing.md`). |
| `CHANGED_SUPERCLASS` / `CHANGED_INTERFACES` / `FLAGS` | No Patchbay equivalent: candidates for a new hook type. |

Code is compared instruction by instruction, ignoring constant-pool order, line numbers and branch offsets that only moved, so one edit in a method shows as that edit. A method changed in several places shows as `REWRITE`. The last line counts each kind (`JAR_DIFF_DONE ...`); `JAR_DIFF_WARNING` means more than 1,000 classes differ, so the two jars are probably different versions or platforms.

## Calling Bitwig

Write plain Java against the compile jar:

```java
import bitwig.obf.cNF; // the Commander panel
import bitwig.obf.cNI; // the Commander's invoke listener

cNF commander = listener.vhT; // the panel this listener belongs to
commander.Mxk();              // select the next result
```

The shipped class refers to `cNI.vhT` exactly as a class compiled inside Bitwig would. The loader translates these names to the installed Bitwig version with the map pack.

`finish` lists every non-public Bitwig class or member the code uses, and every package-private Bitwig method a class of the mod overrides (`access` in `hooks.json`; the JVM lets only a class in Bitwig's own package override a package-private method, so without this the override is silently ignored); the generated manifest names them under `opens`, and the loader (0.34.0-dev.4 or later) makes them public when it prepares Bitwig. It refuses a non-public instance method whose name and descriptor also appear in a superclass or subclass, because making it public would change which method Bitwig calls; reach such a method by reflection.

The compile jar shows Bitwig's private methods as public, so javac can take one for a method your class inherits or implements and add a bridge method to your class that calls it. In Bitwig a private method takes part in no override, so `finish` removes such bridges (a bridge whose call goes to a Bitwig method of the same name that the real jar declares private; it prints `MODKIT_BRIDGE_REMOVED`) and doesn't open what only they used. The kit still can't let your class declare a method whose name matches a private method of a Bitwig superclass with another return type: javac sees a clash that Bitwig doesn't have. Give your method another name.

Bitwig names its obfuscated classes and members with short meaningless names, so give each one a short comment saying what it is.

## Fields

`@AddField` on a `static final VarHandle` adds an instance field to a Bitwig class:

```java
@AddField(target = cNI.class, name = "my_mod$count", type = int.class)
static final VarHandle COUNT = MethodHandles.privateLookupIn(cNI.class, MethodHandles.lookup()).findVarHandle(cNI.class, "my_mod$count", int.class);
```

`finish` checks it against the Bitwig jar and writes it to `fields` in `hooks.json`; the generated manifest has it under `fields`, and the annotation is removed from the shipped class. The name starts with the mod's ID, every character but letters and digits as `_`, then `$`. How to use it and what Patchbay refuses: `docs/sdk/writing.md`, "Adding a field to a Bitwig class". The loader (0.35.0-dev.14 or later) adds the field when it prepares Bitwig.

## Name, resources and logging

`bml.api.Bml` tells a running mod what Patchbay knows about it:

```java
private static final Bml.Mod MOD = Bml.mod("my-mod"); // the mod's mod.id

MOD.name();                    // its display name; Bml.mod("other-mod").name() for another enabled mod
MOD.resource("config");        // the Path of a resource declared in the manifest's resources
MOD.bitwigResource("icon");    // for a kind:bitwig resource, its declared path inside Bitwig's resources; else null
MOD.settings();                // the mod's settings in this Patchbay install (bml.api.Settings)
MOD.log("something happened"); // [my-mod] <time> <message> to standard error and the session's mod log
MOD.log("it failed", e);       // the same, with the stack trace
```

`Bml.mod(...)` and `log` never throw, so they are safe in static fields and error handlers. `name()` throws for a mod that isn't enabled, `resource(...)` for a resource the mod doesn't declare.

`MOD.settings()` (loader 0.35.0-dev.10 or later) reads and writes named values: `getBoolean`, `getInt`, `get` with a default, `putBoolean`, `putInt`, `put`, `remove`, `clear`. Reads are in memory, on any thread; changes reach `mods/<mod-id>/settings.properties` in Patchbay's settings folder a moment later and before Bitwig quits, and `flush()` writes at once. A mod keeps what it keeps here or in a `preserve` resource, never in Java Preferences or in its own folder: `docs/sdk/mods.md`, "What a mod keeps".

Other calls on `Bml`:

| Call | What it gives |
|---|---|
| `Bml.bitwigVersion()`, `Bml.forVersions(from, before)` | The installed Bitwig version, and whether it is in a range (For some Bitwig versions only, below). |
| `Bml.part(SomeInterface.class)` | The implementation a loaded part provides for an interface in `common/` (loader 0.37.0-dev.1 or later; `docs/sdk/writing.md`, a part). |
| `Bml.componentsFolder()` | Patchbay's components folder. |
| `Bml.registrations(consumer)` | For a framework: the registrations the enabled mods made with it, each with `modId()`, `id()` and `descriptor()`. |

`bml.api.Paths` (loader 0.37.0-dev.47 or later) keeps a saved path working after Patchbay's folders move: save it with `Paths.portable(path)` and read it with `Paths.resolve(saved)` (`docs/sdk/writing.md`, Saving a path).

## Hooks

A hook is a `public static` method in the mod's helper class, marked `@Hook`:

```java
@Hook(target = cNI.class, method = "eventOccurred", at = At.ENTRY)
public static void beforeInvoke(@This cNI listener) { ... }
```

- `target`: the Bitwig class to patch.
- `method`: the method's name. When the class has several methods with that name, add the JVM descriptor, e.g. `"vhT(LcNC;)V"`; the build lists the candidates.
- `id`: the hook's ID in the manifest. Default: the method name in kebab case (`beforeInvoke` → `before-invoke`).

| `at` | Runs | Hook parameters | Hook returns |
|---|---|---|---|
| `ENTRY` | before the method's first instruction | `@This` and/or `@Arg(n)` | `void` |
| `BEFORE_RETURN` | just before the method's final return; with `allReturns = true`, before every return | `@This` / `@Arg(n)`, objects only | `void` |
| `WRAP_RETURN` | on the value the method returns (an object or an array, such as `double[]`) at its final return; with `allReturns = true`, at every return | `@Return` first, then `@This` / `@Arg(n)`, objects only | the value to return instead (the method's type or `Object`) |
| `REPLACE_CALL` | instead of one call inside the method | the call's receiver (unless static), then its arguments; no annotations | what the call returns |
| `OVERRIDE_AFTER_SUPER` | a new override of an inherited method: Bitwig's method, then the hook | `@This` / `@Arg(n)` | `void` |
| `OVERRIDE_BEFORE_SUPER` | a new override: the hook, then Bitwig's method | `@This` / `@Arg(n)` | `void` |
| `OVERRIDE_INSTEAD` | a new override: only the hook | `@This` / `@Arg(n)` | exactly the overridden method's type |

`@Arg(n)` counts the target method's parameters from 0. A hook parameter's type must accept the value: the same type, a supertype, or `Object`.

The final return is the last return instruction in the method's bytecode. A method that returns early from a branch (a guard clause, a `switch` case) leaves there without running a `BEFORE_RETURN` or `WRAP_RETURN` hook. `allReturns = true` runs the hook at every return, for example when the value you wrap is returned from several branches:

```java
@Hook(target = abc.class, method = "label", at = At.WRAP_RETURN, allReturns = true)
public static String label(@Return String label, @This abc button) { ... }
```

With `allReturns`, `@This` and `@Arg(n)` are the object and the parameters the method was called with. It can't hook a constructor or static initializer. `javap -c` shows a method's returns: its `return` / `areturn` lines. The manifest gets `"returns": "all"` (`loader/MANIFEST-FORMAT.md`, Final return or every return).

`REPLACE_CALL` names the call with `callOwner` (the class in the call instruction), `call` (name, or name and descriptor) and `occurrence` (which matching call, counting from 1 in the method):

```java
@Hook(target = abc.class, method = "build", at = At.REPLACE_CALL,
      callOwner = def.class, call = "add", occurrence = 2)
public static ghi addOwnRow(def menu, String label) { ... }
```

`throwing` (loader 0.37.0-dev.2 or later) lists exceptions an `ENTRY`, `REPLACE_CALL` or `OVERRIDE_INSTEAD` hook throws on purpose to stop Bitwig. The loader catches every other exception a hook throws, so a throw that isn't declared stops nothing:

```java
@Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.ENTRY,
      throwing = IOException.class)
public static void refuse(@Arg(0) YBi source) throws IOException { ... }
```

`finish` refuses `throwing` on the other kinds (Bitwig has already done the work there) and on a type that isn't a JDK or Bitwig `Exception`. It prints `MODKIT_WARNING` for a hook that throws without declaring it: a `throws` clause, or a `throw new ...` outside a `try` in the hook. The manifest gets `"throwing"` and needs loader 0.37.0-dev.2. Name only exceptions that Bitwig's callers of the method catch (`docs/sdk/writing.md`, Stopping Bitwig from a hook).

## For some Bitwig versions only

`@ForVersions` on a hook applies it only on those Bitwig versions; on others it is left out and the rest of the mod loads (loader 0.36.0-dev.30 or later):

```java
@ForVersions(from = "6.1")
@Hook(target = SkslFileSystem.class, method = "getShaderSource", at = At.WRAP_RETURN)
public static String shader(@Return String source, @Arg(0) String name) { ... }
```

- `from` is the first version it applies to and `before` the first it no longer applies to; give one or both. `6.1` means 6.1.0, and versions compare number by number (6.0.11 is before 6.1).
- Use it for a hook on something only some versions have, such as a class that's new in 6.1. Build against a version that has it.
- Two hooks with ranges that don't overlap can be alternatives for the same place, one for older Bitwig and one for newer. `REPLACE_CALL` alternatives on the same call take the same `occurrence`; ranges that overlap without being the same are refused.
- `@ForVersions` on a class that isn't the helper class marks everything that class uses as needed only on those versions: its rows in `uses.tsv` and its `opens`. Call into such a class only from hooks (or code) for the same versions, for example a class that holds what a 6.1-only hook does. A `@Hook` inside it is refused: hooks stay in the helper class.
- In code, `Bml.bitwigVersion()` is the installed version and `Bml.forVersions("6.1", null)` whether it is in a range.

The manifest gets `"bitwig_versions"` on the hook, and `version_specific` for classes and `opens` (`loader/MANIFEST-FORMAT.md`, For some Bitwig versions only). An older loader applies every hook, so the mod isn't available where one can't be translated, as before.

## Limitations

- **One helper class:** all `@Hook` methods must be in the class named as the manifest's helper.
- **`REPLACE_CALL`:** each call can be replaced by one hook. Several calls of the same method in one target method each take their own hook, with its `occurrence` counted in the original method; the kit writes the manifest's occurrences as the loader counts them (after the mod's own earlier hooks' replacements). Other mods' hooks don't change the numbering.
- **`WRAP_RETURN` with `@This` or `@Arg`:** the loader reads them at the return, where Bitwig's stack map frames may no longer hold them (javac drops locals a method no longer uses), and the class then fails verification (`Bad local variable type`; offline prepare catches it). Take only `@Return` there, and note what you need with an `ENTRY` hook on the same method. With `allReturns = true` this doesn't apply: the hook runs where the method's object and parameters are always held.
- **Methods that differ only in return type** (240 of Bitwig 6.1.3's 289,266 methods) can't be called from Java source, which can't tell them apart.
