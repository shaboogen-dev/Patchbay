package bml.pluginpanels.internal;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Where the framework's files are, and the user's choices. Shells are JSON files, one shell each,
 * in the shell folders the user lists (and their subfolders, one level down) on the Shells page of Bitwig's Settings; each plug-in
 * uses the shell chosen for it there (by its format and ID), or the best match until one is chosen.
 * Both are kept in the framework's settings, never in a project, and folders are read again each
 * time shells are looked for, so a new shell or choice applies the next time Bitwig builds a
 * plug-in's page; a change made in Bitwig (a choice, the folders, a saved shell) also shows on open
 * devices at once ({@link Panels#refreshOpen()}). The framework's folder in Patchbay's per-user settings folder holds its own
 * shell folder, {@code panels/} (the default, where Save Shell writes), and the sheets (Generate
 * Parameter Sheet, Generate Theme Sheet) in {@code sheets/}. The folders and chosen shell files are saved with
 * {@link bml.api.Paths}: one inside Patchbay's folders (such as {@code panels/}) is saved relative to it, so it
 * stays found when Patchbay moves; one saved as a full path before is written that way at its next change.
 */
final class Components {
    static final String MOD_ID = "plugin-panels-framework";
    private static final String FOLDERS = "panel_folders";

    private Components() {
    }

    // ---- What the user set ----

    /**
     * The shell folders. Until the user changes the list, it holds the framework's own {@code panels/}
     * folder in Patchbay's per-user settings folder ({@link #panelsFolder()}), which every install and
     * update shares; it can be removed, and any other folder added.
     */
    static List<Path> folders() {
        List<Path> out = new ArrayList<>();
        String saved = Panels.MOD.settings().get(FOLDERS, null);
        if (saved == null) {
            try {
                out.add(panelsFolder());
            } catch (Throwable t) {
                Panels.report("panels-folder", "the default shell folder is not known: " + t.getMessage(), null);
            }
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
            if (p == null) Panels.report("folder:" + line, "ignoring an unusable shell folder: " + line, null);
            else if (!out.contains(p)) out.add(p);
        }
        return out;
    }

    static void setFolders(List<Path> folders) {
        Panels.MOD.settings().put(FOLDERS, join(folders.stream().map(bml.api.Paths::portable).toList()));
    }

    /** A stored choice meaning Bitwig's own page. */
    static final String NONE = "none";

    /** The settings key of a plug-in's choice: by its format and its own ID in that format. */
    private static String choiceKey(Layouts.Target plugin) {
        return "panel." + plugin.format().toLowerCase(Locale.ROOT) + "." + plugin.id().replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /**
     * The user's choice for the plug-in: {@link #NONE}, a shell file's full path, or null for none made. A saved
     * choice that can't be read as a path is returned as saved, so it shows as unavailable.
     */
    static String choice(Layouts.Target plugin) {
        if (plugin.id().isEmpty()) return null;
        String v = Panels.MOD.settings().get(choiceKey(plugin), "");
        if (v.isBlank()) return null;
        v = v.trim();
        if (NONE.equals(v)) return NONE;
        try {
            Path p = bml.api.Paths.resolve(v);
            return p == null ? v : p.toString();
        } catch (RuntimeException e) {
            return v;
        }
    }

    /** Stores the user's choice for the plug-in: {@link #NONE} or a shell file, saved with {@link bml.api.Paths}. */
    static void setChoice(Layouts.Target plugin, String choice) {
        if (plugin.id().isEmpty() || choice == null || choice.isBlank()) return;
        String saved = choice;
        if (!NONE.equals(choice)) {
            try {
                saved = bml.api.Paths.portable(Path.of(choice));
            } catch (RuntimeException e) {
                saved = choice;
            }
        }
        Panels.MOD.settings().put(choiceKey(plugin), saved);
    }

    private static String join(List<String> lines) {
        return String.join("\n", lines);
    }

    // ---- The shells ----

    /**
     * Every shell file in the shell folders and their subfolders, one level deep (a set of shells
     * dropped in as a folder): folder order; in each folder its own files by name, then each
     * subfolder's, subfolders by name. Hidden files and folders are left out; symbolic links are not followed.
     */
    static List<Path> allPanels() {
        List<Path> out = new ArrayList<>();
        for (Path folder : folders()) {
            if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) continue;
            List<Path> subfolders = new ArrayList<>();
            if (!read(folder, out, subfolders)) continue;
            subfolders.sort(BY_NAME);
            for (Path sub : subfolders) read(sub, out, null);
        }
        return out;
    }

    private static final java.util.Comparator<Path> BY_NAME =
            (a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());

    /** Adds the folder's shell files to {@code out} by name, and its subfolders to {@code subfolders} (when not null). */
    private static boolean read(Path folder, List<Path> out, List<Path> subfolders) {
        List<Path> here = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path f : files) {
                String name = f.getFileName().toString();
                if (name.startsWith(".") || Files.isSymbolicLink(f)) continue;
                if (Files.isDirectory(f, LinkOption.NOFOLLOW_LINKS)) {
                    if (subfolders != null) subfolders.add(f.toAbsolutePath().normalize());
                    continue;
                }
                if (!name.toLowerCase(Locale.ROOT).endsWith(".json")) continue;
                if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) continue;
                here.add(f.toAbsolutePath().normalize());
            }
        } catch (Throwable t) {
            Panels.report("folder-read:" + folder, "shell folder " + folder + " can't be read: " + t.getMessage(), null);
            return false;
        }
        here.sort(BY_NAME);
        for (Path f : here) if (!out.contains(f)) out.add(f);
        return true;
    }

    /** The shell files that shells are found in. */
    static List<Path> panels() {
        return allPanels();
    }

    /**
     * The framework's own shell folder, {@code panels/} in its per-user settings folder: the default shell
     * folder, and where Save in Designer: Shell writes a new shell. Nothing Patchbay installs or updates writes there.
     */
    static Path panelsFolder() {
        return dataFolder().resolve("panels").toAbsolutePath().normalize();
    }

    /** Whether the shell folders include {@link #panelsFolder()}, so what Save Shell writes there is found. */
    static boolean panelsFolderListed() {
        try {
            return folders().contains(panelsFolder());
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- The framework's settings folder ----

    private static volatile java.util.Properties bindings;

    private static java.util.Properties bindings() {
        java.util.Properties p = bindings;
        if (p != null) return p;
        p = new java.util.Properties();
        try {
            String env = System.getenv("BML_MOD_CONFIG");
            if (env != null && !env.isBlank()) {
                try (var reader = new InputStreamReader(Files.newInputStream(Path.of(env)), StandardCharsets.UTF_8)) {
                    p.load(reader);
                }
            }
        } catch (Throwable t) {
            Panels.report("bindings", "the loader's bindings can't be read: " + t.getMessage(), null);
        }
        bindings = p;
        return p;
    }

    /** The framework's folder in Patchbay's per-user settings folder, for the sheets it writes. */
    static Path dataFolder() {
        String path = bindings().getProperty("mod." + MOD_ID + ".data.path", "");
        if (path.isBlank()) throw new IllegalStateException("the framework's settings folder is not known");
        return Path.of(path);
    }
}
