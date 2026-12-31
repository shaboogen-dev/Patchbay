package bml.browser.internal;

import java.util.Timer;
import java.util.TimerTask;

import bml.panels.Panels;

/**
 * Rebuilds the side browser without restarting Bitwig, with Framework: Panels' refresh
 * ({@link Panels#refresh()}): the windows are rebuilt from their display profile, as Bitwig does
 * when a display profile is chosen in Settings. Each window's side browser is built again; its
 * session (source, search, filters) is restored from the window's view settings, as when a project
 * opens.
 *
 * <p>Requested when a change only takes effect when the browser is built (the side pane on or off,
 * its tabs). Requests within {@link #DEBOUNCE_MS} make one rebuild, so ticking several boxes
 * rebuilds once.
 */
final class Rebuild {
    private static final long DEBOUNCE_MS = 400;
    private static final Timer TIMER = new Timer("bml-browser-rebuild", true);
    private static TimerTask pending;

    private Rebuild() {
    }

    /** Rebuilds the side browser shortly (once for several requests). */
    static synchronized void soon(String why) {
        if (pending != null) pending.cancel();
        pending = new TimerTask() {
            @Override
            public void run() {
                State.LOG.log("rebuilding the browser (" + why + ")");
                try {
                    Panels.refresh(); // after the current event, on Bitwig's UI loop
                } catch (Throwable t) {
                    State.LOG.log("rebuilding the browser failed; restart Bitwig to apply the change", t);
                }
            }
        };
        TIMER.schedule(pending, DEBOUNCE_MS);
    }
}
