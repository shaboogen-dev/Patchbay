package bml.nitro.widget;

import bitwig.obf.AQw; // a boolean value: the target's "browsing" flag, which the browser watches (false: it closes)
import bitwig.obf.bDS; // a settable boolean value
import bitwig.obf.Jp; // a resource reference the browser hands over (IwV(): its path)
import bitwig.obf.aXK; // a browser target (what a choice goes to)
import bitwig.obf.aXs; // a browser target for a resource: cfM(Jp) on each selection, cfM(aXu) on confirm, UNj() on cancel
import bitwig.obf.aXu; // a browser session
import bitwig.obf.cEv; // a browser content type (cBi.E3: wavetables)
import bitwig.obf.ug; // what asks the target for its current item
import com.bitwig.ramona.core.OLR; // a document object (the target's owner)

/**
 * Bitwig's own browser, run for a widget ({@link ModuleContext#browse}). Bitwig's wavetable display opens its browser with a target that loads each selection
 * into the module's wavetable (aYd); this target hands each selection to the widget instead: a preview on every selection, the file
 * on confirm, a cancel when the user leaves without choosing. What Bitwig expects of a target, found in its own (aYd, aXu):
 * <ul>
 * <li>the session hands the target one resource reference ({@code cfM(Jp)}) and changes it in place on each selection: its location
 *     ({@code Dj.MRY}) is looked at a few times a second while the session runs;</li>
 * <li>confirm ({@code cfM(aXu)}) and cancel ({@code UNj()}) only tell the target: the target ends the session itself ({@code lYc()}),
 *     which closes the browser;</li>
 * <li>{@code iHb()} is the target's "browsing" flag.</li>
 * </ul>
 */
final class BrowseTarget extends aXs {
    private final cEv kind;
    private final String id;
    private final OLR owner;
    private final ModuleContext.Browsing to;
    private final ModuleContext ctx;
    private Jp current;
    private java.io.File currentFile;

    BrowseTarget(cEv kind, String id, OLR owner, ModuleContext.Browsing to, ModuleContext ctx) {
        this.kind = kind; this.id = id; this.owner = owner; this.to = to; this.ctx = ctx;
    }

    @Override public cEv IwV() { return kind; } // IwV(): the content type the browser shows

    @Override public void cfM(Jp item) { // cfM(Jp): the browser hands over the resource reference it changes with each selection
        current = item;
        diag("browse: session started");
        watch(true);
    }

    @Override public Jp cfM(ug asker) { return current; } // the current item

    @Override public void cfM(aXu session) { // cfM(aXu): confirmed
        watch(false);
        check();
        browsing.setBoolValue(false);
        close();
        java.io.File f = currentFile;
        diag("browse: confirmed " + f);
        end(f);   // confirmed with nothing selected (null): left without choosing
    }

    @Override public void UNj() { // UNj(): cancelled
        watch(false);
        browsing.setBoolValue(false);
        close();
        diag("browse: cancelled");
        end(null);
    }

    private boolean ended;
    /** Tells the widget how it ended, once: {@code f} chosen, or null for cancelled. */
    private void end(java.io.File f) {
        if (ended) return;
        ended = true;
        safe(() -> { if (f != null) to.chosen(f); else to.cancelled(); });
    }

    // The browser changes the reference in place (its location, Dj.MRY): looked at a few times a second while the session runs.
    private static final java.util.concurrent.ScheduledExecutorService CLOCK = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "nitro-browse"); t.setDaemon(true); return t;
    });
    private java.util.concurrent.ScheduledFuture<?> watching;
    private String seen;
    private boolean hadSession;

    private void watch(boolean on) {
        if (watching != null) { watching.cancel(false); watching = null; }
        if (on) watching = CLOCK.scheduleWithFixedDelay(() -> {
            try { ModuleContext.ui(this::poll); } catch (Throwable ignored) { } // Bitwig closing: nothing to post to
        }, 120, 120, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** One look at the selection, on the UI thread; a session that ended without telling the target (its device deleted, another browse in its place) counts as cancelled. */
    private void poll() {
        try {
            if (E3() != null) hadSession = true; // E3(): the session
            else if (hadSession) { watch(false); diag("browse: session ended"); end(null); return; }
            check();
        } catch (Throwable t) {
            watch(false);
            diag("browse: watching the selection failed: " + t);
        }
    }

    /** The selection now: a preview when it changed. */
    private void check() {
        Jp item = current;
        if (item == null) return;
        String location = item.MRY; // MRY: the reference's location ("" until something is selected)
        if (location == null || location.isEmpty() || location.equals(seen)) return;
        seen = location;
        java.io.File f = null;
        try { f = item.IwV() == null ? null : item.IwV().cfM(); } catch (Throwable t) { diag("browse: no file for " + location + ": " + t); } // IwV(): its path; cfM(): the file
        currentFile = f;
        diag("browse: selected " + f);
        java.io.File sel = f;
        if (sel != null) safe(() -> to.preview(sel));
    }

    private final bDS browsing = new bDS(true);

    @Override public AQw iHb() { return browsing; } // iHb(): the browsing flag; set false on confirm or cancel, so the browser closes

    @Override public boolean cfM(aXK other) { return other == this; } // cfM(aXK): the same target

    @Override public String ucQ() { return id; } // ucQ(): the target's kind of resource (Bitwig remembers the browser's place per kind)

    @Override public OLR hbP() { return owner; } // hbP(): the document object the target belongs to

    /** Ends the browser session (closes the browser), as Bitwig's own targets do once their resource is settled: on the next UI turn. */
    private void close() {
        ModuleContext.ui(() -> {
            try {
                if (E3() != null) lYc(); // E3(): the session; lYc(): end it and let it go
                diag("browse: session closed");
            } catch (Throwable t) {
                diag("browse: closing the session failed: " + t);
            }
        });
    }

    private void safe(Runnable r) {
        try { r.run(); } catch (Throwable t) { diag("browse: the widget's callback failed: " + t); }
    }

    private void diag(String what) { ctx.log(what); }
}
