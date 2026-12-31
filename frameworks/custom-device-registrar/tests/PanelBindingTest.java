import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;

import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dve; // a widget
import bitwig.obf.dvX; // Bitwig's "widget" class: a plain widget's properties

/**
 * Offline test of the panel-item hook's widget test (PanelItems.bindable), with Bitwig's own widget classes: no Bitwig
 * launch. A widget a mod's factory returns must give Bitwig the panel item's "shown", "enabled" and tooltip; a plain
 * widget that doesn't name its class (Bitwig's OzW(), which Bitwig's base widget leaves throwing) is refused, disposed
 * and logged once for its kind, so the hook falls back to Bitwig's own group instead of Bitwig throwing on its GUI
 * thread. A widget that names its class passes.
 *
 * Built like a mod, against the modkit's compile jar (Bitwig 6.1.4 names), then finished by the modkit (bitwig.obf.X
 * back to X), and run with the framework's built helper jar and Bitwig 6.1.4's own jars, read only:
 *
 *   javac -cp "bitwig614-compile.jar;bml-api.jar" -d out tests/PanelBindingTest.java
 *   java -jar bml-modkit.jar finish out out/hooks.json bitwig614.jar libs614.jar
 *   java -cp "out;helper.jar;bitwig614.jar;libs614.jar;bml-api.jar;<notifications helper.jar>" PanelBindingTest
 *
 * Prints PANEL_BINDING_OK, or the failures and exits 1.
 */
public final class PanelBindingTest {
    /** A mod's mistake: a plain widget that doesn't name its class. Bitwig's binding would throw for it. */
    static final class BrokenWidget extends dve {
        boolean disposed;

        @Override
        public void iy_() { disposed = true; } // iy_(): dispose

        @Override
        public dve MJ() { return this; }

        @Override
        public dns UZr() { return this; }
    }

    /** The same widget, naming Bitwig's "widget" class, as Grid Device Builder's regions do. */
    static final class GoodWidget extends dve {
        boolean disposed;

        @Override
        public dvX OzW() { return dvX.Grk; }

        @Override
        public void iy_() { disposed = true; }

        @Override
        public dve MJ() { return this; }

        @Override
        public dns UZr() { return this; }
    }

    static int failures;

    static void expect(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failures++;
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Class<?> items = Class.forName("bml.nitro.internal.items.PanelItems");
        Method bindable = items.getDeclaredMethod("bindable", dve.class, String.class);
        bindable.setAccessible(true);
        Field logged = items.getDeclaredField("unbindable");
        logged.setAccessible(true);
        Set<String> once = (Set<String>) logged.get(null);
        String marker = "nitro.item:broken-kind device=x region=r1";

        // Bitwig itself, without the hook's test: the binding throws (r20's crash)
        BrokenWidget raw = alloc(BrokenWidget.class);
        boolean threw = false;
        try {
            raw.DQO(); // DQO(): what Bitwig takes right after the hook returns
        } catch (IllegalStateException e) {
            threw = true;
        }
        expect(threw, "Bitwig's own binding throws for a plain widget that doesn't name its class");

        BrokenWidget broken = alloc(BrokenWidget.class);
        boolean result;
        try {
            result = (boolean) bindable.invoke(null, broken, marker);
        } catch (Throwable t) {
            result = true;
            expect(false, "the hook's test doesn't throw: " + t);
        }
        expect(!result, "the hook refuses it: Bitwig's own group stands in");
        expect(broken.disposed, "the refused widget is disposed");
        expect(once.contains("broken-kind"), "the failure is logged for its kind");
        BrokenWidget again = alloc(BrokenWidget.class);
        expect(!(boolean) bindable.invoke(null, again, marker) && once.size() == 1, "again: refused, and logged once only (one entry for the kind)");

        GoodWidget good = alloc(GoodWidget.class);
        expect((boolean) bindable.invoke(null, good, "nitro.item:good-kind") && !good.disposed && !once.contains("good-kind"),
                "a widget that names its class passes, untouched");

        System.out.println(failures == 0 ? "PANEL_BINDING_OK" : "PANEL_BINDING_FAIL " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    /** An instance without running Bitwig's widget constructor (it wants a running UI); the test only binds it. */
    static <T> T alloc(Class<T> type) throws Exception {
        Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Object unsafe = f.get(null);
        return type.cast(unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    }
}
