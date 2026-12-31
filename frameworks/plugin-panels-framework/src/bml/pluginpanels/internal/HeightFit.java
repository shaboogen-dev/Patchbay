package bml.pluginpanels.internal;

import bitwig.obf.dmO; // a callback before each display frame
import bitwig.obf.dpM; // a display frame
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.drd; // a subscription to the display frames
import bitwig.obf.dve; // a widget
import com.bitwig.flt.widget.core.device.L1F; // Bitwig's device widget in the chain
import com.bitwig.flt.widget.core.device.OFG; // Bitwig's body for a plug-in device

/**
 * Keeps a layout inside the device chain's height. Every device in the chain gets the same height,
 * and Bitwig clips a body whose content needs more instead of shrinking it. So once the shell is on
 * screen, this compares the body's content height (its minimum height) with the height actually
 * visible (the smallest of the body's and its parents' heights, up to the device widget) and zooms
 * the layout's scaled container to the largest step at which it fits (at most 100%). It logs the
 * available and needed heights once, in layout units, and logs when it has to scale or can't fit.
 *
 * <p>Bitwig's container takes its scale in quarters, like the UI scale, so the zoom goes in steps: a
 * scale of 1, 2, 3 ... quarters, over the UI scale's own ({@link LayoutScale#quarters()}). The zoom is always
 * set to one of them, down to the last that is at least {@link #MIN_ZOOM}. Steps are measured by the layout's
 * minimum sizes, which need no layout pass, and only before Bitwig lays the window out (in a frame's
 * {@code aboutToPaint}, which Bitwig calls before its layout and paint, or in the page chooser's change), so only
 * the step chosen is ever painted. Another page is fitted at once, before it is first laid out. Once chosen,
 * the layout is measured as it stands, knobs lined up: lining up moves a row by a pixel or two, so a step is
 * changed again only for more than that ({@link #slack}), and never upwards to try whether it fits.
 * A run starts when the shell shows, its page or its size changes, or the UI scale does.
 *
 * <p>With {@link #keepWidth}, once the fit has settled with the shell on screen, the body's width is fixed at
 * the width it has then (measured: for a layout without a fixed width its content's, which would otherwise
 * follow whichever page shows; for a fixed width what Bitwig actually lays out), and every page and view keeps it.
 */
final class HeightFit {
    static final double MIN_ZOOM = 0.6;
    private static final int STABLE_FRAMES = 30;
    /** Frames a size stays the same before it counts: the rows' knobs are lined up over a few frames. */
    private static final int MEASURED_FRAMES = 3;
    /** A run takes at most this many steps up again after its content got smaller. */
    private static final int REGROWS = 4;

    private final OFG body;
    private final LayoutScale scaled;
    private final String source;
    private drd frames;
    private boolean subscribing;
    private int alignedRows;
    private boolean fresh = true;      // a run's first frame
    private int quarters;              // the UI scale of this run
    private long room;                 // its available height
    private int highest;               // the highest step this run may take
    private int measuredStep;          // the step last measured, and what was needed there
    private long measured;
    private int regrown;
    private int lastStep;              // as the last frame found it
    private long lastNeeded;
    private int stable;
    private long[] done;               // how the shell stood when the last run ended
    private boolean logged;
    private boolean reportedScale;
    private boolean keepWidth;
    private boolean widthKept;

    HeightFit(OFG body, LayoutScale scaled, String source) {
        this.body = body;
        this.scaled = scaled;
        this.source = source;
        scaled.onPaint(this::start); // painted: the shell is on screen
    }

    /** Fix the body's width once fitted (a layout without a fixed width). */
    void keepWidth(java.util.function.LongConsumer kept) {
        keepWidth = true;
        onKept = kept;
    }

    private long needed() {
        return body.tJi().IwV(); // tJi(): the body's minimum size
    }

    /** Whether a layout {@code page} high fits a body that then needs {@code needed}: to half a percent of it, about a pixel. */
    private boolean fits(long needed, long page) {
        return needed - room <= 0.005 * page;
    }

    /** The lowest step: the last one of at least {@link #MIN_ZOOM}. */
    private int lowest() {
        return Math.max(1, (int) Math.ceil(MIN_ZOOM * quarters - 1e-6));
    }

    private int percent(int step) {
        return Math.round(step * 100f / quarters);
    }

    /** What is needed at a step: the layout is at that step from here on. */
    private long neededAt(int step) {
        if (scaled.kC_() != step) {
            scaled.step(step); // its content forgets its sizes
            body.Liq();        // and so does what is around it
            body.oQi();        // lay out again
        }
        return needed();
    }

    /** What lining up the knobs may still add once painted: up to a pixel above and below each lined-up row. */
    private long slack() {
        return 2L * alignedRows;
    }

    /** Sets the largest step up to {@link #highest} at which the layout fits, by its sizes there. */
    private void choose(int step, long needed) {
        long over = needed - room;
        int n = highest;
        for (; n > lowest(); n--) if (fits(neededAt(n), scaled.tJi().IwV())) break;
        neededAt(n);
        if (n != step) stable = 0;
        if (n < quarters && !reportedScale) {
            reportedScale = true;
            Panels.MOD.log(source + ": layout taller than the chain by " + Math.round(Math.max(0, over) * 1000.0 / body.eLY(1000)) + " units; scaled to " + percent(n) + "%");
        }
    }

    /** Told the kept width (layout units), or null. */
    private java.util.function.LongConsumer onKept;

    /** The rows whose knobs {@link RowAligner} lines up: at another step their height is only known to a few pixels. */
    void alignedRows(int rows) {
        alignedRows = rows;
    }

    /**
     * The content changed (another page): fit again, now. Called from the page chooser, outside Bitwig's
     * layout and paint, so the new page is first laid out at its own step, with no frame at the old one.
     */
    void again() {
        stop();
        begin();
        try {
            if (scaled.ZTl()) {
                fitNow(); // the visible height is laid out already: only the content changed
                frames = drd.cfM(tick, scaled); // measure it from the next frame, before that frame's layout
                return;
            }
        } catch (Throwable t) {
            stop();
            Panels.report("fit:" + source, "fitting " + source + " to the chain's height failed", t);
            return;
        }
        start();
    }

    private void begin() {
        fresh = true;
        stable = 0;
        done = null;
    }

    private final dmO tick = new dmO() {
        @Override
        public void aboutToPaint(dpM frame) {
            onFrame();
        }
    };

    private void start() {
        if (frames != null || subscribing) return;
        if (done != null) {
            if (java.util.Arrays.equals(done, standing())) return; // as the last run left it
            begin(); // another UI scale, another height
        }
        subscribing = true;
        dpN.TVZ().asyncExec(() -> { // after the current paint
            subscribing = false;
            if (frames == null && scaled.ZTl()) frames = drd.cfM(tick, scaled); // ZTl(): attached to a window
        });
    }

    private void stop() {
        if (frames != null) {
            frames.cfM(); // unsubscribes
            frames = null;
        }
    }

    /** How the shell stands now, from laid-out sizes only (asked while painting): its scale, its room and its content's height. */
    private long[] standing() {
        return new long[] { scaled.kC_(), available(), scaled.tJi().IwV(), scaled.yiX() };
    }

    /** The visible height: the smallest of the body's and its parents' heights, up to the device widget. */
    private long available() {
        long h = body.yiX();
        dve w = body.RbC(); // its parent
        for (int i = 0; w != null && i < 12; i++, w = w.RbC()) {
            if (w.yiX() > 0) h = Math.min(h, w.yiX());
            if (w instanceof L1F) break;
        }
        return h;
    }

    /**
     * A run's start: the largest step that fits the visible height, chosen by minimum sizes only. Called
     * before Bitwig lays the window out, so the step chosen is the first one painted.
     */
    private void fitNow() {
        long available = available(), needed = needed(), page = scaled.tJi().IwV();
        if (available <= 0 || needed <= 0 || page <= 0) return; // not laid out yet: the next frame starts the run
        fresh = false;
        quarters = scaled.quarters();
        room = available;
        highest = quarters;
        measuredStep = 0;
        regrown = 0;
        lastStep = 0;
        int step = scaled.kC_();
        if (step != quarters || !fits(needed, page)) choose(step, needed);
    }

    private void onFrame() {
        try {
            if (!scaled.ZTl()) {
                stop();
                return;
            }
            long available = available(), needed = needed();
            long page = scaled.tJi().IwV();                            // the layout's own part of it
            int step = scaled.kC_();                                   // its scale, in quarters
            if (available <= 0 || needed <= 0 || page <= 0) return;
            double unit = body.eLY(1000) / 1000.0;                     // pixels per layout unit
            if (!logged) {
                logged = true;
                Panels.MOD.log(source + ": height available " + Math.round(available / unit) + " units, needed "
                        + Math.round(needed / unit) + " (Bitwig's toolbar and the layout; layout alone " + Math.round(page / unit) + ")");
            }
            if (scaled.quarters() != quarters || available != room) begin(); // another UI scale or device height
            if (fresh) {
                fitNow();
                return;
            }
            if (step != lastStep || needed != lastNeeded) {
                lastStep = step;
                lastNeeded = needed;
                stable = 0;
            } else if (++stable == MEASURED_FRAMES) {
                // it got smaller by more than lining up moves it: a step up may fit now
                if (step == measuredStep && needed < measured - slack() && regrown++ < REGROWS) highest = quarters;
                measuredStep = step;
                measured = needed;
                if (!fits(needed - slack(), page)) { // lined up, it needs more than this step has: one down
                    highest = Math.max(lowest(), step - 1);
                    if (step != lowest()) choose(step, needed);
                    else if (needed > available + 2)
                        Panels.report("too-tall:" + source, source + ": layout too tall by " + Math.round((needed - available) / unit) + " units even at " + percent(step) + "%; its bottom is cut off", null);
                } else if (step < highest) {
                    choose(step, needed);
                }
            }
            if (stable >= STABLE_FRAMES) {
                done = standing();
                stop();
                if (keepWidth && !widthKept && body.Sxo() > 0) {
                    widthKept = true;
                    // rounded up: a unit is unit pixels (1.5 at 150%), and Bitwig never lays the shell out narrower than its
                    // content, so a width rounded down showed 1 px narrower in List mode (the list takes exactly the width)
                    long units = (long) Math.ceil(body.Sxo() / unit - 1e-6);
                    body.a_(FreeSize.exactly(units)); // fixed from now on, whatever page shows
                    Panels.MOD.log(source + ": device width kept at " + units + " units on every page (measured " + body.Sxo() + " px at " + unit + " px per unit)");
                    if (onKept != null) onKept.accept(units); // remembered for the body: a rebuilt page keeps it
                }
            }
        } catch (Throwable t) {
            stop();
            Panels.report("fit:" + source, "fitting " + source + " to the chain's height failed", t);
        }
    }
}
