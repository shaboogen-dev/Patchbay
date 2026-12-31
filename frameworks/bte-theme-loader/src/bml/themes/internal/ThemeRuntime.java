package bml.themes.internal;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import bitwig.obf.YBi;
import bitwig.obf.eeY; // a named colour
import bitwig.obf.efb; // a colour model object (a named colour or a copy of one)
import bitwig.obf.iok;
import bml.api.Bml;
import bml.preferences.Preferences;
import com.bitwig.flt.widget.core.device.UZ3; // the wavetable preview cache
import com.bitwig.flt.widget.core.device.aVp; // the Grid module preview cache
import com.bitwig.flt.widget.core.device.fFJ; // the impulse preview cache
import com.bitwig.flt.widget.core.device.mKX; // the curve preview cache

/**
 * Applies the chosen themes. The colour theme (Settings > Mods > Themes > Colours) is applied when
 * Bitwig registers each named colour, and again whenever the user chooses another: every named
 * colour is recorded with Bitwig's own value at registration, so a change sets each one to the new
 * theme's value or back to Bitwig's, and copies Bitwig made of those colours follow. "Gradient:
 * false" bypasses Bitwig's colour derivation while that theme is on. The icon and image theme's
 * files under overlays/icons and overlays/images replace the matching stock resource streams; they
 * are read once, when Bitwig starts. Bitwig's colour values are never written to: they are
 * immutable and shared, so each themed colour is a value of the theme's own.
 */
final class ThemeRuntime {
    static final Bml.Mod MOD = Bml.mod("bte-theme-loader");

    /** "name: #rgb[a] | #rrggbb[aa]  // optional comment" */
    private static final Pattern BTE_COLOR = Pattern.compile("^\\s*([^/:][^:]*)\\s*:\\s*(#[0-9A-Fa-f]{3,8})(?:\\s*//.*)?$");
    private static final Pattern BTE_GRADIENT = Pattern.compile("^\\s*Gradient\\s*:\\s*(true|false)\\s*(?://.*)?$", Pattern.CASE_INSENSITIVE);

    /** The colour theme in use; replaced when the user chooses another. */
    private static volatile Theme THEME = loadTheme(ThemeLibrary.colours());

    /**
     * The system property that tells other mods which colour theme is on: the theme's name, or ""
     * when none is (or the chosen one couldn't be read). Absent while the framework isn't running.
     */
    static final String ACTIVE_PROPERTY = "patchbay.themes.colours";
    /**
     * The system property that gives other frameworks the colour theme's own folder (where it may
     * keep files other than its colours), or "" when no theme is on, the chosen one couldn't be
     * read, or it is a .bte file with no folder of its own. Absent while the framework isn't running.
     */
    static final String FOLDER_PROPERTY = "patchbay.themes.folder";

    static {
        announce(ThemeLibrary.colours(), THEME);
    }

    /**
     * Sets {@link #ACTIVE_PROPERTY} and {@link #FOLDER_PROPERTY} for the theme now in use. A chosen theme that
     * was read is on even when it sets no colours (a new theme, or one with only interface or contrast files).
     */
    private static void announce(String name, Theme theme) {
        try {
            boolean on = theme != Theme.STOCK && name != null && !name.isBlank();
            System.setProperty(ACTIVE_PROPERTY, on ? name : "");
            System.setProperty(FOLDER_PROPERTY, on && theme.folder != null ? theme.folder.toAbsolutePath().toString() : "");
        } catch (Throwable t) {
            MOD.log("Could not tell other mods which colour theme is on", t);
        }
    }
    /** Overlays by their path relative to icons/ or images/: the icon and image theme chosen at start. */
    private static final Map<String, Overlay> OVERLAYS = loadOverlays(ThemeLibrary.icons());

    private static boolean loggedColor, loggedGradient, loggedOverlay;

    private ThemeRuntime() {
    }

    /** Whether the theme names any colour. */
    static boolean hasColors() {
        return !THEME.colors.isEmpty();
    }

    /** Whether the theme names any of the keys. */
    static boolean namesAny(String... keys) {
        for (String key : keys) if (THEME.colors.containsKey(key)) return true;
        return false;
    }

    /** The theme's colour for a name, or null when the theme doesn't name it. */
    static iok themedColor(String name) {
        return name == null ? null : THEME.colors.get(name);
    }

    /** The theme's packed ARGB for a name, or null when the theme doesn't name it. */
    static Integer themedArgb(String name) {
        return name == null ? null : THEME.argb.get(name);
    }

    static boolean gradientDisabled() {
        return THEME.gradientDisabled;
    }

    /** The value a named colour is registered with: the theme's for its name, else Bitwig's. */
    static iok registeredColor(String name, iok stock) {
        iok themed = themedColor(name);
        if (themed == null) return stock;
        if (!loggedColor) {
            loggedColor = true;
            MOD.log("Applied first theme colour: " + name);
        }
        return themed;
    }

    /** With "Gradient: false", the colour a derivation started from instead of the derived one. */
    static iok onGradientResult(iok derived, iok original) {
        if (!THEME.gradientDisabled || original == null) return derived;
        if (!loggedGradient) {
            loggedGradient = true;
            MOD.log("Gradient: false active; bypassing Bitwig's colour derivation.");
        }
        return original;
    }

    /**
     * The folder a preview cache keeps its PNGs in. Bitwig's own (cache/previews/<kind>) when no
     * theme is on; otherwise cache/previews/patchbay-themes/<key>/<kind>, where the key is a hash
     * of what the theme applies (its colours, the Gradient flag and its overlays). Themed previews
     * never touch Bitwig's own cache, so turning the theme off shows stock previews with nothing
     * to clear, and a changed or different theme gets fresh ones. Runs for each cache at start, and
     * again when the user chooses another colour theme.
     */
    static File previewCacheFolder(File stock) {
        try {
            if (stock == null || stock.getParentFile() == null) return stock;
            if (!hasColors() && !THEME.gradientDisabled && OVERLAYS.isEmpty()) return stock;
            File folder = new File(new File(new File(stock.getParentFile(), "patchbay-themes"), themeKey()), stock.getName());
            if (!folder.isDirectory() && !folder.mkdirs())
                MOD.log("Could not create the themed preview folder " + folder + "; previews are drawn without a cache.");
            MOD.log("Themed " + stock.getName() + " previews cached in " + folder);
            return folder;
        } catch (Throwable t) {
            // never hand back Bitwig's own folder while a theme is on: themed previews would land in it
            MOD.log("Themed preview folder failed for " + stock + "; previews are drawn without a cache.", t);
            if (stock == null || stock.getParentFile() == null) return stock;
            return new File(new File(stock.getParentFile(), "patchbay-themes"), "unkeyed-" + stock.getName());
        }
    }

    private static String themeKey;
    private static Theme keyedTheme;

    /** 16 hex digits of SHA-256 over the theme as applied: sorted colours, the Gradient flag, sorted overlays. */
    private static synchronized String themeKey() throws Exception {
        if (themeKey != null && keyedTheme == THEME) return themeKey;
        keyedTheme = THEME;
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        for (Map.Entry<String, iok> color : new TreeMap<>(THEME.colors).entrySet())
            sha.update((color.getKey() + '=' + Integer.toHexString(THEME.argb.get(color.getKey())) + '\n').getBytes(StandardCharsets.UTF_8));
        sha.update(("Gradient=" + !THEME.gradientDisabled + '\n').getBytes(StandardCharsets.UTF_8));
        for (Map.Entry<String, Overlay> overlay : new TreeMap<>(OVERLAYS).entrySet()) {
            sha.update(("overlay " + overlay.getKey() + ' ' + overlay.getValue().bytes.length + '\n').getBytes(StandardCharsets.UTF_8));
            sha.update(overlay.getValue().bytes);
        }
        StringBuilder hex = new StringBuilder(16);
        byte[] digest = sha.digest();
        for (int i = 0; i < 8; i++) hex.append(Character.forDigit(digest[i] >> 4 & 15, 16)).append(Character.forDigit(digest[i] & 15, 16));
        return themeKey = hex.toString();
    }

    /** The overlay's bytes when the file's path ends with an overlay's path. */
    static InputStream onResourceStream(InputStream stream, YBi file) {
        if (stream == null || file == null || OVERLAYS.isEmpty()) return stream;
        String path = String.valueOf(file).replace('\\', '/');
        Overlay overlay = findOverlay(path);
        if (overlay == null) return stream;
        try {
            stream.close();
        } catch (Throwable ignored) {
            // the stock stream is discarded either way
        }
        if (!loggedOverlay) {
            loggedOverlay = true;
            MOD.log("Resource overlay active: " + path + " -> " + overlay.source);
        }
        return new ByteArrayInputStream(overlay.bytes);
    }

    /**
     * The overlay for the longest end of the path that one names: the whole path, then the path
     * after each "/" in turn. The most specific overlay wins; one lookup per path segment.
     */
    private static Overlay findOverlay(String path) {
        Overlay overlay = OVERLAYS.get(path);
        for (int slash = path.indexOf('/'); overlay == null && slash >= 0; slash = path.indexOf('/', slash + 1))
            overlay = OVERLAYS.get(path.substring(slash + 1));
        return overlay;
    }

    /** The colour theme of that name; Bitwig's own colours for none, or when it isn't in the theme folders. */
    private static Theme loadTheme(String themeName) {
        if (themeName == null || themeName.isBlank()) return Theme.STOCK;
        ThemeLibrary.Theme chosen = ThemeLibrary.find(themeName);
        if (chosen == null || !chosen.colours()) {
            MOD.log("The colour theme " + themeName + " isn't in the theme folders; using stock Bitwig colours.");
            return Theme.STOCK;
        }
        Path file = chosen.bte();
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return parse(reader, chosen, file.toString(), true);
        } catch (Throwable t) {
            MOD.log("Could not load " + file + "; using stock Bitwig colours and gradients.", t);
            return Theme.STOCK;
        }
    }

    /** A colour theme from .bte text: the chosen theme's (its folder), with these colours. */
    private static Theme parse(BufferedReader reader, ThemeLibrary.Theme chosen, String source, boolean log) throws IOException {
        HashMap<String, iok> found = new HashMap<>();
        HashMap<String, Integer> argb = new HashMap<>();
        int invalid = 0;
        boolean gradientSet = false;
        boolean noGradient = false;
        {
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher gradient = BTE_GRADIENT.matcher(line);
                if (gradient.matches()) {
                    gradientSet = true;
                    noGradient = "false".equalsIgnoreCase(gradient.group(1));
                    continue;
                }
                Matcher color = BTE_COLOR.matcher(line);
                if (!color.matches()) continue;
                String name = color.group(1).trim();
                try {
                    int value = parseArgb(color.group(2).trim());
                    found.put(name, new iok(value));
                    argb.put(name, value);
                } catch (RuntimeException e) {
                    invalid++;
                    if (log) MOD.log("Skipping invalid colour: " + name + " = " + color.group(2).trim());
                }
            }
        }
        int translated = OldNames.translate(found);
        OldNames.translate(argb);
        if (log) MOD.log("Loaded " + found.size() + " colours from " + source
                + (invalid == 0 ? "" : " (" + invalid + " invalid entries skipped)")
                + (translated == 0 ? "" : "; " + translated + " Bitwig 5 colour names translated to Bitwig 6's")
                + "; Gradient=" + !noGradient + (gradientSet ? "" : " (default)")
                + ". Choose the theme again after editing the file.");
        return new Theme(Collections.unmodifiableMap(found), Collections.unmodifiableMap(argb), noGradient, chosen.folder());
    }

    private static Map<String, Overlay> loadOverlays(String name) {
        if (name == null || name.isBlank()) return Map.of();
        ThemeLibrary.Theme chosen = ThemeLibrary.find(name);
        if (chosen == null || chosen.overlays() == null) {
            MOD.log("The icon and image theme " + name + " isn't in the theme folders, or has no overlays; using Bitwig's own.");
            return Map.of();
        }
        Path root = chosen.overlays();
        HashMap<String, Overlay> found = new HashMap<>();
        loadOverlayFolder(root.resolve("icons"), found);
        loadOverlayFolder(root.resolve("images"), found);
        if (!found.isEmpty()) MOD.log("Loaded " + found.size() + " resource overlays from " + root + ".");
        return Collections.unmodifiableMap(found);
    }

    /** Every file under dir becomes an overlay for the path relative to dir. */
    private static void loadOverlayFolder(Path dir, Map<String, Overlay> out) {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> files = Files.walk(dir)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                try {
                    String relative = dir.relativize(file).toString().replace('\\', '/');
                    if (relative.isEmpty()) return;
                    Overlay overlay = new Overlay(Files.readAllBytes(file), file.toAbsolutePath().normalize());
                    Overlay earlier = out.putIfAbsent(relative, overlay);
                    if (earlier != null) MOD.log("Skipping resource overlay " + file + ": " + earlier.source + " has the same path");
                } catch (Throwable t) {
                    MOD.log("Skipping unreadable resource overlay " + file + ": " + t);
                }
            });
        } catch (Throwable t) {
            MOD.log("Could not scan resource overlay folder " + dir + ": " + t);
        }
    }

    // ---- Live colour changes ----

    /** A named colour as Bitwig registered it (held weakly): its name and Bitwig's own value. */
    private record Registered(WeakReference<eeY> named, String name, iok stock) {
    }

    /** A copy Bitwig made of a followed colour, with the source's value when it was made. */
    private static final class Copy {
        final WeakReference<efb> source;
        final WeakReference<eeY> copy;
        final iok sourceThen;
        /** How the copy's value follows the source: -1 not worked out yet, 0 same, 1 alpha 0.6, 2 plus 0.05 grey, 3 not known. */
        int kind = -1;

        Copy(efb source, eeY copy, iok sourceThen) {
            this.source = new WeakReference<>(source);
            this.copy = new WeakReference<>(copy);
            this.sourceThen = sourceThen;
        }
    }

    private static final List<Registered> REGISTERED = new ArrayList<>();
    private static final List<Copy> COPIES = new ArrayList<>();
    /** The named colours and copies the framework follows (Bitwig's colour objects compare by identity; held weakly). */
    private static final Map<Object, Boolean> FOLLOWED = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** A named colour is registered: it is recorded with Bitwig's value, and stored with the theme's. */
    static iok registered(eeY named, String name, iok stock) {
        if (named != null && name != null && stock != null) {
            synchronized (REGISTERED) {
                REGISTERED.add(new Registered(new WeakReference<>(named), name, stock));
            }
            FOLLOWED.put(named, Boolean.TRUE);
        }
        return name == null || stock == null ? stock : registeredColor(name, stock);
    }

    /** Bitwig copied a colour (as its style sheet does to derive shades): a copy of a followed one follows it. */
    static void copied(efb source, eeY copy) {
        if (source == null || copy == null || source == copy || !FOLLOWED.containsKey(source)) return;
        iok then;
        try {
            then = source.iHb(); // the source's value now
        } catch (Throwable t) {
            return;
        }
        if (then == null) return;
        synchronized (COPIES) {
            COPIES.add(new Copy(source, copy, then));
        }
        FOLLOWED.put(copy, Boolean.TRUE);
    }

    private static final iok GREY = new iok(0.05, 0.05, 0.05);

    private static boolean same(iok a, iok b) {
        return a == b || a != null && b != null && a.cfM(b);
    }

    /** The copy's value for the source's value, by the relation its value had to the source when it was made. */
    private static iok derive(Copy c, iok copyNow, iok sourceNow) {
        if (c.kind < 0) {
            if (same(copyNow, c.sourceThen)) c.kind = 0;
            else if (same(copyNow, c.sourceThen.cfM(0.6f))) c.kind = 1;
            else if (same(copyNow, c.sourceThen.MRY(GREY))) c.kind = 2;
            else c.kind = 3;
        }
        return switch (c.kind) {
            case 0 -> sourceNow;
            case 1 -> sourceNow.cfM(0.6f);
            case 2 -> sourceNow.MRY(GREY);
            default -> null;
        };
    }

    /** The preview caches' own folders, as Bitwig gave them at start: Grid modules, wavetables, impulses, curves. */
    private static final File[] STOCK_PREVIEWS = new File[4];

    static void stockPreviewFolder(int kind, File folder) {
        STOCK_PREVIEWS[kind] = folder;
    }

    /**
     * The user chose another colour theme (or None): on Bitwig's GUI thread, every recorded colour
     * takes the theme's value or Bitwig's own, copies follow their sources, the previews get the
     * theme's cache folders, and Bitwig is redrawn.
     */
    static void applyColours(String name) {
        apply(name, loadTheme(name), true);
    }

    /**
     * Shows these colours (a .bte file's text, as the theme editor has it before saving) as the chosen theme's,
     * without reading or writing its file: as {@link #applyColours}, but the preview caches keep their folders,
     * no listener is told and nothing is logged. {@link #applyColours} with the chosen theme puts its file back.
     * On Bitwig's GUI thread.
     */
    static void previewColours(String text) {
        String name = ThemeLibrary.colours();
        ThemeLibrary.Theme chosen = ThemeLibrary.find(name);
        if (chosen == null || !chosen.colours()) throw new IllegalStateException("No theme with colours is chosen in Settings > Appearance");
        Theme next;
        try {
            next = parse(new BufferedReader(new StringReader(text == null ? "" : text)), chosen, "the theme editor", false);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        apply(name, next, false);
    }

    /** Every colour Bitwig has registered, with Bitwig's own value as packed ARGB, by name (the first value of a name). */
    static Map<String, Integer> stockColours() {
        TreeMap<String, Integer> out = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<Registered> registered;
        synchronized (REGISTERED) {
            registered = new ArrayList<>(REGISTERED);
        }
        for (Registered r : registered) {
            if (out.containsKey(r.name)) continue;
            iok c = r.stock;
            out.put(r.name, c.Ucl() << 24 | c.hbP() << 16 | c.Grk() << 8 | c.tp2()); // alpha, red, green, blue
        }
        return out;
    }

    /** Applies a colour theme; {@code full}: a switch (the previews' caches follow, listeners are told, it is logged). */
    private static void apply(String name, Theme next, boolean full) {
        try {
            THEME = next;
            if (full) announce(name, next); // a preview keeps the chosen theme's name and folder
            HardcodedColors.refresh();
            AreaColours.refresh();
            Map<Object, Boolean> changed = new IdentityHashMap<>();
            List<Registered> registered;
            synchronized (REGISTERED) {
                REGISTERED.removeIf(r -> r.named().get() == null);
                registered = new ArrayList<>(REGISTERED);
            }
            int set = 0;
            Map<Object, String> names = new IdentityHashMap<>(); // a named colour's name, to report copies that can't follow
            for (Registered r : registered) {
                eeY live = r.named().get();
                if (live != null) names.put(live, r.name);
            }
            for (Registered r : registered) {
                eeY named = r.named().get();
                if (named == null) continue;
                iok target = next.colors.getOrDefault(r.name, r.stock);
                try {
                    if (same(named.iHb(), target)) continue;
                    named.MRY(target); // the colour's value; Bitwig's listeners are told
                    changed.put(named, Boolean.TRUE);
                    set++;
                } catch (Throwable t) {
                    MOD.log("Colour " + r.name + " was not changed", t);
                }
            }
            List<Copy> copies;
            synchronized (COPIES) {
                COPIES.removeIf(c -> c.copy.get() == null || c.source.get() == null);
                copies = new ArrayList<>(COPIES);
            }
            int followed = 0;
            java.util.TreeMap<String, Integer> unfollowed = new java.util.TreeMap<>(); // by the source's name
            for (Copy c : copies) {
                efb source = c.source.get();
                eeY copy = c.copy.get();
                if (source == null || copy == null || !changed.containsKey(source)) continue;
                try {
                    iok value = derive(c, copy.iHb(), source.iHb());
                    if (value == null) unfollowed.merge(names.getOrDefault(source, "a derived colour"), 1, Integer::sum);
                    if (value == null || same(copy.iHb(), value)) continue;
                    copy.MRY(value);
                    changed.put(copy, Boolean.TRUE);
                    followed++;
                } catch (Throwable t) {
                    MOD.log("A copy of a colour was not changed", t);
                }
            }
            AreaColours.followSlots();
            if (full) repointPreviews();
            if (full) Events.fire();
            Preferences.refreshBitwig();
            if (full) MOD.log("Colour theme " + (name == null || name.isBlank() ? "Original" : name) + " applied: " + set
                    + " named colours and " + followed + " copies changed."
                    + (unfollowed.isEmpty() ? "" : " Copies whose shade can't follow until Bitwig restarts, by the colour they came from: " + unfollowed + "."));
        } catch (Throwable t) {
            MOD.log("Applying the colour theme " + name + " failed", t);
        }
    }

    /** Points each preview cache at the folder for the theme now in use; previews already shown stay until their view is built again. */
    private static void repointPreviews() {
        try {
            if (STOCK_PREVIEWS[0] != null) aVp.cfM(previewCacheFolder(STOCK_PREVIEWS[0]));
            if (STOCK_PREVIEWS[1] != null) UZ3.cfM(previewCacheFolder(STOCK_PREVIEWS[1]));
            if (STOCK_PREVIEWS[2] != null) fFJ.cfM(previewCacheFolder(STOCK_PREVIEWS[2]));
            if (STOCK_PREVIEWS[3] != null) mKX.cfM(previewCacheFolder(STOCK_PREVIEWS[3]));
        } catch (Throwable t) {
            MOD.log("The preview caches keep their folders until Bitwig starts again", t);
        }
    }

    /** #rgb, #rgba, #rrggbb or #rrggbbaa to packed ARGB, the layout of Bitwig's colour value. */
    private static int parseArgb(String value) {
        String hex = value.startsWith("#") ? value.substring(1) : value;
        int r, g, b, a;
        if (hex.length() == 3 || hex.length() == 4) {
            r = nibble(hex.charAt(0)) * 17;
            g = nibble(hex.charAt(1)) * 17;
            b = nibble(hex.charAt(2)) * 17;
            a = hex.length() == 4 ? nibble(hex.charAt(3)) * 17 : 255;
        } else if (hex.length() == 6 || hex.length() == 8) {
            long bits = Long.parseLong(hex, 16);
            if (hex.length() == 6) {
                r = (int) (bits >>> 16 & 255L);
                g = (int) (bits >>> 8 & 255L);
                b = (int) (bits & 255L);
                a = 255;
            } else {
                r = (int) (bits >>> 24 & 255L);
                g = (int) (bits >>> 16 & 255L);
                b = (int) (bits >>> 8 & 255L);
                a = (int) (bits & 255L);
            }
        } else {
            throw new IllegalArgumentException("Unsupported colour length: " + value);
        }
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static int nibble(char c) {
        int value = Character.digit(c, 16);
        if (value < 0) throw new IllegalArgumentException("Invalid hex digit: " + c);
        return value;
    }

    /**
     * colors: the theme's values handed to Bitwig; argb: the same values packed, for the preview cache
     * key; folder: the theme's own folder, or null.
     */
    private record Theme(Map<String, iok> colors, Map<String, Integer> argb, boolean gradientDisabled, Path folder) {
        static final Theme STOCK = new Theme(Map.of(), Map.of(), false, null);
    }

    private record Overlay(byte[] bytes, Path source) {
    }
}
