package bml.themes.internal;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** What {@link bml.themes.ThemeEvents} does: the public class delegates here, so the rest of the framework stays package-private. */
public final class Events {
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private Events() {
    }

    /** Calls {@code listener} after every theme switch, on Bitwig's GUI thread. */
    public static void onChange(Runnable listener) {
        if (listener != null) LISTENERS.add(listener);
    }

    /** The theme folders, in order (Settings > Appearance > Theme folders). */
    public static List<Path> folders() {
        return List.copyOf(ThemeLibrary.folders());
    }

    /**
     * Every theme, font set and icon set in the theme folders, in the order Settings lists them: {@code name};
     * {@code bte}, {@code folder} and {@code overlays}, absolute paths or "" where it has none; {@code fonts},
     * "true" when it has a fonts.properties; {@code in}, the theme folder it is in.
     */
    public static List<Map<String, String>> themes() {
        List<Map<String, String>> out = new ArrayList<>();
        for (ThemeLibrary.Theme t : ThemeLibrary.themes()) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("name", t.name());
            m.put("bte", t.bte() == null ? "" : t.bte().toAbsolutePath().toString());
            m.put("folder", t.folder() == null ? "" : t.folder().toAbsolutePath().toString());
            m.put("overlays", t.overlays() == null ? "" : t.overlays().toAbsolutePath().toString());
            m.put("fonts", String.valueOf(ThemeFonts.has(t)));
            Path own = t.folder() != null ? t.folder() : t.bte();
            m.put("in", own == null || own.toAbsolutePath().getParent() == null ? "" : own.toAbsolutePath().getParent().toString());
            out.add(m);
        }
        return out;
    }

    /** Every colour name Bitwig has registered, with Bitwig's own value (packed ARGB), whatever the theme. */
    public static Map<String, Integer> colours() {
        return ThemeRuntime.stockColours();
    }

    /**
     * Shows these colours (the text of a .bte file) as the chosen theme's until {@link #reapply} or another
     * switch, without touching its file: for an editor's unsaved changes. Listeners aren't told. Throws
     * {@link IllegalStateException} when no theme with colours is chosen. GUI thread.
     */
    public static void preview(String bte) {
        ThemeRuntime.previewColours(bte);
    }

    /** Reads the chosen theme's files again and applies them, as choosing it again would. GUI thread. */
    public static void reapply() {
        ThemeRuntime.applyColours(ThemeLibrary.colours());
    }

    /**
     * Makes the theme of that name Bitwig's Theme, as Settings > Appearance > Theme does ("" for Original).
     * Returns false when no theme with colours has that name. GUI thread.
     */
    public static boolean choose(String name) {
        return ThemeSettings.choose(name);
    }

    /**
     * Bitwig's Contrast rows, in the Contrast page's order: {@code key} (as in contrast.properties), {@code label},
     * {@code type} ("number" or "colour"), {@code default} (Bitwig's: a number, or "black"), {@code min} and
     * {@code max} for numbers, and {@code now}, the value in Bitwig. GUI thread.
     */
    public static List<Map<String, Object>> contrast() {
        return ThemeContrast.rows();
    }

    /**
     * Writes these Contrast values (the text of a contrast.properties file; a key left out shows the value
     * Bitwig had before the first preview) to Bitwig's preferences, keeping the values from before the first preview in memory, until
     * {@link #endContrastPreview} or a theme is chosen. GUI thread.
     */
    public static void previewContrast(String properties) {
        ThemeContrast.preview(properties);
    }

    /** Writes back the Contrast values from before the first {@link #previewContrast}; false when nothing was previewed. GUI thread. */
    public static boolean endContrastPreview() {
        return ThemeContrast.endPreview();
    }

    /**
     * Writes the Contrast rows the chosen theme declares (its contrast.properties; Bitwig's defaults for
     * Original) to Bitwig's preferences, as choosing the theme does: for an editor's Save. Ends a preview. GUI thread.
     */
    public static void applyContrast() {
        ThemeContrast.choose(ThemeLibrary.colours());
    }

    /** A switch has been applied: every listener, in order. */
    public static void fire() {
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (Throwable t) {
                ThemeRuntime.MOD.log("A listener for theme changes failed: " + listener, t);
            }
        }
    }
}
