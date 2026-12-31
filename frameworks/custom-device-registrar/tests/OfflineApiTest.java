package offlinecheck;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import bml.nitro.widget.Canvas;
import bml.nitro.widget.CustomWidget;
import bml.nitro.widget.ModuleContext;

/**
 * Offline test of the public test API (ModuleContext.offline, Canvas.on, Canvas.Surface), from outside the package, as a mod's own
 * tests would use it: a widget gets an offline context, paints on a surface of the test's own, and sets a value by a drag. Only
 * public classes and methods are used, so this compiles only if they are public.
 *
 *   javac -cp "helper.jar:bitwig614.jar:libs614.jar" -d out tests/OfflineApiTest.java      (";" on Windows)
 *   java -cp "out:helper.jar:bitwig614.jar:libs614.jar" offlinecheck.OfflineApiTest
 *
 * Prints OFFLINE_API_OK, or the failures and exits 1.
 */
public final class OfflineApiTest {
    static int n, bad;

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    /** A surface that records what is drawn. */
    static final class Recorder implements Canvas.Surface {
        final List<String> ops = new ArrayList<>();
        public void save() { }
        public void restore() { }
        public void newPath() { ops.add("path"); }
        public void moveTo(double x, double y) { }
        public void lineTo(double x, double y) { }
        public void rect(double x, double y, double w, double h) { ops.add("rect " + x + "," + y + " " + w + "x" + h); }
        public void circle(double x, double y, double r) { }
        public void color(int argb) { ops.add("color " + Integer.toHexString(argb)); }
        public void gradient(double x0, double y0, double x1, double y1, double[] offsets, int[] colors) { }
        public void lineWidth(double w) { }
        public void fill() { ops.add("fill"); }
        public void stroke() { }
        public void text(double x, double y, String s, int argb) { ops.add("text " + s); }
        public double textWidth(String s) { return 6 * s.length(); }
    }

    /** A bar for the parameter LEVEL: its width is the value; a drag sideways sets it. */
    static final class Bar extends CustomWidget {
        @Override public void paint(Canvas g) {
            g.fillRect(0, 0, g.width() * ctx.normalized("LEVEL", 0), g.height(), ctx.moduleColor(0xFF00FF00));
            g.text(2, 10, ctx.config("label", "?"), 0xFFFFFFFF);
            ctx.log("painted");
        }

        @Override public Drag press(Pointer p) {
            ModuleContext c = ctx;
            c.begin("LEVEL");
            return new Drag() {
                @Override public void move(double x, double y) { c.setNormalized("LEVEL", x / 100.0); }
                @Override public void release(double x, double y) { c.end("LEVEL"); }
                @Override public void cancel() { c.end("LEVEL"); }
            };
        }
    }

    public static void main(String[] a) {
        Map<String, Object> values = new HashMap<>();
        float[] table = new float[8];
        java.io.File[] loaded = { null };
        values.put("LEVEL", 2.5);   // in its own units: the range is 0..10
        List<String> log = new ArrayList<>();
        ModuleContext ctx = ModuleContext.offline(new ModuleContext.Offline() {
            public Map<String, Object> values() { return values; }
            public double[] range(String name) { return "LEVEL".equals(name) ? new double[]{0, 10} : null; }
            public float[] observer(int index) { return null; }
            public int observerVoices(int index) { return 0; }
            public int accent() { return 0xFF112233; }
            public int themeColor(String name) { return "red".equals(name) ? 0xFF445566 : 0; }
            public float[] array(String name) { return "TABLE".equals(name) ? table : null; }
            public java.io.File projectFolder() { return new java.io.File("/tmp/a-project"); }
            public boolean hasWavetable() { return true; }
            public java.io.File currentWavetable() { return loaded[0]; }
            public String loadWavetable(java.io.File f) { loaded[0] = f; return null; }
            public java.io.File currentWavetable(String c) { return "M1_WAVETABLE".equals(c) ? new java.io.File("/tmp/u.wt") : null; }
            public Boolean wavetableSwitch(String c, String n) { return "M1_WAVETABLE".equals(c) && "remove_dc".equals(n) ? true : null; }
        }, Map.of("label", "Level"), log::add);

        Bar bar = new Bar();
        bar.attach(ctx);
        Recorder r = new Recorder();
        bar.paint(Canvas.on(r, 100, 20, 4));
        ok(r.ops.contains("rect 0.0,0.0 25.0x20.0"), "the bar is a quarter wide (2.5 of 0..10): " + r.ops);
        ok(r.ops.contains("color ff112233"), "the module's colour comes from Offline.accent(): " + r.ops);
        ok(r.ops.contains("text Level"), "the marker's settings come from the config: " + r.ops);
        ok(log.equals(List.of("painted")), "ctx.log goes to the test's sink: " + log);

        CustomWidget.Drag d = bar.press(new CustomWidget.Pointer(0, 0, 1, 0, 1));
        d.move(80, 0);
        d.release(80, 0);
        ok(Math.abs(((Number) values.get("LEVEL")).doubleValue() - 8.0) < 1e-9, "a drag to 80 % sets LEVEL to 8 in its own units: " + values);

        r.ops.clear();
        bar.paint(Canvas.on(r, 100, 20, 4));
        ok(r.ops.contains("rect 0.0,0.0 80.0x20.0"), "painting again shows the new value: " + r.ops);

        ok(ctx.themeColor("red", 0xFF000001) == 0xFF445566, "themeColor(name) comes from Offline.themeColor()");
        ok(ctx.themeColor("nope", 0xFF000001) == 0xFF000001 && ctx.themeColor(null, 0xFF000001) == 0xFF000001, "themeColor() of an unknown name is the fallback");

        bml.nitro.widget.DataArray t = ctx.array("TABLE");
        ok(t != null && t.capacity() == 8, "array(id) gives the test's array");
        ok(ctx.array("NOPE") == null, "array(id) of an ID the module doesn't have is null");
        t.edit(() -> { t.set(0, 0.5); t.set(7, 1.0); t.set(8, 9.0); t.set(1, Double.NaN); });
        ok(table[0] == 0.5f && table[7] == 1.0f && table[1] == 0f, "edit() writes the values, ignores outside and NaN: " + java.util.Arrays.toString(table));
        boolean thrown = false;
        try { t.edit(() -> { t.set(2, 0.25); throw new IllegalStateException("x"); }); } catch (IllegalStateException e) { thrown = true; }
        ok(thrown && table[2] == 0f, "an edit that throws passes the exception on, and is cancelled (its values back): " + java.util.Arrays.toString(table));

        ok(new java.io.File("/tmp/a-project").equals(ctx.projectFolder().get()), "projectFolder() reads the test's folder");

        ok(ctx.hasWavetable() && ctx.currentWavetable() == null, "the test's module has a wavetable, none loaded yet");
        ok(ctx.loadWavetable(new java.io.File("/tmp/t.wt")) == null && new java.io.File("/tmp/t.wt").equals(ctx.currentWavetable()), "loadWavetable reaches the test's module");
        ok(ctx.loadWavetable(null) != null, "loadWavetable(null) is refused");
        ok(new java.io.File("/tmp/u.wt").equals(ctx.currentWavetable("M1_WAVETABLE")) && ctx.currentWavetable("NOPE") == null && ctx.currentWavetable(null) == null, "a named component's wavetable, null for one the module doesn't have");
        ok(ctx.wavetableSwitch("M1_WAVETABLE", "remove_dc", false) && ctx.wavetableSwitch("NOPE", "remove_dc", true) && !ctx.wavetableSwitch("M1_WAVETABLE", null, false), "a named component's switch, else the fallback");
        ok(!ctx.originalAction(), "no original item offline");
        ok(!ctx.browse("wavetables", f -> { }), "no browser offline");
        ok(ctx.openWindow("Editor", new Bar(), 200, 120, null) == null, "no window offline");
        ok(bar.cursor(10, 10) == null, "a widget's cursor is Bitwig's usual one by default");
        t.begin(); t.set(3, 0.75); t.apply(); t.commit();
        ok(table[3] == 0.75f, "begin, set, apply, commit: the value stays");

        boolean threw = false;
        try { Canvas.on(null, 1, 1, 1); } catch (NullPointerException e) { threw = true; }
        ok(threw, "Canvas.on refuses a null surface");

        // a view that declares real units gets the host's source wrapped (PanelItems.DeclaredUnits): every ViewSource
        // method must reach the host, or its default answers instead (a reset that quietly did nothing, 1.9.0-dev.16)
        try {
            Class<?> wrap = Class.forName("bml.nitro.internal.items.PanelItems$DeclaredUnits");
            List<String> missing = new ArrayList<>();
            for (java.lang.reflect.Method m : bml.nitro.widget.ViewSource.class.getMethods()) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                try { wrap.getDeclaredMethod(m.getName(), m.getParameterTypes()); } catch (NoSuchMethodException e) { missing.add(m.getName()); }
            }
            ok(missing.isEmpty(), "the declared-units wrapper passes on every ViewSource method; missing: " + missing);
            List<String> calls = new ArrayList<>();
            bml.nitro.widget.ViewSource host = new bml.nitro.widget.ViewSource() {
                public boolean has(String r) { return true; }
                public double normalized(String r) { return 0.5; }
                public double level(String w, boolean p) { return 0; }
                @Override public boolean reset(String r) { calls.add("reset " + r); return true; }
                @Override public void begin(String r) { calls.add("begin " + r); }
                @Override public void end(String r) { calls.add("end " + r); }
            };
            java.lang.reflect.Constructor<?> make = wrap.getDeclaredConstructor(bml.nitro.widget.ViewSource.class, Map.class);
            make.setAccessible(true);
            bml.nitro.widget.ViewSource src = (bml.nitro.widget.ViewSource) make.newInstance(host,
                    Map.of("Split 1", new bml.nitro.widget.ViewSource.Units(20, 20000, "log", "Hz")));
            ModuleContext view = ModuleContext.offlineView(src, Map.of());
            ok(view.reset("Split 1") && calls.equals(List.of("reset Split 1")), "a view's reset reaches the host through the wrapper: " + calls);
            view.begin("Split 1"); view.end("Split 1");
            ok(calls.equals(List.of("reset Split 1", "begin Split 1", "end Split 1")), "and its begin and end: " + calls);
            ok(view.units("Split 1") != null && view.units("Split 1").log(), "and the declared units answer: " + view.units("Split 1"));
        } catch (ReflectiveOperationException e) {
            ok(false, "the declared-units wrapper: " + e);
        }

        if (bad == 0) System.out.println("OFFLINE_API_OK (" + n + " checks)");
        else { System.out.println(bad + " of " + n + " failed"); System.exit(1); }
    }
}
