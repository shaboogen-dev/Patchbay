package bml.themes.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The themes in the theme folders the user lists in Settings, and the user's choices, kept in the
 * mod's settings. A theme is a {@code .bte} file directly in a theme folder, named after the file,
 * or a folder in a theme folder holding one {@code .bte} file and optionally {@code overlays/},
 * named after the folder, or a folder whose {@code mod.json} names its files. Folders are read each time the list is asked for; symbolic links are not
 * followed. Nothing here runs a theme's content.
 */
final class ThemeLibrary {
    /** The name shown for no theme. */
    static final String NONE = "Original"; // Bitwig's own, stored as ""

    private static final String FOLDERS = "theme_folders", COLOURS = "colours", ICONS = "icons", FONTS = "fonts";

    /**
     * A theme: its name, its .bte file, its overlay folder (null when it has none), and its own folder
     * (null for a .bte file directly in a theme folder, which has no files besides its colours). A
     * folder with no .bte file but a fonts.properties or an overlays/ folder is a font set, an icon set
     * or both: bte is null, and it is listed only under Fonts and Icons and images.
     */
    record Theme(String name, Path bte, Path overlays, Path folder) {
        /** Whether it has colours: a theme, listed under Theme. */
        boolean colours() {
            return bte != null;
        }
    }

    private ThemeLibrary() {
    }

    /**
     * The theme folders. Until the user changes the list, Patchbay's components folder (where the
     * loader keeps components) is on it, so a fresh install finds themes there; it can be removed.
     * Saved with {@link bml.api.Paths}: a folder inside one of Patchbay's folders stays found when
     * Patchbay moves, and one saved as a full path before is written that way at the next change.
     */
    static List<Path> folders() {
        List<Path> out = new ArrayList<>();
        String saved = ThemeRuntime.MOD.settings().get(FOLDERS, null);
        if (saved == null) {
            Path components = componentsFolder();
            if (components != null) out.add(components);
            return out;
        }
        for (String line : saved.split("\n")) {
            if (line.isBlank()) continue;
            Path p;
            try {
                p = bml.api.Paths.resolve(line);
            } catch (RuntimeException e) {
                p = null;
            }
            if (p == null) ThemeRuntime.MOD.log("Ignoring an unusable theme folder: " + line);
            else if (!out.contains(p)) out.add(p);
        }
        return out;
    }

    private static Path componentsFolder() {
        try {
            Path p = bml.api.Bml.componentsFolder();
            return p == null ? null : p.toAbsolutePath().normalize();
        } catch (Throwable t) {
            return null;
        }
    }

    static void setFolders(List<Path> folders) {
        StringBuilder s = new StringBuilder();
        for (Path p : folders) s.append(s.length() == 0 ? "" : "\n").append(bml.api.Paths.portable(p));
        ThemeRuntime.MOD.settings().put(FOLDERS, s.toString());
    }

    /** The chosen colour theme's name, or "" for none. */
    static String colours() {
        return ThemeRuntime.MOD.settings().get(COLOURS, "");
    }

    static void setColours(String name) {
        ThemeRuntime.MOD.settings().put(COLOURS, NONE.equals(name) ? "" : name);
    }

    /** The chosen icon and image theme's name, or "" for none. */
    static String icons() {
        return ThemeRuntime.MOD.settings().get(ICONS, "");
    }

    static void setIcons(String name) {
        ThemeRuntime.MOD.settings().put(ICONS, NONE.equals(name) ? "" : name);
    }

    /** The chosen font theme's name, or "" for none (Bitwig's own fonts). */
    static String fonts() {
        return ThemeRuntime.MOD.settings().get(FONTS, "");
    }

    static void setFonts(String name) {
        ThemeRuntime.MOD.settings().put(FONTS, NONE.equals(name) ? "" : name);
    }

    /**
     * Every theme in the folders, in folder order and by name within a folder. A name already
     * taken by an earlier theme is left out and logged once per name.
     */
    static List<Theme> themes() {
        List<Theme> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Path folder : folders()) {
            if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) continue;
            List<Theme> here = new ArrayList<>();
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
                for (Path entry : entries) {
                    String file = entry.getFileName().toString();
                    if (file.startsWith(".") || file.equals("__MACOSX")) continue;
                    if (Files.isSymbolicLink(entry)) continue;
                    if (Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS) && isBte(file)) {
                        here.add(new Theme(file.substring(0, file.length() - 4), entry, null, null));
                    } else if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                        Theme t = folderTheme(entry);
                        if (t != null) here.add(t);
                    }
                }
            } catch (Throwable t) {
                ThemeRuntime.MOD.log("Could not read the theme folder " + folder + ": " + t);
                continue;
            }
            here.sort(Comparator.comparing(Theme::name, String.CASE_INSENSITIVE_ORDER));
            for (Theme t : here) {
                if (t.name().isBlank() || NONE.equalsIgnoreCase(t.name())) continue;
                if (names.add(t.name().toLowerCase(Locale.ROOT))) out.add(t);
                else logOnce("Theme " + t.name() + " in " + folder + " is left out: an earlier theme folder has a theme of that name.");
            }
        }
        return out;
    }

    /**
     * A folder with a theme manifest, or exactly one .bte file (and optionally overlays/), or no .bte
     * file but a fonts.properties or overlays/ (a font set or icon set); else null.
     */
    private static Theme folderTheme(Path dir) {
        Path manifest = dir.resolve("mod.json");
        if (!Files.isSymbolicLink(manifest) && Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS)) return manifestTheme(dir, manifest);
        List<Path> btes = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
            for (Path e : entries)
                if (!Files.isSymbolicLink(e) && Files.isRegularFile(e, LinkOption.NOFOLLOW_LINKS) && isBte(e.getFileName().toString())) btes.add(e);
        } catch (Throwable t) {
            return null;
        }
        if (btes.size() > 1) {
            logOnce("The theme folder " + dir + " holds more than one .bte file: keep one, or give each its own folder.");
            return null;
        }
        Path overlays = dir.resolve("overlays");
        boolean hasOverlays = !Files.isSymbolicLink(overlays) && Files.isDirectory(overlays, LinkOption.NOFOLLOW_LINKS);
        Theme t = new Theme(dir.getFileName().toString(), btes.isEmpty() ? null : btes.get(0), hasOverlays ? overlays : null, dir);
        if (btes.isEmpty() && !hasOverlays && !ThemeFonts.has(t)) return null; // nothing of a theme in it
        return t;
    }

    /**
     * A folder whose {@code mod.json} decides the theme: {@code component.name} (else the folder's
     * name), the {@code theme} file and the optional {@code overlays} folder from {@code resources},
     * each inside the folder. A manifest that isn't one of this framework's themes, or can't be
     * read, is logged and the folder left out.
     */
    @SuppressWarnings("unchecked")
    private static Theme manifestTheme(Path dir, Path manifest) {
        try {
            if (!(ManifestJson.parse(Files.readString(manifest, StandardCharsets.UTF_8)) instanceof Map<?, ?> top))
                throw new IllegalArgumentException("not an object");
            Map<String, Object> component = top.get("component") instanceof Map<?, ?> c ? (Map<String, Object>) c : Map.of();
            Map<String, Object> resources = top.get("resources") instanceof Map<?, ?> r ? (Map<String, Object>) r : Map.of();
            if (!"bte-theme-loader".equals(component.get("parent"))) {
                logOnce("The folder " + dir + " holds a mod.json that isn't a theme of this framework; it is left out.");
                return null;
            }
            Path bte = inside(dir, resources.get("theme"), false);
            Path overlays = inside(dir, resources.get("overlays"), true);
            String name = component.get("name") instanceof String n && !n.isBlank() ? n.trim() : dir.getFileName().toString();
            Theme t = new Theme(name, bte, overlays, dir);
            if (bte == null && overlays == null && !ThemeFonts.has(t)) {
                logOnce("The theme manifest " + manifest + " names no theme file or overlays folder inside its folder, and there is no fonts.properties beside it; it is left out.");
                return null;
            }
            return t;
        } catch (Throwable t) {
            logOnce("The theme manifest " + manifest + " can't be read (" + t.getMessage() + "); it is left out.");
            return null;
        }
    }

    /** A resource's {@code path}, when it is a file (or folder) inside {@code dir} reached without symbolic links; else null. */
    private static Path inside(Path dir, Object resource, boolean folder) {
        if (!(resource instanceof Map<?, ?> r) || !(r.get("path") instanceof String path) || path.isBlank()) return null;
        Path root = dir.toAbsolutePath().normalize();
        Path p = root.resolve(path).normalize();
        if (!p.startsWith(root) || p.equals(root)) return null;
        for (Path step = p; !step.equals(root); step = step.getParent()) if (step == null || Files.isSymbolicLink(step)) return null;
        return folder ? (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) ? p : null)
                : (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) ? p : null);
    }

    private static boolean isBte(String file) {
        return file.length() > 4 && file.toLowerCase(Locale.ROOT).endsWith(".bte");
    }

    /** The theme of that name, or null. */
    static Theme find(String name) {
        if (name == null || name.isBlank()) return null;
        for (Theme t : themes()) if (t.name().equalsIgnoreCase(name)) return t;
        return null;
    }

    private static final Set<String> LOGGED = new HashSet<>();

    private static synchronized void logOnce(String message) {
        if (LOGGED.add(message)) ThemeRuntime.MOD.log(message);
    }
}
