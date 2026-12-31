package bml.nitro.widget;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Framework: Interface's status bar pairs (bml.panels.StatusBar, 0.4.0-dev.20 and later), reached without a
 * prerequisite: by reflection, through this class's own class loader, as Interface's README describes. Without
 * Interface (or before it has a status bar with its row for extra pairs) nothing is attached, and the status bar shows
 * the one pair Bitwig shows itself.
 */
final class StatusLink {
    private static final Method PAIRS, AVAILABLE, REFRESH;
    private static final Class<?> PAIRS_TYPE;
    private static final Constructor<?> PAIR;

    static {
        Method pairs = null, available = null, refresh = null;
        Class<?> type = null;
        Constructor<?> pair = null;
        try {
            ClassLoader cl = StatusLink.class.getClassLoader();
            Class<?> bar = Class.forName("bml.panels.StatusBar", true, cl);
            type = Class.forName("bml.panels.StatusPairs", false, cl);
            pair = Class.forName("bml.panels.StatusPair", false, cl).getConstructor(String.class, String.class);
            pairs = bar.getMethod("pairs", Object.class, type);
            available = bar.getMethod("available");
            refresh = bar.getMethod("refresh");
        } catch (Throwable t) {   // Interface not installed, not turned on, or older than 0.4.0-dev.20
            pairs = available = refresh = null; type = null; pair = null;
        }
        PAIRS = pairs; AVAILABLE = available; REFRESH = refresh; PAIRS_TYPE = type; PAIR = pair;
    }

    private StatusLink() {
    }

    /** Whether extra pairs show: Interface is there and its status bar has the row for them. */
    static boolean available() {
        try { return AVAILABLE != null && Boolean.TRUE.equals(AVAILABLE.invoke(null)); } catch (Throwable t) { return false; }
    }

    /**
     * Gives a widget or a drag (the object Bitwig's status bar shows) extra pairs after its own: {name, value} each, asked
     * for on Bitwig's UI thread whenever the status bar shows it. True if attached.
     */
    static boolean attach(Object widgetOrDrag, Supplier<List<String[]>> pairs) {
        if (PAIRS == null || widgetOrDrag == null || !available()) return false;
        try {
            Object source = Proxy.newProxyInstance(PAIRS_TYPE.getClassLoader(), new Class<?>[] { PAIRS_TYPE }, (proxy, m, args) -> switch (m.getName()) {
                case "pairs" -> pairs(pairs);
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "custom widget status pairs";
                default -> null;
            });
            PAIRS.invoke(null, widgetOrDrag, source);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Asks the status bars for their pairs again (a value changed under the pointer). */
    static void refresh() {
        if (REFRESH == null) return;
        try { REFRESH.invoke(null); } catch (Throwable ignored) { }
    }

    private static List<Object> pairs(Supplier<List<String[]>> pairs) {
        List<Object> out = new ArrayList<>();
        try {
            List<String[]> got = pairs.get();
            if (got != null) for (String[] p : got) if (p != null && p.length == 2 && !p[0].isEmpty()) out.add(PAIR.newInstance(p[0], p[1]));
        } catch (Throwable ignored) { }
        return out;
    }
}
