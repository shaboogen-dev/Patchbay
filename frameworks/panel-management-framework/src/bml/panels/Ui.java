package bml.panels;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Each mod's Interface values (Panels.ui), and the values in effect: the bar order (the first mod
 * by mod ID with one, else the theme's, else Bitwig's) and the frame rules (the theme's keys, then
 * the mods' rules by mod ID). Not part of the API.
 */
final class Ui implements Interface {
    static final List<String> STOCK_ROWS = List.of(HEADER, MAIN, FOOTER);

    private static final Map<String, Ui> BY_MOD = new TreeMap<>(); // by mod ID
    private static boolean started; // a window was built: a changed rule redraws Bitwig
    private static String overruled; // the conflict last logged

    private final String modId;
    private volatile List<String> bars;
    private volatile FrameRule rule;
    private final Map<String, String> values = new HashMap<>(); // guarded by Ui.class

    private Ui(String modId) {
        this.modId = modId;
    }

    static synchronized Ui of(String modId) {
        return BY_MOD.computeIfAbsent(modId, Ui::new);
    }

    @Override
    public void barOrder(String... rows) {
        bars = rows == null || rows.length == 0 ? null : rows("mod " + modId, Arrays.asList(rows));
    }

    @Override
    public void frameRule(FrameRule rule) {
        this.rule = rule;
        Shapes.rulesChanged();
        boolean redraw;
        synchronized (Ui.class) {
            redraw = started;
        }
        if (redraw) Shapes.redrawSoon();
    }

    @Override
    public void value(String key, String value) {
        String k = key == null ? "" : key.trim();
        if (!ThemeKeys.knownKey(k)) {
            Registry.LOG.log("mod " + modId + ": no interface value called \"" + key + "\""
                    + (k.equals("bars") ? " (the bar order is barOrder)" : "") + "; ignored");
            return;
        }
        synchronized (Ui.class) {
            if (value == null) values.remove(k);
            else values.put(k, value.trim());
        }
        ThemeKeys.valuesChanged();
    }

    /** The mods' values in effect, per key: the first mod by mod ID that gives one. */
    static synchronized Map<String, String> modValues() {
        Map<String, String> all = new HashMap<>();
        for (Ui ui : BY_MOD.values()) for (Map.Entry<String, String> e : ui.values.entrySet()) all.putIfAbsent(e.getKey(), e.getValue());
        return all;
    }

    /** Whether a window has been built (a changed value redraws Bitwig). */
    static synchronized boolean started() {
        return started;
    }

    /** The rows in order, every row once: the named ones, then the others in Bitwig's order. Unknown names are logged and left out. */
    static List<String> rows(String who, List<String> named) {
        List<String> order = new ArrayList<>();
        for (String row : named) {
            String r = row == null ? "" : row.trim().toLowerCase();
            if (!STOCK_ROWS.contains(r)) Registry.LOG.log(who + ": no bar called \"" + row + "\" (header, main, footer); left out");
            else if (!order.contains(r)) order.add(r);
        }
        for (String r : STOCK_ROWS) if (!order.contains(r)) order.add(r);
        return List.copyOf(order);
    }

    /** The bar order for a window being built, or null for Bitwig's: the mods have declared and the theme's folder is followed first. */
    static List<String> barOrder() {
        Registry.views(); // the mods have declared (their providers run once)
        ThemeKeys.followFolder(); // a window is being built: the theme's folder as Themes names it now
        synchronized (Ui.class) {
            started = true;
        }
        return inEffect();
    }

    /** The bar order in effect now, or null for Bitwig's, from the values already read: the user's option, the first mod's, the theme's. */
    static List<String> inEffect() {
        List<String> chosen = InterfaceOptions.barOrder();
        if (chosen != null) return chosen.equals(STOCK_ROWS) ? null : chosen;
        Ui first = null;
        List<String> others = new ArrayList<>();
        synchronized (Ui.class) {
            for (Ui ui : BY_MOD.values()) {
                if (ui.bars == null) continue;
                if (first == null) first = ui;
                else others.add(ui.modId);
            }
        }
        if (first != null) {
            if (!others.isEmpty()) {
                String conflict = first.modId + " over " + others;
                synchronized (Ui.class) {
                    if (!conflict.equals(overruled)) {
                        overruled = conflict;
                        Registry.LOG.log("bar order: mod " + first.modId + "'s order is used; " + others + " also give one");
                    }
                }
            }
            return first.bars.equals(STOCK_ROWS) ? null : first.bars;
        }
        List<String> theme = ThemeKeys.current().bars();
        return theme == null || theme.equals(STOCK_ROWS) ? null : theme;
    }

    /** The mods' frame rules, by mod ID. */
    static synchronized FrameRule[] rules() {
        List<FrameRule> list = new ArrayList<>();
        for (Ui ui : BY_MOD.values()) if (ui.rule != null) list.add(ui.rule);
        return list.toArray(new FrameRule[0]);
    }

    /** The mod whose rule it is, for the log. */
    static synchronized String ruleOwner(FrameRule rule) {
        for (Ui ui : BY_MOD.values()) if (ui.rule == rule) return ui.modId;
        return "?";
    }
}
