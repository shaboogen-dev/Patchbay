package bml.browser.internal;

import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.browser.SideBrowser;

/**
 * The framework's one action, through Framework: Actions and Menus: Focus Side Browser Search Bar,
 * in Bitwig's Browser category, for a shortcut and the Commander; no menus. It shows the window's
 * side browser if it is hidden and puts the keyboard focus in its search field
 * ({@link SideBrowser#focusSearch}), from anywhere in the window.
 *
 * <p>The action ID is the one Browser (side): Search Bar Shortcut registered, so a shortcut the user
 * gave it stays assigned. With that mod still ticked, Actions and Menus registers the first mod's
 * action of an ID (by mod ID, so this one) and skips the mod's, logged.
 */
public final class SearchShortcut implements ActionProvider {
    static final String ACTION_ID = "browser_framework_focus_side_browser_search";

    @Override
    public void declare(Actions actions) {
        actions.action(ACTION_ID, "Focus Side Browser Search Bar")
               .category("browser") // Bitwig's own Browser category
               .onRun(context -> SideBrowser.focusSearch(context.widget())); // the project window
    }
}
