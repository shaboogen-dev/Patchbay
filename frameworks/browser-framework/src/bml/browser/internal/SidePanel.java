package bml.browser.internal;

import java.util.Timer;
import java.util.TimerTask;

import com.bitwig.flt.document_view_settings.gJi; // a window's view settings

import bitwig.obf.AQw; // a boolean value
import bitwig.obf.aBW; // a window's project view
import bitwig.obf.aCp; // a project window
import bitwig.obf.akQ; // a panel of a project view
import bitwig.obf.akW; // the Browser panel
import bitwig.obf.cFV; // the side browser
import bitwig.obf.dmQ; // an action bound in a widget
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dve; // a widget

/**
 * {@link bml.browser.SideBrowser}: a window's Browser panel shown, and its search field focused.
 *
 * <p>Whether the panel is shown is Bitwig's own value for it ({@code aBW.cfM(akW.class)}, the Browser
 * panel of the window's current layout, then {@code akQ.cfM(gJi)} with the window's view settings),
 * the value Bitwig's Browser panel action ({@code toggle_browser_panel}, {@code aBW.RDJ}) reads
 * before it shows or hides the panel ({@code aBW.cfM(Class, boolean)}). That action is a toggle, so
 * it is run only when that value says the panel is hidden; when the value can't be read, nothing is
 * toggled.
 *
 * <p>The side browser to focus is one the framework saw built ({@link SideBrowsers}), shown
 * ({@code Pfd}), in a valid display hierarchy ({@code ADn}), and in that window's project view.
 * After the panel is shown, the focus is set once Bitwig has laid it out: a few short retries.
 */
public final class SidePanel {
    private static final int TRIES = 10;
    private static final long RETRY_MS = 50;
    private static final Timer TIMER = new Timer("bml-browser-focus", true);

    private SidePanel() {
    }

    /** Shows the window's Browser panel if it is hidden; true when it is shown. */
    public static boolean show(Object window) {
        try {
            aBW view = projectView(window);
            return view != null && show(view);
        } catch (Throwable t) {
            State.LOG.log("showing the Browser panel failed", t);
            return false;
        }
    }

    /** Shows the window's Browser panel if it is hidden, then focuses its search field. */
    public static boolean focusSearch(Object window) {
        try {
            aBW view = projectView(window);
            if (view == null) return false;
            boolean wasShown = Boolean.TRUE.equals(panelShown(view));
            if (!show(view)) return false;
            if (wasShown && focus(view)) return true;
            later(view, TRIES); // just shown: once Bitwig has laid it out
            return true;
        } catch (Throwable t) {
            State.LOG.log("focusing the side browser's search field failed", t);
            return false;
        }
    }

    private static boolean show(aBW view) {
        Boolean shown = panelShown(view);
        if (shown == null) return shownBrowser(view) != null; // can't tell: never toggle
        if (shown) return true;
        dmQ action = view.cfM(aBW.RDJ); // toggle_browser_panel, as bound in this project view
        if (action == null) return false;
        action.run(); // the panel is hidden, so the toggle shows it
        return true;
    }

    /** Bitwig's value for whether the project view's Browser panel is shown; null when its layout has none. */
    private static Boolean panelShown(aBW view) {
        Object panel = view.cfM(akW.class); // the Browser panel of the current layout, or null
        if (!(panel instanceof akQ browserPanel)) return null;
        gJi settings = view.RDJ(); // the window's view settings
        AQw shown = browserPanel.cfM(settings);
        return shown == null ? null : shown.getBoolValue();
    }

    /** Focuses the search field of the project view's shown side browser; false when none is on screen. */
    private static boolean focus(aBW view) {
        cFV browser = shownBrowser(view);
        if (browser == null) return false;
        if (!Contents.focusSearch(browser)) browser.Ktv(); // the view's declared field, else Bitwig's
        return true;
    }

    private static void later(aBW view, int tries) {
        TIMER.schedule(new TimerTask() {
            @Override
            public void run() {
                dpN.TVZ().asyncExec(() -> {
                    try {
                        if (focus(view) || tries <= 1) return;
                        later(view, tries - 1);
                    } catch (Throwable t) {
                        State.LOG.log("focusing the side browser's search field failed", t);
                    }
                });
            }
        }, RETRY_MS);
    }

    /** The side browser on screen in a project window (or the window a widget is in); null if none. */
    static cFV shownSideBrowser(Object window) {
        aBW view = projectView(window);
        return view == null ? null : shownBrowser(view);
    }

    /** The project view's side browser on screen, the most recently built first; null if none. */
    private static cFV shownBrowser(aBW view) {
        for (cFV browser : SideBrowsers.browsers()) {
            if (!browser.ADn() || !browser.Pfd()) continue; // not in a valid hierarchy, or hidden
            if (browser.TMF(aBW.class) == view) return browser;
        }
        return null;
    }

    /** The project view of a project window, or of the window a widget is in; null if neither. */
    private static aBW projectView(Object window) {
        if (window instanceof aCp projectWindow) return projectWindow.Dah(); // its current project view
        if (window instanceof aBW view) return view;
        if (!(window instanceof dve widget)) return null;
        if (widget.TMF(aBW.class) instanceof aBW view) return view;
        return widget.TMF(aCp.class) instanceof aCp projectWindow ? projectWindow.Dah() : null;
    }
}
