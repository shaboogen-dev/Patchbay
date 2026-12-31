package bml.editor.internal;

import bitwig.obf.dpN; // Bitwig's application, whose event loop is the UI thread
import bitwig.obf.dve; // a widget
import bml.notifications.Notifications;
import bml.notifications.Severity;

/** The framework's few touches of Bitwig: its UI thread, a window's clipboard, a notification. */
public final class Bitwig {
    private Bitwig() {
    }

    /** Runs {@code r} on Bitwig's UI thread. */
    public static void onUiThread(Runnable r) {
        dpN.TVZ().asyncExec(r);
    }

    /**
     * An open went to the Designer window already open: Bitwig's toast says so, as the browser can't bring
     * itself forward. {@code asking}: the window has unsaved work and asks there first.
     */
    public static void windowUpdated(boolean asking) {
        Notifications.toast(asking ? "The Designer window has unsaved changes: choose there whether to open it"
                                   : "The Designer window has been updated");
    }

    /**
     * The browser couldn't be opened: a message with the address, and a Copy URL button when there is
     * a widget whose window's clipboard can take it.
     */
    public static void couldNotOpen(String url, Object widget) {
        var m = Notifications.message(Severity.WARNING, "Couldn't open the browser",
                widget instanceof dve ? "Copy the editor's address and open it in a browser on this computer."
                                      : "Open this address in a browser on this computer: " + url);
        if (widget instanceof dve w) {
            m.action("Copy URL", () -> {
                try {
                    w.kI_().MIO().cfM(url); // the window's clipboard: set its text
                    Notifications.toast("Editor address copied");
                } catch (Throwable t) {
                    Server.LOG.log("copying the editor's address failed", t);
                }
            });
        }
        m.post();
    }
}
