package bml.panels;

import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dnf; // a window's display
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dqJ; // what the status bar shows: a name and a value (every widget is one)
import bitwig.obf.dut; // a text label
import bitwig.obf.dve; // a widget
import bitwig.obf.eff; // Bitwig's widget theme: its colours
import bitwig.obf.ejt; // a colour a label can take

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * Extra name/value pairs in Bitwig's status bar, for a widget or a drag.
 *
 * <p>Bitwig's status bar shows one name and one value for the widget under the mouse, or for a drag: the widget's
 * own (the first pair). A mod gives a widget or a drag more with {@link #pairs(Object, StatusPairs)}; the status bar
 * shows them after the first, in Bitwig's styling (the name in bold capitals, the value beside it, the same spacing
 * as Bitwig's own pair and its hints). The first pair stays the widget's own, so where the framework's status bar
 * hooks aren't available the user still sees it.
 *
 * <p>A mod can also give a widget the first pair's value text ({@link #value(Object, StatusValue)}), for a control
 * that draws its parameter's value its own way: while the status bar shows that widget, or a drag that started on it,
 * the value says what the control shows; the name stays Bitwig's. With no value given, or none answering (null, an
 * error), Bitwig's own value shows.
 *
 * <p>How: the status bar's row of name and value becomes that row followed by a row for the extra pairs (one hook
 * when Bitwig builds each status bar), and the value gets a second label beside Bitwig's, shown in its place while a
 * mod's value answers; the widget a window's status bar shows, and the drag it comes from, are noted as Bitwig picks
 * them. Nothing is done at paint time; the labels change only when what the status bar shows, its pairs or its value
 * change.
 */
public final class StatusBar {
    private static final String NAME_FONT = "Bold Smaller"; // Bitwig's status bar name
    private static final int IN_PAIR = 7, BETWEEN_PAIRS = 20; // Bitwig's gaps: name to value, its pair to its hints

    private static final Map<Object, StatusPairs> SOURCES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, StatusValue> VALUES = Collections.synchronizedMap(new WeakHashMap<>());
    /** A status bar's value labels, by its extra row: Bitwig's (in a holder) and the one a mod's value shows in. UI thread only. */
    private static final Map<dWb, ValueSlot> SLOTS = new WeakHashMap<>();
    private static final Map<dnf, WeakReference<Object>> SHOWN_VALUE = new WeakHashMap<>(); // the widget whose value shows; UI thread only
    private static final Map<dnf, AutoCloseable> WATCHING = new WeakHashMap<>(); // its onChange handle; UI thread only
    private static boolean loggedValue;

    /** Bitwig's value label (in its holder) and the framework's beside it; {@code shown}: the text the framework's shows, null while Bitwig's does. */
    private static final class ValueSlot {
        final dWb bitwigs, mine;
        final dut text;
        String shown;
        boolean coloured;

        ValueSlot(dWb bitwigs, dWb mine, dut text) {
            this.bitwigs = bitwigs;
            this.mine = mine;
            this.text = text;
        }
    }
    private static final List<WeakReference<dWb>> ROWS = new ArrayList<>(); // guarded by itself
    private static final Map<dWb, List<StatusPair>> SHOWN_PAIRS = new WeakHashMap<>(); // UI thread only
    private static final Map<dnf, WeakReference<Object>> SHOWN = new WeakHashMap<>(); // UI thread only
    private static volatile WeakReference<Object> drag = new WeakReference<>(null); // the drag whose status comes next
    private static volatile boolean available, refreshPending;
    private static boolean loggedRow, loggedShown, loggedNoRow, loggedNoMatch; // one log line each, for diagnosis
    private static final int PARENTS = 8; // how far up from the shown widget its pairs are looked for
    private static final int CHILD_DEPTH = 3, CHILD_WIDGETS = 64; // how far down, and how many widgets at most

    private StatusBar() {
    }

    /** Whether extra pairs show: true once Bitwig has built a status bar with the framework's row for them. */
    public static boolean available() {
        return available;
    }

    /**
     * Gives a widget (one of Bitwig's widgets, {@code dve}) or a drag ({@code drX}) extra pairs, after its own; null
     * takes them away. Kept as long as the widget or drag is (weakly). The status bar shows them at once if it shows
     * that widget or drag. Any thread.
     */
    public static void pairs(Object widgetOrDrag, StatusPairs pairs) {
        if (widgetOrDrag == null) return;
        if (pairs == null) SOURCES.remove(widgetOrDrag);
        else SOURCES.put(widgetOrDrag, pairs);
        refresh();
    }

    /**
     * Gives a widget (one of Bitwig's widgets, {@code dve}) the first pair's value text while the status bar shows it, or
     * a drag that started on it; null takes it away, back to Bitwig's own. Kept as long as the widget is (weakly). The
     * status bar shows it at once if it shows that widget. Any thread. Only the status bar's value changes: automation
     * lanes and Bitwig's other value texts stay Bitwig's.
     */
    public static void value(Object widget, StatusValue value) {
        if (widget == null) return;
        if (value == null) VALUES.remove(widget);
        else VALUES.put(widget, value);
        refresh();
    }

    /** Asks every status bar for its extra pairs and its value again, after the current event (a value changed, say). Any thread. */
    public static void refresh() {
        dpN loop = dpN.TVZ();
        if (loop == null || refreshPending) return;
        refreshPending = true;
        loop.asyncExec(() -> {
            refreshPending = false;
            for (dWb row : rows()) show(row);
        });
    }

    // ---------- Hooks (PanelHooks) ----------

    /** Bitwig builds a status bar's name and value row: that row, then the row for the extra pairs. */
    static dWb labelRow(int gap, dve[] labels) {
        ValueSlot slot = null;
        dWb own;
        try { // the value: Bitwig's label in a holder, and the framework's beside it, hidden until a mod's value answers
            if (labels == null || labels.length != 2 || labels[1] == null) throw new IllegalStateException("not a name and a value");
            dWb bitwigs = dWb.cfM(0, new dve[] {labels[1]});
            bitwigs.UNj(0.5f);
            dut text = dut.lDU();
            dWb mine = dWb.cfM(0, new dve[] {text});
            mine.UNj(0.5f);
            mine.t_(false);
            own = dWb.cfM(gap, new dve[] {labels[0], bitwigs, mine});
            slot = new ValueSlot(bitwigs, mine, text);
        } catch (Throwable failure) {
            Registry.LOG.log("interface: the status bar's value stays Bitwig's only", failure);
            own = dWb.cfM(gap, labels);
        }
        try {
            dWb extra = dWb.cfM(BETWEEN_PAIRS, new dve[0]);
            extra.UNj(0.5f); // centred in the bar's height, as Bitwig's own rows
            extra.t_(false);
            dWb both = dWb.cfM(BETWEEN_PAIRS, new dve[] {own, extra});
            own.UNj(0.5f);
            synchronized (ROWS) {
                ROWS.removeIf(r -> r.get() == null);
                ROWS.add(new WeakReference<>(extra));
            }
            if (slot != null) SLOTS.put(extra, slot);
            available = true;
            if (!loggedRow) {
                loggedRow = true;
                Registry.LOG.log("interface: the status bar has a row for extra pairs");
            }
            return both;
        } catch (Throwable failure) {
            Registry.LOG.log("interface: the status bar shows no extra pairs", failure);
            return own;
        }
    }

    /**
     * A drag gives Bitwig what its status bar shows (6.1 and later; null for nothing). Bitwig then shows it at once,
     * on the same thread: the next status that isn't a widget is that drag's.
     */
    static void dragGives(Object status, Object theDrag) {
        drag = new WeakReference<>(status == null ? null : theDrag);
    }

    /** A window's status bar shows a widget, a drag's status, or nothing. */
    static void shows(dnf window, dqJ status) {
        Object source = status, dragging = drag.get();
        drag = new WeakReference<>(null);
        if (dragging != null && status != null && !(status instanceof dve)) source = dragging;
        else source = withPairs(source);
        SHOWN.put(window, new WeakReference<>(source));
        noteValue(window, status, dragging != null && status != null && !(status instanceof dve));
        boolean shown = false;
        for (dWb row : rows()) {
            if (windowOf(row) == window) {
                show(row);
                shown = true;
            }
        }
        if (!shown && source != null && SOURCES.containsKey(source) && !loggedNoRow) {
            loggedNoRow = true;
            Registry.LOG.log("interface: a widget with status bar pairs is shown, but its window has no row for them");
        }
    }

    /**
     * The widget whose pairs show: the shown widget, else the nearest widget it is in that has pairs (a container's
     * pairs cover its parts), else the one widget inside it that has pairs (Bitwig often describes a parameter's
     * container, such as a device knob with its label). Several widgets inside with pairs: none is guessed.
     */
    private static Object withPairs(Object status) {
        if (!(status instanceof dve shown) || SOURCES.isEmpty()) return status;
        Object at = shown;
        for (int up = 0; at instanceof dve widget && up <= PARENTS; up++) {
            if (SOURCES.containsKey(widget)) return widget;
            at = widget.Wov();
        }
        List<dve> inside = new ArrayList<>();
        try {
            childrenWithPairs(shown, 0, new int[] {0}, inside, SOURCES);
        } catch (Throwable unreadable) {
            inside.clear();
        }
        if (inside.size() == 1) return inside.get(0);
        if (!loggedNoMatch) {
            loggedNoMatch = true;
            Registry.LOG.log("interface: the status bar shows a " + shown.getClass().getName()
                    + " with no status bar pairs on it, around it or on one widget inside it ("
                    + inside.size() + " inside have pairs)");
        }
        return status;
    }

    /**
     * The widget whose value text shows for a status: found as pairs are ({@link #withPairs}); for a drag's status, the
     * widget shown just before it (the drag started there). Its value's onChange is watched while it shows.
     */
    private static void noteValue(dnf window, Object status, boolean drag) {
        try {
            WeakReference<Object> was = SHOWN_VALUE.get(window);
            Object before = was == null ? null : was.get();
            Object valued = drag ? before : VALUES.isEmpty() ? null : find(status);
            if (valued != null && !VALUES.containsKey(valued)) valued = null;
            if (valued == before) return;
            stopWatching(window);
            SHOWN_VALUE.put(window, new WeakReference<>(valued));
            StatusValue value = valued == null ? null : VALUES.get(valued);
            if (value != null) WATCHING.put(window, value.onChange(StatusBar::refresh));
        } catch (Throwable failure) {
            SHOWN_VALUE.remove(window);
            Registry.LOG.log("interface: a mod's status bar value failed", failure);
        }
    }

    private static Object find(Object status) {
        if (!(status instanceof dve shown)) return null;
        Object at = shown;
        for (int up = 0; at instanceof dve widget && up <= PARENTS; up++) {
            if (VALUES.containsKey(widget)) return widget;
            at = widget.Wov();
        }
        List<dve> inside = new ArrayList<>();
        try {
            childrenWithPairs(shown, 0, new int[] {0}, inside, VALUES);
        } catch (Throwable unreadable) {
            inside.clear();
        }
        return inside.size() == 1 ? inside.get(0) : null;
    }

    private static void stopWatching(dnf window) {
        AutoCloseable watch = WATCHING.remove(window);
        if (watch == null) return;
        try {
            watch.close();
        } catch (Throwable failure) {
            Registry.LOG.log("interface: a mod's status bar value didn't stop watching", failure);
        }
    }

    private static void childrenWithPairs(dve widget, int depth, int[] seen, List<dve> found, Map<Object, ?> given) {
        if (depth >= CHILD_DEPTH || found.size() > 1) return;
        int count = widget.Wby();
        for (int i = 0; i < count && seen[0] < CHILD_WIDGETS && found.size() < 2; i++) {
            dve child = widget.n_(i);
            if (child == null) continue;
            seen[0]++;
            if (given.containsKey(child)) found.add(child);
            else childrenWithPairs(child, depth + 1, seen, found, given);
        }
    }

    // ---------- Showing ----------

    private static List<dWb> rows() {
        List<dWb> rows = new ArrayList<>();
        synchronized (ROWS) {
            ROWS.removeIf(r -> r.get() == null);
            for (WeakReference<dWb> r : ROWS) rows.add(r.get());
        }
        rows.removeIf(Objects::isNull);
        return rows;
    }

    private static dnf windowOf(dWb row) {
        try {
            return row.kI_();
        } catch (Throwable notShown) {
            return null; // not in a window (yet)
        }
    }

    /** The row takes the extra pairs of what its window's status bar shows; unchanged pairs change nothing. */
    private static void show(dWb row) {
        dnf window = windowOf(row);
        showValue(row, window);
        WeakReference<Object> shown = window == null ? null : SHOWN.get(window);
        Object source = shown == null ? null : shown.get();
        List<StatusPair> pairs = List.of();
        StatusPairs given = source == null ? null : SOURCES.get(source);
        if (given != null) {
            try {
                List<StatusPair> asked = given.pairs();
                if (asked != null) pairs = List.copyOf(asked);
            } catch (Throwable failure) {
                Registry.LOG.log("interface: a mod's status bar pairs failed", failure);
            }
        }
        if (pairs.equals(SHOWN_PAIRS.getOrDefault(row, List.of())) && SHOWN_PAIRS.containsKey(row)) return;
        SHOWN_PAIRS.put(row, pairs);
        try {
            row.PMs();
            eff theme = row.PEn();
            for (StatusPair pair : pairs) {
                if (pair == null) continue;
                dut name = dut.lDU();
                name.LaE(NAME_FONT);
                name.Hnt((ejt) theme.x3t());
                name.Grk(pair.name() == null ? "" : pair.name().toUpperCase());
                dut value = dut.lDU();
                value.Hnt((ejt) theme.Dah());
                value.Grk(pair.value() == null ? "" : pair.value());
                dWb both = dWb.cfM(IN_PAIR, new dve[] {name, value});
                both.UNj(0.5f);
                row.HL(both);
            }
            row.t_(!pairs.isEmpty());
            if (!pairs.isEmpty() && !loggedShown) {
                loggedShown = true;
                Registry.LOG.log("interface: the status bar shows " + pairs.size() + " extra pair(s)");
            }
        } catch (Throwable failure) {
            Registry.LOG.log("interface: could not show status bar pairs", failure);
        }
    }

    /**
     * The row's status bar value: the text of the shown widget's value, in the framework's label in place of Bitwig's;
     * Bitwig's own when there is none, it gives null or it fails. Unchanged text changes nothing.
     */
    private static void showValue(dWb row, dnf window) {
        ValueSlot slot = SLOTS.get(row);
        if (slot == null) return;
        String text = null;
        WeakReference<Object> shown = window == null ? null : SHOWN_VALUE.get(window);
        Object widget = shown == null ? null : shown.get();
        StatusValue value = widget == null ? null : VALUES.get(widget);
        if (value != null) {
            try {
                text = value.text();
            } catch (Throwable failure) {
                text = null;
                Registry.LOG.log("interface: a mod's status bar value failed; Bitwig's shows", failure);
            }
        }
        if (Objects.equals(text, slot.shown)) return;
        try {
            if (text != null) {
                if (!slot.coloured) {
                    slot.text.Hnt((ejt) row.PEn().Dah()); // the value's colour, as Bitwig's
                    slot.coloured = true;
                }
                slot.text.Grk(text);
            }
            slot.mine.t_(text != null);
            slot.bitwigs.t_(text == null);
            slot.shown = text;
            if (text != null && !loggedValue) {
                loggedValue = true;
                Registry.LOG.log("interface: the status bar shows a mod's value");
            }
        } catch (Throwable failure) {
            Registry.LOG.log("interface: could not show a mod's status bar value", failure);
            try {
                slot.mine.t_(false);
                slot.bitwigs.t_(true);
            } catch (Throwable ignored) {
                // left as it was
            }
            slot.shown = null;
        }
    }
}
