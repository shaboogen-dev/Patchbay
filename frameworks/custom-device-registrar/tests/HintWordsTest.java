import static java.lang.constant.ConstantDescs.*;

import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import com.bitwig.base.geom.BZG;

import bml.nitro.widget.Canvas;
import bml.nitro.widget.CustomWidget;
import bml.nitro.widget.CustomWidget.Gesture;
import bml.nitro.widget.CustomWidget.Pointer;

/**
 * Offline test of the finished words of a widget's hints ("DOUBLE-CLICK Set to default"): Bitwig 6.1.4's own code asks for them on a
 * mouse move (dpl.FzB(window, x, y)) and writes them (drf), over a stand-in window whose only content is a custom widget. In the
 * default package, as Bitwig's classes are.
 *
 *   javac -cp "helper.jar;bitwig614.jar;libs614.jar" -d out tests/HintWordsTest.java
 *   java -cp "out;helper.jar;bitwig614.jar;libs614.jar" HintWordsTest
 *
 * Prints HINT_WORDS_OK, or HINT_WORDS_FAIL with the failures, and exits 1.
 */
public final class HintWordsTest {
    static int n, bad;
    static BiFunction<Pointer, Gesture, String> hint;
    static Object bridge;
    static Method press;

    static final sun.misc.Unsafe U;
    static { try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); U = (sun.misc.Unsafe) f.get(null); } catch (ReflectiveOperationException e) { throw new Error(e); } }

    static CustomWidget widget() {
        return new CustomWidget() {
            @Override public void paint(Canvas g) { }
            @Override public String hint(Pointer p, Gesture g) { return hint.apply(p, g); }
            @Override public Drag press(Pointer p) { return new Drag() { }; }
        };
    }

    static drX handler(eoW b, double x, double y, eoV m, int clicks) {
        try { return (drX) press.invoke(bridge, b, x, y, m, clicks); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    /** Where the stand-in window is: at 0, 0. */
    static BZG origin() { return new BZG(0, 0); }

    /** A class of Bitwig's with a few methods replaced, made here: written as source it would have to implement every abstract one. */
    static Class<?> standIn(String name, Class<?> of, Consumer<ClassBuilder> methods) throws Exception {
        return MethodHandles.lookup().defineClass(ClassFile.of().build(ClassDesc.of(name), c -> { c.withSuperclass(of.describeConstable().get()); methods.accept(c); }));
    }
    static void method(ClassBuilder c, String name, MethodTypeDesc type, Consumer<CodeBuilder> code) { c.withMethodBody(name, type, ClassFile.ACC_PUBLIC, code); }

    /** Bitwig's window as far as its hint building asks: one widget over all of it, which is ours. */
    static Class<?> window() throws Exception {
        ClassDesc me = ClassDesc.of("HintWordsTest"), box = BZG.class.describeConstable().get();
        MethodTypeDesc at = MethodTypeDesc.of(CD_boolean, CD_double, CD_double), press = MethodTypeDesc.of(ClassDesc.of("drX"), ClassDesc.of("eoW"), CD_double, CD_double, ClassDesc.of("eoV"), CD_int);
        return standIn("StandInWindow", duG.class, c -> {
            method(c, "TtY", at, b -> b.iconst_1().ireturn());                               // the pointer is in it
            method(c, "g_", at, b -> b.iconst_1().ireturn());
            method(c, "ZTl", MethodTypeDesc.of(CD_boolean), b -> b.iconst_1().ireturn());    // it is on screen
            method(c, "ihs", MethodTypeDesc.of(box), b -> b.invokestatic(me, "origin", MethodTypeDesc.of(box)).areturn());
            method(c, "MRY", press, b -> b.aload(1).dload(2).dload(4).aload(6).iload(7).invokestatic(me, "handler", press).areturn());
        });
    }

    /** Bitwig's application object; its two calls here only time the search. */
    static Class<?> app() throws Exception {
        return standIn("StandInApp", dpN.class, c -> { for (String m : new String[] { "XHZ", "MIB" }) method(c, m, MethodTypeDesc.of(CD_void), CodeBuilder::return_); });
    }

    static Object mouse, window;
    static Method build;

    /** The status bar's hints with the pointer over the widget, in Bitwig's words, in its order, " | " between them; "" for none. */
    static String words(BiFunction<Pointer, Gesture, String> h) throws Exception { hint = h; return ask(10, 5); }
    static String ask(double x, double y) throws Exception {
        drf r = (drf) build.invoke(mouse, window, x, y);
        return r == null ? "" : r.toString().replaceAll("  +", " | ");
    }

    /** Bitwig's objects for {@link #ask}, over {@link #bridge}. */
    static void setup() throws Exception {
        press = bridge.getClass().getDeclaredMethod("press", eoW.class, double.class, double.class, eoV.class, int.class); press.setAccessible(true);
        mouse = U.allocateInstance(dpl.class); window = U.allocateInstance(window());
        build = dpl.class.getDeclaredMethod("FzB", duG.class, double.class, double.class); build.setAccessible(true);
        // Bitwig's application object, with every on/off preference off
        Object app = U.allocateInstance(app()); InvocationHandler off = (p, m, x) -> m.getReturnType() == boolean.class ? false : null;
        for (Field f : dpN.class.getDeclaredFields()) if (f.getType() == AQw.class && !Modifier.isStatic(f.getModifiers()))
            U.putObject(app, U.objectFieldOffset(f), Proxy.newProxyInstance(HintWordsTest.class.getClassLoader(), new Class<?>[] { AQw.class }, off));
        Field one = dpN.class.getDeclaredField("cfM"); U.putObject(U.staticFieldBase(one), U.staticFieldOffset(one), app);
    }

    static void is(String what, String got, String want) { n++; if (!got.equals(want)) { bad++; System.out.println("FAIL " + what + ": \"" + got + "\", not \"" + want + "\""); } }

    public static void main(String[] a) throws Exception {
        for (Constructor<?> c : Class.forName("bml.nitro.widget.HostBridge").getDeclaredConstructors()) if (c.getParameterTypes()[2] == List.class) {
            c.setAccessible(true);
            bridge = c.newInstance(widget(), Map.of(), List.of(), (Runnable) () -> { }, (Consumer<String>) System.out::println);
        }
        setup();
        try {
            is("a click", words((p, g) -> g == Gesture.CLICK ? "Browse" : null), "CLICK Browse");
            is("a double-click", words((p, g) -> g == Gesture.DOUBLE_CLICK ? "Set to default" : null), "DOUBLE-CLICK Set to default");
            is("a drag", words((p, g) -> g == Gesture.DRAG ? "Change Order" : null), "DRAG Change Order");
            is("all three", words((p, g) -> switch (g) { case CLICK -> "Select"; case DOUBLE_CLICK -> "Rename Path"; case DRAG -> "Change Order"; }), "CLICK Select | DRAG Change Order | DOUBLE-CLICK Rename Path");
            is("with Shift", words((p, g) -> p.shift() ? switch (g) { case CLICK -> "Add"; case DOUBLE_CLICK -> "Reset all"; case DRAG -> "Fine"; } : null), "SHIFT+CLICK Add | SHIFT+DRAG Fine | SHIFT+DOUBLE-CLICK Reset all");
            is("another text with Shift", words((p, g) -> g == Gesture.DOUBLE_CLICK ? (p.shift() ? "Reset all" : "Reset") : null), "DOUBLE-CLICK Reset | SHIFT+DOUBLE-CLICK Reset all");
            is("another drag with Ctrl", words((p, g) -> g == Gesture.DRAG ? (p.control() ? "Copy" : "Move") : null), "DRAG Move | CTRL+DRAG Copy");
            is("none", words((p, g) -> null), "");
            // during the drag of a double-click's second press, as Bitwig asks then: count 0, for the modifiers held
            hint = (p, g) -> g == Gesture.CLICK ? "Select" : g == Gesture.DOUBLE_CLICK ? "Rename Path" : "Change Order";
            drX second = handler(eoW.cfM, 10, 5, eoV.Hnt, 1); second.cfM(new dJH(null, null, 0, eoV.Hnt, false, epa.MRY, 10, 5, 10, 5, 10, 5, 0, 0, eoW.cfM, 1, false, false, 1));
            drf during = new drf(drg.MRY); second.cfM(10, 5, eoW.cfM, eoV.Hnt, 0, during);
            is("during a drag from the second press", during.toString(), "DRAG Change Order");
        } catch (InvocationTargetException e) { e.getCause().printStackTrace(System.out); bad++; }
        System.out.println(bad == 0 ? "HINT_WORDS_OK " + n + " checks" : "HINT_WORDS_FAIL");
        if (bad > 0) System.exit(1);
    }
}
