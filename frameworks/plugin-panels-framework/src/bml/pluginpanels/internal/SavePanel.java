package bml.pluginpanels.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.bitwig.flt.app.CHR; // the application window controller (shows notifications)

/**
 * Save in Designer: Shell ({@link ShellEditing#save}): takes a shell, checks it as the framework reads shells,
 * and saves it as {@code <shell name>.json} (the file's {@code "name"}, else the plug-in name its
 * first layout matches). A shell file of that name in any shell folder is replaced, so saving an
 * edited shell again updates it; otherwise the file goes in the framework's own
 * {@code panels/} folder ({@link Components#panelsFolder()}). Either way the Shells page lists it and
 * open devices that use it show it at once ({@link PanelSettings#panelsChanged()}).
 */
final class SavePanel {
    private SavePanel() {
    }

    /** What saving a shell did: whether it was saved, what to tell the user, and the file's name. */
    record Saved(boolean ok, String message, String fileName) {
    }

    /**
     * Checks a shell as the framework reads shells and saves it in a shell folder. {@code source}
     * names where it came from in the log ("Designer: Shell"); {@code subject} starts the message when it
     * isn't a valid shell. The caller shows the message.
     */
    static Saved save(String text, String source, String subject) {
        try {
            List<Layouts.Layout> layouts;
            try {
                layouts = Layouts.parse(text, source);
            } catch (Throwable t) {
                return new Saved(false, subject + " doesn't hold a valid shell: " + t.getMessage(), null);
            }
            if (layouts.isEmpty()) return new Saved(false, subject + "'s shell has no layouts.", null);
            String name = name(text, layouts.get(0));
            String fileName = fileName(name);
            Path file = null;
            for (Path existing : Components.allPanels())
                if (existing.getFileName().toString().equalsIgnoreCase(fileName)) {
                    file = existing;
                    break;
                }
            boolean unlisted = false;
            if (file == null) {
                Path folder = Components.panelsFolder();
                Files.createDirectories(folder);
                file = folder.resolve(fileName);
                unlisted = !Components.panelsFolderListed();
            }
            boolean replaced = Files.exists(file);
            Files.writeString(file, text, StandardCharsets.UTF_8);
            Panels.MOD.log("shell " + name + (replaced ? " replaced: " : " saved: ") + file);
            PanelSettings.panelsChanged(); // listed and shown at once
            String message = "Shell " + name + (replaced ? " updated" : " saved in " + file.getParent())
                    + (unlisted ? ". Add that folder under Settings > Shells > Shell folders to use it." : "");
            return new Saved(true, message, file.getFileName().toString());
        } catch (Throwable t) {
            Panels.report("save-panel", "saving a shell failed", t);
            return new Saved(false, "Saving the shell failed: " + t.getMessage(), null);
        }
    }

    /** The shell's name: the file's "name", else the plug-in name its first layout matches. */
    private static String name(String text, Layouts.Layout first) {
        if (Json.parse(text) instanceof Map<?, ?> top) {
            Object n = top.get("name"); // text, or a whole number read as its digits (as every text in a layout)
            String s = n instanceof String t ? t : n instanceof Double d && d == Math.rint(d) ? Long.toString(d.longValue()) : "";
            if (!s.isBlank()) return s.trim();
        }
        return first.name().equals("*") ? "All plug-ins" : first.name();
    }

    /** {@code <name>.json}, with only safe characters. */
    static String fileName(String name) {
        String safe = name.replaceAll("[^A-Za-z0-9 ._()-]", "_").trim();
        while (safe.startsWith(".")) safe = safe.substring(1);
        if (safe.isEmpty()) safe = "shell";
        return safe + ".json";
    }

    static void notify(String message) {
        try {
            CHR.Grk().hUR(message); // Bitwig's notification
        } catch (Throwable t) {
            Panels.MOD.log(message);
        }
    }
}
