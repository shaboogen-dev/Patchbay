import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.bitwig.flt.control_surface.values.RangedValueTarget; // a value as Bitwig's controllers see it
import com.bitwig.flt.document.core.master.device.rSf; // a module
import com.bitwig.ramona.core.oDc; // a document object
import com.bitwig.ramona.core.zjj; // walks everything in one
import gridbuilder.host.BitwigCodec;

/**
 * visible_if and enabled_if on Bitwig's own widgets, controls on a Grid module loaded on its own (as RegionTest): how each
 * comparison reads the parameter, all and any, what follows a change, rows and canvases with items inside, alternatives,
 * what is laid out, what the mouse reaches, and that a condition that can't be read leaves the item shown and
 * usable. In the default package, as Bitwig's classes are. Run by run.py.
 */
public final class ConditionsTest {
    static boolean bad;
    static final List<Runnable> later = new ArrayList<>();
    static rSf module;
    static final Map<String, v3U> params = new HashMap<>();

    /** Bitwig's UI thread: what is asked of it waits for run(). Called by the application object's stand-in. */
    public static void later(Runnable r) { later.add(r); }
    /** What Bitwig does at the end of the event under way (a knob that changes what it is bound to): nothing here. */
    public static void atEnd(Runnable r) { }
    static int run() { int n = (int) later.stream().filter(r -> r.getClass().getName().contains("Conditions")).count(); for (Runnable r : List.copyOf(later)) r.run(); later.clear(); return n; }

    static void is(String what, Object got, Object want) { boolean ok = got.equals(want); bad |= !ok; System.out.println((ok ? "OK   " : "FAIL ") + what + ": " + got + (ok ? "" : ", not " + want)); }

    public static void main(String[] a) {
        new Thread(null, () -> {
            try { test(new File(System.getProperty("installationRoot"))); } catch (Throwable e) { bad = true; System.out.println("FAIL " + e); e.printStackTrace(System.out); }
            System.out.flush();
            Runtime.getRuntime().halt(bad ? 1 : 0);
        }, "document", 1L << 28).start();
    }

    static Object call(Object on, String name, Object... args) throws Throwable {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass())
            for (Method m : c.getDeclaredMethods())
                if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                    m.setAccessible(true);
                    try { return m.invoke(on, args); } catch (InvocationTargetException e) { throw e.getCause(); }
                }
        throw new NoSuchMethodException(name);
    }

    static Object param(String id) throws Throwable {
        Method of = Class.forName("bml.pluginpanels.internal.Param").getDeclaredMethod("of", v3U.class);
        of.setAccessible(true);
        return of.invoke(null, params.get(id));
    }
    static void set(String id, double n) throws Throwable { RangedValueTarget t = (RangedValueTarget) call(param(id), "value"); t.setCurrentValue(t.normalizedValueToValue(n)); }
    static double get(String id) throws Throwable { return (double) call(param(id), "normalized"); }

    static final Class<?> CONDITIONAL;
    static { try { CONDITIONAL = Class.forName("bml.pluginpanels.internal.Conditional"); } catch (ReflectiveOperationException e) { throw new Error(e); } }

    static dve build(Object... items) throws Throwable {
        Method spacer = Class.forName("bml.pluginpanels.internal.Spacer").getDeclaredMethod("create", long.class, long.class);
        spacer.setAccessible(true);
        Method m = Class.forName("bml.pluginpanels.internal.DevicePanels").getDeclaredMethod("build", Object.class, String.class, Map.class, String.class, Function.class, Object.class);
        try {
            return (dve) m.invoke(null, spacer.invoke(null, 200L, 60L), "test", Map.of("width", 200, "height", 100, "canvas", List.of(items)), "test", (Function<String, Object>) params::get, module);
        } catch (InvocationTargetException e) { throw e.getCause(); }
    }
    static List<dve> all(dve w) { List<dve> out = new ArrayList<>(); all(w, out); return out; }
    static void all(dve w, List<dve> out) { out.add(w); for (Object c : w.jm_()) if (c instanceof dve d) all(d, out); }
    static List<dve> conditionals(dve w) { return all(w).stream().filter(CONDITIONAL::isInstance).toList(); }

    /** What a conditional item shows: Bitwig's opacity and enabled property of its widget, and whether the mouse gets in and gets past. */
    static String state(dve c) throws Throwable {
        String s = c.Mlm() == 0 ? "hidden" : c.jn_() ? "shown" : "greyed out";
        boolean in = c.cfM((eoV) null); // the mouse goes on to what is inside
        if (in != s.equals("shown")) s += ", mouse " + (in ? "in" : "out");
        boolean own = ((dve) call(c, "content")).KuW();
        if (c.KuW() != (s.equals("greyed out") || s.startsWith("shown") && own)) s += ", mouse " + (c.KuW() ? "stopped" : "past");
        return s;
    }
    static Map<String, Object> item(Object... kv) { Map<String, Object> m = new java.util.LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); m.putIfAbsent("x", 0); m.putIfAbsent("y", 0); return m; }
    static Map<String, Object> all(Map<?, ?>... c) { return Map.of("all", List.of(c)); }
    static Map<String, Object> any(Map<?, ?>... c) { return Map.of("any", List.of(c)); }
    static Map<String, Object> c(String param, String op, Object v) { return Map.of("param", param, op, v); }
    static String shows(Map<String, Object> rule) throws Throwable { List<dve> l = conditionals(build(item("text", "A", "visible_if", rule))); return l.isEmpty() ? "no condition" : state(l.get(0)); }

    static void test(File root) throws Throwable {
        GdbHarness.scan(new File(root, "Library/modules"));
        File tmp = new File("ct").getAbsoluteFile();
        tmp.mkdirs();
        GdbHarness.firstEnum = true;
        GdbHarness.boot(tmp);
        sun.misc.Unsafe u = HiddenLabelTest.U;
        java.lang.constant.ClassDesc run = java.lang.constant.ClassDesc.of("java.lang.Runnable");
        var voids = java.lang.constant.MethodTypeDesc.of(java.lang.constant.ConstantDescs.CD_void, run);
        Class<?> app = java.lang.invoke.MethodHandles.lookup().defineClass(java.lang.classfile.ClassFile.of().build(java.lang.constant.ClassDesc.of("StandInApp"), c -> c.withSuperclass(java.lang.constant.ClassDesc.of("dpN"))
                .withMethodBody("asyncExec", voids, java.lang.classfile.ClassFile.ACC_PUBLIC, b -> b.aload(1).invokestatic(java.lang.constant.ClassDesc.of("ConditionsTest"), "later", voids).return_())
                .withMethodBody("runAtEndOfCurrentEvent", voids, java.lang.classfile.ClassFile.ACC_PUBLIC, b -> b.aload(1).invokestatic(java.lang.constant.ClassDesc.of("ConditionsTest"), "atEnd", voids).return_())));
        Object it = u.allocateInstance(app);
        Field one = dpN.class.getDeclaredField("cfM");
        u.putObject(u.staticFieldBase(one), u.staticFieldOffset(one), it);
        deO classes = new deO();
        eiK.cfM(classes); dnz.cfM(classes); dzs.cfM(classes); dBN.cfM(classes); dDx.cfM(classes); dLb.cfM(classes); dNU.cfM(classes); eaF.cfM(classes);
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("LaE")), classes);
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("Dah")), uJF.a_);
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("bB")), YBi.MRY(new File(root, "resources/fonts")).Ucl());
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("qoU")), eiH.Coi());

        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("ERO")), new dod()); // names for its choices

        module = rSf.lYc(BitwigCodec.uuid(new File(root, "Library/modules/" + System.getProperty("module", "Voice Stack Mix.bwmodule"))));
        zjj.MRY((oDc) module, v3U.class, null, x -> { v3U p = (v3U) x; if (p.ay_() != null) params.put(p.ay_(), p); });
        comparisons();
        states();
        failsOpen();
        containers();
        layout();
    }

    static final String SW = "SOLO_1", N = "PAN_1", OTHER = "PAN_2";

    static void comparisons() throws Throwable {
        set(SW, 0); set(N, 0.5); set(OTHER, 0.25);
        Object[][] table = {
            { "a switch that is off, is on", c(SW, "on", true), "hidden" }, { "is off", c(SW, "on", false), "shown" },
            { "0.5 is 0.5", c(N, "is", 0.5), "shown" }, { "0.5 is 0.5002 (rounding)", c(N, "is", 0.5002), "shown" }, { "0.5 is 0.51", c(N, "is", 0.51), "hidden" },
            { "0.5 is not 0.5", c(N, "is_not", 0.5), "hidden" }, { "0.5 is not 0.4", c(N, "is_not", 0.4), "shown" },
            { "0.5 is above 0.5", c(N, "above", 0.5), "hidden" }, { "0.5 is above 0.4", c(N, "above", 0.4), "shown" },
            { "0.5 is below 0.5", c(N, "below", 0.5), "hidden" }, { "0.5 is below 0.6", c(N, "below", 0.6), "shown" },
            { "0.5 is at least 0.5", c(N, "at_least", 0.5), "shown" }, { "0.5 is at least 0.6", c(N, "at_least", 0.6), "hidden" },
            { "0.5 is at most 0.5", c(N, "at_most", 0.5), "shown" }, { "0.5 is at most 0.4", c(N, "at_most", 0.4), "hidden" },
            { "0.5 is between 0.5 and 0.7", c(N, "between", List.of(0.5, 0.7)), "shown" }, { "0.5 is between 0.6 and 0.7", c(N, "between", List.of(0.6, 0.7)), "hidden" },
        };
        for (Object[] r : table) is((String) r[0], shows(all((Map<?, ?>) r[1])), r[2]);
        is("all, one of them false", shows(all(c(N, "is", 0.5), c(SW, "on", true))), "hidden");
        is("any, one of them true", shows(any(c(N, "is", 0.5), c(SW, "on", true))), "shown");
        is("any, none true", shows(any(c(N, "is", 0.4), c(SW, "on", true))), "hidden");
        // options by name: the choices of a dropdown on the parameter
        Map<String, Object> menu = item("dropdown", N, "choices", List.of(List.of("Low", 0), List.of("Mid", 0.5), List.of("High", 1)));
        for (String[] r : new String[][] { { "is", "Mid", "shown" }, { "is", "mid", "shown" }, { "is", "High", "hidden" }, { "is_not", "Mid", "hidden" }, { "is_not", "High", "shown" } })
            is("Mid " + r[0] + " " + r[1], state(conditionals(build(menu, item("text", "A", "visible_if", all(c(N, r[0], r[1]))))).get(0)), r[2]);
    }

    /** Followed as the parameters change; one look per burst of changes, and none without conditions. */
    static void states() throws Throwable {
        String SW5 = "SOLO_5", N5 = "PAN_5"; // no other shell here follows them
        set(SW5, 1); set(N5, 0.5);
        later.clear();
        dve w = build(item("knob", OTHER, "visible_if", all(c(SW5, "on", true)), "enabled_if", all(c(N5, "above", 0.4))));
        dve c = conditionals(w).get(0);
        is("both hold", state(c), "shown");
        set(N5, 0.1); set(N5, 0.2); set(N5, 0.3);
        is("three changes, looked at", run() + " time, " + state(c), "1 time, greyed out");
        double before = get(OTHER);
        set(SW5, 0); run();
        is("greyed out and hidden", state(c), "hidden");
        set(N5, 0.9); run();
        is("only hidden", state(c), "hidden");
        set(SW5, 1); run();
        is("both hold again", state(c), "shown");
        is("the control's own parameter", get(OTHER), before);
        is("without conditions, no widget of ours", conditionals(build(item("knob", OTHER))).size(), 0);
        // the item's own alternatives: the condition follows its parameter whichever one the control shows
        Map<String, Object> alt = item("knob", OTHER, "enabled_if", all(c(SW5, "on", true)), "alternatives", List.of(Map.of("when", Map.of("param", N5, "range", List.of(0.5, 1)), "bind", "PAN_3")));
        c = conditionals(build(alt)).get(0);
        is("with alternatives", state(c), "shown");
        set(SW5, 0); set(N5, 0.1); run();
        is("with alternatives, both changed", state(c), "greyed out");
        set(SW5, 1); set(N5, 0.9); run();
        is("and back", state(c), "shown");
    }

    /** What can't be read is left out: the item shows and can be used, and the rest of the shell is there. */
    static void failsOpen() throws Throwable {
        set(SW, 0);
        Object[][] table = {
            { "a parameter the device hasn't", all(c("NOT_THERE", "on", true)) }, { "with one that is false beside it", all(c(SW, "on", true), c("NOT_THERE", "on", true)) },
            { "an option it hasn't", all(c(SW, "is", "Sideways")) }, { "an unknown comparison", all(c(SW, "nearly", 1)) }, { "a number out of range", all(c(N, "above", 20)) },
            { "no conditions", Map.of("all", List.of()) }, { "no list", Map.of("all", true) }, { "neither all nor any", Map.of("some", List.of()) },
        };
        for (Object[] r : table) is((String) r[0], shows((Map<String, Object>) r[1]), "no condition");
        dve w = build(item("text", "A", "visible_if", "yes", "enabled_if", all(c(SW, "on", true))));
        is("visible_if unreadable, enabled_if fine", state(conditionals(w).get(0)), "greyed out");
        // Bitwig's fields of a number: each kind of item takes the keys, a custom view too
        for (Map<String, Object> i : List.of(item("knob", N), item("dropdown", SW), item("options", SW), item("toggle", SW), item("value", N), item("number", N, "width", 50, "height", 16), item("slider", N), item("button", SW), item("text", "A"),
                item("envelope", Map.of("attack", N, "decay", OTHER), "width", 60, "height", 30), item("box", true, "width", 20, "height", 20, "background", "Black"), item("line", "horizontal", "width", 20), item("view", "none.such", "width", 40, "height", 20),
                item("row", List.of(Map.of("text", "A"))), item("canvas", List.of(item("text", "A")), "width", 40, "height", 20))) {
            i.put("visible_if", all(c(SW, "on", false)));
            i.put("enabled_if", all(c(SW, "on", true)));
            String kind = i.keySet().stream().filter(k -> !List.of("x", "y", "width", "height", "background", "visible_if", "enabled_if").contains(k)).findFirst().get();
            String got;
            try { List<dve> l = conditionals(build(i)); got = l.isEmpty() ? "no condition" : state(l.get(0)); } catch (IllegalArgumentException e) { got = "refused: " + e.getMessage(); }
            is("on a " + kind, got, "greyed out");
        }
    }

    /** What is in a row or a canvas follows it, and its own conditions under it. */
    static void containers() throws Throwable {
        set(SW, 1); set(N, 0.9);
        dve w = build(item("canvas", List.of(item("row", List.of(item("number", OTHER, "width", 50, "height", 16, "enabled_if", all(c(N, "above", 0.5))), Map.of("text", "B")))), "width", 100, "height", 40, "enabled_if", all(c(SW, "on", true))));
        List<dve> l = conditionals(w);
        dve outer = l.get(0), inner = l.get(1);
        is("outer, inner", state(outer) + " / " + state(inner), "shown / shown");
        set(SW, 0); run();
        is("outer greyed out", state(outer) + " / " + state(inner), "greyed out / shown");
        set(N, 0.1); run();
        is("inner too", state(outer) + " / " + state(inner), "greyed out / greyed out");
        set(N, 0.9); run();
        is("inner back, outer still greyed out", state(outer) + " / " + state(inner), "greyed out / shown");
        is("the mouse finds nothing inside", outer.a_(5.0, 5.0, 0), -1);
        set(SW, 1); run();
        is("both back", state(outer) + " / " + state(inner), "shown / shown");
    }

    /** Every widget's place and size are the same with a condition as without, shown, hidden or greyed out. */
    static void layout() throws Throwable {
        set(SW, 1);
        Map<String, Object> cond = all(c(SW, "on", true));
        for (String key : List.of("visible_if", "enabled_if")) {
            dve plain = build(items(null, null)), with = build(items(key, cond));
            place(plain); place(with);
            String want = sizes(plain);
            is(key + ": " + all(plain).size() + " widgets where they are without it", sizes(with), want);
            set(SW, 0); run(); place(with);
            is(key + " false: nothing moves", sizes(with), want);
            set(SW, 1); run();
        }
    }
    static Object[] items(String key, Object rule) {
        // nothing with text: its size needs a window
        Map<String, Object> small = item("canvas", List.of(item("box", true, "width", 7, "height", 9, "background", "Black", "x", 2, "y", 3)), "width", 30, "height", 20, "valign", "center"); small.keySet().removeAll(List.of("x", "y"));
        Map<String, Object> tall = item("canvas", List.of(item("line", "horizontal", "width", 11, "x", 1, "y", 5)), "width", 25, "height", 37, "background", "Black"); tall.keySet().removeAll(List.of("x", "y"));
        Map<String, Object> inner = item("row", new ArrayList<>(List.of(new HashMap<>(small), new HashMap<>(tall))), "gap", 3); inner.keySet().removeAll(List.of("x", "y"));
        List<Map<String, Object>> l = List.of(item("box", true, "width", 21, "height", 13, "background", "Black", "x", 111, "y", 7), item("line", "vertical", "height", 40, "x", 133, "y", 7),
                item("canvas", List.of(item("box", true, "width", 20, "height", 20, "background", "Black", "x", 5, "y", 6)), "width", 50, "height", 30, "x", 3, "y", 4),
                item("row", new ArrayList<>(List.of(small, tall, inner)), "width", 160, "padding", 4, "background", "Black", "x", 10, "y", 50));
        if (key != null) for (Map<String, Object> i : l) { i.put(key, rule); if (i.get("row") instanceof List<?> kids) for (Object k : kids) ((Map<String, Object>) k).put(key, rule); }
        return l.toArray();
    }
    static void place(dve w) { for (int pass = 0; pass < 3; pass++) { w.cfM(0L, 0L, w.rAd().FzB(), w.rAd().IwV()); lay(w); } } // rAd(): its preferred size
    static void lay(dve w) { w.iK_(); for (Object c : w.jm_()) if (c instanceof dve d) lay(d); }
    /** Every widget but ours: its class, and its place in the whole and size, in pixels. */
    static String sizes(dve w) { StringBuilder b = new StringBuilder(); sizes(w, 0, 0, b); return b.toString(); }
    static void sizes(dve w, long x, long y, StringBuilder b) {
        x += w.zab(); y += w.qTC(); // its place in its parent
        if (!CONDITIONAL.isInstance(w)) b.append(w.getClass().getSimpleName()).append('@').append(x).append(',').append(y).append(' ').append(w.Sxo()).append('x').append(w.yiX()).append("; ");
        for (Object c : w.jm_()) if (c instanceof dve d) sizes(d, x, y, b);
    }
}
