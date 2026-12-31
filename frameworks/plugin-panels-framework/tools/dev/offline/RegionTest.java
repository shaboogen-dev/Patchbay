import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.bitwig.flt.document.core.master.device.rSf; // a module
import com.bitwig.ramona.core.oDc; // a document object
import com.bitwig.ramona.core.zjj; // walks everything in one
import gridbuilder.host.BitwigCodec;

/**
 * A region of Shell controls (DevicePanels) on a Grid module loaded on its own, as Bitwig draws the browser's picture of a module
 * file: every control is there with a meter among them, the meter's place empty; and a toggle with {@code "label": false}
 * has no text, one without a label its parameter's name. In the default package, as Bitwig's classes are. Run by run.py.
 */
public final class RegionTest {
    static boolean bad;
    static void is(String what, Object got, Object want) { boolean ok = got.equals(want); bad |= !ok; System.out.println((ok ? "OK   " : "FAIL ") + what + ": " + got + (ok ? "" : ", not " + want)); }

    public static void main(String[] a) {
        new Thread(null, () -> {
            try { test(new File(System.getProperty("installationRoot"))); } catch (Throwable e) { bad = true; System.out.println("FAIL " + e); e.printStackTrace(System.out); }
            System.out.flush();
            Runtime.getRuntime().halt(bad ? 1 : 0);
        }, "document", 1L << 28).start();
    }

    /** Every widget in {@code w}, itself first. */
    static void all(dve w, List<dve> out) { out.add(w); for (Object c : w.jm_()) if (c instanceof dve d) all(d, out); } // jm_(): its children

    static void test(File root) throws Throwable {
        GdbHarness.scan(new File(root, "Library/modules"));
        File tmp = new File("rt").getAbsoluteFile();
        tmp.mkdirs();
        GdbHarness.firstEnum = true;
        GdbHarness.boot(tmp);
        // Bitwig's application object, made without its constructor, holding Bitwig's own default theme
        sun.misc.Unsafe u = HiddenLabelTest.U;
        Class<?> app = java.lang.invoke.MethodHandles.lookup().defineClass(java.lang.classfile.ClassFile.of().build(java.lang.constant.ClassDesc.of("StandInApp"), c -> c.withSuperclass(java.lang.constant.ClassDesc.of("dpN"))));
        Object it = u.allocateInstance(app);
        java.lang.reflect.Field one = dpN.class.getDeclaredField("cfM");
        u.putObject(u.staticFieldBase(one), u.staticFieldOffset(one), it);
        deO classes = new deO();
        // Bitwig's theme, widget and button classes, as its application registers them
        eiK.cfM(classes); dnz.cfM(classes); dzs.cfM(classes); dBN.cfM(classes); dDx.cfM(classes); dLb.cfM(classes); dNU.cfM(classes); eaF.cfM(classes);
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("LaE")), classes);
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("Dah")), uJF.a_);   // its texts, untranslated
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("bB")), YBi.MRY(new File(root, "resources/fonts")).Ucl());   // Bitwig's font files, read only
        u.putObject(it, u.objectFieldOffset(dpN.class.getDeclaredField("qoU")), eiH.Coi());

        rSf module = rSf.lYc(BitwigCodec.uuid(new File(root, "Library/modules/Voice Stack Mix.bwmodule"))); // in no project
        Map<String, v3U> params = new HashMap<>();
        zjj.MRY((oDc) module, v3U.class, null, x -> { v3U p = (v3U) x; if (p.ay_() != null) params.put(p.ay_(), p); }); // ay_(): its ID

        List<Object> items = new ArrayList<>();
        items.add(Map.of("toggle", "ENABLE_1", "label", false, "x", 0, "y", 0, "width", 40));
        items.add(Map.of("toggle", "ENABLE_1", "x", 50, "y", 0, "width", 60));
        items.add(Map.of("toggle", "ENABLE_1", "label", "On", "x", 120, "y", 0, "width", 40));
        List<dve> plain = build(module, params, items);
        List<String> texts = new ArrayList<>();
        for (dve w : plain) if (w instanceof dAd t) texts.add(t.hQi()); // dAd: Bitwig's toggle button; hQi(): its text
        is("the toggles' texts: no label, none written, its own", texts, List.of("", params.get("ENABLE_1").fFs(), "On")); // fFs(): the name

        for (Map<String, Object> meter : List.<Map<String, Object>>of(Map.of("meter", "output", "x", 170, "y", 0), Map.of("meter", "output", "style", "level", "x", 170, "y", 0), Map.of("meter", "input", "x", 170, "y", 0))) {
            List<Object> with = new ArrayList<>(items);
            with.add(meter);
            String got;
            try { got = build(module, params, with).stream().filter(w -> w instanceof dAd).count() + " toggles"; } catch (IllegalArgumentException e) { got = "no controls at all: " + e.getMessage(); }
            is("with " + new java.util.TreeMap<>(meter), got, "3 toggles");
        }
    }

    static List<dve> build(rSf module, Map<String, v3U> params, List<Object> items) throws Throwable {
        Method spacer = Class.forName("bml.pluginpanels.internal.Spacer").getDeclaredMethod("create", long.class, long.class);
        spacer.setAccessible(true);
        Method m = Class.forName("bml.pluginpanels.internal.DevicePanels").getDeclaredMethod("build", Object.class, String.class, Map.class, String.class, Function.class, Object.class);
        try {
            List<dve> out = new ArrayList<>();
            all((dve) m.invoke(null, spacer.invoke(null, 200L, 60L), "test", Map.of("width", 200, "height", 60, "canvas", items), "test", (Function<String, Object>) params::get, module), out);
            return out;
        } catch (InvocationTargetException e) { throw e.getCause(); }
    }
}
