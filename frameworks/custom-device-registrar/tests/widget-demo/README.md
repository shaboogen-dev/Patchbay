# Custom widgets: the check in Bitwig

A check of `bml.nitro.widget` in Bitwig itself: a temporary mod with one Grid module, **Widget Demo**, whose panel holds a custom widget that uses every part of the layer. Nothing here is shipped: the mod is built, installed for the check and removed afterwards.

| File | What it is |
|---|---|
| `generate.py` | Writes `Widget Demo.bwmodule` with the Oscilloscope+ package's module writer (`nitro/oscilloscope/src/generator/bwmodule`, read only). |
| `widget_demo.nitro` | The module's program: a phase that repeats RATE times a second, for the widget's observer. No audio. |
| `src/demo/DemoItem.java` | The panel item kind `widget-demo`. |
| `src/demo/DemoWidget.java` | The widget: an XY pad over the module's X and Y, and a bar following the phase. |
| `mod/` | The temporary mod's `mod.json`, `panel-items.json` (the kind, and the folder holding the module) and `README.md`. |

The module has two decimal parameters, **X** and **Y** (0 to 1, modulatable), and **RATE** (1 to 8). Its panel shows the widget above a number field for each.

## Build and install

Use the files as they are: the point is to check the framework, not code written for the occasion. Needs Python 3.12 or later, a JDK 21 or later, and Framework: Nitro Devices built at the version under review (`releases/custom-device-registrar-<version>.zip`). From this folder, with `<work>` an empty folder of your own:

1. **The module**, written for your Bitwig release: `--for 6.1.7` (the default) or `--for 6.1`. Bitwig refuses a file written for a later release than its own ("Invalid document version"): choose the one at or below yours.

   ```
   python generate.py <work>/widget-demo/modules --for 6.1.7
   ```

   It looks for the writer in `nitro/` or `Mods/nitro/` above this folder; in any other layout, name its `generator` folder in `PYTHONPATH`.

2. **The widget**, compiled against the framework's helper jar alone (the widget names no Bitwig class):

   ```
   unzip -j <framework release zip> '*/helper.jar' -d <work>/framework
   javac --release 21 -encoding UTF-8 -cp <work>/framework/helper.jar -d <work>/classes src/demo/*.java
   jar --create --file <work>/widget-demo/helper.jar -C <work>/classes .
   ```

3. **The mod**: copy `mod/mod.json`, `mod/panel-items.json` and `mod/README.md` into `<work>/widget-demo/`. It now holds `helper.jar`, `mod.json`, `panel-items.json`, `README.md` and `modules/Widget Demo.bwmodule`.

4. **Install**, with Bitwig closed: copy `<work>/widget-demo` into Patchbay's `mods/` folder, beside the framework at the version under review. Enable **Widget Demo** in Patchbay (or add `mod.widget-demo=true` to `enabled-mods.properties` in Patchbay's settings folder), then start Bitwig through Patchbay.

## What to check

In a Grid, insert **Widget Demo** (category Display) and open its panel. Each line is what should happen.

1. **Drawing.** The pad, its point and the bar under it are drawn in the module's colour. The bar fills from left to right once a second; set Rate to 4 and it goes four times as fast. Change the module's colour in the Inspector: the widget follows.
2. **Dragging and undo.** Drag the point: the X and Y fields follow, and show they're being touched while the drag lasts. One Ctrl+Z undoes the whole drag.
3. **Status bar.** One parameter at a time. Hovering the pad shows "Pad X" and its value in % (the widget's own text); a drag that starts horizontally keeps showing "Pad X", one that starts vertically shows "Pad Y".
4. **Following the module.** Change X or Y in their fields: the point moves at once.
5. **Modulation mapping.** Add a modulator to the Grid device and activate its arrow: the X and Y fields turn blue, and so does the whole pad. Drag on the pad: horizontally sets the modulator's amount on X, vertically on Y; the amount shows in blue at the bottom right while dragging. Leave the arrow: the pad shows a line from the point for each routing, and a faint dot at the modulated value. The dot moves as smoothly as the modulation ring on Bitwig's own knobs.
6. **Keyboard.** Click the pad, then press the arrow keys: the point moves (Shift: finer steps), each key one undo step, and Bitwig's shortcuts for those keys don't run. Click anywhere outside the pad (an empty area, another module, the arranger): the keys go back to Bitwig.
7. **The Grid in its own window.** Open the Grid device's editor in a separate window (the pop-out button of the Grid's editor; the module itself has no window of its own) and repeat 2, 3, 5 and 6 on Widget Demo there. A drag there must end cleanly too: the X and Y fields stop showing they're being touched when you let go.
8. **Interface scale.** Raise Bitwig's interface scale: the pad's text stays whole inside the pad, and the field row's labels and values stay apart.
9. **Closing.** Close and reopen the panel, and delete the module: nothing in Patchbay's mod log.
10. **Without the widget.** Save a project with Widget Demo and quit Bitwig. In the installed `mods/widget-demo/panel-items.json`, remove the `"panel_items"` entry and keep `"folders"`, so the module file stays and only the widget goes. Start Bitwig and open the project: the module loads and runs, with an empty area where the pad was, and the X, Y and Rate fields still work. Put the entry back afterwards. (Don't disable the whole mod for this: the module file would go with it, and Bitwig can't open a project whose module file is missing.)

### Hot reload

In Bitwig's **Settings > Patchbay > Nitro Devices**, turn on **Hot reload (for module developers)**. Insert Widget Demo in a Grid, cable something into it, and set X, Y and Rate away from their defaults.

11. **Widget.** In `src/demo/DemoWidget.java`, change something you can see (the pad's text, say), and compile into the folder the framework watches, beside its config file (`mods/custom-device-registrar/` in Patchbay's settings folder):
    ```
    javac --release 21 -encoding UTF-8 -cp <work>/framework/helper.jar -d <settings>/mods/custom-device-registrar/hot-reload/classes src/demo/*.java
    ```
    Then create the file `hot-reload/reload` there (or touch it again). Within a second or two the pad shows the change, in its place; the cables, X, Y and Rate are as they were. One Ctrl+Z puts the old module back.
12. **Module.** Write the module again over the installed one (step 1 of Build, into `mods/widget-demo/modules`), and press nothing. Within a second the module is swapped in its place (the mod log says `hot reload: swapped Widget Demo.bwmodule`), with its cables and your values.
13. **Off.** Turn **Hot reload (for module developers)** off, and repeat 11 and 12: nothing changes until the module is inserted again, as without hot reload.

Afterwards, delete `hot-reload/classes`: what was loaded from it is gone at the next start anyway.

During the whole check, the session's mod log (Patchbay's Debug Mode) shows no `custom widget ... failed` line.

## Afterwards

Quit Bitwig, remove `mods/widget-demo` and its line in `enabled-mods.properties`. A project saved with Widget Demo needs the module file to open: keep such projects for this check only.
