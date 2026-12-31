# Building and checking a mod

A build turns the source folder ([mods.md](mods.md)) into the installable folder: `helper.jar`, the finished `mod.json`, the mod's `README.md`, the images it references and the files from `package/`. The offline check then runs Patchbay's preparation against a Bitwig install without starting Bitwig. A mod is ready to try in Bitwig when the check prints `PREPARE_OK`.

There are two ways to build:

- **Anywhere** (below): the mod kit's commands, run by hand. This works for a mod folder in any location.
- **Inside a Patchbay workspace**: for a mod kept in the `Mods` repository, `python BML/tools/build_mod.py <mod-id>` runs the same steps and writes `Mods/<mod-id>/releases/<mod-id>-<version>.zip` (see the end of this page).

## What you need

| What | Check |
|---|---|
| JDK 25.0.4.1 | `& 'C:\Program Files\Java\jdk-25.0.4.1\bin\javac.exe' -version` prints `javac 25.0.4.1`; on Linux and macOS, `<jdk>/bin/javac -version` |
| Bitwig Studio's `bitwig.jar` and `libs.jar` of the version the mod is built against, here 6.1.10 | `(Get-FileHash <bitwig.jar>).Hash` is `7095E738B5B6E7DCF15C160F271D1AD6A729C0F189318329AD7DF27C60FA4CB3` for Windows 6.1.10. Linux's and macOS's jars are other files with other names in them: use the jar of the platform in the mod's `built_against` |
| The mod kit: `patchbay-api.jar`, `patchbay-modkit.jar` (`bml-api.jar` and `bml-modkit.jar` beside them are the same jars, for build scripts that use those names) | in a Patchbay install from the tester release, `<install>\modkit\`; in a Patchbay workspace, `BML\modkit\out\` (`python BML\modkit\build.py` builds them) |
| Each framework the mod uses: its `helper.jar` | in a Patchbay install from the tester release, `<install>\mods\<framework-id>\helper.jar`; in a Patchbay workspace, inside its release ZIP, e.g. `BML\frameworks\action-menu-composition-framework\releases\action-menu-composition-framework-1.0.0.zip` |
| Python 3 | for the offline check and the version check |

## Build, step by step

On Linux and macOS, use the `sh` commands in [Build on Linux and macOS](#build-on-linux-and-macos) instead.

Run in PowerShell. Set these once per session; the `C:\work\...` paths are examples, so put your own folders there (`C:\bml` stands for your Patchbay workspace: the folder holding `BML\`) (every later command uses the variables, except the few paths marked as examples).

```powershell
$Jdk       = 'C:\Program Files\Java\jdk-25.0.4.1\bin'
$Kit       = 'C:\bml\BML\modkit\out'                               # patchbay-api.jar, patchbay-modkit.jar
$BitwigJar = 'C:\Program Files\Bitwig Studio\bin\bitwig.jar'        # Bitwig 6.1.10
$LibsJar   = 'C:\Program Files\Bitwig Studio\bin\libs.jar'
$Mod       = 'C:\work\example-device-name'                          # the mod's source folder
$Work      = 'C:\work\build\example-device-name'                    # scratch space for this build
$Out       = 'C:\work\out\example-device-name'                      # the installable folder; its name is the mod ID
```

In a Patchbay workspace, Bitwig 6.1.10's jars are also at `C:\bml\bitwig\jars\6.1.10\bitwig6110.jar` and `libs6110.jar`.

If you put the steps in a `.ps1` script, stop it when a tool fails: after each `javac`, `java` and `jar` command add `if ($LASTEXITCODE) { throw "step failed" }`.

**1. Start clean.**

```powershell
Remove-Item -Recurse -Force $Work, $Out -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$Work\classes", "$Work\deps", $Out | Out-Null
```

**2. Make the compile jar** (once per Bitwig version; reuse it for every mod):

```powershell
$Compile = 'C:\work\build\bitwig6110-compile.jar'   # anywhere outside $Work (step 1 deletes $Work)
if (-not (Test-Path $Compile)) { & "$Jdk\java.exe" -jar "$Kit\patchbay-modkit.jar" compile-jar $BitwigJar $Compile }
```

It prints `COMPILE_JAR_OK classes=31686 out=...` for Bitwig 6.1.10.

**3. Get the frameworks' jars.** For each framework in `build.json`'s `classpath_mods`, unpack its release ZIP; the jar is then at `$Work\deps\<framework-id>\helper.jar`:

```powershell
$FrameworkZips = @(
    'C:\bml\BML\frameworks\action-menu-composition-framework\releases\action-menu-composition-framework-1.0.0.zip'
    # one line per framework in classpath_mods
)
foreach ($zip in $FrameworkZips) { Expand-Archive $zip -DestinationPath "$Work\deps" }
$Deps = @(Get-ChildItem "$Work\deps\*\helper.jar" | ForEach-Object FullName)
```

The manual route doesn't read `build.json`: list the same frameworks and versions as its `classpath_mods` (`build.json` is what `tools/build_mod.py` and anyone rebuilding the mod read). A mod that uses no framework skips this step and sets `$Deps = @()`. Only the frameworks the code compiles against are needed here; a framework that only has to be present at runtime (a framework's own prerequisite, such as Framework: Settings next to Framework: Interface) is needed for the offline check, not for the build.

**4. Compile.**

```powershell
$Classpath = (@($Compile, $LibsJar, "$Kit\patchbay-api.jar") + $Deps) -join ';'
$Sources = @(Get-ChildItem "$Mod\src" -Recurse -Filter *.java | ForEach-Object FullName)
& "$Jdk\javac.exe" --release 21 -proc:none -encoding UTF-8 -implicit:none -sourcepath "$Mod\src" -cp $Classpath -d "$Work\classes" $Sources
```

No output means success.

**5. Finish.** Checks every `@Hook` against Bitwig's jar, writes the hooks and the non-public Bitwig members the code uses to `hooks.json`, and rewrites the classes in place (`bitwig.obf.X` back to `X`, the kit's annotations removed):

```powershell
& "$Jdk\java.exe" -jar "$Kit\patchbay-modkit.jar" finish "$Work\classes" "$Work\hooks.json" $BitwigJar $LibsJar @Deps
```

It prints `MODKIT_FINISH_OK hooks=<n> non_public=<n> classes_rewritten=<n>`: the number of `@Hook` methods, of non-public Bitwig classes and members the code uses, and of class files it rewrote (the classes it had to change; a mod without hooks usually still has some). On a problem it prints `MODKIT_ERROR ...` lines and exits with 1; fix the source and start again from step 1.

**6. Make `helper.jar`.** Non-Java files in `src/` go into the jar too:

```powershell
Get-ChildItem "$Mod\src" -Recurse -File | Where-Object Extension -ne '.java' | ForEach-Object {
    $dest = Join-Path "$Work\classes" $_.FullName.Substring("$Mod\src\".Length)
    New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
    Copy-Item $_.FullName $dest
}
& "$Jdk\jar.exe" --create --file "$Out\helper.jar" -C "$Work\classes" .
```

**7. Write the finished `mod.json`** into `$Out`, from the source `mod.json` and `$Work\hooks.json` (rules in the next section). Step 1 deletes `$Out`, so keep your finished `mod.json` somewhere else too (next to the source, as `mod.finished.json`, outside `package\`), and copy it back after a rebuild, once you have checked that `hooks.json` hasn't changed.

**8. Copy the README, its images and the package files** next to it (never put a `mod.json` in `package\`: it would replace the finished one):

```powershell
Copy-Item "$Mod\README.md" $Out
if (Test-Path "$Mod\images") { Copy-Item "$Mod\images" $Out -Recurse }
if (Test-Path "$Mod\package") { Copy-Item "$Mod\package\*" $Out -Recurse }
```

`$Out` is now the installable mod folder. For a release, also copy `src\` and `build.json` into it (Patchbay's mods always ship their source, so anyone can rebuild them), then ZIP it with the folder at the top:

```powershell
Copy-Item "$Mod\src" $Out -Recurse; Copy-Item "$Mod\build.json" $Out
Compress-Archive -Path $Out -DestinationPath 'C:\work\out\example-device-name-0.1.0.zip'
```

## Build on Linux and macOS

The same steps in `sh`. Set these once per session; the paths are examples. `BITWIG_BIN` is the folder holding `bitwig.jar` and `libs.jar`: `/opt/bitwig-studio/bin` on Linux, `/Applications/Bitwig Studio.app/Contents/Java` on macOS. Its `bitwig.jar` must be the build in the mod's `built_against`, for example 6.1.10 for Linux with `"platform": "linux"`. To build a mod written against Windows names, use Windows' jars.

```sh
JDK="$HOME/opt/jdk-25.0.4.1/bin"
KIT="$HOME/bml/BML/modkit/out"                  # patchbay-api.jar, patchbay-modkit.jar
BITWIG_BIN=/opt/bitwig-studio/bin
MOD="$HOME/work/example-device-name"            # the mod's source folder
WORK="$HOME/work/build/example-device-name"     # scratch space for this build
OUT="$HOME/work/out/example-device-name"        # the installable folder; its name is the mod ID
COMPILE="$HOME/work/build/bitwig6110-compile.jar"
```

Steps 1 to 6:

```sh
# 1. Start clean
rm -rf "$WORK" "$OUT"
mkdir -p "$WORK/classes" "$WORK/deps" "$OUT"

# 2. The compile jar, once per Bitwig version and platform
[ -f "$COMPILE" ] || "$JDK/java" -jar "$KIT/patchbay-modkit.jar" compile-jar "$BITWIG_BIN/bitwig.jar" "$COMPILE"

# 3. The frameworks' jars: one line per framework in classpath_mods
unzip -q "$HOME/bml/BML/frameworks/action-menu-composition-framework/releases/action-menu-composition-framework-1.0.0.zip" -d "$WORK/deps"

# 4. Compile. The classpath is joined with ":", not ";"
CP="$COMPILE:$BITWIG_BIN/libs.jar:$KIT/patchbay-api.jar"
for jar in "$WORK"/deps/*/helper.jar; do CP="$CP:$jar"; done
find "$MOD/src" -name '*.java' -exec "$JDK/javac" --release 21 -proc:none -encoding UTF-8 -implicit:none \
    -sourcepath "$MOD/src" -cp "$CP" -d "$WORK/classes" {} +

# 5. Finish. A mod that uses no framework leaves out the last argument
"$JDK/java" -jar "$KIT/patchbay-modkit.jar" finish "$WORK/classes" "$WORK/hooks.json" \
    "$BITWIG_BIN/bitwig.jar" "$BITWIG_BIN/libs.jar" "$WORK"/deps/*/helper.jar

# 6. helper.jar, with the non-Java files in src/
cp -R "$MOD/src/." "$WORK/classes/"
find "$WORK/classes" -name '*.java' -delete
"$JDK/jar" --create --file "$OUT/helper.jar" -C "$WORK/classes" .
```

Step 7 is the same on every platform: write the finished `mod.json` into `$OUT` ([rules below](#the-finished-modjson)). Then step 8:

```sh
cp "$MOD/README.md" "$OUT/"
if [ -d "$MOD/images" ]; then cp -R "$MOD/images" "$OUT/"; fi
if [ -d "$MOD/package" ]; then cp -R "$MOD/package/." "$OUT/"; fi
```

## The finished mod.json

`hooks.json` looks like this (from "Commander: Enter Selects First Result", in Bitwig 6.1.10's names):

```json
{
  "modkit": "0.1.0-dev.1",
  "hook_classes": ["patchbay.mods.commander_first_result.CommanderFirstResult"],
  "hooks": [
    {
      "id": "enter-select-first-result",
      "transform": "INSERT_AT_ENTRY",
      "helper_class": "patchbay.mods.commander_first_result.CommanderFirstResult",
      "target": { "kind": "method", "owner": "cOO", "name": "eventOccurred", "descriptor": "(Ljava/lang/Object;)V" },
      "bridge": { "method": "ensureFirstSelection", "descriptor": "(LcOO;)V", "args": ["this"] }
    }
  ],
  "access": [
    { "kind": "class", "class": "cOO" },
    { "kind": "field", "owner": "cOO", "name": "sxw", "descriptor": "LcOL;" }
  ]
}
```

Start from a copy of the source `mod.json` and change it like this:

1. Add `"targets": {}` and `"hooks": []` if they are missing.
2. **Target IDs.** Each target object in `hooks.json` (a hook's `target`, `method_from`, `match.target`, and each entry of `access`) becomes an entry of `targets`. If `targets` already holds an identical object, reuse its ID. Otherwise the ID is `<owner>.<name>` for a method or field, `<class>` for a class (a method `vhT` of `com/bitwig/x/Abc` gets `com.bitwig.x.Abc.vhT`), with `/` replaced by `.`, `$` by `_`, and any character other than `A-Z a-z 0-9 _ . -` removed (`<init>` becomes `init`); if that ID is taken, add `-2`, `-3`, ... Copy the object unchanged as the target's value.
3. **Hooks.** For each entry of `hooks.json`'s `hooks`, append to `hooks`, in this key order:
   - `"id"`: as in `hooks.json`;
   - `"target"`: the target ID of its `target`;
   - `"transform"`: as in `hooks.json`;
   - only if it has `returns`: `"returns"`, as in `hooks.json` (it is always `"all"`);
   - only if it has `method_from`: `"method": {"from_target": "<target ID of method_from>"}` and `"body": {"template": "<its body>"}`;
   - only if it has `match`: `"match"` with `"opcode"`, `"target": "<target ID of match.target>"` and `"occurrence"`, and nothing else, even when `match` also lists `owner`/`name`/`descriptor`. Only when `match` has no `target` (a call to a JDK method), copy `owner`, `name`, `descriptor` as they are instead;
   - only if it has `bitwig_versions` (from `@ForVersions`), after `"bridge"`: `"bitwig_versions"`, as in `hooks.json`;
   - `"bridge"`: copied unchanged. (Its `args` name JVM local slots: in an instance method slot 0 is `this`, so `@Arg(0)` appears as `"arg1"`; in a static method `@Arg(0)` is `"arg0"`; a `long` or `double` parameter takes two slots. `WRAP_RETURN` appears as transform `WRAP_OBJECT_RETURN`, and `REPLACE_CALL` as `REPLACE_INVOKE`, both with `args: []`. All of that is correct.)
   Leave out `helper_class`.
4. **Helper.** If `hook_classes` is not empty, add `"helper": {"jar": "helper.jar", "class": "<hook_classes[0]>"}`. `hook_classes` never has more than one entry; if the source `mod.json` already has a `helper`, its `class` must be the same. A library (a mod with no hooks or registrations, only an API) declares `"helper": {"jar": "helper.jar"}` in its source `mod.json`, and it is kept as it is.
5. **Fields.** For each entry of `hooks.json`'s `fields`, add a target for its `owner`, and a class target for each Bitwig class in its `descriptor`, then append to `"fields"`: `"id"`, `"owner"` (the owner's target ID), `"name"`, `"descriptor"`. `uses.tsv` also lists those classes as `C` rows. `name` must start with the mod's ID, every character but letters and digits as `_`, then `$`. Leave `"fields"` out when there are none.
6. **Opens.** If `access` is not empty, add `"opens"`: the target IDs of its entries, sorted alphabetically. An `access` entry with `bitwig_versions` (used only by a class marked `@ForVersions`) is listed in `opens` too, without that key, and also under `"version_specific": {"opens": {"<target ID>": <its bitwig_versions>}}`, sorted. If `hooks.json` has `version_classes`, copy it to `"version_specific": {"classes": ...}`.
7. Keep everything else from the source `mod.json` as it is. Order doesn't matter to Patchbay, neither of keys nor of `targets` entries nor of `opens`; Patchbay's own mods use `manifest_version`, `mod`, `built_against`, `helper`, `targets`, `hooks`, `fields`, `opens`, then the rest.

For the `hooks.json` above, the result's added parts are:

```json
"helper": { "jar": "helper.jar", "class": "patchbay.mods.commander_first_result.CommanderFirstResult" },
"targets": {
  "cOO.eventOccurred": { "kind": "method", "owner": "cOO", "name": "eventOccurred", "descriptor": "(Ljava/lang/Object;)V" },
  "cOO": { "kind": "class", "class": "cOO" },
  "cOO.sxw": { "kind": "field", "owner": "cOO", "name": "sxw", "descriptor": "LcOL;" }
},
"hooks": [
  {
    "id": "enter-select-first-result",
    "target": "cOO.eventOccurred",
    "transform": "INSERT_AT_ENTRY",
    "bridge": { "method": "ensureFirstSelection", "descriptor": "(LcOO;)V", "args": ["this"] }
  }
],
"opens": ["cOO", "cOO.sxw"]
```

A mod without hooks or non-public members (`"hooks": []`, `"access": []`) just gets `"targets": {}` and `"hooks": []`.

## Check which Bitwig versions it runs on

In a Patchbay workspace, `BML/tools/mod_uses.py` lists every Bitwig class and member `helper.jar` uses and checks them against a map pack:

```powershell
Set-Location C:\bml   # your Patchbay workspace
python BML\tools\mod_uses.py list "$Out\helper.jar" $BitwigJar > "$Work\uses.tsv"
foreach ($v in '6.0','6.0.11','6.1','6.1.1','6.1.2','6.1.3','6.1.4','6.1.7') { "$v -> " + (python BML\tools\mod_uses.py check "$Work\uses.tsv" (Get-ChildItem "maps\$v\*.zip").FullName 6.1.10 | Out-String).Trim() }
```

The loop leaves out 6.1.10: that is the version the names are written in, so nothing is translated there. (`Set-Location` moves to the workspace, so `BML\tools\...` and `maps\...` resolve from there; the other paths are absolute.) Each row of `uses.tsv` is a kind (`C` class, `F` field, `M` method), the class as the code names it, then for members the name, the descriptor and the class that declares it. `USES_OK` means every name translates to that version. Otherwise it lists the names that don't: Patchbay reads the same `uses.tsv` from the release, and the mod isn't available there until its author handles that version. The packs for macOS and Linux (`maps\macos-<v>\`, `maps\linux-<v>\`, 6.1.10 included) check the same way; the last argument is the build the mod is written against, `6.1.10` for Windows or e.g. `macos-6.1.10`. This checks `helper.jar` only. Hook targets in `mod.json` are checked when Patchbay prepares the mod for a version: the offline check below against a Bitwig of that version (any other supported version you have installed), or the first launch there.

## Check offline

The offline check is Patchbay's own preparation of Bitwig, without starting Bitwig. It reads Bitwig's jar, translates and checks every mod, patches the classes, verifies the patched classes with the JVM's verifier, and checks that every Bitwig class and member the helper jars use resolves. Bitwig's files are only read.

Put the mod's folder and the folders of every framework it uses into one folder (each release ZIP unpacks to a folder named by its mod ID: `Expand-Archive <zip> -DestinationPath C:\work\check-mods`; keep the folders as they are: their `src\`, `build.json`, `uses.tsv` and `SHA256SUMS.txt` do no harm), here `C:\work\check-mods`. Include each framework's own prerequisites too (Framework: Interface needs Framework: Settings and Framework: Actions and Menus). A mod's prerequisites are the `consumer` of each of its registrations and the mods in `requires` ([mods.md](mods.md#prerequisites)); preparation stops and names one that is missing.

**With a Patchbay install** (`<install>` is the folder holding `loader\`):

```powershell
& '<install>\loader\prepare-mod.cmd' 'C:\Program Files\Bitwig Studio\bin' 'C:\work\check-mods'
```

It prepares every mod folder in `C:\work\check-mods` and writes the result to `<install>\loader\mod-runtime\` (replacing the install's prepared runtime; Patchbay prepares again at its next launch). The last lines are:

```text
PREPARE_OK loader=0.37.0-dev.56 runtime_build=windows-6.1.4 Bitwig=6.1.4 mods=2 transforms=20 replacement_classes=15
Mods: action-menu-composition-framework, example-device-name
Stock bitwig.jar was read and hashed; it was NOT modified.
```

and the exit code (`$LASTEXITCODE`) is 0.

On Linux and macOS (there with `"/Applications/Bitwig Studio.app/Contents/Java"` as the Bitwig folder):

```sh
sh <install>/loader/prepare-mod.sh /opt/bitwig-studio/bin ~/work/check-mods
```

It ends with the same `PREPARE_OK` lines, with `runtime_build=linux-6.1.10` or `macos-6.1.10`.

**In a Patchbay workspace**, build a throwaway install outside `testing\installs\` and run its guard:

```powershell
Set-Location C:\bml   # your Patchbay workspace
python BML\tools\patchbay_build.py suite 6.1.10 --out C:\work\check-install --mods-from C:\work\check-mods
python C:\work\check-install\guard_selective.py --prepare --bitwig-bin 'C:\Program Files\Bitwig Studio\bin'
```

`--out` must not exist yet. The suite build ends with a `Next:` hint without `--bitwig-bin`; without it the guard uses `C:\Program Files\Bitwig Studio\bin`. The guard prints `STOCK_HASH_OK 6.1.10 <hash> MODS <n>` (the Bitwig jar is 6.1.10's), then `OFFLINE_RESULT {"status": "OFFLINE_PASS", ...}` with `"prepare_ok": true`, and exits with 0. The `PREPARE_OK ...` line itself is inside `OFFLINE_RESULT` (`preparer_signal`) and near the top of the full preparation log, `C:\work\check-install\OFFLINE-SELECTIVE-PREP.log`.

The guard is for Windows. For Linux, build the install as `linux-6.1.10` and run its `prepare-mod.sh`. This needs the loader's core ZIP in `BML/loader/releases/` (or `--loader ZIP`), which `loader/build.py` makes on Windows only; without it, use a Patchbay install, as above.

```sh
cd ~/bml   # your Patchbay workspace
python3 BML/tools/patchbay_build.py suite linux-6.1.10 --out ~/work/check-install --mods-from ~/work/check-mods
sh ~/work/check-install/loader/prepare-mod.sh /opt/bitwig-studio/bin ~/work/check-install/mods
```

Either way, the Bitwig folder you pass is a Bitwig install's `bin` folder, here 6.1.10's: next to `bin\` it needs Bitwig's `jre\` and `resources\` (for `kind: bitwig` resources).

### Other Bitwig versions offline (Patchbay workspace)

`mod_uses.py` checks `helper.jar` only. To check hook targets on the other supported versions, prepare against a Bitwig root of that version made from the workspace's copies (no install needed):

```powershell
Set-Location C:\bml   # your Patchbay workspace
$v = '6.0'; $n = $v.Replace('.', ''); $root = "C:\work\bw\$v"
New-Item -ItemType Directory -Force "$root\bin", "$root\resources" | Out-Null
Copy-Item "bitwig\jars\$v\bitwig$n.jar" "$root\bin\bitwig.jar"
Copy-Item "bitwig\jars\$v\libs$n.jar" "$root\bin\libs.jar"
Copy-Item -Recurse "bitwig\unpacked\$v\PFiles64\Bitwig Studio\resources\icons" "$root\resources\icons"
New-Item -ItemType Junction -Path "$root\jre" -Target 'C:\Program Files\Java\jdk-25.0.4.1' | Out-Null
python BML\tools\patchbay_build.py suite $v --out "C:\work\check-install-$v" --mods-from C:\work\check-mods
python "C:\work\check-install-$v\guard_selective.py" --prepare --bitwig-bin "$root\bin"
```

Repeat for each version. Expect `OFFLINE_PASS` with `runtime_build=windows-<v>`. On a version outside a hook's `@ForVersions`, expect `HOOK_SKIPPED_FOR_VERSION` for it, and `SKIPPED_FOR_VERSION` (not `UNMAPPED`) for its targets in `loader\mod-runtime\target-resolution.tsv`.

## Changing an existing mod

1. Bump `mod.version` in `mod.json` (`0.1.0-dev.1` → `0.1.0-dev.2`).
2. Make the change in `src\` / `package\`. Keep `mod.id`, action IDs, and any keys the mod stores settings under (moving a control to another section or relabelling it keeps the user's value when the getter and setter read the same stored key).
3. Update `mod.description` and `README.md` to say what the mod does now.
4. Build (steps 1–8, or `build_mod.py <mod-id>` in a workspace). Compare the new `hooks.json` with the previous one: every hook that should be unchanged still has the same `id`, target and transform.
5. Version check (`mod_uses.py`) and offline check on the version the mod is built against; for new or changed hooks, also the other versions (above).
6. Test the change in Bitwig, and repeat a quick check of what the mod did before.

## Try it in Bitwig

Copy the mod's folder (and its frameworks) into `<install>\mods\`, tick it in the Patchbay window, and launch Bitwig from there. From a terminal, the same steps are `<install>\patchbay-cli.cmd mods tick <mod-id>`, then `patchbay-cli.cmd prepare --check` (prepares without starting Bitwig and says whether Load would work) and `patchbay-cli.cmd launch` ([../command-line.md](../command-line.md)). Lines the mod writes with `MOD.log(...)` appear as `[<mod-id>] ...` in Bitwig's log, `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log` (Linux: `~/.BitwigStudio/log/BitwigStudio.log`, macOS: `~/Library/Logs/Bitwig/BitwigStudio.log`); in a Debug launch also in `<install>\sessions\<session>\traces\mod.log`.

## When something fails

| Where | Message | Usual cause |
|---|---|---|
| javac | `package bitwig.obf does not exist` | The compile jar is not on `-cp`. |
| javac | `cannot access ...: class file for ... not found` | `libs.jar` or a framework's `helper.jar` is not on `-cp`. |
| javac | `package bml.api does not exist` | `patchbay-api.jar` is not on `-cp`; or the classpath was written with `/c/...` paths from a POSIX shell. Use Windows paths. |
| finish | `MODKIT_ERROR ...` | A hook doesn't match Bitwig's jar: a wrong method name, an ambiguous name (add the descriptor it lists), a parameter type that doesn't accept the value, hooks in two classes. |
| prepare | `PREPARE_FAILED: Selected mod '<id>' cannot prepare: Cannot prepare package: hooks must be an array` | The finished `mod.json` lacks `"hooks": []` (or `targets` lacks `{}`). |
| prepare | `... Missing package resource: <path>` | A resource or descriptor named in `mod.json` isn't in the mod's folder; check step 8. |
| prepare | `DEEP_VERIFY_FAIL <class> java.lang.NoClassDefFoundError: bml/preferences/...` | Framework: Settings is missing from the checked folder (a mod or framework there needs it). |
| prepare | `... takes @Arg(n), but Bitwig's method no longer holds it at its final return ...` | A `WRAP_RETURN` or `BEFORE_RETURN` hook takes `@This` or `@Arg` where Bitwig doesn't hold it ([writing.md](writing.md)). |
| Bitwig | status bar shows `action.<something>.name`; log has `base-localization error: Localized text for key "action...name" not found` | An action built with a label as its ID ([writing.md](writing.md), "Pitfall: actions you build yourself"). |
| prepare | `LICENSING_CODE_REFUSED <mod>: ...`, then `... cannot prepare: Touches Bitwig's licensing code; Patchbay doesn't load mods that do` | The mod's code or a manifest target references Bitwig's licensing or activation code. `build_mod.py` refuses to build such a mod too. Remove the reference: no setting allows it. |
| prepare | a target reported `UNMAPPED` | One of the mod's Bitwig names has no counterpart on the Bitwig version being prepared. |

**What to report** when you ask for help or file a problem, so the cause can be found without guessing:

1. The mod's source folder (`mod.json`, `build.json`, `src\`, `package\`), and which Patchbay loader and framework versions you used.
2. The exact command that failed and its **complete** output: javac's errors, every `MODKIT_ERROR` line, or the preparation output from the first `PREPARE_FAILED` or `DEEP_VERIFY_FAIL` line to the end (with a workspace's guard: `OFFLINE-SELECTIVE-PREP.log` and `OFFLINE-SELECTIVE-SUMMARY.json`).
3. For a preparation failure: the finished `mod.json` and `hooks.json`, and from `<install>\loader\mod-runtime\`: `target-resolution.tsv`, `helper-linkage-preflight.tsv` and `resource-resolution.tsv`.
4. For a problem inside Bitwig: the Bitwig version, what you did and what happened, `[<mod-id>]` and `[<framework-id>]` lines from `BitwigStudio.log`, and from a Debug launch the session folder `<install>\sessions\<session>\`.

Don't send Bitwig's jars, the compile jar, or anything copied from Bitwig.

## Inside a Patchbay workspace

For a mod kept in `Mods/<mod-id>/` (layout in `Mods/README.md`), with `"kit": true` in `build.json`:

```powershell
Set-Location C:\bml   # your Patchbay workspace: the folder holding BML\ and Mods\
python BML\tools\build_mod.py <mod-id>
```

On Linux and macOS, name the JDK's `bin` folder once, in `workspace.json` in the workspace folder (or set `JAVA_HOME`), and run the same script:

```sh
cd ~/bml   # your Patchbay workspace
echo '{"jdk": "/home/me/opt/jdk-25.0.4.1/bin"}' > workspace.json   # only if you have no workspace.json yet
python3 BML/tools/build_mod.py <mod-id>
```

It runs steps 1–8, takes Bitwig's jars from the workspace's `bitwig/jars/<built_against>/`, takes each `classpath_mods` framework's `helper.jar` from `BML/frameworks/<framework-id>/releases/<framework-id>-<version>.zip` (a bare `<mod-id>` means the accepted version, in `Mods/accepted.json`), ships each image the README references, usually from `images/` (and stops if one is missing, outside the mod's folder, or not a PNG, JPEG or GIF: [README images](mods.md#readme-images)), adds `src/`, `build.json`, `uses.tsv` and `SHA256SUMS.txt`, and writes `Mods/<mod-id>/releases/<mod-id>-<version>.zip`. It refuses to build a mod without Java source, and to overwrite an existing release (`--replace` rebuilds it, `--out DIR` writes elsewhere). Unpack the ZIP for the offline check.
