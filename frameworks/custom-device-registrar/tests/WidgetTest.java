package bml.nitro.widget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline test of the custom widget layer (bml.nitro.widget), with no Bitwig launch: a widget reads and sets its module's
 * values through an offline ModuleContext and paints on a recording surface. Checks the parameter scaling (plain units to
 * 0..1 and back), the marker settings, the canvas's offsets for sub-canvases, and that a surface that can't draw text or
 * measure it doesn't stop the paint, and that NaN, infinity and out-of-range numbers don't reach a parameter.
 *
 * Run against the framework's built helper jar and Bitwig 6.1.4's own jars, read only (Canvas names Bitwig's drawing
 * surface in a package-private constructor):
 *
 *   javac -cp "helper.jar;bitwig614.jar;libs614.jar" -d out tests/WidgetTest.java
 *   java -cp "out;helper.jar;bitwig614.jar;libs614.jar" bml.nitro.widget.WidgetTest
 *
 * Prints WIDGET_OK, or the failures and exits 1.
 */
public final class WidgetTest {
    static int n, bad;

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    /** A surface that records what is drawn; it can refuse text, as a surface without a font does. */
    static final class Recorder implements Canvas.Surface {
        final List<String> ops = new ArrayList<>();
        boolean textFails;
        public void save() { ops.add("save"); }
        public void restore() { ops.add("restore"); }
        public void newPath() { ops.add("path"); }
        public void moveTo(double x, double y) { ops.add("move " + x + "," + y); }
        public void lineTo(double x, double y) { ops.add("line " + x + "," + y); }
        public void rect(double x, double y, double w, double h) { ops.add("rect " + x + "," + y + " " + w + "x" + h); }
        public void circle(double x, double y, double r) { ops.add("circle " + x + "," + y + " " + r); }
        public void color(int argb) { ops.add("color " + Integer.toHexString(argb)); }
        public void gradient(double x0, double y0, double x1, double y1, double[] offsets, int[] colors) { ops.add("gradient " + offsets.length); }
        public void lineWidth(double w) { ops.add("width " + w); }
        public void fill() { ops.add("fill"); }
        public void stroke() { ops.add("stroke"); }
        public void text(double x, double y, String s, int argb) { if (textFails) throw new IllegalStateException("no font"); ops.add("text " + s); }
        public double textWidth(String s) { return Double.NaN; }
        double[] box;   // null: a surface that can't measure
        public double[] textBox(String s) { return box; }
    }

    /** A module outside Bitwig: CUTOFF 20..20000 Hz, MIX 0..1, a boolean FREEZE. */
    static final class Module implements ModuleContext.Offline {
        final Map<String, Object> values = new HashMap<>(Map.of("CUTOFF", 20.0 + 0.25 * 19980.0, "MIX", 0.5, "FREEZE", Boolean.TRUE));
        public Map<String, Object> values() { return values; }
        public double[] range(String name) { return name.equals("CUTOFF") ? new double[] { 20, 20000 } : name.equals("MIX") ? new double[] { 0, 1 } : null; }
        public float[] observer(int index) { return index == 0 ? new float[] { 0.5f, 0.25f, 0f } : null; }
        public int observerVoices(int index) { return index == 0 ? 1 : 0; }
        public int accent() { return 0xFF336699; }
    }

    /** A widget as a mod writes one: a bar as long as MIX, labelled with the marker's "label" setting; a drag sets MIX. */
    static class Bar extends CustomWidget {
        @Override public void paint(Canvas g) {
            double mix = ctx.normalized("MIX", 0);
            g.fillRect(0, 0, g.width() * mix, g.height(), ctx.moduleColor(0xFFFFFFFF));
            g.text(2, g.height() - 2, ctx.config("label", "?"), 0xFFFFFFFF);
        }
        @Override public String target(double x, double y) { return "MIX"; }
        @Override public Drag press(Pointer p) {
            ModuleContext c = ctx;
            return new Drag() {
                @Override public void move(double x, double y) { c.setNormalized("MIX", x / 100.0); }
            };
        }
    }

    /** What a widget is told and asked once the pointer is gone, in a panel and in a floating window; a cleanup or a browse that ends badly; what reaches the log. */
    static void pointer() {
        List<String> told = new ArrayList<>(), logged = new ArrayList<>();
        int[] asked = { 0 };
        CustomWidget w = new CustomWidget() {
            @Override public void paint(Canvas g) { }
            @Override public String target(double x, double y) { asked[0]++; return "MIX"; }
            @Override public void hover(double x, double y) { told.add(Double.isNaN(x) ? "gone" : x + "," + y); }
            @Override public String hint(Pointer p, Gesture g) { return p.x() + "," + p.y() + " " + g; }
            @Override public Drag press(Pointer p) { return new Drag() { }; }
        };
        try {
            java.lang.reflect.Field unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            Class<?> left = Class.forName("dJL"), released = Class.forName("dJH"), button = Class.forName("eoW"), keys = Class.forName("eoV");
            HostBridge b = new HostBridge(w, new HashMap<>(), List.of(), () -> { }, logged::add);
            PaneHost pane = PaneHost.create(r -> b, 10, 10, 40, 40);
            java.lang.reflect.Method leave = PaneHost.class.getMethod("cfM", left), paint = PaneHost.class.getMethod("cfM", Class.forName("com.bitwig.graphics.SYo"));
            Object gone = unsafe.allocateInstance(left), up = unsafe.allocateInstance(released), none = unsafe.allocateInstance(keys), main = button.getEnumConstants()[0];
            java.lang.reflect.Method press = HostBridge.class.getMethod("press", button, double.class, double.class, keys, int.class);
            Object drag = press.invoke(b, main, 5.0, 5.0, none, 0);   // Bitwig asks while hovering: no drag yet

            pane.h_(5, 5);
            asked[0] = 0;
            paint.invoke(pane, (Object) null);
            ok(asked[0] > 0, "a paint with the pointer on the widget follows the parameter under it");
            leave.invoke(pane, gone);
            asked[0] = 0;
            for (int i = 0; i < 60; i++) paint.invoke(pane, (Object) null);
            ok(asked[0] == 0, "once the pointer is gone, a paint asks for no parameter: " + asked[0] + " times in 60 paints");
            ok(told.equals(List.of("5.0,5.0", "gone")), "the widget hears the pointer come and go: " + told);

            pane.h_(5, 5);
            java.lang.reflect.Method release = drag.getClass().getMethod("cfM", released);
            release.setAccessible(true);
            b.dragging(true);   // as the first event of the press does
            leave.invoke(pane, gone);
            asked[0] = 0;
            paint.invoke(pane, (Object) null);
            ok(asked[0] > 0, "a drag that leaves the widget keeps its value in the status bar");
            release.invoke(drag, up);
            asked[0] = 0;
            paint.invoke(pane, (Object) null);
            ok(asked[0] == 0, "and lets it go when it ends");
        } catch (ReflectiveOperationException e) { ok(false, "the pointer: " + e + " " + e.getCause()); }

        // a floating window: 200 x 120, its bar 20
        told.clear();
        FloatWindow win;
        try {
            java.lang.reflect.Constructor<?> make = FloatWindow.class.getDeclaredConstructors()[0];
            make.setAccessible(true);
            win = (FloatWindow) make.newInstance(null, null);   // on no pane: only its frame is used
        } catch (ReflectiveOperationException e) { ok(false, "a window: " + e); return; }
        FloatWindow.Frame f = new FloatWindow.Frame("T", w, 20 / 120.0, win);
        f.paint(new Canvas(new Recorder(), 200, 120, 1));
        f.hover(100, 60); f.hover(100, 10); f.hover(100, 5); f.hover(100, 70); f.hover(1, 70); f.hover(100, 70); f.hover(Double.NaN, Double.NaN);
        ok(told.equals(List.of("100.0,40.0", "gone", "100.0,50.0", "gone", "100.0,50.0", "gone")), "a window's content hears the pointer in its own coordinates, and once when it goes to the bar, an edge or away: " + told);
        CustomWidget.Gesture click = CustomWidget.Gesture.CLICK;
        ok("100.0,40.0 CLICK".equals(f.hint(new CustomWidget.Pointer(100, 60, 0, 0, 0), click)), "and gives its hints there");
        ok(f.hint(new CustomWidget.Pointer(100, 10, 0, 0, 0), click) == null && f.hint(new CustomWidget.Pointer(1, 70, 0, 0, 0), click) == null, "none on the bar or an edge");

        // cleanups: one that throws doesn't stop the rest
        List<String> ran = new ArrayList<>();
        ModuleContext c = ModuleContext.offline(new Module(), Map.of());
        c.addCleanup(() -> { throw new IllegalStateException("boom"); });
        c.addCleanup(() -> ran.add("second"));
        try { c.dispose(); } catch (RuntimeException e) { ran.add("thrown"); }
        ok(ran.equals(List.of("second")), "a cleanup that throws doesn't stop the next one: " + ran);

        // failures: the first of a kind in the log in any mode, each one in Debug Mode
        List<String> always = new ArrayList<>();
        var before = HostBridge.failures;
        HostBridge.failures = (line, t) -> always.add(line);
        try {
            logged.clear();
            HostBridge bad = new HostBridge(new Bar() { @Override public String target(double x, double y) { throw new IllegalStateException("boom"); } }, new HashMap<>(), List.of(), () -> { }, logged::add);
            java.lang.reflect.Field attached = HostBridge.class.getDeclaredField("attached");
            attached.setAccessible(true); attached.setBoolean(bad, true);
            for (int i = 0; i < 3; i++) bad.targetName(1, 1, 0);
            ok(always.size() == 1 && always.get(0).contains("target failed") && always.get(0).contains("boom") && logged.size() == 3, "a widget that throws: once in the log, " + always + ", each time in Debug Mode, " + logged.size());
        } catch (ReflectiveOperationException e) { ok(false, "failures: " + e); }
        finally { HostBridge.failures = before; }
    }

    public static void main(String[] args) {
        Module m = new Module();
        ModuleContext ctx = ModuleContext.offline(m, Map.of("label", "Mix", "w", "24"));

        // the marker's settings
        ok(ctx.config("label", "").equals("Mix"), "a setting is read");
        ok(ctx.config("missing", "x").equals("x"), "a missing setting gives the fallback");
        ok(near(ctx.config("w", 0.0), 24), "a numeric setting is parsed");
        ok(near(ctx.config("label", 7.0), 7), "a setting that isn't a number gives the numeric fallback");

        // values, in their units and as 0..1
        ok(near(ctx.normalized("CUTOFF", -1), 0.25), "normalized() scales by the parameter's range");
        ok(near(ctx.number("FREEZE", -1), 1), "a boolean reads as 1");
        ok(ctx.has("MIX") && !ctx.has("NOPE"), "has() knows the module's names only");
        ok(near(ctx.normalized("NOPE", 0.7), 0.7), "an unknown name gives the fallback");
        ok(ctx.setNormalized("CUTOFF", 0.5) && near(ctx.number("CUTOFF", -1), 10010), "setNormalized() writes in the parameter's units");
        ok(ctx.setNormalized("MIX", 3) && near(ctx.number("MIX", -1), 1), "setNormalized() clamps to 0..1");
        ok(!ctx.set("NOPE", 1.0), "an unknown name can't be set");
        ok(ctx.range("FREEZE") == null && ctx.range("CUTOFF")[1] == 20000, "range() gives the parameter's range, or null");
        ok(ctx.moduleColor(0) == 0xFF336699, "moduleColor() gives the module's colour");
        ok(ctx.observerVoices(0) == 1 && ctx.observerValue(0, 0, 1) == 0.25f, "observer values are read per voice and lane");
        ok(Float.isNaN(ctx.observerValue(1, 0, 0)), "a missing observer reads as NaN");
        ctx.repaint();   // outside Bitwig: no UI thread, no throw
        ok(true, "repaint() does nothing offline");

        // values that would break a parameter never reach it
        ok(!ctx.set("MIX", Double.NaN) && !ctx.set("MIX", Double.POSITIVE_INFINITY) && !ctx.set("MIX", Float.NaN), "set() refuses NaN and infinity");
        ok(!ctx.setNormalized("MIX", Double.NaN) && !ctx.setNormalized("CUTOFF", Double.NEGATIVE_INFINITY), "setNormalized() refuses them too");
        ok(near(ctx.number("MIX", -1), 1) && near(ctx.number("CUTOFF", -1), 10010), "a refused value leaves the parameter as it was");
        ok(ctx.set("CUTOFF", 1e9) && near(ctx.number("CUTOFF", -1), 20000), "set() clamps to the top of the range");
        ok(ctx.set("CUTOFF", -5) && near(ctx.number("CUTOFF", -1), 20), "and to the bottom");

        // painting: a sub-canvas draws at its offset; sizes and the unit are the canvas's
        Recorder r = new Recorder();
        Canvas g = new Canvas(r, 200, 100, 8);
        g.sub(10, 20, 50, 40).fillRect(1, 2, 3, 4, 0xFF000000);
        ok(r.ops.contains("rect 11.0,22.0 3.0x4.0"), "a sub-canvas draws at its offset: " + r.ops);
        ok(near(g.sub(10, 20, 50, 40).width(), 50) && near(g.unit(), 8), "a sub-canvas has its own size and the same unit");
        ok(near(g.textWidth("abcd"), 4 * 6 * 8 / 4.0), "a surface that can't measure text gives an estimate");
        ok(near(g.textAscent(), 2.25 * 8) && near(g.textHeight(), 2.75 * 8), "and an estimate of the text's height");
        r.box = new double[] { 11, 14 };
        ok(near(g.textAscent(), 11) && near(g.textHeight(), 14), "a surface that can measure gives its own");
        ok(Canvas.argb(1, 1, 0, 0) == 0xFFFF0000 && Canvas.alpha(0xFF123456, 0) == 0x00123456, "colour helpers");
        ok(Canvas.mix(0xFF000000, 0xFFFFFFFF, 0.5) == 0xFF7F7F7F, "mix() goes halfway");

        // a widget: attach, paint, drag
        Bar bar = new Bar();
        bar.attach(ModuleContext.offline(m, Map.of("label", "Mix")));
        m.values.put("MIX", 0.5);
        Recorder r2 = new Recorder();
        bar.paint(new Canvas(r2, 100, 10, 4));
        ok(r2.ops.contains("rect 0.0,0.0 50.0x10.0") && r2.ops.contains("color ff336699") && r2.ops.contains("text Mix"),
           "the widget paints from its module's values, colour and settings: " + r2.ops);
        CustomWidget.Drag d = bar.press(new CustomWidget.Pointer(0, 0, 0, 0, 1));
        d.move(25, 0);
        ok(near(((Number) m.values.get("MIX")).doubleValue(), 0.25), "a drag sets the module's value");
        ok(bar.takes(new CustomWidget.Pointer(0, 0, 0, 0, 1)) && !bar.takes(new CustomWidget.Pointer(0, 0, 1, 0, 1)), "takes() the main button by default");
        ok("MIX".equals(bar.target(5, 5, 2)), "target() with an axis falls back to target()");

        // a surface without a font: the text is skipped from then on, the rest still drawn
        Recorder r3 = new Recorder();
        r3.textFails = true;
        Canvas g3 = new Canvas(r3, 100, 10, 4);
        g3.text(0, 0, "a", 0xFFFFFFFF).fillRect(0, 0, 1, 1, 0xFF000000).text(0, 0, "b", 0xFFFFFFFF);
        ok(r3.ops.contains("fill") && r3.ops.stream().noneMatch(o -> o.startsWith("text")), "a text that fails doesn't stop the paint");

        // keys
        CustomWidget.Key k = new CustomWidget.Key("A", "", 65, 1, true);
        ok(k.typed() == 'A' && new CustomWidget.Key("A", "", 65, 0, true).typed() == 'a', "typed() gives the letter, upper case with Shift");
        ok(new CustomWidget.Key("KP_Left", "", 0, 0, true).is("left") && new CustomWidget.Key("Shift_L", "", 0, 1, true).modifierOnly(), "is() and modifierOnly()");

        // status bar hints: Bitwig asks the press handler, per set of modifiers, for its click (cfM), long click (UNj) and
        // drag (Hnt) texts (the finished words: HintWordsTest). Bitwig's jar keeps its classes in the default package: reached by reflection.
        try {
            Class<?> mods = Class.forName("eoV"), buttons = Class.forName("eoW"), drag = Class.forName("drX");
            Object none = mods.getField("Hnt").get(null), shift = mods.getField("FzB").get(null);
            Object left = buttons.getField("cfM").get(null), right = buttons.getField("Hnt").get(null);
            java.lang.reflect.Method modifiers = HostBridge.class.getDeclaredMethod("modifiers", mods);
            ok((int) modifiers.invoke(null, none) == 0 && (int) modifiers.invoke(null, shift) == 1, "Bitwig's no-modifier and Shift sets");
            List<String> logged = new ArrayList<>();
            CustomWidget hinted = new CustomWidget() {
                @Override public void paint(Canvas g) { }
                @Override public String hint(Pointer p, Gesture g) {
                    if (p.x() > 50) throw new IllegalStateException("broken");
                    return g == Gesture.CLICK ? (p.shift() ? "Open in a window" : "Browse") : g == Gesture.DRAG ? " " : null;
                }
            };
            HostBridge hb = new HostBridge(hinted, new HashMap<>(), List.of(), () -> { }, logged::add);
            java.lang.reflect.Method press = HostBridge.class.getMethod("press", buttons, double.class, double.class, mods, int.class);
            java.lang.reflect.Method click = drag.getMethod("cfM", double.class, double.class, mods);
            java.lang.reflect.Method held = drag.getMethod("UNj", double.class, double.class, mods);
            java.lang.reflect.Method moved = drag.getMethod("Hnt", double.class, double.class, mods);
            Object h = press.invoke(hb, left, 10.0, 5.0, none, 0);
            ok(h != null && "Browse".equals(click.invoke(h, 10.0, 5.0, none)) && "Open in a window".equals(click.invoke(h, 10.0, 5.0, shift)),
               "a widget's hint names its click, by the modifiers held");
            ok(h != null && held.invoke(h, 10.0, 5.0, none) == null && moved.invoke(h, 10.0, 5.0, none) == null, "no hint, or a blank one, gives no entry");
            ok(press.invoke(hb, right, 10.0, 5.0, none, 0) == null, "a press the widget doesn't take has no handler, so no hint");
            Object broken = press.invoke(hb, left, 60.0, 5.0, none, 0);
            ok(broken != null && click.invoke(broken, 60.0, 5.0, none) == null && click.invoke(broken, 60.0, 5.0, none) == null
               && logged.stream().filter(l -> l.contains("hint failed")).count() == 1, "a hint that throws gives no entry, logged once: " + logged);

            // a double-click as Bitwig delivers it: a press with count 0, then one with count 1 (where its knobs set their
            // default). The widget's press comes with the press event, with clicks 1 then 2. The whole of a drag, with its
            // moves and its end: DragRouteTest.
            List<String> seen = new ArrayList<>();
            CustomWidget counting = new CustomWidget() {
                @Override public void paint(Canvas g) { }
                @Override public Drag press(Pointer p) {
                    seen.add("press " + p.clicks());
                    if (p.clicks() >= 2) { seen.add("default"); return TAKEN; }
                    return new Drag() { @Override public void release(double x, double y) { seen.add("release"); } };
                }
            };
            HostBridge cb = new HostBridge(counting, new HashMap<>(), List.of(), () -> { }, logged::add);
            Class<?> pressed = Class.forName("dJH");
            java.lang.reflect.Method down = drag.getMethod("cfM", pressed);
            java.lang.reflect.Field unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            Object event = unsafe.allocateInstance(pressed); // Bitwig's press event (its point unused here)
            down.invoke(press.invoke(cb, left, 10.0, 5.0, none, 0), event);
            ok(seen.equals(List.of("press 1")), "Bitwig's first press (count 0) is a single press, clicks 1, and no release yet: " + seen);
            down.invoke(press.invoke(cb, left, 10.0, 5.0, none, 1), event);
            ok(seen.equals(List.of("press 1", "press 2", "default")), "its second press (count 1) is the double-click, clicks 2: " + seen);
            seen.clear();
            down.invoke(press.invoke(cb, left, 10.0, 5.0, none, 2), event);
            ok(seen.equals(List.of("press 3", "default")), "a triple-click (count 2): clicks 3: " + seen);
            java.lang.reflect.Method clicks = HostBridge.class.getDeclaredMethod("clicks", int.class);
            ok((int) clicks.invoke(null, 0) == 1 && (int) clicks.invoke(null, 1) == 2 && (int) clicks.invoke(null, -1) == 1, "Bitwig's count from 0, the widget's from 1");
        } catch (ReflectiveOperationException e) {
            ok(false, "status bar hints and clicks: " + e);
        }
        ok(new Bar().hint(new CustomWidget.Pointer(0, 0, 0, 0, 0), CustomWidget.Gesture.CLICK) == null, "no hint by default");

        // NitroDevices.preview (WidgetPreview): a widget item's widget painted once, offline, then let go
        List<String> life = new ArrayList<>();
        WidgetItem item = new WidgetItem() {
            @Override protected CustomWidget widget(bml.nitro.PanelItem.Place place) {
                life.add("made " + place.kind() + " " + place.setting("label", "?") + " " + (place.owner() == null));
                return new Bar() { @Override public void detach() { life.add("detach"); } };
            }
        };
        Recorder pr = new Recorder();
        String why = WidgetPreview.paint(item, "bar", Map.of("label", "Mix"), new Module(), pr, 100, 20, 2);
        ok(why == null, "a widget item paints: " + why);
        ok(pr.ops.contains("text Mix") && pr.ops.contains("fill"), "the preview paints with the marker's settings and the module's values: " + pr.ops);
        ok(life.equals(List.of("made bar Mix true", "detach")), "the preview's widget has no owner and is let go after the one paint: " + life);
        bml.nitro.PanelItem plain = new bml.nitro.PanelItem() { public Object create(bml.nitro.PanelItem.Place p) { return null; } };
        ok(WidgetPreview.paint(null, "x", Map.of(), new Module(), pr, 10, 10, 2) != null, "a kind not in use isn't painted");
        ok(WidgetPreview.paint(plain, "x", Map.of(), new Module(), pr, 10, 10, 2) != null, "a kind that isn't a custom widget isn't painted");
        ok(WidgetPreview.paint(item, "bar", Map.of(), new Module(), pr, 0, 10, 2) != null && WidgetPreview.paint(item, "bar", Map.of(), null, pr, 10, 10, 2) != null,
                "nothing to paint on: no size or no values");
        life.clear();
        WidgetItem throwing = new WidgetItem() {
            @Override protected CustomWidget widget(bml.nitro.PanelItem.Place p) {
                return new Bar() {
                    @Override public void paint(Canvas g) { throw new IllegalStateException("boom"); }
                    @Override public void detach() { life.add("detach"); }
                };
            }
        };
        String err = WidgetPreview.paint(throwing, "bar", Map.of(), new Module(), new Recorder(), 10, 10, 2);
        ok(err != null && err.contains("boom") && life.equals(List.of("detach")), "a widget that throws is reported, not passed on, and still let go: " + err + " " + life);

        pointer();

        if (bad > 0) { System.out.println("WIDGET_FAIL " + (n - bad) + "/" + n); System.exit(1); }
        System.out.println("WIDGET_OK " + n + " checks: settings, values and their scaling, observers, painting and sub-canvases, refused and clamped values, text metrics, a widget's paint and drag, text failures, keys, status bar hints, offline previews, the pointer leaving, a window's content, cleanups, failures in the log");
    }
}
