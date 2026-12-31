package bml.panels;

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

/**
 * The sides options' saved values, in the framework's own settings. Panel: Choose Sides kept them in
 * its own settings ({@code mods/choose-panel-sides/settings.properties}, beside the framework's in
 * BML's settings folder); the first time the framework runs, the values found there are copied in
 * (each only if the framework has none of its own yet), so the user's earlier choices stay. The old
 * file is only read. Patchbay names the framework's own settings folder (its mod config's
 * {@code mod.panel-management-framework.data.path}); the old one is beside it. Not part of the API.
 */
final class SidesStore {
    static final String[] KEYS = {"track_headers_side", "track_controls_side", "track_colour_bar_side", "inspector_side", "browser_side"};
    private static final String MIGRATED = "sides.choose_panel_sides_read";

    private SidesStore() {
    }

    static Settings migrated(Settings store) {
        if (store.getBoolean(MIGRATED, false)) return store;
        try {
            Path old = oldFile();
            if (old != null && Files.isRegularFile(old)) {
                Properties p = new Properties();
                try (InputStream in = Files.newInputStream(old); Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    p.load(reader);
                }
                List<String> kept = new ArrayList<>();
                for (String key : KEYS) {
                    String value = p.getProperty(key);
                    if (value == null || value.isBlank() || store.get(key, null) != null) continue;
                    store.put(key, value.trim());
                    kept.add(key + "=" + value.trim());
                }
                ChoosePanelSides.MOD.log("sides: Panel: Choose Sides' choices kept: " + (kept.isEmpty() ? "none set" : kept));
            }
        } catch (Throwable failure) {
            ChoosePanelSides.MOD.log("sides: could not read Panel: Choose Sides' choices; the sides start as Bitwig's", failure);
        }
        store.putBoolean(MIGRATED, true);
        return store;
    }

    /** Choose Sides' settings file: beside the framework's own settings folder. Null when Patchbay doesn't name it. */
    private static Path oldFile() throws Exception {
        String config = System.getenv("BML_MOD_CONFIG");
        if (config == null || config.isBlank()) return null;
        Properties bindings = new Properties();
        try (InputStream in = Files.newInputStream(Path.of(config))) {
            bindings.load(in);
        }
        String own = bindings.getProperty("mod.panel-management-framework.data.path");
        if (own == null || own.isBlank()) return null;
        return Path.of(own.trim()).resolveSibling("choose-panel-sides").resolve("settings.properties");
    }
}
