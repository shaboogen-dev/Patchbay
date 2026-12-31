package bml.themes.internal;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import bml.preferences.Preferences;
import bitwig.obf.dQF; // Settings > User Interface > Contrast: Bitwig's monitor preferences
import com.bitwig.flt.app.CHR; // the application
import com.bitwig.ramona.core.SYo; // a whole-number preference, as the Contrast page's sliders bind it
import com.bitwig.ramona.core.lBQ; // an on/off preference, as the Contrast page's Black / White buttons bind it

/**
 * Bitwig's own Contrast settings (Settings > User Interface > Contrast), set by a theme's
 * contrast.properties. Choosing a theme writes the rows it declares to Bitwig's preferences, as moving them
 * on the Contrast page would, and leaves the others as they are; Original writes Bitwig's defaults for all
 * five. Nothing is written at start or while the same theme stays chosen, so a hand edit on the Contrast
 * page stays until a theme that declares that row, or Original, is chosen. Bitwig saves them as its own
 * settings, and redraws as it does after a change on its Contrast page.
 *
 * <p>An editor can preview other values ({@link #preview}): the values before the first preview are kept
 * in memory, rows the preview doesn't declare show them, and {@link #endPreview} writes them all back.
 */
final class ThemeContrast {
    static final String FILE = "contrast.properties";

    /** One row of Bitwig's Contrast page, in its order: the key in contrast.properties, Bitwig's label and default. */
    enum Row {
        MIDTONES("midtones", "Midtones", 50),
        BLACK_LEVEL("black_level", "Black level", 50),
        TIMELINE_BACKGROUND("timeline_background", "Timeline Background", 0),
        /** 1: Black (Bitwig's default), 0: White. */
        BEAT_GRID_COLOUR("beat_grid_colour", "Beat Grid Color", 1),
        BEAT_GRID_LINES("beat_grid_lines", "Beat Grid Lines", 50);

        final String key, label;
        final int stock;

        Row(String key, String label, int stock) {
            this.key = key;
            this.label = label;
            this.stock = stock;
        }

        boolean colour() {
            return this == BEAT_GRID_COLOUR;
        }
    }

    /** The values in Bitwig before the editor's first preview; null while not previewing. GUI thread. */
    private static Map<Row, Integer> beforePreview;

    private ThemeContrast() {
    }

    /** What a theme's contrast.properties sets: each row it sets, with its value (0-100; 1 Black / 0 White). */
    static Map<Row, Integer> of(ThemeLibrary.Theme theme) {
        if (theme == null || theme.folder() == null) return Map.of();
        Path file = theme.folder().resolve(FILE);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return Map.of();
        try {
            return parse(Files.readString(file, StandardCharsets.UTF_8), file.toString());
        } catch (IOException | RuntimeException e) {
            ThemeRuntime.MOD.log("Could not read " + file + "; Bitwig's Contrast settings stay as they are.", e);
            return Map.of();
        }
    }

    /** The rows this contrast.properties text sets. Values out of range are limited to it; unknown keys and bad values are logged. */
    static Map<Row, Integer> parse(String text, String source) throws IOException {
        Properties p = new Properties();
        p.load(new StringReader(text == null ? "" : text));
        Map<Row, Integer> out = new LinkedHashMap<>();
        for (String key : p.stringPropertyNames()) {
            Row row = find(key);
            String value = p.getProperty(key).trim();
            if (row == null) {
                ThemeRuntime.MOD.log(source + ": " + key + " isn't a Contrast key; left out.");
                continue;
            }
            if (value.isEmpty()) continue; // not set
            if (row.colour()) {
                String v = value.toLowerCase(Locale.ROOT);
                if (v.equals("black")) out.put(row, 1);
                else if (v.equals("white")) out.put(row, 0);
                else ThemeRuntime.MOD.log(source + ": " + key + " = " + value + " isn't black or white; left out.");
                continue;
            }
            try {
                int n = (int) Math.round(Double.parseDouble(value));
                if (n < 0 || n > 100) ThemeRuntime.MOD.log(source + ": " + key + " = " + value + " is outside 0 to 100; limited to it.");
                out.put(row, Math.max(0, Math.min(100, n)));
            } catch (NumberFormatException e) {
                ThemeRuntime.MOD.log(source + ": " + key + " = " + value + " isn't a number from 0 to 100; left out.");
            }
        }
        return out;
    }

    private static Row find(String key) {
        for (Row r : Row.values()) if (r.key.equalsIgnoreCase(key.trim())) return r;
        return null;
    }

    /**
     * The theme of that name was chosen: the rows it declares are written to Bitwig's preferences, the others
     * stay as they are. "" or Original writes Bitwig's defaults for every row. Ends a preview without putting
     * its values back; an editor ends its preview first. GUI thread.
     */
    static void choose(String name) {
        beforePreview = null;
        boolean original = name == null || name.isBlank() || ThemeLibrary.NONE.equalsIgnoreCase(name);
        if (original) {
            Map<Row, Integer> all = new LinkedHashMap<>();
            for (Row r : Row.values()) all.put(r, r.stock);
            writeExact(all);
            ThemeRuntime.MOD.log("Contrast settings written for Original: Bitwig's defaults.");
            return;
        }
        ThemeLibrary.Theme theme = ThemeLibrary.find(name);
        Map<Row, Integer> set = of(theme);
        if (set.isEmpty()) return; // declares none: Bitwig's Contrast settings stay as they are
        writeExact(set);
        ThemeRuntime.MOD.log("Contrast settings written for " + theme.name() + ": " + set.size() + " row(s) it declares; the others unchanged.");
    }

    /**
     * Shows these values (contrast.properties text) in Bitwig, keeping the values before the first preview;
     * rows the text doesn't declare show those values. GUI thread.
     */
    static void preview(String text) {
        Map<Row, Integer> set;
        try {
            set = parse(text, "the theme editor");
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
        if (beforePreview == null) beforePreview = current();
        Map<Row, Integer> all = new LinkedHashMap<>(beforePreview);
        all.putAll(set);
        writeExact(all);
    }

    /** Puts back the values from before the editor's first preview; false when nothing was previewed. GUI thread. */
    static boolean endPreview() {
        Map<Row, Integer> before = beforePreview;
        beforePreview = null;
        if (before == null) return false;
        writeExact(before);
        return true;
    }

    /** The values in Bitwig now, every row. */
    static Map<Row, Integer> current() {
        dQF prefs = prefs();
        Map<Row, Integer> out = new LinkedHashMap<>();
        for (Row r : Row.values()) out.put(r, r.colour() ? (bool(prefs, r).getBoolValue() ? 1 : 0) : number(prefs, r).getIntegerValue());
        return out;
    }

    /** Every row for an editor: key, label, Bitwig's default, min and max, and the value in Bitwig now. */
    static List<Map<String, Object>> rows() {
        Map<Row, Integer> now;
        try {
            now = current();
        } catch (Throwable t) {
            now = Map.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Row r : Row.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", r.key);
            m.put("label", r.label);
            m.put("type", r.colour() ? "colour" : "number");
            m.put("default", r.colour() ? "black" : (Object) r.stock);
            if (!r.colour()) {
                m.put("min", 0);
                m.put("max", 100);
            }
            Integer v = now.get(r);
            m.put("now", v == null ? null : r.colour() ? (v == 1 ? "black" : "white") : (Object) v);
            out.add(m);
        }
        return out;
    }

    private static void writeExact(Map<Row, Integer> values) {
        dQF prefs = prefs();
        for (Map.Entry<Row, Integer> e : values.entrySet()) {
            Row r = e.getKey();
            int v = e.getValue();
            try {
                if (r.colour()) {
                    lBQ p = bool(prefs, r);
                    if (p.getBoolValue() != (v == 1)) p.setBoolValue(v == 1);
                } else {
                    SYo p = number(prefs, r);
                    if (p.getIntegerValue() != v) p.setIntegerValue(v);
                }
            } catch (Throwable t) {
                ThemeRuntime.MOD.log("The Contrast setting " + r.label + " was not changed", t);
            }
        }
        Preferences.refreshBitwig(); // the redraw Bitwig's Contrast page runs
    }

    /** Bitwig's monitor preferences, as its Contrast page reaches them. */
    private static dQF prefs() {
        return CHR.Grk().hDc().VpW();
    }

    private static SYo number(dQF prefs, Row r) {
        return switch (r) {
            case MIDTONES -> prefs.dnz();
            case BLACK_LEVEL -> prefs.MJ();
            case TIMELINE_BACKGROUND -> prefs.UZr();
            case BEAT_GRID_LINES -> prefs.BNq();
            default -> throw new IllegalArgumentException(r.key);
        };
    }

    private static lBQ bool(dQF prefs, Row r) {
        return prefs.Nnn(); // Beat Grid Color (dark_grid): true = Black
    }
}
