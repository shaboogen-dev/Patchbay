package bml.browser.internal;

import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

/**
 * The framework's settings, on Settings → Mods → Browser: which view runs the side browser
 * (Standard, or a view a mod declares; shown once a mod declares one), then one checkbox per part of
 * the side browser ({@link Parts}), ticked while the part is shown. The choice of view lives here
 * because only one view can run the browser at a time; the parts are here because the framework
 * controls them. A view's own options are its mod's.
 */
public final class BrowserSettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        State.get(); // providers declared, views known, parts applied
        Page mods = preferences.page("mods", "Mods"); // the page every mod shares: this exact ID
        Section browser = preferences.section(mods, "browser-framework", "Browser");
        String[] options = Views.options();
        if (options.length >= 2) { // Standard and at least one view
            preferences.dropdown("view", "Browser view", options)
                       .in(browser)
                       .value(Views::chosen, Views::choose);
        }
        for (Parts.Part part : Parts.Part.values()) {
            preferences.checkbox(part.id, part.label)
                       .in(browser)
                       .value(() -> !part.hidden(), shown -> part.setHidden(!shown));
        }
    }
}
