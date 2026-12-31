package bml.panels;

import java.util.ArrayList;
import java.util.List;

import bml.api.Settings;
import bml.preferences.Page;
import bml.preferences.Preferences;
import bml.preferences.Section;

/**
 * Bitwig's main panels, each declared by the framework itself by its class, so each has a scale
 * wherever Bitwig shows it (formerly the mod Panel: Scale Each Panel, panel-scale). The classes share
 * no ancestor below Bitwig's panel class, so a panel matches one entry. Every panel starts at 100%,
 * where it is built exactly as Bitwig builds it (Scale.unwrappedAtDefault). The options are the last
 * rows of Settings > Appearance, each a row of option buttons, smallest first.
 * Not part of the API.
 */
final class PanelScales {
    /** A panel: its ID (the stored scale's key), its label (Bitwig's own name for it, in sentence case as Bitwig's menus write it) and its class. */
    record Entry(String id, String label, Class<?> panelClass) {
    }

    static final List<Entry> PANELS = List.of(
            new Entry("tracks", "Tracks", bitwig.obf.ajv.class),              // the arranger
            new Entry("editor", "Detail editor", bitwig.obf.ajP.class),
            new Entry("mixer", "Mixer", bitwig.obf.akj.class),                // the big mixer and the small one
            new Entry("devices", "Device panel", bitwig.obf.ajS.class),
            new Entry("inspector", "Inspector", bitwig.obf.akc.class),
            new Entry("browser", "Browser panel", bitwig.obf.ajz.class),      // akW, the Browser panel, is its only subclass
            new Entry("project", "Project panel", bitwig.obf.akT.class),      // with its own tabs (Settings, Info, ...)
            new Entry("studio", "Studio monitoring panel", bitwig.obf.alc.class),
            new Entry("mappings", "Mappings panel", bitwig.obf.akf.class),
            new Entry("keyboard", "On-screen keyboard", bitwig.obf.akt.class));

    /** Scale Each Panel's scales were kept in the framework's settings under its own mod ID. */
    private static final String OLD_MOD = "panel-scale";
    private static final String MIGRATED = "scale.panel_scale_read";

    private PanelScales() {
    }

    /** The framework's own declarations (Registry.load), after Scale Each Panel's scales are carried over. */
    static void declare(Panels panels) {
        migrate();
        for (Entry panel : PANELS) {
            panels.bitwigPanel(panel.id(), panel.label(), panel.panelClass()).scaleSetting(false);
        }
    }

    /**
     * Once: each panel's scale as Scale Each Panel stored it ({@code panel-scale.<id>.scale}, read only)
     * becomes the framework's ({@code panel-management-framework.<id>.scale}); a panel it had no scale
     * for starts at 100% (an older value under the framework's key is dropped).
     */
    private static void migrate() {
        Settings store = Registry.LOG.settings();
        if (store.getBoolean(MIGRATED, false)) return;
        List<String> kept = new ArrayList<>();
        for (Entry panel : PANELS) {
            String key = Registry.FRAMEWORK + "." + panel.id() + ".scale";
            String old = store.get(OLD_MOD + "." + panel.id() + ".scale", null);
            if (old != null) {
                store.put(key, old.trim());
                kept.add(panel.id() + "=" + Scale.LABELS[Math.max(0, Math.min(Scale.LABELS.length - 1, parse(old)))]);
            } else {
                store.remove(key);
            }
        }
        store.putBoolean(MIGRATED, true);
        Registry.LOG.log("scale: Panel: Scale Each Panel's scales kept: " + (kept.isEmpty() ? "none set" : kept));
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException wrong) {
            return Scale.DEFAULT;
        }
    }

    /** Settings > Appearance, last: one row of option buttons per panel, "<panel> scale". */
    static void declareSettings(Preferences preferences) {
        Page page = InterfaceOptions.appearance(preferences);
        Section section = preferences.section(page, "panel_scales", 900);
        String[] choices = PanelScale.choices().toArray(String[]::new);
        for (Entry panel : PANELS) {
            String id = panel.id();
            preferences.choice("scale_" + id, panel.label() + " scale", choices)
                       .in(section)
                       .value(() -> PanelScale.get(Registry.FRAMEWORK, id), index -> PanelScale.set(Registry.FRAMEWORK, id, index));
        }
    }
}
