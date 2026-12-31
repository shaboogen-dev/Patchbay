package bml.pluginpanels.internal;

import java.util.ArrayList;
import java.util.List;

import bitwig.obf.dWb; // a vertical or horizontal group of widgets
import bitwig.obf.dmO; // a callback before each display frame
import bitwig.obf.dpM; // a display frame
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.drd; // a subscription to the display frames
import bitwig.obf.dve; // a widget

/**
 * Lines up the knobs of one row: every label on one line (bottom-aligned) and every knob centred on
 * one line, whatever the label fonts and knob sizes. Bitwig's boxes place children only by the
 * box's own alignment and clamp sizes a layout sets to each widget's own limits, so the row is laid
 * out once, then this measures the labels' and knobs' real heights and sets {@link Spacer}s above
 * the label, between label and knob, and under the knob. It runs on display frames from the moment
 * the row is on screen until the heights have been stable for a while, and again when the row is
 * painted with other heights (another zoom or UI scale). The first measurement of each row is logged
 * once a session (sizes in Bitwig's layout pixels), to check the layout from Bitwig's log.
 */
final class RowAligner {
    private static final int STABLE_FRAMES = 30;
    private static final java.util.Set<String> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** {@code label}: null for a knob without one, which still stands on the row's knob line. */
    private record Knob(String name, dve label, dve knob, dve value, Spacer top, Spacer middle, Spacer bottom) {
    }

    private final String where;
    private final List<Knob> knobs = new ArrayList<>();
    private final Spacer probe = Spacer.probe(this::start);
    private drd frames;
    private boolean subscribing;
    private int stable;
    private boolean logged;

    RowAligner(String where) {
        this.where = where;
    }

    /** The probe goes into the row: it starts the aligner once the row is painted. */
    Spacer probe() {
        return probe;
    }

    /**
     * Registers one knob; returns its column: top spacer, label, middle spacer, knob, bottom spacer, value.
     * The spacers are a pixel wide because Bitwig's groups leave out a child without a width or a height;
     * a column is as wide as its widest child, so they add nothing. The group sets no gap of its own:
     * only the spacers stand between its children. {@code label}: null for none.
     */
    dWb column(String name, dve label, dve knob, dve value) {
        Spacer top = Spacer.create(1, 0), middle = Spacer.create(1, 0), bottom = Spacer.create(1, 0);
        dWb box = dWb.qFI(); // vertical
        box.TMF(0);          // no spacing (Bitwig's own is 2)
        box.UNj(0.5f);       // centred
        box.HL(top);
        if (label != null) box.HL(label);
        box.HL(middle);
        box.HL(knob);
        box.HL(bottom);
        box.HL(value);
        knobs.add(new Knob(name, label, knob, value, top, middle, bottom));
        return box;
    }

    boolean isEmpty() {
        return knobs.isEmpty();
    }

    private final dmO tick = new dmO() {
        @Override
        public void aboutToPaint(dpM frame) {
            onFrame();
        }
    };

    private void start() {
        if (frames != null || subscribing || knobs.isEmpty()) return;
        if (stable >= STABLE_FRAMES) {
            if (!align(false)) return; // done, and still lined up
            stable = 0;
        }
        subscribing = true;
        dpN.TVZ().asyncExec(() -> { // after the current paint
            subscribing = false;
            if (frames == null && probe.ZTl()) frames = drd.cfM(tick, probe); // ZTl(): attached to a window
        });
    }

    private void stop() {
        if (frames != null) {
            frames.cfM(); // unsubscribes
            frames = null;
        }
    }

    private void onFrame() {
        try {
            if (!probe.ZTl()) {
                stop();
                return;
            }
            for (Knob k : knobs) if (k.label != null && k.label.yiX() <= 0 || k.knob.yiX() <= 0) return; // not laid out yet
            if (!logged) {
                logged = true;
                if (LOGGED.add(where)) log(); // once per row a session: Bitwig builds a page each time it shows
            }
            stable = align(true) ? 0 : stable + 1;
            if (stable >= STABLE_FRAMES) stop();
        } catch (Throwable t) {
            stop();
            Panels.report("align:" + where, "lining up the knobs of " + where + " failed", t);
        }
    }

    /** The tallest label and the tallest knob, as laid out. */
    private long[] lines() {
        long label = 0, knob = 0;
        for (Knob k : knobs) {
            if (k.label != null) label = Math.max(label, k.label.yiX());
            knob = Math.max(knob, k.knob.yiX());
        }
        return new long[] { label, knob };
    }

    /** Whether a spacer isn't the size the laid-out heights ask for; with {@code apply}, it is set to it. */
    private boolean align(boolean apply) {
        long[] lines = lines();
        boolean changed = false;
        for (Knob k : knobs) {
            long lh = k.label == null ? 0 : k.label.yiX(), kh = k.knob.yiX();
            if (k.label != null && lh <= 0 || kh <= 0) return false; // not laid out
            long middle = (lines[1] - kh) / 2;
            changed |= set(k.top, lines[0] - lh, apply);
            changed |= set(k.middle, middle, apply);
            changed |= set(k.bottom, lines[1] - kh - middle, apply);
        }
        return changed;
    }

    private static boolean set(Spacer s, long h, boolean apply) {
        if (s.height() == h) return false;
        if (apply) s.height(h);
        return true;
    }

    private void log() {
        long labelLine = lines()[0], knobLine = lines()[1];
        StringBuilder b = new StringBuilder("sizes in ").append(where).append(" (pixels; label line ").append(labelLine)
                .append(", knob line ").append(knobLine).append("):");
        for (Knob k : knobs) {
            b.append(" [").append(k.name);
            if (k.label == null) b.append(": no label");
            else b.append(": label ").append(k.label.Sxo()).append('x').append(k.label.yiX()).append(" (min ").append(k.label.tJi()).append(')');
            b.append(", knob ").append(k.knob.Sxo()).append('x').append(k.knob.yiX())
             .append(", value ").append(k.value.Sxo()).append('x').append(k.value.yiX()).append(']');
        }
        Panels.MOD.log(b.toString());
    }
}
