package bml.browser.internal;

import java.lang.ref.WeakReference;
import java.util.Timer;
import java.util.TimerTask;

import bitwig.obf.IW; // a result whose page isn't loaded yet (a placeholder)
import bitwig.obf.cCk; // a browser (side or pop-up)
import bitwig.obf.cFq; // a browser's results column
import bitwig.obf.dCS; // a list widget (the results list)
import bitwig.obf.dUs; // a list widget's selection
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dve; // a widget
import bml.browser.Scope;

/**
 * {@link bml.browser.Results}: a browser's results list ({@code cCk.lYc}, its results column
 * {@code cFq}, whose list widget is {@code cFq.luv()}, a {@code dCS}). The list's model is the
 * session's paged result list (size = hit count; a result whose page isn't loaded is a placeholder
 * {@code IW} until it is). A result is selected as the list itself selects its first result
 * ({@code dCS.EUG()}): the selection cleared, the result added, then made the current one, which is
 * the session's selected result ({@code Jp.OzW()}) that Bitwig previews. The list then scrolls to
 * its current result ({@code dCS.xcy()}).
 */
public final class ResultLists {
    /** A placeholder's page: asked for, then looked at again this often, this many times. */
    private static final long RETRY_MS = 50;
    private static final int TRIES = 40;
    private static final Timer TIMER = new Timer("bml-browser-results", true);

    private ResultLists() {
    }

    public static Object browserOf(Object widget) {
        try {
            if (widget instanceof cCk browser) return browser;
            if (widget instanceof dve w && w.TMF(cCk.class) instanceof cCk browser) return browser; // the browser it is in
            return SidePanel.shownSideBrowser(widget);
        } catch (Throwable t) {
            State.LOG.log("finding the browser for a widget failed", t);
            return null;
        }
    }

    public static Scope scope(Object browser) {
        return Accessories.scopeOf(browser);
    }

    public static int count(Object browser) {
        try {
            dCS list = list(browser);
            return list == null ? -1 : list.FFu(); // the list's model size
        } catch (Throwable t) {
            State.LOG.log("reading a browser's result count failed", t);
            return -1;
        }
    }

    public static int selected(Object browser) {
        try {
            dCS list = list(browser);
            if (list == null) return -1;
            dUs selection = list.d3();
            Object current = selection == null ? null : selection.Zyp(); // the current (selected) result
            if (current == null || current instanceof IW) return -1;
            int index = list.fJR(current); // its index in the list's model
            return index >= 0 && index < list.FFu() ? index : -1;
        } catch (Throwable t) {
            State.LOG.log("reading a browser's selected result failed", t);
            return -1;
        }
    }

    public static boolean select(Object browser, int index) {
        try {
            dCS list = list(browser);
            if (list == null || index < 0 || index >= list.FFu()) return false;
            Object model = list.bkb(); // the list's model: if it changes, the query changed
            Object item = list.Hnt(index); // asks for its page if it isn't loaded
            if (!(item instanceof IW)) return choose(list, item);
            later(new WeakReference<>(list), model, index, TRIES);
            return true;
        } catch (Throwable t) {
            State.LOG.log("selecting a browser's result failed", t);
            return false;
        }
    }

    public static boolean focus(Object browser) {
        try {
            dCS list = list(browser);
            if (list == null) return false;
            list.ju_(); // Bitwig's focus request (as cCk.x3t, Focus Results, without selecting the first result)
            return true;
        } catch (Throwable t) {
            State.LOG.log("focusing a browser's results failed", t);
            return false;
        }
    }

    /** The result selected as the list selects its first result, then scrolled to. */
    private static boolean choose(dCS list, Object item) {
        if (item == null) return false;
        dUs selection = list.d3();
        if (selection == null) return false;
        selection.ugU(); // clear the selection
        selection.IwV(item); // add the result
        selection.h_(item); // make it the current one: the session's selected result
        list.xcy(); // scroll to it
        return true;
    }

    /** The placeholder's page is on its way: select the result once it is loaded, while the list is the same. */
    private static void later(WeakReference<dCS> ref, Object model, int index, int tries) {
        TIMER.schedule(new TimerTask() {
            @Override
            public void run() {
                dpN.TVZ().asyncExec(() -> {
                    try {
                        dCS list = ref.get();
                        if (list == null || list.bkb() != model || index >= list.FFu()) return; // gone or a new query
                        Object item = list.Hnt(index);
                        if (!(item instanceof IW)) {
                            choose(list, item);
                            return;
                        }
                        if (tries > 1) later(ref, model, index, tries - 1);
                        else State.LOG.log("result " + index + " didn't load in time; not selected");
                    } catch (Throwable t) {
                        State.LOG.log("selecting a browser's result failed", t);
                    }
                });
            }
        }, RETRY_MS);
    }

    /** The browser's results list widget, or null. */
    private static dCS list(Object browser) {
        if (!(browser instanceof cCk b)) return null;
        cFq results = b.lYc; // the results column
        return results == null ? null : results.luv();
    }
}
