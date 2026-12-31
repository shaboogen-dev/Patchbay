import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.bitwig.flt.control_surface.values.RangedValueTarget;
import com.bitwig.flt.control_surface.values.ValueAtomParameterTarget;
import com.bitwig.flt.document.core.master.g2L; // a project
import com.bitwig.flt.document.core.master.device.AxS; // a device in a project
import com.bitwig.flt.document.core.master.device.ISf; // a device chain
import com.bitwig.flt.document.core.master.device.IcG; // a Grid patch
import com.bitwig.flt.document.core.master.device.rSf; // a module
import com.bitwig.ramona.core.oDc; // a document object
import com.bitwig.ramona.core.zjj; // walks everything in one
import gridbuilder.host.BitwigCodec;

/**
 * A Grid module's parameters are read the same outside a project (Bitwig draws the browser's picture of a module file from
 * a module loaded on its own) as inside one. Every module of Bitwig's library: each numeric, on/off and choice parameter's
 * steps, names, value and text, from a module on its own, against Bitwig's own target for the same parameter of the module in an
 * FX Grid of a project. Run by run.py.
 */
public final class DetachedParamTest {
    public static void main(String[] a) {
        new Thread(null, () -> {
            try { test(new File(System.getProperty("installationRoot"))); } catch (Throwable e) { System.out.println("FAIL " + e); e.printStackTrace(System.out); }
            System.out.flush();
            Runtime.getRuntime().halt(0);
        }, "document", 1L << 28).start();
    }

    /** The parameters of a module Framework: Shell shows: decimals (hSh), on/offs (Fbf), choices (zKO) and whole numbers (VR3). */
    static List<v3U> params(oDc module) {
        List<v3U> out = new ArrayList<>();
        zjj.MRY(module, v3U.class, null, x -> { if (x instanceof hSh || x instanceof Fbf || x instanceof zKO || x instanceof VR3) out.add((v3U) x); });
        return out;
    }

    /** The framework's own class for a parameter, which is package-private; this class, without a package as Bitwig's are, calls it by name. */
    static Object param(String method, Object on, Class<?>[] types, Object... args) throws Throwable {
        java.lang.reflect.Method m = Class.forName("bml.pluginpanels.internal.Param").getDeclaredMethod(method, types);
        m.setAccessible(true);
        try { return m.invoke(on, args); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
    }

    static final StringBuilder TEXTS = new StringBuilder(); // each parameter's name and value text, as read

    static String read(v3U atom) throws Throwable {
        Class<?>[] none = {}, one = { double.class };
        Object p = param("of", null, new Class<?>[] { v3U.class }, atom);
        double n = (double) param("normalized", p, none);
        foz quiet = e -> { }; // a listener, as a dropdown or a toggle adds its own
        param("listen", p, new Class<?>[] { foz.class }, quiet);
        param("unlisten", p, new Class<?>[] { foz.class }, quiet);
        TEXTS.append(param("name", p, none)).append(' ').append(param("display", p, none)).append('\n');
        return param("steps", p, none) + " " + String.join("|", (String[]) param("stepNames", p, none)) + " " + n + " "
                + param("fromNormalized", p, one, 0.25) + " " + param("toNormalized", p, one, (double) param("fromNormalized", p, one, n));
    }

    static String bitwigs(v3U atom) {
        RangedValueTarget v = ValueAtomParameterTarget.createForAtom(atom).getValueTarget();
        double n = v.getCurrentNormalizedValue();
        return (v.isContinuous() ? 0 : Math.max(0, v.discreteValueCount())) + " " + (v.discreteValueNames() == null ? "" : String.join("|", v.discreteValueNames())) + " " + n + " "
                + v.normalizedValueToValue(0.25) + " " + v.valueToNormalizedValue(v.normalizedValueToValue(n));
    }

    @SuppressWarnings("unchecked")
    static <T> T first(oDc o, Class<T> c) {
        List<T> out = new ArrayList<>();
        zjj.MRY(o, c, null, x -> out.add((T) x));
        return out.get(0);
    }

    static void test(File root) throws Throwable {
        GdbHarness.scan(new File(root, "Library/modules"));
        GdbHarness.scan(new File(root, "Library/devices"));
        File tmp = new File("jt").getAbsoluteFile();
        tmp.mkdirs();
        GdbHarness.firstEnum = true;
        GdbHarness.boot(tmp);
        iPC.cfM(new iPC(48000, 256));
        g2L project = g2L.cfM("", "Detached");
        ISf chain = first(project, ISf.class);
        chain.cfM(AxS.TMF(BitwigCodec.uuid(new File(root, "Library/devices/FX Grid.bwdevice"))), 0);
        IcG grid = first(project, IcG.class);
        int modules = 0, read = 0, left = 0, wrong = 0;
        File[] files = new File(root, "Library/modules").listFiles((d, n) -> n.endsWith(".bwmodule"));
        java.util.Arrays.sort(files);
        for (File f : files) {
            UUID id = BitwigCodec.uuid(f);
            rSf alone, placed;
            try {
                alone = rSf.lYc(id);
                placed = rSf.lYc(id);
                grid.FzB(placed); // FzB(item): adds it to the patch, and so to the project
            } catch (Throwable t) {
                left++; // the FX Grid doesn't take it, or the offline project can't load it
                continue;
            }
            List<v3U> own = params(alone), in = params(placed);
            modules++;
            if (own.size() != in.size()) { System.out.println("FAIL " + f.getName() + ": " + own.size() + " parameters alone, " + in.size() + " in a project"); wrong++; continue; }
            for (int i = 0; i < own.size(); i++) {
                String want = bitwigs(in.get(i)), alonev, inside;
                TEXTS.setLength(0);
                try { alonev = read(own.get(i)); } catch (Throwable t) { alonev = t.toString(); }
                String text = TEXTS.toString();
                TEXTS.setLength(0);
                inside = read(in.get(i));
                if (!text.equals(TEXTS.toString())) alonev += " shown as " + text;
                read++;
                if (!want.equals(alonev) || !want.equals(inside)) {
                    if (wrong++ < 5) System.out.println("FAIL " + f.getName() + " " + in.get(i).ay_() + ": Bitwig " + want + "\n     alone " + alonev + "\n     in a project " + inside);
                }
            }
        }
        System.out.println((wrong == 0 && modules > 150 && read > 500 ? "OK   " : "FAIL ") + modules + " modules, " + read + " parameters read alone and in a project, " + wrong + " wrong, " + left + " modules left out");
    }
}
