import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Knobs lined up in a row (Framework: Shell's RowAligner), one of them without a label: laid out by Bitwig's own group widget, the
 * knobs' centres and the values must stand on one line, and a row without any label must take no height for one. Boxes of a fixed
 * size stand in for the labels, knobs and values. In the default package, as Bitwig's classes are. Run by run.py.
 */
public final class HiddenLabelTest {
    static final sun.misc.Unsafe U;
    static { try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); U = (sun.misc.Unsafe) f.get(null); } catch (ReflectiveOperationException e) { throw new Error(e); } }
    static final Class<?> ROW, SPACER;
    static { try { ROW = Class.forName("bml.pluginpanels.internal.RowAligner"); SPACER = Class.forName("bml.pluginpanels.internal.Spacer"); } catch (ReflectiveOperationException e) { throw new Error(e); } }
    static boolean bad;

    static Object call(Class<?> c, String name, Object on, Class<?>[] types, Object... args) throws Throwable {
        Method m = c.getDeclaredMethod(name, types);
        m.setAccessible(true);
        try { return m.invoke(on, args); } catch (InvocationTargetException e) { throw e.getCause(); }
    }
    static dve box(long w, long h) throws Throwable { return (dve) call(SPACER, "create", null, new Class<?>[] { long.class, long.class }, w, h); }

    /** A widget's place in its parent, down: dve's own field. */
    static long y(dve w) throws Exception { Field f = dve.class.getDeclaredField("UZr"); f.setAccessible(true); return f.getLong(w); }

    static void is(String what, Object got, Object want) { boolean ok = got.equals(want); bad |= !ok; System.out.println((ok ? "OK   " : "FAIL ") + what + ": " + got + (ok ? "" : ", not " + want)); }

    /** The row's columns laid out, lined up, and laid out again; the last one's height. Each knob: {label height (0: hidden), knob size}. */
    static dve[][] row(long[]... knobs) throws Throwable {
        java.lang.reflect.Constructor<?> make = ROW.getDeclaredConstructor(String.class);
        make.setAccessible(true);
        Object row = make.newInstance("test");
        dve[][] out = new dve[knobs.length][];
        for (int i = 0; i < knobs.length; i++) {
            dve label = knobs[i][0] == 0 ? null : box(60, knobs[i][0]), knob = box(knobs[i][1], knobs[i][1]), value = box(30, 12);
            dve column = (dve) call(ROW, "column", row, new Class<?>[] { String.class, dve.class, dve.class, dve.class }, "knob " + i, label, knob, value);
            out[i] = new dve[] { column, label, knob, value };
        }
        for (int pass = 0; pass < 2; pass++) {
            for (dve[] c : out) { c[0].cfM(0L, 0L, 80L, 200L); c[0].iK_(); } // cfM(x, y, w, h); iK_(): lay out the children
            if (pass == 0) call(ROW, "align", row, new Class<?>[] { boolean.class }, true);
        }
        is("nothing left to line up", call(ROW, "align", row, new Class<?>[] { boolean.class }, false), false);
        return out;
    }

    public static void main(String[] a) {
        try { test(); } catch (Throwable t) { bad = true; System.out.println("FAIL " + t); t.printStackTrace(System.out); }
        System.out.flush();
        Runtime.getRuntime().halt(bad ? 1 : 0);
    }

    static void test() throws Throwable {
        // Bitwig's application object, made without its constructor: only asked whether this is its thread
        Class<?> app = MethodHandles.lookup().defineClass(ClassFile.of().build(ClassDesc.of("StandInApp"), c -> c.withSuperclass(ClassDesc.of("dpN"))));
        Field one = dpN.class.getDeclaredField("cfM");
        U.putObject(U.staticFieldBase(one), U.staticFieldOffset(one), U.allocateInstance(app));

        dve[][] both = row(new long[] { 12, 34 }, new long[] { 0, 20 });
        is("with a labelled knob beside it, the labelled knob's top", y(both[0][2]), 12L);
        is("the unlabelled knob's top (its centre on the other's)", y(both[1][2]), 19L);
        is("their values' tops", y(both[0][3]) + " " + y(both[1][3]), "46 46");
        dve[][] none = row(new long[] { 0, 34 }, new long[] { 0, 20 });
        is("no labels in the row: the knobs' tops", y(none[0][2]) + " " + y(none[1][2]), "0 7");
        is("their values' tops", y(none[0][3]) + " " + y(none[1][3]), "34 34");
    }
}
