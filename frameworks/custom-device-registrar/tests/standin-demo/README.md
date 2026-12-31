# Stand-in views: the check in Bitwig

Test only, never shipped: the mod `test-standin-demo` (Test: Wavetable Stand-in) offers `standin.WavetableView` as a view that can stand in for the display of Bitwig's Wavetable module (`replaces` in `mod/panel-items.json`). The view shows the file of the module's current wavetable. A click opens Bitwig's wavetable browser (`originalAction()`), and Shift-click opens a window (`openWindow`).

Build it against the framework's helper jar alone (the view names no Bitwig class), with `<work>` an empty folder of your own:

```
javac --release 21 -encoding UTF-8 -cp <framework helper.jar> -d <work>/classes src/standin/*.java
jar --create --file <work>/test-standin-demo/helper.jar -C <work>/classes .
```

Copy `mod/mod.json` and `mod/panel-items.json` into `<work>/test-standin-demo/`, and add that folder to a test install with `patchbay_build.py suite --add-mods <work>`. Then choose the view on **Settings > Grid Views**, in the Wavetable row.
