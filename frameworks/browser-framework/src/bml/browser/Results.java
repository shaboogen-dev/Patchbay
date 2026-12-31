package bml.browser;

import bml.browser.internal.ResultLists;

/**
 * A browser's results, for any mod: no registration is needed. A browser is Bitwig's side browser of
 * a window or the pop-up browser (a {@code cCk}), as {@link SearchField#browser()} or
 * {@link #browserOf} gives it. The results are the ones its list shows: the current search, source
 * and filters, in the list's order, counted from 0.
 *
 * <p>Call on Bitwig's UI thread. No call throws; a failure is logged and gives -1, null or false.
 */
public final class Results {
    private Results() {
    }

    /**
     * The browser a widget belongs to: the browser (side or pop-up) the widget is in; else, for a
     * project window or a widget in one (as Framework: Actions and Menus gives a shortcut or the
     * Commander, {@code ActionContext.widget()}), that window's side browser, when it is on screen.
     * Null when there is none.
     */
    public static Object browserOf(Object widget) {
        return ResultLists.browserOf(widget);
    }

    /** {@link Scope#SIDE} or {@link Scope#POPUP} for a browser; null for anything else. */
    public static Scope scope(Object browser) {
        return ResultLists.scope(browser);
    }

    /** The number of results the browser's list holds now; -1 when it can't be read. */
    public static int count(Object browser) {
        return ResultLists.count(browser);
    }

    /** The index of the browser's selected result in its list; -1 when none is selected or it can't be read. */
    public static int selected(Object browser) {
        return ResultLists.selected(browser);
    }

    /**
     * Selects result {@code index} as the list's own keyboard selection does, so Bitwig previews it
     * as it previews a selected result, and scrolls the list to it. Nothing is inserted. Results are
     * loaded page by page: a result whose page isn't loaded yet is selected once it is (within a
     * couple of seconds), unless the list has changed by then.
     *
     * @return true when the result is selected or on its way; false when the index is out of range or
     *     the list can't be read
     */
    public static boolean select(Object browser, int index) {
        return ResultLists.select(browser, index);
    }

    /**
     * Gives the browser's results list the keyboard focus, with Bitwig's own focus request for it,
     * so Enter and the arrow keys act on the list. The selection is left as it is.
     *
     * @return false when the list can't be read
     */
    public static boolean focus(Object browser) {
        return ResultLists.focus(browser);
    }
}
