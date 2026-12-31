package patchbay.loader;

import java.awt.Color;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Patchbay's looks: Original (the brand look), skin files, and Match my Bitwig theme (a separate switch). A skin is a {@code .properties} file of
 * {@code key = #RRGGBB} lines, the keys being {@link PatchbayStyle#DEFAULTS}' (comments with {@code #}, {@code !}
 * or {@code //}; a key missing or invalid keeps the brand look's colour). Skins are read from {@code skins/} in the
 * settings folder, then from {@code loader/skins/} in the install (the examples Patchbay ships); a user's skin
 * of the same name comes first. Colours only: shapes, layout, fonts and icons stay as they are.
 *
 * <p>Match my Bitwig theme reads the colour theme chosen in Framework: Themes (its stored choice and theme
 * folders, as the framework finds them) and maps a few of its colours onto the keys; with none chosen, Bitwig's
 * own stock colours. A theme's text that doesn't read on its background is replaced by one that does.
 */
final class Skins {
    private Skins() {}

    /** A look: Original (also anything unknown), Match my Bitwig theme (not stored as a look), or a skin by name. */
    static final String PATCHBAY = "patchbay", BITWIG = "bitwig-theme", SKIN = "skin:";
    static final String THEMES_MOD = "bte-theme-loader";

    /** A choice in the Look option: what is stored, and what is shown. */
    record Look(String id, String label) {
        @Override public String toString() { return label; }
    }

    /** A look read: its palette (keys it sets) and anything worth saying about it (lines skipped, theme not found). */
    record Read(Map<String, Color> palette, List<String> notes) {}

    static Path userFolder(BmlPaths paths) { return paths.configDir.resolve("skins"); }
    static Path shippedFolder(BmlPaths paths) { return paths.loader.resolve("skins"); }

    /** Every choice in the Look menu: Original, then the skins by name. */
    static List<Look> looks(BmlPaths paths) {
        List<Look> out = new ArrayList<>();
        out.add(new Look(PATCHBAY, "Original"));
        for (String name : skinNames(paths)) out.add(new Look(SKIN + name, name));
        return out;
    }

    /** The skins' names: the user's and the shipped ones, by name, case ignored; a name listed once. */
    static List<String> skinNames(BmlPaths paths) {
        TreeMap<String, String> names = new TreeMap<>();
        for (Path folder : List.of(userFolder(paths), shippedFolder(paths)))
            for (Path f : files(folder)) {
                String name = stem(f);
                names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
            }
        return new ArrayList<>(names.values());
    }

    /** The skin file of that name: the user's first, then the shipped one; null when neither has it. */
    static Path skinFile(BmlPaths paths, String name) {
        for (Path folder : List.of(userFolder(paths), shippedFolder(paths)))
            for (Path f : files(folder)) if (stem(f).equalsIgnoreCase(name)) return f;
        return null;
    }

    private static List<Path> files(Path folder) {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(folder)) return out;
        try (DirectoryStream<Path> s = Files.newDirectoryStream(folder, "*.properties")) {
            for (Path f : s) if (Files.isRegularFile(f) && !f.getFileName().toString().startsWith(".")) out.add(f);
        } catch (IOException | RuntimeException unreadable) {
            // a folder that can't be read lists nothing
        }
        out.sort(Comparator.comparing(f -> f.getFileName().toString().toLowerCase(Locale.ROOT)));
        return out;
    }
    private static String stem(Path f) {
        String n = f.getFileName().toString();
        return n.substring(0, n.length() - ".properties".length());
    }

    /** Reads the look in use and makes it the palette in use (Swing's thread, before the window is built). */
    static Read applyChosen(BmlService service) {
        Read r = read(service.paths(), service.config().lookInUse());
        PatchbayStyle.applyPalette(r.palette());
        return r;
    }

    /** The palette for a look ({@code id}); the brand look for an unknown one. */
    static Read read(BmlPaths paths, String id) {
        if (id == null || id.isBlank() || PATCHBAY.equals(id)) return new Read(Map.of(), List.of());
        if (BITWIG.equals(id)) return matchTheme(paths);
        if (id.startsWith(SKIN)) {
            String name = id.substring(SKIN.length());
            Path f = skinFile(paths, name);
            if (f == null) return new Read(Map.of(), List.of("The skin " + name + " isn't in the skins folder any more: " + AppText.NAME + "'s own colours are used."));
            try {
                return parse(Files.readString(f, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ex) {
                return new Read(Map.of(), List.of("The skin " + name + " can't be read (" + ex.getMessage() + "): " + AppText.NAME + "'s own colours are used."));
            }
        }
        return new Read(Map.of(), List.of());
    }

    private static final Pattern HEX = Pattern.compile("#?([0-9A-Fa-f]{6})");

    /** A skin file's text: each valid {@code key = #RRGGBB} line. Unknown keys and bad values are noted, line by line. */
    static Read parse(String text) {
        Map<String, Color> out = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        String[] lines = text.replace("﻿", "").split("\r\n|\r|\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!") || line.startsWith("//")) continue;
            int eq = line.indexOf('='), colon = line.indexOf(':');
            int at = eq < 0 ? colon : colon < 0 ? eq : Math.min(eq, colon);
            if (at < 0) { notes.add("Line " + (i + 1) + " isn't key = #RRGGBB; skipped."); continue; }
            String key = key(line.substring(0, at));
            String value = line.substring(at + 1).strip();
            int comment = value.indexOf("//");
            if (comment >= 0) value = value.substring(0, comment).strip();
            if (!PatchbayStyle.DEFAULTS.containsKey(key)) { notes.add("Line " + (i + 1) + ": \"" + key + "\" isn't a skin key; skipped."); continue; }
            Matcher m = HEX.matcher(value);
            if (!m.matches()) { notes.add("Line " + (i + 1) + ": " + key + " = " + value + " isn't a colour (#RRGGBB); the default is used."); continue; }
            out.put(key, new Color(Integer.parseInt(m.group(1), 16)));
        }
        return new Read(out, notes);
    }
    /** A key as a skin file may write it ("Accent_Text", "accent-text") in its one form, "accent text". */
    static String key(String raw) {
        return raw.strip().toLowerCase(Locale.ROOT).replaceAll("[\\s_.-]+", " ");
    }

    /** A skin file listing every key with this palette's colours: the default skin, for the docs and tests. */
    static String write(Map<String, Color> palette, String heading) {
        StringBuilder s = new StringBuilder();
        for (String line : heading.split("\n")) s.append("# ").append(line).append('\n');
        for (var e : PatchbayStyle.DEFAULTS.entrySet())
            s.append(e.getKey()).append(" = ").append(PatchbayStyle.hex(palette.getOrDefault(e.getKey(), e.getValue()))).append('\n');
        return s.toString();
    }

    // ---- Match my Bitwig theme ----

    /** Bitwig 6.1's stock colours for the keys the mapping reads (Original, or no theme). */
    static final Map<String, Color> STOCK;
    static {
        Map<String, Color> s = new LinkedHashMap<>();
        s.put("Window background", new Color(0x0F0F0F));
        int[] greys = {0x0F0F0F, 0x1A1A1A, 0x262626, 0x323232, 0x3D3D3D, 0x494949, 0x5A5A5A};
        for (int i = 0; i < greys.length; i++) s.put("Grey " + i, new Color(greys[i]));
        s.put("Accent (default)", new Color(0xFF8713));
        s.put("Warning", new Color(0xED1B1B));
        STOCK = Collections.unmodifiableMap(s);
    }

    private static final Pattern BTE_COLOR = Pattern.compile("^\\s*([^/:][^:]*?)\\s*:\\s*#([0-9A-Fa-f]{3,8})\\s*(?://.*)?$");

    /** The palette matching the theme chosen in Framework: Themes. */
    static Read matchTheme(BmlPaths paths) {
        List<String> notes = new ArrayList<>();
        Map<String, Color> theme = new LinkedHashMap<>(STOCK);
        String chosen = "";
        Properties settings = new Properties();
        Path file = paths.modData(THEMES_MOD).resolve("settings.properties");
        if (Files.isRegularFile(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { settings.load(r); }
            catch (IOException | RuntimeException ex) { notes.add("Framework: Themes' settings can't be read: Bitwig's own colours are used."); }
            chosen = settings.getProperty("colours", "").strip();
        }
        if (!chosen.isEmpty()) {
            Path bte = findTheme(paths, settings.getProperty("theme_folders"), chosen);
            if (bte == null) notes.add("The theme " + chosen + " isn't in Framework: Themes' theme folders: Bitwig's own colours are used.");
            else {
                try { theme.putAll(bteColours(Files.readString(bte, StandardCharsets.UTF_8))); }
                catch (IOException | RuntimeException ex) { notes.add("The theme " + chosen + " can't be read: Bitwig's own colours are used."); }
            }
        }
        return new Read(mapTheme(theme, notes), notes);
    }

    /** A .bte file's colours, by name (alpha dropped). */
    static Map<String, Color> bteColours(String text) {
        Map<String, Color> out = new LinkedHashMap<>();
        for (String line : text.split("\r\n|\r|\n")) {
            Matcher m = BTE_COLOR.matcher(line);
            if (!m.matches()) continue;
            String hex = m.group(2);
            if (hex.length() == 3 || hex.length() == 4) {
                StringBuilder b = new StringBuilder();
                for (char c : hex.substring(0, 3).toCharArray()) b.append(c).append(c);
                hex = b.toString();
            } else if (hex.length() == 8) hex = hex.substring(0, 6);
            else if (hex.length() != 6) continue;
            out.put(m.group(1).strip(), new Color(Integer.parseInt(hex, 16)));
        }
        return out;
    }

    /** Where Framework: Themes finds the theme of that name: its folders (else the install's components folder). */
    static Path findTheme(BmlPaths paths, String savedFolders, String name) {
        List<Path> folders = new ArrayList<>();
        if (savedFolders == null) folders.add(paths.root.resolve("components"));
        else for (String line : savedFolders.split("\n")) {
            try { Path p = Path.of(line.strip()); if (!line.isBlank() && p.isAbsolute()) folders.add(p); }
            catch (RuntimeException ignored) {}
        }
        for (Path folder : folders) {
            if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) continue;
            try (DirectoryStream<Path> s = Files.newDirectoryStream(folder)) {
                for (Path e : s) {
                    if (Files.isSymbolicLink(e)) continue;
                    String n = e.getFileName().toString();
                    if (Files.isRegularFile(e, LinkOption.NOFOLLOW_LINKS) && n.toLowerCase(Locale.ROOT).endsWith(".bte")
                            && n.substring(0, n.length() - 4).equalsIgnoreCase(name)) return e;
                    if (Files.isDirectory(e, LinkOption.NOFOLLOW_LINKS)) {
                        Path bte = folderTheme(e, name);
                        if (bte != null) return bte;
                    }
                }
            } catch (IOException | RuntimeException unreadable) {
                // the framework skips an unreadable folder too
            }
        }
        return null;
    }
    /** A theme folder's .bte when the folder is the theme of that name: by its mod.json, else its one .bte file. */
    private static Path folderTheme(Path dir, String name) throws IOException {
        Path manifest = dir.resolve("mod.json");
        if (Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS)) {
            Map<String, Object> top = SimpleJson.object(SimpleJson.parse(Files.readString(manifest, StandardCharsets.UTF_8)));
            Map<String, Object> component = top.get("component") instanceof Map<?, ?> ? SimpleJson.object(top.get("component")) : Map.of();
            if (!THEMES_MOD.equals(component.get("parent"))) return null;
            String own = component.get("name") instanceof String n && !n.isBlank() ? n.strip() : dir.getFileName().toString();
            if (!own.equalsIgnoreCase(name)) return null;
            Map<String, Object> resources = top.get("resources") instanceof Map<?, ?> ? SimpleJson.object(top.get("resources")) : Map.of();
            if (!(resources.get("theme") instanceof Map<?, ?> theme) || !(theme.get("path") instanceof String path)) return null;
            Path root = dir.toAbsolutePath().normalize(), p = root.resolve(path).normalize();
            return p.startsWith(root) && !p.equals(root) && Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) ? p : null;
        }
        if (!dir.getFileName().toString().equalsIgnoreCase(name)) return null;
        List<Path> btes = new ArrayList<>();
        try (DirectoryStream<Path> s = Files.newDirectoryStream(dir, "*.{bte,BTE}")) {
            for (Path e : s) if (Files.isRegularFile(e, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(e)) btes.add(e);
        }
        return btes.size() == 1 ? btes.get(0) : null;
    }

    /**
     * A Bitwig theme's colours onto the skin keys: the greys for the window's surfaces (Grey 0 darkest), the
     * default text, the accent and the warning red; the rest are mixed from those. Text that doesn't read on
     * the background (contrast under 4.5:1, as Bitwig's own default text, which it draws through its Contrast
     * settings) is replaced: Patchbay's own text where that reads, else a dark one.
     */
    static Map<String, Color> mapTheme(Map<String, Color> t, List<String> notes) {
        Color window = pick(t, "Window background", "Grey 0");
        Color g0 = pick(t, "Grey 0", "Window background"), g1 = pick(t, "Grey 1", "Grey 0"), g2 = pick(t, "Grey 2", "Grey 1");
        Color g3 = pick(t, "Grey 3", "Grey 2"), g4 = pick(t, "Grey 4", "Grey 3"), g5 = pick(t, "Grey 5", "Grey 4");
        Color accent = pick(t, "Accent (default)", "Accent");
        Color fault = pick(t, "Warning", "Error Text");
        Map<String, Color> p = new LinkedHashMap<>();
        Color background = g1;
        p.put("background", background);
        p.put("panel", g2);
        p.put("header", g3);
        p.put("footer", g0);
        p.put("well", window);
        p.put("line", g5);
        p.put("hairline", mix(g1, g2, 0.5));
        p.put("shadow", mix(g0, Color.BLACK, PatchbayStyle.luminance(background) > 0.4 ? 0.25 : 0.6));
        Color text = t.get("Default text");
        Color own = PatchbayStyle.DEFAULTS.get("text");
        if (text == null || PatchbayStyle.contrast(text, background) < 4.5) {
            text = PatchbayStyle.contrast(own, background) >= 4.5 ? own : new Color(0x1C1D20);
            if (t.containsKey("Default text") && notes != null && t.get("Default text") != null && !t.get("Default text").equals(STOCK.get("Default text")))
                notes.add("The theme's text doesn't read on its background, so " + AppText.NAME + " uses a text colour that does.");
        }
        p.put("text", text);
        p.put("muted", mix(text, background, 0.38));
        p.put("dim", mix(text, background, 0.62));
        p.put("log text", mix(text, window, 0.15));
        p.put("accent", accent);
        p.put("accent text", PatchbayStyle.contrast(Color.BLACK, accent) >= PatchbayStyle.contrast(Color.WHITE, accent) ? mix(accent, Color.BLACK, 0.85) : Color.WHITE);
        p.put("accent selected", mix(accent, background, 0.78));
        p.put("control", g3);
        p.put("control hover", g4);
        p.put("fault", fault);
        p.put("fault background", mix(fault, background, 0.85));
        p.put("fault text", PatchbayStyle.contrast(Color.BLACK, fault) >= PatchbayStyle.contrast(Color.WHITE, fault) ? mix(fault, Color.BLACK, 0.88) : Color.WHITE);
        // Bitwig's themes have no warning yellow of their own: Patchbay's, on the theme's background.
        Color caution = PatchbayStyle.DEFAULTS.get("caution");
        p.put("caution", caution);
        p.put("caution background", mix(caution, background, 0.85));
        p.put("caution text", PatchbayStyle.contrast(Color.BLACK, caution) >= PatchbayStyle.contrast(Color.WHITE, caution) ? mix(caution, Color.BLACK, 0.88) : Color.WHITE);
        return p;
    }
    private static Color pick(Map<String, Color> t, String name, String fallback) {
        Color c = t.get(name);
        if (c == null) c = t.get(fallback);
        return c != null ? c : STOCK.getOrDefault(name, STOCK.get(fallback));
    }
    /** {@code a} moved {@code amount} (0..1) of the way towards {@code b}. */
    static Color mix(Color a, Color b, double amount) {
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * amount),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * amount),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * amount));
    }
}
