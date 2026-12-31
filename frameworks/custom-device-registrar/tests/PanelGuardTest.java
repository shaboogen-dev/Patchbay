import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Set;

import bitwig.obf.RlL; // a panel item
import bitwig.obf.aQC; // the panel being built
import bitwig.obf.aQr; // Bitwig's builder of one kind of panel item
import bitwig.obf.dtS; // Bitwig's plain pane
import bitwig.obf.dve; // a widget

/**
 * Offline test of the panel-item hook's guard (NitroRegistration.panelItem, PanelGuard), with Bitwig's own classes and
 * no Bitwig launch. When Bitwig's own builder throws for an item (as its box builder does for a child with no layout),
 * the hook must not throw: the loader's fallback for a hook that throws is Bitwig's original call again, which throws
 * the same way on Bitwig's GUI thread and closes Bitwig. The hook skips the item with an empty pane instead and logs it
 * once per file. A builder that works is passed through untouched.
 *
 * Built like PanelBindingTest, against the modkit's compile jar, finished by the modkit, and run with the framework's
 * built helper jar and Bitwig 6.1.4's own jars, read only:
 *
 *   javac -cp "bitwig614-compile.jar;bml-api.jar" -d out tests/PanelGuardTest.java
 *   java -jar bml-modkit.jar finish out out/hooks.json bitwig614.jar libs614.jar
 *   java -cp "out;helper.jar;bitwig614.jar;libs614.jar;bml-api.jar;<notifications helper.jar>" PanelGuardTest
 *
 * Prints PANEL_GUARD_OK, or the failures and exits 1.
 */
public final class PanelGuardTest {
    /** Bitwig's box builder on a box whose child has no layout: the NullPointerException of 9 Dec. */
    static final class ThrowingBuilder extends aQr {
        int calls;

        @Override
        public dve cfM(RlL item, aQC host) {
            calls++;
            throw new NullPointerException("Cannot invoke \"Qhz.sxw()\" because \"<local4>\" is null");
        }

        @Override
        public String cfM(RlL item) { return "Box"; }
    }

    /** A builder that works, returning its widget. */
    static final class WorkingBuilder extends aQr {
        final dve widget;

        WorkingBuilder(dve widget) { this.widget = widget; }

        @Override
        public dve cfM(RlL item, aQC host) { return widget; }

        @Override
        public String cfM(RlL item) { return "Box"; }
    }

    static int failures;

    static void expect(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failures++;
    }

    /** A panel item that isn't one of ours (a plain help ID) and has no panel to name. */
    static RlL item() {
        return (RlL) Proxy.newProxyInstance(PanelGuardTest.class.getClassLoader(), new Class<?>[] {RlL.class},
            (proxy, method, args) -> {
                Class<?> r = method.getReturnType();
                if (r == String.class) return "box";
                if (r == boolean.class) return false;
                if (r == int.class) return 0;
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return null;
            });
    }

    static aQC host() {
        return (aQC) Proxy.newProxyInstance(PanelGuardTest.class.getClassLoader(), new Class<?>[] {aQC.class},
            (proxy, method, args) -> method.getReturnType() == boolean.class ? false : null);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Class<?> hooks = Class.forName("bml.nitro.internal.NitroRegistration");
        Method panelItem = hooks.getDeclaredMethod("panelItem", aQr.class, RlL.class, aQC.class);
        Class<?> guard = Class.forName("bml.nitro.internal.PanelGuard");
        Field loggedField = guard.getDeclaredField("LOGGED");
        loggedField.setAccessible(true);
        Set<String> logged = (Set<String>) loggedField.get(null);

        RlL item = item();
        aQC host = host();

        ThrowingBuilder broken = new ThrowingBuilder();
        Object result = null;
        boolean threw = false;
        try {
            result = panelItem.invoke(null, broken, item, host);
        } catch (java.lang.reflect.InvocationTargetException e) {
            threw = true;
            System.out.println("     the hook threw: " + e.getCause());
        }
        expect(!threw, "Bitwig's builder throws: the hook doesn't (so the loader never makes the failing call again)");
        expect(broken.calls == 1, "Bitwig's builder was called once, not again");
        expect(result instanceof dtS, "the item is skipped with Bitwig's plain empty pane (" + (result == null ? "null" : result.getClass().getName()) + ")");
        expect(logged.size() == 1, "the failure is logged for its file");

        Object again = panelItem.invoke(null, broken, item, host);
        expect(again instanceof dtS && logged.size() == 1, "again: skipped, and logged once only for the file");

        dve widget = alloc(dtS.class);
        Object passed = panelItem.invoke(null, new WorkingBuilder(widget), item, host);
        expect(passed == widget, "a builder that works: its widget, untouched");

        System.out.println(failures == 0 ? "PANEL_GUARD_OK" : "PANEL_GUARD_FAIL " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    /** An instance without running Bitwig's widget constructor; the test only compares it. */
    static <T> T alloc(Class<T> type) throws Exception {
        Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Object unsafe = f.get(null);
        return type.cast(unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    }
}
