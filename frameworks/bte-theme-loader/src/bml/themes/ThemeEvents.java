package bml.themes;

import bml.themes.internal.Events;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Tells other frameworks that the user chose another theme. They reach it by reflection, so neither
 * side depends on the other:
 *
 * <pre>
 * Class.forName("bml.themes.ThemeEvents")
 *      .getMethod("onChange", Runnable.class).invoke(null, (Runnable) this::reload);
 * </pre>
 *
 * A listener runs on Bitwig's GUI thread after a switch is applied: the colours are set, and the
 * system properties {@code patchbay.themes.colours} and {@code patchbay.themes.folder} name the new
 * theme; Bitwig is redrawn after the listeners have run. Listeners run in the order they were added
 * and are held for as long as Bitwig runs. One that throws is logged, and the others still run.
 * Nothing is called for the theme in use at start: read the properties when you start.
 *
 * <p>For an editor (Themes: Theme Editor), also by reflection: {@link #folders}, {@link #themes} and
 * {@link #colours} read; {@link #preview}, {@link #reapply} and {@link #choose} change what Bitwig shows,
 * on Bitwig's GUI thread. For the Contrast settings: {@link #contrast} reads; {@link #previewContrast},
 * {@link #endContrastPreview} and {@link #applyContrast} write Bitwig's preferences, on its GUI thread.
 */
public final class ThemeEvents {
    private ThemeEvents() {
    }

    /** Calls {@code listener} after every theme switch, on Bitwig's GUI thread. */
    public static void onChange(Runnable listener) {
        Events.onChange(listener);
    }

    /** The theme folders, in order (Settings > Appearance > Theme folders). */
    public static List<Path> folders() {
        return Events.folders();
    }

    /**
     * Every theme, font set and icon set in the theme folders, in the order Settings lists them: {@code name};
     * {@code bte}, {@code folder} and {@code overlays}, absolute paths or "" where it has none; {@code fonts},
     * "true" when it has a fonts.properties; {@code in}, the theme folder it is in.
     */
    public static List<Map<String, String>> themes() {
        return Events.themes();
    }

    /** Every colour name Bitwig has registered, with Bitwig's own value (packed ARGB), whatever the theme. */
    public static Map<String, Integer> colours() {
        return Events.colours();
    }

    /**
     * Shows these colours (the text of a .bte file) as the chosen theme's until {@link #reapply} or another
     * switch, without touching its file: for an editor's unsaved changes. Listeners aren't told. Throws
     * {@link IllegalStateException} when no theme with colours is chosen. GUI thread.
     */
    public static void preview(String bte) {
        Events.preview(bte);
    }

    /** Reads the chosen theme's files again and applies them, as choosing it again would. GUI thread. */
    public static void reapply() {
        Events.reapply();
    }

    /**
     * Makes the theme of that name Bitwig's Theme, as Settings > Appearance > Theme does ("" for Original).
     * Returns false when no theme with colours has that name. GUI thread.
     */
    public static boolean choose(String name) {
        return Events.choose(name);
    }

    /**
     * Bitwig's Contrast rows, in the Contrast page's order: {@code key} (as in contrast.properties), {@code label},
     * {@code type} ("number" or "colour"), {@code default} (Bitwig's: a number, or "black"), {@code min} and
     * {@code max} for numbers, and {@code now}, the value in Bitwig. GUI thread.
     */
    public static List<Map<String, Object>> contrast() {
        return Events.contrast();
    }

    /**
     * Writes these Contrast values (the text of a contrast.properties file; a key left out shows the value
     * Bitwig had before the first preview) to Bitwig's preferences, keeping the values from before the first preview in memory, until
     * {@link #endContrastPreview} or a theme is chosen. GUI thread.
     */
    public static void previewContrast(String properties) {
        Events.previewContrast(properties);
    }

    /** Writes back the Contrast values from before the first {@link #previewContrast}; false when nothing was previewed. GUI thread. */
    public static boolean endContrastPreview() {
        return Events.endContrastPreview();
    }

    /**
     * Writes the Contrast rows the chosen theme declares (its contrast.properties; Bitwig's defaults for
     * Original) to Bitwig's preferences, as choosing the theme does: for an editor's Save. Ends a preview. GUI thread.
     */
    public static void applyContrast() {
        Events.applyContrast();
    }
}
