package bml.themes.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

/**
 * The framework's options, on Settings > Appearance, a full page Framework: Interface shares (the
 * same page ID and label; neither framework needs the other): the theme folders (under their heading,
 * as the Panels page lists its folders), the theme (its colours, applied at once, and its folder for
 * other frameworks; stored under "colours"), then after a divider the fonts and the icons and images
 * (applied when Bitwig starts). Original is Bitwig's own. Choosing a theme also writes Bitwig's own
 * Contrast settings (ThemeContrast), whatever Interface's switch says. The sections have no headings except the
 * folders'; their positions place them among Interface's: folders 100, theme 200, Appearance options
 * 300, divider 400, fonts and icons 500, divider 600, then Interface's other options.
 *
 * <p>Interface's From theme / Custom switch governs the fonts and the icons and images too. Interface
 * names its mode in the system property {@code patchbay.interface.options} and signals a switch
 * (bml.panels.OptionsMode, reached by reflection: neither framework requires the other). From theme,
 * both follow the theme (Original where it has no fonts.properties or overlays/), greyed out; the
 * stored choices are always the ones in effect, so Custom keeps them, and Bitwig starts with them.
 * Without Interface the property is unset and both are the user's, as before.
 */
public final class ThemeSettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        Page page = preferences.fullPage("appearance", "Appearance");
        preferences.divider(page, "after_theme", 400);
        preferences.divider(page, "after_theme_files", 600);
        Section folders = preferences.section(page, "theme_folders", "Theme folders", 100);
        Section theme = preferences.section(page, "theme", 200);
        Section files = preferences.section(page, "theme_files", 500);
        preferences.folders("theme_folders", "Theme folders").in(folders)
                .value(ThemeLibrary::folders, list -> {
                    boolean had = hasColours();
                    ThemeLibrary.setFolders(list);
                    // the chosen theme left the folders (Bitwig's own colours, as at a start without it) or came back
                    if (hasColours() != had) ThemeRuntime.applyColours(ThemeLibrary.colours());
                    Preferences.refreshSettings(); // the dropdowns list the folders' themes
                });
        preferences.dropdown("colours", "Theme", () -> names(Part.COLOURS)).in(theme)
                .value(() -> shown(ThemeLibrary.colours()), name -> {
                    ThemeLibrary.setColours(name);
                    ThemeContrast.choose(ThemeLibrary.colours());
                    ThemeRuntime.applyColours(ThemeLibrary.colours());
                    if (fromTheme()) follow();
                });
        preferences.dropdown("fonts", "Fonts (needs restart)", () -> names(Part.FONTS)).in(files)
                .value(() -> shown(ThemeLibrary.fonts()), ThemeLibrary::setFonts).needsRestart()
                .enabled(() -> !fromTheme());
        preferences.dropdown("icons", "Icons and images (needs restart)", () -> names(Part.OVERLAYS)).in(files)
                .value(() -> shown(ThemeLibrary.icons()), ThemeLibrary::setIcons).needsRestart()
                .enabled(() -> !fromTheme());
        listen();
        checkOnce();
    }

    /**
     * Chooses a theme as the Theme option does ("" or "Original": Bitwig's own colours). Returns false when
     * no theme with colours has that name. On Bitwig's GUI thread.
     */
    static boolean choose(String name) {
        String n = name == null ? "" : name.trim();
        if (!n.isEmpty() && !ThemeLibrary.NONE.equalsIgnoreCase(n)) {
            ThemeLibrary.Theme t = ThemeLibrary.find(n);
            if (t == null || !t.colours()) return false;
            n = t.name();
        }
        ThemeLibrary.setColours(n.isEmpty() ? ThemeLibrary.NONE : n);
        ThemeContrast.choose(ThemeLibrary.colours());
        ThemeRuntime.applyColours(ThemeLibrary.colours());
        if (fromTheme()) follow();
        else Preferences.refreshSettings();
        return true;
    }

    /** Whether the chosen colour theme is in the theme folders (false for Original). */
    private static boolean hasColours() {
        String name = ThemeLibrary.colours();
        if (name.isBlank()) return false;
        ThemeLibrary.Theme t = ThemeLibrary.find(name);
        return t != null && t.colours();
    }

    // ---- Interface's From theme / Custom switch ----

    private static final String MODE_CLASS = "bml.panels.OptionsMode", MODE_PROPERTY = "patchbay.interface.options";
    /** Set once the first start with the switch has been checked (checkOnce). */
    private static final String CHECKED = "follows_options_switch";
    /** The fonts and icons Bitwig started with: a change back to them needs no restart. */
    private static final String START_FONTS = ThemeLibrary.fonts(), START_ICONS = ThemeLibrary.icons();
    private static Class<?> mode;

    /** Whether Interface is running with its switch at From theme. */
    static boolean fromTheme() {
        return "theme".equals(System.getProperty(MODE_PROPERTY, "").trim());
    }

    /** Follows Interface's switch when Interface is there (loading its class publishes the mode). */
    private static void listen() {
        if (mode != null) return;
        try {
            Class<?> type = Class.forName(MODE_CLASS, true, ThemeSettings.class.getClassLoader());
            type.getMethod("onChange", Runnable.class).invoke(null, (Runnable) () -> {
                if (fromTheme()) follow();
            });
            mode = type;
            ThemeRuntime.MOD.log("Fonts and icons follow Interface's From theme / Custom switch.");
        } catch (ClassNotFoundException | NoSuchMethodException absent) {
            // no Interface: the fonts and icons are the user's
        } catch (Throwable failure) {
            ThemeRuntime.MOD.log("Could not follow Interface's From theme / Custom switch", failure);
        }
    }

    /**
     * Once, at the first start with the switch: a user whose fonts or icons differ from what the theme
     * gives keeps them, by Interface switching to Custom (with every value in effect), so nothing moves.
     */
    private static void checkOnce() {
        if (mode == null || ThemeRuntime.MOD.settings().getBoolean(CHECKED, false)) return;
        ThemeRuntime.MOD.settings().putBoolean(CHECKED, true);
        String[] want = themes();
        if (!fromTheme() || want == null || (want[0].equals(ThemeLibrary.fonts()) && want[1].equals(ThemeLibrary.icons()))) return;
        try {
            mode.getMethod("keepCustom", String.class).invoke(null, "Themes' fonts or icons differ from the theme's");
        } catch (Throwable failure) {
            ThemeRuntime.MOD.log("Could not keep the fonts and icons chosen: Interface didn't switch to Custom", failure);
        }
    }

    /**
     * What the theme gives: its name for the fonts and for the icons where it has them, else "" (Original).
     * Null when the chosen theme isn't in the theme folders, so nothing is known to follow.
     */
    private static String[] themes() {
        String name = ThemeLibrary.colours();
        if (name.isBlank()) return new String[] {"", ""};
        ThemeLibrary.Theme t = ThemeLibrary.find(name);
        if (t == null || !t.colours()) return null;
        return new String[] {ThemeFonts.has(t) ? t.name() : "", t.overlays() != null ? t.name() : ""};
    }

    /**
     * From theme: the fonts and icons become the theme's. Bitwig's restart notice shows when they change
     * to something other than what Bitwig started with, as the dropdowns' own notice does.
     */
    private static void follow() {
        String[] want = themes();
        if (want == null) return;
        List<String> restart = new ArrayList<>();
        if (!want[0].equals(ThemeLibrary.fonts())) {
            ThemeLibrary.setFonts(want[0]);
            if (!Objects.equals(want[0], START_FONTS)) restart.add("Fonts");
        }
        if (!want[1].equals(ThemeLibrary.icons())) {
            ThemeLibrary.setIcons(want[1]);
            if (!Objects.equals(want[1], START_ICONS)) restart.add("Icons and images");
        }
        if (!restart.isEmpty()) Preferences.restartNotice(String.join(" and ", restart));
        Preferences.refreshSettings();
    }

    /** The part of a theme a dropdown chooses. */
    private enum Part { COLOURS, OVERLAYS, FONTS }

    /** Original, then each theme that has that part (every theme has colours). */
    private static List<String> names(Part part) {
        List<String> out = new ArrayList<>();
        out.add(ThemeLibrary.NONE);
        for (ThemeLibrary.Theme t : ThemeLibrary.themes()) if (part == Part.COLOURS ? t.colours() : (part == Part.OVERLAYS ? t.overlays() != null : ThemeFonts.has(t))) out.add(t.name());
        return out;
    }

    private static String shown(String saved) {
        return saved == null || saved.isBlank() ? ThemeLibrary.NONE : saved;
    }
}
