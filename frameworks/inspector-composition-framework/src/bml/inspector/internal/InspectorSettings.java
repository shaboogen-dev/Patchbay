package bml.inspector.internal;

import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

/** The framework's own registration with the Settings framework: Settings > Mods > Inspector. Not part of the API. */
public final class InspectorSettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        Page mods = preferences.page("mods", "Mods"); // the page every mod shares: this exact ID
        Section section = preferences.section(mods, "inspector_composition_framework", "Inspector");
        preferences.checkbox("minimise_blocks", "Minimise blocks")
                   .in(section)
                   .value(Minimise::on, Minimise::setOn);
    }
}
