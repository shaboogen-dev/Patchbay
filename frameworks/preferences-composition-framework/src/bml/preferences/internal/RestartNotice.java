package bml.preferences.internal;

import java.util.Objects;

import com.bitwig.flt.app.CHR; // the application window controller (shows the transient notification)

/**
 * For a control declared as needing a restart: when the user changes its value, Bitwig's transient
 * notification says so. Nothing is shown when the value goes back to the one Bitwig started with.
 * Bitwig's GUI thread.
 */
public final class RestartNotice {
    private static final String SUFFIX = "(needs restart)";

    private RestartNotice() {
    }

    /** The control's value went from {@code before} to {@code after} through its setter. */
    static void changed(Controls.Control control, Object before, Object after) {
        if (!control.needsRestart || Objects.equals(before, after)) return;
        if (!control.startKnown) { // the first change since Bitwig started: before is what Bitwig started with
            control.startKnown = true;
            control.start = before;
        }
        if (Objects.equals(after, control.start)) return;
        show(name(control.label));
    }

    /** Bitwig's transient notification "Restart Bitwig to apply {@code what}" (Preferences.restartNotice). Not part of the API. */
    public static void show(String what) {
        if (what == null || what.isBlank()) return;
        try {
            CHR app = CHR.Grk(); // the application window controller
            if (app != null) app.hUR("Restart Bitwig to apply " + what.trim()); // the transient notification
        } catch (Throwable t) {
            Registry.LOG.log("the restart notice for " + what + " couldn't be shown", t);
        }
    }

    /** The label without its "(needs restart)". */
    static String name(String label) {
        String s = label.trim();
        if (s.endsWith(SUFFIX)) s = s.substring(0, s.length() - SUFFIX.length()).trim();
        return s;
    }
}
