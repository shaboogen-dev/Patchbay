package bml.panels;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import bitwig.obf.dpN; // Bitwig's UI event loop

/**
 * The active theme's interface values: {@code interface.properties} in the theme's folder, which
 * Framework: Themes names in the system property {@code patchbay.themes.folder} (unset or empty:
 * no theme, Bitwig's look). Read when first needed and on every Panels.refresh; when Themes offers
 * a change signal (ThemeEvents.onChange, reached by reflection: neither framework requires the
 * other), a theme change applies at once. The values in effect are the theme's, the mods' over
 * them, and the user's options over those while the options are Custom (InterfaceOptions); a key
 * none of them sets is Bitwig's. Not part of the API.
 */
final class ThemeKeys {
    static final String FOLDER_PROPERTY = "patchbay.themes.folder";
    static final String FILE = "interface.properties";
    /** Where Framework: Themes may offer its change signal: a public static onChange(Runnable). */
    private static final List<String> SIGNALS = List.of("bml.themes.ThemeEvents", "dev.bitwigre.mods.btethemeloader.ThemeEvents");

    /**
     * One theme's values. bars null: none given. sides: SIDES' sides in order, each L or R. Per frame style:
     * styleBorder a border type as Bitwig names it (BORDERS), styleWidth an outline width, styleGradient a
     * gradient amount (-1 to 1). knobs: per knob style or size, by "<name><suffix>" (KNOB_KEYS), its value.
     */
    record Values(String folder, List<String> bars, double radiusScale, double pillMaxHeight, double pillRoundness,
                  Set<String> plainRows, Map<String, Double> styleRadius, Map<String, boolean[]> styleCorners,
                  Map<String, String> styleBorder, Map<String, Double> styleWidth, Map<String, Double> styleGradient,
                  Map<String, Double> knobs, String sides, Map<String, Double> looks) {
        static final Values NONE = none("");

        static Values none(String folder) {
            return new Values(folder, null, 1.0, 0.0, 0.8, Set.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), BITWIG_SIDES, Map.of());
        }

        /** A look's value (LOOKS), or null for Bitwig's. */
        Double look(String key) {
            return looks.get(key);
        }

        /** A knob style's or size's value for a suffix (KNOB_KEYS), or null for Bitwig's. */
        Double knob(String name, String suffix) {
            return knobs.get(name + suffix);
        }

        /** Whether the paint hooks have anything to do. */
        boolean shapes() {
            return radiusScale != 1.0 || pillMaxHeight > 0 || !plainRows.isEmpty();
        }
    }

    /** The sides keys, in the order of Values.sides, each left or right; Bitwig's sides. */
    static final List<String> SIDES = List.of("sides.track-headers", "sides.track-controls", "sides.track-colour-bar",
            "sides.inspector", "sides.browser");
    static final String BITWIG_SIDES = "LRLLR";

    /**
     * The looks: global keys, each over a family of knob or frame styles. A per-style key beats them; the user's
     * Appearance options (Custom) set them and the per-style keys of their family aside. ORIGINAL: no value
     * (Bitwig's own), as the options store it.
     */
    static final String KNOB_SHADING = "knob.gradient", RING_THICKNESS = "knob.arc-width-scale", BUTTON_SHADING = "buttons.gradient",
            PANEL_SHADING = "panels.gradient", OUTLINE_WEIGHT = "outline.scale", ORIGINAL = "original";
    static final List<String> LOOKS = List.of(KNOB_SHADING, RING_THICKNESS, BUTTON_SHADING, PANEL_SHADING, OUTLINE_WEIGHT);
    /** Button shading's frame styles, as Bitwig's theme names them: released, and pressed or selected (only Flat reaches these). */
    static final Set<String> BUTTONS = Set.of("Button", "Rubber button", "Inspector Style", "Inspector Style / Normal Toggle Border",
            "Rounder Button"); // Rounder Button: the toolbar's menu buttons (Bitwig's "Toolbar Action Menu") and toolbar buttons
    static final Set<String> PRESSED_BUTTONS = Set.of("Pressed button", "Pressed rubber button", "Selected rubber button",
            "Inspector Style / Pressed Toggle Border", "Pressed Rounder Button");
    /** Panel shading's frame styles: the panels Bitwig draws with a gradient fill (raised). */
    static final Set<String> PANELS = Set.of("Panel Sink", "Panel Body", "Group Panel Item");

    private static final Set<String> KNOWN = Set.of("bars", "radius.scale", "pill.max-height", "pill.roundness",
            "outlines.header", "outlines.main", "outlines.footer",
            "sides.track-headers", "sides.track-controls", "sides.track-colour-bar", "sides.inspector", "sides.browser",
            KNOB_SHADING, RING_THICKNESS, BUTTON_SHADING, PANEL_SHADING, OUTLINE_WEIGHT);

    /** The border types a frame style can have, as Bitwig names them. */
    static final List<String> BORDERS = List.of("flat", "solid", "raised", "sunken", "ridge", "groove", "underline");
    /** The per-style keys: frame.<style><suffix>. */
    private static final List<String> STYLE_KEYS = List.of(".radius", ".corners", ".border", ".outline-width", ".gradient");
    /** The per-knob keys: knob.<style or size><suffix>. A knob style takes .gradient, a knob size the radii and arc width. */
    static final String KNOB_GRADIENT = ".gradient", KNOB_BODY = ".body-radius", KNOB_ARC = ".arc-radius", KNOB_ARC_WIDTH = ".arc-width";
    private static final List<String> KNOB_KEYS = List.of(KNOB_GRADIENT, KNOB_BODY, KNOB_ARC, KNOB_ARC_WIDTH);

    private static volatile Values current;
    private static boolean listening;
    /** The theme's file as read (empty: none); the mods' values go over it. Guarded by ThemeKeys.class. */
    private static Properties themeFile = new Properties();
    /** The values in effect as text, by key (what the options show). */
    private static volatile Map<String, String> effective = Map.of();
    /** The sides changed since the windows were last built for them. Guarded by ThemeKeys.class. */
    private static boolean sidesMoved;

    private ThemeKeys() {
    }

    /** The values in effect (read once when first asked). */
    static Values current() {
        Values v = current;
        if (v == null) {
            reload();
            v = current;
        }
        return v;
    }

    /** The value in effect for a key, as text, or null where Bitwig's applies. */
    static String effective(String key) {
        current();
        return effective.get(key);
    }

    /**
     * Reads the file again if the theme's folder is no longer the one read (Themes may name it after the
     * first read). Called as a window is built: if the sides moved, the windows are built again once
     * this build is done.
     */
    static void followFolder() {
        Values v = current;
        String folder = System.getProperty(FOLDER_PROPERTY, "").trim();
        if (v == null || !v.folder().equals(folder)) {
            reload();
            boolean moved;
            synchronized (ThemeKeys.class) {
                moved = sidesMoved;
            }
            if (moved) dpN.TVZ().asyncExec(() -> applied(false));
        }
    }

    /** Reads the theme's file again (its folder from the property). Returns whether the values changed. */
    static synchronized boolean reload() {
        listen();
        String folder = System.getProperty(FOLDER_PROPERTY, "").trim();
        themeFile = folder.isEmpty() ? new Properties() : readFile(folder);
        return recompute(folder);
    }

    /** Whether a key is one of the values (for a mod's Interface.value): not bars, which has its own call. */
    static boolean knownKey(String key) {
        if (KNOWN.contains(key)) return !key.equals("bars");
        return styleKey(key) != null || knobKey(key) != null;
    }

    /** Removes a look's key and the per-style keys of its family (the theme's and the mods'), for the user's option. */
    private static void setAside(Properties merged, String look) {
        merged.remove(look);
        for (String key : merged.stringPropertyNames()) {
            boolean family = switch (look) {
                case KNOB_SHADING -> KNOB_GRADIENT.equals(knobKey(key));
                case RING_THICKNESS -> KNOB_ARC_WIDTH.equals(knobKey(key));
                case OUTLINE_WEIGHT -> ".outline-width".equals(styleKey(key));
                default -> { // the frame gradients
                    String suffix = styleKey(key);
                    if (!".gradient".equals(suffix)) yield false;
                    String style = key.substring(6, key.length() - suffix.length());
                    yield look.equals(PANEL_SHADING) ? PANELS.contains(style) : BUTTONS.contains(style) || PRESSED_BUTTONS.contains(style);
                }
            };
            if (family) merged.remove(key);
        }
    }

    /** The suffix of a per-style key (".radius" and so on), or null if the key isn't one. */
    private static String styleKey(String key) {
        if (!key.startsWith("frame.")) return null;
        for (String suffix : STYLE_KEYS) if (key.endsWith(suffix) && key.length() > 6 + suffix.length()) return suffix;
        return null;
    }

    /** The suffix of a per-knob key (".gradient" and so on), or null if the key isn't one. */
    private static String knobKey(String key) {
        if (!key.startsWith("knob.")) return null;
        for (String suffix : KNOB_KEYS) if (key.endsWith(suffix) && key.length() > 5 + suffix.length()) return suffix;
        return null;
    }

    /**
     * A mod or the user's options changed a value: the values in effect again, then a redraw, the
     * windows built again if the sides or the bar order moved, and the open Settings page shown again.
     * On Bitwig's UI loop.
     */
    static void valuesChanged() {
        boolean changed;
        synchronized (ThemeKeys.class) {
            Values v = current;
            if (v == null) return; // read when first needed, with the mods' values
            changed = recompute(v.folder());
        }
        applied(changed);
    }

    /** After the values in effect were worked out again: see valuesChanged. */
    private static void applied(boolean changed) {
        boolean moved;
        synchronized (ThemeKeys.class) {
            moved = sidesMoved;
            if (Ui.started()) sidesMoved = false; // nothing built yet: the first build uses them
        }
        if (Ui.started()) {
            if (changed) Shapes.redrawSoon();
            if (moved || Bars.differsFromBuilt(Ui.inEffect())) Panels.refresh();
        }
        InterfaceOptions.showAgain();
    }

    /**
     * The values in effect: the theme's file, the mods' values over it, the user's options over those
     * (only while the options are Custom). Returns whether they changed; the sides in effect are set,
     * and sidesMoved when they moved.
     */
    private static boolean recompute(String folder) {
        Properties merged = new Properties();
        merged.putAll(themeFile);
        Map<String, String> mods = Ui.modValues();
        merged.putAll(mods);
        Map<String, String> user = InterfaceOptions.values();
        if (!user.isEmpty()) for (String look : LOOKS) setAside(merged, look); // Custom: the user's options decide the looks
        for (Map.Entry<String, String> e : user.entrySet())
            if (!(LOOKS.contains(e.getKey()) && ORIGINAL.equalsIgnoreCase(e.getValue().trim()))) merged.put(e.getKey(), e.getValue());
        String who = (folder.isEmpty() ? "no theme" : "theme " + Path.of(folder, FILE)) + (mods.isEmpty() ? "" : ", mods' values " + mods.keySet())
                + (user.isEmpty() ? "" : ", options (Custom)");
        Values next = parse(folder, merged, who);
        Map<String, String> text = new HashMap<>();
        for (String key : merged.stringPropertyNames()) text.put(key, merged.getProperty(key).trim());
        effective = Map.copyOf(text);
        Values before = current;
        current = next;
        Shapes.keysChanged(next);
        ReadableText.turn(InterfaceOptions.readableText());
        String s = next.sides();
        boolean moved = TrackHeaders.apply(s.charAt(0) == 'R', s.charAt(1) == 'L', s.charAt(2) == 'R');
        moved |= ChoosePanelSides.apply(s.charAt(3) == 'R' ? ChoosePanelSides.RIGHT : ChoosePanelSides.LEFT,
                s.charAt(4) == 'R' ? ChoosePanelSides.RIGHT : ChoosePanelSides.LEFT);
        if (moved) sidesMoved = true;
        boolean changed = before == null || !same(before, next);
        if (changed) {
            Shapes.applyStyles(); // the frame styles made so far
            Shapes.applyKnobs(); // and the knob styles and sizes
        }
        return changed;
    }

    /**
     * A theme change, from Themes' signal: on Bitwig's UI loop, the values again, a redraw, and the windows
     * rebuilt if their bars were built in another order. Compared with the order the windows were built with,
     * not the values read before: something else may have read the new theme's values first.
     */
    private static void themeChanged() {
        try {
            reload();
            applied(true);
        } catch (Throwable failure) {
            Registry.LOG.log("interface: could not apply the theme's interface values", failure);
        }
    }

    private static void listen() {
        if (listening) return;
        listening = true;
        for (String name : SIGNALS) {
            try {
                Class<?> type = Class.forName(name, true, ThemeKeys.class.getClassLoader());
                Method onChange = type.getMethod("onChange", Runnable.class);
                onChange.invoke(null, (Runnable) () -> dpN.TVZ().asyncExec(ThemeKeys::themeChanged));
                Registry.LOG.log("interface: follows theme changes (" + name + ")");
                return;
            } catch (ClassNotFoundException | NoSuchMethodException absent) {
                // not this one (or Themes isn't there): the values are read at start and on refresh
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not follow theme changes through " + name, failure);
            }
        }
    }

    private static Properties readFile(String folder) {
        Path file = Path.of(folder, FILE);
        Properties p = new Properties();
        if (!Files.isRegularFile(file)) return p;
        try (InputStream in = Files.newInputStream(file); Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            p.load(reader);
        } catch (Throwable failure) {
            Registry.LOG.log("interface: could not read " + file + "; the theme's interface values are left out", failure);
            return new Properties();
        }
        return p;
    }

    private static Values parse(String folder, Properties p, String who) {
        if (p.isEmpty()) return Values.none(folder);
        List<String> bars = null;
        String barsText = p.getProperty("bars");
        if (barsText != null && !barsText.isBlank()) bars = Ui.rows(who, Arrays.asList(barsText.split(",")));
        double scale = number(who, p, "radius.scale", 1.0, 0, 100);
        double pillMax = number(who, p, "pill.max-height", 0.0, 0, 1000);
        double pillRound = number(who, p, "pill.roundness", 0.8, 0, 1);
        Set<String> plain = new TreeSet<>();
        for (String row : Ui.STOCK_ROWS) {
            String key = "outlines." + row;
            String text = p.getProperty(key);
            if (text == null || text.isBlank() || text.trim().equalsIgnoreCase("true")) continue;
            if (text.trim().equalsIgnoreCase("false")) plain.add(row);
            else Registry.LOG.log(who + ": " + key + " must be true or false; ignored");
        }
        StringBuilder sides = new StringBuilder();
        for (int i = 0; i < SIDES.size(); i++) {
            String key = SIDES.get(i), text = p.getProperty(key);
            char bitwigs = BITWIG_SIDES.charAt(i);
            if (text == null || text.isBlank()) sides.append(bitwigs);
            else if (text.trim().equalsIgnoreCase("left")) sides.append('L');
            else if (text.trim().equalsIgnoreCase("right")) sides.append('R');
            else {
                Registry.LOG.log(who + ": " + key + " must be left or right; ignored");
                sides.append(bitwigs);
            }
        }
        Map<String, Double> radius = new HashMap<>();
        Map<String, boolean[]> corners = new HashMap<>();
        Map<String, String> border = new HashMap<>();
        Map<String, Double> width = new HashMap<>();
        Map<String, Double> gradient = new HashMap<>();
        Map<String, Double> knobs = new HashMap<>();
        Map<String, Double> looks = new HashMap<>();
        for (String key : p.stringPropertyNames()) {
            if (LOOKS.contains(key)) {
                double v = key.equals(RING_THICKNESS) ? number(who, p, key, Double.NaN, 0, 4)
                        : key.equals(OUTLINE_WEIGHT) ? number(who, p, key, Double.NaN, 0, 10)
                        : number(who, p, key, Double.NaN, -1, 1); // the gradients
                if (!Double.isNaN(v)) looks.put(key, v);
                continue;
            }
            if (key.startsWith("knob.")) {
                String suffix = knobKey(key);
                if (suffix == null) {
                    Registry.LOG.log(who + ": unknown key " + key + " (knob.<style>.gradient, knob.<size>.body-radius, .arc-radius or .arc-width); ignored");
                    continue;
                }
                double v = switch (suffix) {
                    case KNOB_GRADIENT -> number(who, p, key, Double.NaN, -1, 1);
                    case KNOB_ARC_WIDTH -> number(who, p, key, Double.NaN, 0, 20);
                    default -> number(who, p, key, Double.NaN, 0, 50); // the radii
                };
                if (!Double.isNaN(v)) knobs.put(key.substring(5), v);
                continue;
            }
            if (!key.startsWith("frame.")) {
                if (!KNOWN.contains(key))
                    Registry.LOG.log(who + ": unknown key " + key + "; ignored");
                continue;
            }
            String suffix = styleKey(key);
            if (suffix == null) {
                Registry.LOG.log(who + ": unknown key " + key + " (frame.<style>.radius, .corners, .border, .outline-width or .gradient); ignored");
                continue;
            }
            String style = key.substring(6, key.length() - suffix.length());
            String text = p.getProperty(key);
            switch (suffix) {
                case ".radius" -> radius.put(style, number(who, p, key, 0, 0, 1000));
                case ".corners" -> {
                    boolean[] c = corners(who, key, text);
                    if (c != null) corners.put(style, c);
                }
                case ".border" -> {
                    String b = text.trim().toLowerCase(Locale.ROOT);
                    if (b.isEmpty()) continue; // Bitwig's
                    if (BORDERS.contains(b)) border.put(style, b);
                    else Registry.LOG.log(who + ": " + key + " must be one of " + BORDERS + "; ignored");
                }
                case ".outline-width" -> {
                    double w = number(who, p, key, Double.NaN, 0, 99);
                    if (!Double.isNaN(w)) width.put(style, w);
                }
                default -> { // .gradient
                    double g = number(who, p, key, Double.NaN, -1, 1);
                    if (!Double.isNaN(g)) gradient.put(style, g);
                }
            }
        }
        Registry.LOG.log("interface: " + who + ": bars " + (bars == null ? "as Bitwig's" : bars) + ", radius.scale " + scale
                + ", pill.max-height " + pillMax + ", pill.roundness " + pillRound
                + ", no outlines in " + plain + ", " + radius.size() + " frame radii, " + corners.size() + " frame corner sets, "
                + border.size() + " frame borders, " + width.size() + " outline widths, " + gradient.size() + " gradients, "
                + knobs.size() + " knob values, sides " + sides + (looks.isEmpty() ? "" : ", looks " + new TreeMap<>(looks)));
        return new Values(folder, bars, scale, pillMax, pillRound, Set.copyOf(plain), Map.copyOf(radius), Map.copyOf(corners),
                Map.copyOf(border), Map.copyOf(width), Map.copyOf(gradient), Map.copyOf(knobs), sides.toString(), Map.copyOf(looks));
    }

    private static double number(String who, Properties p, String key, double fallback, double min, double max) {
        String text = p.getProperty(key);
        if (text == null || text.isBlank()) return fallback;
        try {
            double v = Double.parseDouble(text.trim());
            if (v >= min && v <= max) return v;
        } catch (NumberFormatException wrong) {
            // logged below
        }
        Registry.LOG.log(who + ": " + key + " must be a number from " + min + " to " + max + "; ignored");
        return fallback;
    }

    /** top-left, top-right, bottom-left, bottom-right (or none) into the four flags in that order. */
    private static boolean[] corners(String who, String key, String text) {
        boolean[] c = new boolean[4];
        for (String part : text.split(",")) {
            String name = part.trim().toLowerCase(Locale.ROOT);
            switch (name) {
                case "top-left" -> c[0] = true;
                case "top-right" -> c[1] = true;
                case "bottom-left" -> c[2] = true;
                case "bottom-right" -> c[3] = true;
                case "none", "" -> { }
                default -> {
                    Registry.LOG.log(who + ": " + key + ": no corner called \"" + part.trim()
                            + "\" (top-left, top-right, bottom-left, bottom-right, none); ignored");
                    return null;
                }
            }
        }
        return c;
    }

    private static boolean same(Values a, Values b) {
        if (!a.folder().equals(b.folder()) || !a.sides().equals(b.sides()) || a.radiusScale() != b.radiusScale() || a.pillMaxHeight() != b.pillMaxHeight()
                || a.pillRoundness() != b.pillRoundness() || !a.plainRows().equals(b.plainRows())
                || !a.styleRadius().equals(b.styleRadius()) || !a.styleBorder().equals(b.styleBorder())
                || !a.styleWidth().equals(b.styleWidth()) || !a.styleGradient().equals(b.styleGradient()) || !a.knobs().equals(b.knobs())
                || !a.looks().equals(b.looks())
                || (a.bars() == null ? b.bars() != null : !a.bars().equals(b.bars()))) return false;
        if (!a.styleCorners().keySet().equals(b.styleCorners().keySet())) return false;
        for (Map.Entry<String, boolean[]> e : a.styleCorners().entrySet())
            if (!Arrays.equals(e.getValue(), b.styleCorners().get(e.getKey()))) return false;
        return true;
    }
}
