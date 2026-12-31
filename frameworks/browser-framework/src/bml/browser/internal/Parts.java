package bml.browser.internal;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import bml.api.Settings;
import bml.browser.Feature;
import bml.browser.Scope;

/**
 * The framework's own options for the side browser's parts (Settings > Mods > Browser): one checkbox
 * per part, ticked while it is shown. Every part is shown until the user unticks it, so the defaults
 * are Bitwig's. An unticked part holds its features off as a mod's {@code Browser.hide} does, under
 * the framework's own ID; a browser view that claims a feature still decides it while the view is
 * chosen.
 *
 * <p>Stored in the framework's settings as {@code hide.<part>} = true while hidden. The first launch
 * keeps the user's earlier choices: Browser: Toggle Parts' values (its settings file, beside the
 * framework's own, only read), else the framework's own switches of 0.2 and earlier (each feature's
 * value under its ID, a per-browser feature's with {@code .side}; a part is hidden if any of its
 * features was off). Then {@code hide.toggle_parts_read} is set and neither is read again.
 */
final class Parts {
    private static final String MIGRATED = "hide.toggle_parts_read";

    /** An option: one group of the side browser's features, and its label in Settings (ticked = shown). */
    enum Part {
        QUICK_SOURCES("quick-sources", "Quick Sources",
                Feature.QUICK_SOURCES_VISIBLE, Feature.QUICK_SOURCES_ACTIONS),
        FILTERS("filtering", "Filters",
                Feature.FILTERS_VISIBLE, Feature.FILTERING, Feature.FILTER_AUTO_SHOW),
        SUGGESTIONS("suggestions", "Search suggestions",
                Feature.SUGGEST_SOURCES, Feature.SUGGEST_INSTRUMENT_KINDS, Feature.SUGGEST_FILTER_VALUES,
                Feature.SUGGEST_OTHER_CATEGORIES, Feature.SUGGEST_EVERYTHING),
        DETAILS("details-pane", "Details pane",
                Feature.DETAILS_VISIBLE, Feature.DETAILS_ACTIONS);

        /** The option's ID and label, as Browser: Toggle Parts had them. */
        final String id, label;
        final List<Feature> features;

        Part(String id, String label, Feature... features) {
            this.id = id;
            this.label = label;
            this.features = List.of(features);
        }

        String key() {
            return "hide." + id;
        }

        /** The user's choice: hidden or not (shown until chosen). */
        boolean hidden() {
            return State.store().getBoolean(key(), false);
        }

        void setHidden(boolean hidden) {
            State.store().putBoolean(key(), hidden);
            apply(this);
        }
    }

    private static boolean loaded;

    private Parts() {
    }

    /** Once the providers have declared, before the old switches are removed: keeps earlier choices, then applies every part. */
    static void load() {
        migrate(State.store());
        loaded = true;
        for (Part part : Part.values()) apply(part);
    }

    /** Holds the part's features off while it is hidden, or lets them go. */
    static void apply(Part part) {
        if (!loaded) return; // load applies every part
        boolean hidden = part.hidden();
        for (Feature feature : part.features) State.INSTANCE.hide(State.FRAMEWORK, feature, Scope.SIDE, hidden);
    }

    private static void migrate(Settings store) {
        if (store.getBoolean(MIGRATED, false)) return;
        List<String> kept = new ArrayList<>();
        Properties toggleParts = null;
        try {
            Path old = togglePartsFile();
            if (old != null && Files.isRegularFile(old)) {
                toggleParts = new Properties();
                try (InputStream in = Files.newInputStream(old); Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    toggleParts.load(reader);
                }
            }
        } catch (Throwable failure) {
            State.LOG.log("parts: could not read Browser: Toggle Parts' choices", failure);
            toggleParts = null;
        }
        for (Part part : Part.values()) {
            try {
                if (store.get(part.key(), null) != null) continue; // the user's own choice here
                String value = toggleParts == null ? null : toggleParts.getProperty(part.key());
                if (value != null && !value.isBlank()) {
                    boolean hidden = Boolean.parseBoolean(value.trim());
                    store.putBoolean(part.key(), hidden);
                    kept.add(part.key() + "=" + hidden + " (Toggle Parts)");
                    continue;
                }
                boolean found = false, off = false; // the framework's own switches of 0.2 and earlier
                for (Feature feature : part.features) {
                    String old = store.get(feature.perBrowser() ? feature.id() + ".side" : feature.id(), null);
                    if (old == null) continue;
                    found = true;
                    off |= !Boolean.parseBoolean(old.trim());
                }
                if (!found) continue;
                store.putBoolean(part.key(), off);
                kept.add(part.key() + "=" + off + " (the framework's old switches)");
            } catch (Throwable failure) {
                State.LOG.log("parts: " + part.label + ": keeping the earlier choice failed", failure);
            }
        }
        State.LOG.log("parts: earlier choices kept: " + (kept.isEmpty() ? "none set" : kept));
        store.putBoolean(MIGRATED, true);
    }

    /** Browser: Toggle Parts' settings file: beside the framework's own settings folder. Null when Patchbay doesn't name it. */
    private static Path togglePartsFile() throws Exception {
        String config = System.getenv("BML_MOD_CONFIG");
        if (config == null || config.isBlank()) return null;
        Properties bindings = new Properties();
        try (InputStream in = Files.newInputStream(Path.of(config))) {
            bindings.load(in);
        }
        String own = bindings.getProperty("mod." + State.FRAMEWORK + ".data.path");
        if (own == null || own.isBlank()) return null;
        return Path.of(own.trim()).resolveSibling("browser-hide-parts").resolve("settings.properties");
    }
}
