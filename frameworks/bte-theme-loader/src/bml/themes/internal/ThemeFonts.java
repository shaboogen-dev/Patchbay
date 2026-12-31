package bml.themes.internal;

import java.io.IOException;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.IntPredicate;

/**
 * A theme's fonts: its {@code fonts.properties} names a font file for each of Bitwig's font families
 * and, optionally, a size factor for each. They apply when Bitwig builds its fonts, at start, from the
 * theme chosen under Fonts.
 *
 * <pre>
 * Regular = fonts/Lato-Regular.ttf
 * Regular.size = 1.05
 * </pre>
 *
 * The theme's file goes first in the family, asked only for the characters it has (read from its
 * character map). Bitwig's own face follows it, so every character the theme's file lacks is drawn as
 * Bitwig draws it (Bitwig gives a character no face has to the family's first face, which would draw
 * a missing-glyph box). A family the theme leaves out stays Bitwig's. Nothing here runs while Bitwig
 * paints or measures text.
 */
final class ThemeFonts {
    private ThemeFonts() {
    }

    static final String FILE = "fonts.properties";

    /** The face name a theme's file is added under, before the name of Bitwig's face it goes ahead of. */
    private static final String THEME_FACE = "patchbay-theme-font-";

    /** The families by the names a theme uses, and the file Bitwig makes each one's own face from. */
    private static final Map<String, String> FAMILIES = new LinkedHashMap<>();
    static {
        FAMILIES.put("Light", "Lato-Light.ttf");
        FAMILIES.put("Regular", "Lato-Regular.ttf");
        FAMILIES.put("Medium", "Lato-Medium.ttf");
        FAMILIES.put("Semibold", "Lato-Semibold.ttf");
        FAMILIES.put("Italic", "Lato-Italic.ttf");
        FAMILIES.put("Numbers", "CPMono_v07_Plain.otf");
        FAMILIES.put("Code", "SourceCodePro-Regular.ttf");
    }

    private static final double MIN_SIZE = 0.5, MAX_SIZE = 2;

    /** A family's settings: the theme's font file (null: Bitwig's own face), its characters, and the size factor. */
    private record Face(Path file, IntPredicate covers, double size) {
    }

    /** By the file name of Bitwig's own face; read once, the first time Bitwig asks. */
    private static volatile Map<String, Face> faces;

    private static Map<String, Face> faces() {
        Map<String, Face> f = faces;
        if (f == null) {
            synchronized (ThemeFonts.class) {
                f = faces;
                if (f == null) faces = f = load();
            }
        }
        return f;
    }

    /** Whether a theme has fonts of its own. */
    static boolean has(ThemeLibrary.Theme theme) {
        return theme != null && theme.folder() != null
                && Files.isRegularFile(theme.folder().resolve(FILE), LinkOption.NOFOLLOW_LINKS);
    }

    private static Map<String, Face> load() {
        try {
            String name = ThemeLibrary.fonts();
            if (name == null || name.isBlank()) return Map.of();
            ThemeLibrary.Theme theme = ThemeLibrary.find(name);
            if (!has(theme)) return Map.of();
            Path folder = theme.folder().toAbsolutePath().normalize();
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(folder.resolve(FILE), StandardCharsets.UTF_8)) {
                p.load(r);
            }
            HashMap<String, Face> out = new HashMap<>();
            for (Map.Entry<String, String> family : FAMILIES.entrySet()) {
                String key = family.getKey();
                double size = size(p.getProperty(key + ".size"), key);
                Path file = null;
                IntPredicate covers = null;
                String path = p.getProperty(key);
                if (path != null && !path.isBlank()) {
                    Path candidate = folder.resolve(path.trim()).normalize();
                    if (!candidate.startsWith(folder) || !Files.isRegularFile(candidate)) {
                        ThemeRuntime.MOD.log("Theme " + name + ": the font for " + key + " (" + path.trim()
                                + ") isn't a file in the theme's folder; Bitwig's own is used.");
                    } else {
                        try {
                            covers = characters(candidate);
                            file = candidate;
                        } catch (IOException | RuntimeException e) {
                            ThemeRuntime.MOD.log("Theme " + name + ": the font " + candidate
                                    + " can't be read as a TrueType or OpenType font; Bitwig's own is used for " + key + ".", e);
                        }
                    }
                }
                if (file != null || size != 1) out.put(family.getValue(), new Face(file, covers, size));
            }
            for (String key : p.stringPropertyNames()) {
                String family = key.endsWith(".size") ? key.substring(0, key.length() - 5) : key;
                if (!FAMILIES.containsKey(family))
                    ThemeRuntime.MOD.log("Theme " + name + ": " + FILE + " names " + key + ", which isn't one of "
                            + FAMILIES.keySet() + "; it is left out.");
            }
            if (!out.isEmpty()) ThemeRuntime.MOD.log("Fonts from theme " + name + ": " + describe(out));
            return Collections.unmodifiableMap(out);
        } catch (Throwable t) {
            ThemeRuntime.MOD.log("The theme's fonts couldn't be read; Bitwig keeps its own.", t);
            return Map.of();
        }
    }

    private static double size(String value, String family) {
        if (value == null || value.isBlank()) return 1;
        try {
            double v = Double.parseDouble(value.trim());
            if (!(v >= MIN_SIZE && v <= MAX_SIZE)) {
                ThemeRuntime.MOD.log("The size for " + family + " (" + value.trim() + ") is outside " + MIN_SIZE + "-" + MAX_SIZE + "; it is limited to that.");
                v = Double.isNaN(v) ? 1 : Math.max(MIN_SIZE, Math.min(MAX_SIZE, v));
            }
            return v;
        } catch (NumberFormatException e) {
            ThemeRuntime.MOD.log("The size for " + family + " (" + value.trim() + ") isn't a number; it stays 1.");
            return 1;
        }
    }

    private static String describe(Map<String, Face> faces) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> family : FAMILIES.entrySet()) {
            Face f = faces.get(family.getValue());
            if (f == null) continue;
            if (s.length() > 0) s.append(", ");
            s.append(family.getKey()).append(" = ").append(f.file == null ? "Bitwig's" : f.file.getFileName().toString());
            if (f.size != 1) s.append(" x").append(f.size);
        }
        return s.toString();
    }

    /**
     * Bitwig is adding a face to a family. For the family's own face, when the theme names a file: the
     * theme's face first, with the characters it has, then Bitwig's own for the rest; both at the
     * theme's size.
     */
    static void addFace(com.bitwig.graphics.OLR family, String file, IntPredicate covers, double factor) {
        Face face = null;
        try {
            if (file != null && file.equals(family.cfM())) face = faces().get(file); // the family's own face, not a fallback
        } catch (Throwable t) {
            ThemeRuntime.MOD.log("A theme font couldn't be applied to " + file, t);
        }
        if (face == null) {
            family.cfM(file, covers, factor);
            return;
        }
        double size = factor * face.size;
        if (face.file != null) family.cfM(THEME_FACE + file, face.covers, size);
        family.cfM(file, covers, size);
    }

    /** The theme's font file for a face name {@link #addFace} gave, or null for any other name. */
    static java.io.File themeFile(String faceName) {
        if (faceName == null || !faceName.startsWith(THEME_FACE)) return null;
        Face face = faces().get(faceName.substring(THEME_FACE.length()));
        return face == null || face.file == null ? null : face.file.toFile();
    }

    // ------------------------------------------------------------------ the font's characters

    /** The characters a TrueType or OpenType font (or the first font of a collection) has glyphs for, from its cmap. */
    static IntPredicate characters(Path font) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(font)); // big-endian, as sfnt is
        int base = 0;
        if (b.getInt(0) == 0x74746366) base = b.getInt(12); // 'ttcf': the collection's first font
        int tables = b.getShort(base + 4) & 0xFFFF;
        int cmap = -1;
        for (int i = 0; i < tables; i++) {
            int record = base + 12 + 16 * i;
            if (b.getInt(record) == 0x636D6170) cmap = b.getInt(record + 8); // 'cmap'
        }
        if (cmap < 0) throw new IOException("no cmap table");
        int subtables = b.getShort(cmap + 2) & 0xFFFF;
        int best = -1, bestRank = 0;
        for (int i = 0; i < subtables; i++) {
            int record = cmap + 4 + 8 * i;
            int platform = b.getShort(record) & 0xFFFF, encoding = b.getShort(record + 2) & 0xFFFF;
            int at = cmap + b.getInt(record + 4);
            int format = b.getShort(at) & 0xFFFF;
            int rank = 0;
            if (format == 12 && (platform == 0 || (platform == 3 && encoding == 10))) rank = 3;
            else if (format == 4 && (platform == 0 || (platform == 3 && (encoding == 1 || encoding == 0)))) rank = 2;
            if (rank > bestRank) {
                bestRank = rank;
                best = at;
            }
        }
        if (best < 0) throw new IOException("no Unicode character map (format 4 or 12)");
        BitSet has = new BitSet();
        if ((b.getShort(best) & 0xFFFF) == 12) {
            long groups = b.getInt(best + 12) & 0xFFFFFFFFL;
            for (long g = 0; g < groups; g++) {
                int at = best + 16 + (int) (12 * g);
                int start = b.getInt(at), end = b.getInt(at + 4), glyph = b.getInt(at + 8);
                if (start < 0 || end < start || end > 0x10FFFF) continue;
                has.set(glyph == 0 ? start + 1 : start, end + 1); // glyph 0 is "missing"
            }
        } else {
            int segments = (b.getShort(best + 6) & 0xFFFF) / 2;
            int ends = best + 14, starts = ends + 2 * segments + 2, deltas = starts + 2 * segments, offsets = deltas + 2 * segments;
            for (int s = 0; s < segments; s++) {
                int end = b.getShort(ends + 2 * s) & 0xFFFF, start = b.getShort(starts + 2 * s) & 0xFFFF;
                int delta = b.getShort(deltas + 2 * s), offset = b.getShort(offsets + 2 * s) & 0xFFFF;
                for (int c = start; c <= end && c != 0xFFFF; c++) {
                    int glyph;
                    if (offset == 0) {
                        glyph = (c + delta) & 0xFFFF;
                    } else {
                        int at = offsets + 2 * s + offset + 2 * (c - start);
                        glyph = at + 1 < b.limit() ? b.getShort(at) & 0xFFFF : 0;
                        if (glyph != 0) glyph = (glyph + delta) & 0xFFFF;
                    }
                    if (glyph != 0) has.set(c);
                }
            }
        }
        if (has.isEmpty()) throw new IOException("the character map is empty");
        return has::get;
    }
}
