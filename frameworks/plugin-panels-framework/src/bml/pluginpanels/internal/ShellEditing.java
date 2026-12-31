package bml.pluginpanels.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What a shell designer (Designer: Shell) asks of the framework, reached through {@link bml.pluginpanels.Shells}, the
 * framework's public interface; this class is not one. The plug-in's parameter sheet, the shell the framework uses for
 * it, saving a shell into a shell folder, the theme sheet, and Bitwig's notification.
 */
public final class ShellEditing {
    private ShellEditing() {
    }

    /** One Edit Shell's data, handed over on Bitwig's UI thread. */
    public interface Receiver {
        void accept(String plugin, String sheet, String panel, String panelFile);
    }

    public static boolean isPlugin(Object device) {
        try {
            return Plugin.ofDevice(device) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The plug-in's parameter sheet (a moment later, once the plug-in has answered for each parameter's texts at 0
     * and 1, up to 3 seconds), saved as {@code sheets/<plug-in> <format>.parameters.json} in the framework's settings
     * folder, and the shell used for the plug-in (its text and file name; null when none is on). A failure is logged
     * as {@code what} failed and nothing is handed over.
     */
    public static void edit(Object device, String what, Receiver then) {
        Plugin plugin = Plugin.ofDevice(device);
        if (plugin == null) return;
        CopyParameters.generate(plugin, "edit", what, (sheet, count) -> {
            CopyParameters.write(CopyParameters.sheetName(plugin), sheet); // kept in sheets/, as the sheet the designer got
            String panel = null, panelFile = null;
            Path file = Layouts.chosenFile(plugin);
            if (file != null) {
                try {
                    panel = Files.readString(file, StandardCharsets.UTF_8);
                    Json.parse(panel); // valid JSON, as it was when read (it is sent as it is)
                    panelFile = file.getFileName().toString();
                } catch (Throwable t) {
                    panel = null;
                    Panels.report("edit-read:" + file, what + ": shell " + file.getFileName() + " can't be read; the designer opens without it", t);
                }
            }
            then.accept(plugin.name(), sheet, panel, panelFile);
        });
    }

    /** Checks a shell as the framework reads shells and saves it in a shell folder: {ok ("true" / "false"), message, file name}. */
    public static String[] save(String text, String source, String subject) {
        SavePanel.Saved s = SavePanel.save(text, source, subject);
        return new String[] {Boolean.toString(s.ok()), s.message(), s.fileName()};
    }

    /** Whether the theme sheet is offered: Patchbay's Debug Mode (a developer tool). */
    public static boolean themeSheetOffered() {
        return CopyTheme.debugMode();
    }

    /** The theme sheet, from the right-clicked widget's theme: copied, and written to {@code sheets/theme.sheet.json}. */
    public static void themeSheet(Object widget) {
        CopyTheme.run(widget);
    }

    /** Bitwig's notification, else the framework's log. */
    public static void notify(String message) {
        SavePanel.notify(message);
    }
}
