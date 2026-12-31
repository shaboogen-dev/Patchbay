package bml.browser;

import bml.browser.internal.SidePanel;

/**
 * Shows a window's side browser (its Browser panel) and focuses its search field, for any mod: no
 * registration is needed. The framework's own action, Focus Side Browser Search Bar, uses
 * {@link #focusSearch}.
 *
 * <p>{@code window} is a project window, as Framework: Actions and Menus gives it to a shortcut or
 * the Commander ({@code ActionContext.widget()}), or any widget inside one. Call on Bitwig's UI
 * thread. Neither call throws; a failure is logged and returns false.
 */
public final class SideBrowser {
    private SideBrowser() {
    }

    /**
     * Shows the window's Browser panel if it is hidden, with Bitwig's own Browser panel action. A
     * shown panel is left as it is: this never hides it.
     *
     * @return true when the panel is shown (it was, or is now); false when the window has no Browser
     *     panel in its current layout, or Bitwig's state couldn't be read
     */
    public static boolean show(Object window) {
        return SidePanel.show(window);
    }

    /**
     * Shows the window's Browser panel if it is hidden, then puts the keyboard focus in its search
     * field: the field the active view declared ({@link Panel#searchField}) while a view's content
     * shows, else Bitwig's own. The search query is left as it is. When the panel had to be shown,
     * the focus follows once Bitwig has shown it.
     *
     * @return true when the panel is shown and the focus is set or on its way; false as for {@link #show}
     */
    public static boolean focusSearch(Object window) {
        return SidePanel.focusSearch(window);
    }
}
