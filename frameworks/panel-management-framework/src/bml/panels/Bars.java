package bml.panels;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import bitwig.obf.dWb; // a column of widgets (a window's rows)
import bitwig.obf.dXA; // a gap in a column
import bitwig.obf.dve; // a widget

/**
 * The order of a window's top-level rows. Bitwig adds them to the window's column one by one while
 * it builds the window (header, main, footer); with an order in effect the framework holds them
 * back and adds all three in that order when the last arrives. Nothing is moved after it is added.
 * Bitwig's gaps between the rows (after the header, before the footer: the dark lines between the
 * bars and the panels) are held back too, and go only where the main row meets a bar, so stacked
 * bars have none above them or between them. The touch layout (the bottom bar as a side column)
 * keeps Bitwig's order. Not part of the API.
 */
final class Bars {
    static final int HEADER = 0, MAIN = 1, FOOTER = 2;
    /** Bitwig's gaps in a window's column: after the header (before main), before the footer (after main). */
    static final int GAP_AFTER_HEADER = 0, GAP_BEFORE_FOOTER = 1;

    /** Per column being built: its order and the rows held back so far. */
    private static final class Pending {
        final List<String> order;
        final dve[] rows = new dve[3];
        final Long[] gaps = new Long[2]; // Bitwig's gap sizes, null until Bitwig adds it

        Pending(List<String> order) {
            this.order = order;
        }
    }

    private static final Map<dWb, Pending> PENDING = new IdentityHashMap<>(); // Bitwig's UI thread only

    /** A window's row as built: kept weakly, for "is this widget in the header?" (outlines). */
    private record Built(WeakReference<dve> row, String name) {
    }

    private static volatile Built[] built = new Built[0]; // copy-on-write, read while painting
    /** The order the windows were last built with (null: Bitwig's); unset until a window is built. */
    private static volatile List<String> builtOrder;
    private static volatile boolean anyBuilt;

    private Bars() {
    }

    private static synchronized void record(int row, dve widget) {
        List<Built> next = new ArrayList<>();
        for (Built b : built) if (b.row().get() != null) next.add(b);
        next.add(new Built(new WeakReference<>(widget), Ui.STOCK_ROWS.get(row)));
        built = next.toArray(new Built[0]);
    }

    /** Whether the windows were built with another bar order than this one (null: Bitwig's). False before any window is built. */
    static boolean differsFromBuilt(List<String> order) {
        if (!anyBuilt) return false;
        List<String> was = builtOrder;
        return was == null ? order != null : !was.equals(order);
    }

    /** Whether the widget is inside one of the windows' rows named (walking up through its parents). */
    static boolean inRows(dve widget, Set<String> rows) {
        Built[] all = built;
        boolean previews = !PREVIEW_ROWS.isEmpty();
        if (all.length == 0 && !previews) return false;
        int depth = 0;
        for (dve w = widget; w != null && depth < 60; w = w.RbC(), depth++) { // RbC: its parent
            for (Built b : all) if (b.row().get() == w) return rows.contains(b.name());
            if (previews) {
                String preview;
                synchronized (PREVIEW_ROWS) {
                    preview = PREVIEW_ROWS.get(w);
                }
                if (preview != null) return rows.contains(preview);
            }
        }
        return false;
    }

    /** The preview card's mock bars (LookPreviews), by the row they stand for: drawn as that row's widgets. */
    private static final Map<dve, String> PREVIEW_ROWS = new WeakHashMap<>(); // guarded by itself

    /** A widget of the preview card that stands for one of a window's rows (Interface.HEADER, FOOTER). */
    static void previewRow(dve widget, String row) {
        synchronized (PREVIEW_ROWS) {
            PREVIEW_ROWS.put(widget, row);
        }
    }

    /** Bitwig adds one of a window's rows to its column. */
    static void row(dWb column, int row, dve widget) {
        record(row, widget);
        Pending p = PENDING.get(column);
        if (p == null && row == HEADER) {
            List<String> order = null;
            try {
                order = Ui.barOrder();
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not read the bar order; Bitwig's is used", failure);
            }
            builtOrder = order;
            anyBuilt = true;
            if (order == null) {
                column.HL(widget);
                return;
            }
            Registry.LOG.log("interface: a window's bars are built in the order " + order);
            p = new Pending(order);
            PENDING.put(column, p);
        }
        if (p == null) { // Bitwig's order (or a row that came without its header)
            column.HL(widget);
            return;
        }
        p.rows[row] = widget;
        if (p.rows[HEADER] == null || p.rows[MAIN] == null || p.rows[FOOTER] == null) return;
        PENDING.remove(column);
        int previous = -1;
        for (String name : p.order) {
            int next = Ui.STOCK_ROWS.indexOf(name);
            if (previous >= 0) gapBetween(column, p, previous, next);
            column.HL(p.rows[next]);
            previous = next;
        }
    }

    /**
     * Bitwig adds a gap to a window's column: held back with the rows while they are, else added. Bitwig
     * doesn't use the gap it gets back.
     */
    static dXA gap(dWb column, int which, long units) {
        Pending p = PENDING.get(column);
        if (p == null) return column.Hnt(units);
        p.gaps[which] = units;
        return null;
    }

    /** Bitwig's gap between two rows next to each other: the main row and a bar; none between the two bars. */
    private static void gapBetween(dWb column, Pending p, int a, int b) {
        Long units = null;
        if ((a == HEADER && b == MAIN) || (a == MAIN && b == HEADER)) units = p.gaps[GAP_AFTER_HEADER];
        else if ((a == MAIN && b == FOOTER) || (a == FOOTER && b == MAIN)) units = p.gaps[GAP_BEFORE_FOOTER];
        if (units != null) column.Hnt(units.longValue()); // (a Long would pick dWb's Hnt(Object), not the gap)
    }

    /** The touch layout's main row (its footer is a side column): what was held back, then the row, in Bitwig's order. */
    static void touchMain(dWb column, dve widget) {
        record(MAIN, widget);
        Pending p = PENDING.remove(column);
        if (p != null) {
            for (dve held : p.rows) if (held != null) column.HL(held);
            if (p.rows[HEADER] != null) gapBetween(column, p, HEADER, MAIN);
        }
        column.HL(widget);
    }
}
