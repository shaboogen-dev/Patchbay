package bml.pluginpanels;

import bml.pluginpanels.internal.ShellEditing;

/**
 * Framework: Shell's interface for a shell designer (Designer: Shell): what the designer needs from the runtime that
 * draws shells. The shell format and the parameter sheet are described in the framework's README; the editor's
 * Shell-control kit (schema, checks, drawing, inspector) is served from the framework's {@code builder/} folder.
 * Call on Bitwig's UI thread.
 */
public final class Shells {
    private Shells() {
    }

    /** One Edit Shell: the plug-in's name, its parameter sheet, and the shell the framework uses for it (null, null when none). */
    public record Edit(String plugin, String sheet, String panel, String panelFile) {
    }

    /** What saving a shell did: whether it was saved, what to tell the user, and the file's name. */
    public record Saved(boolean ok, String message, String fileName) {
    }

    /** Whether the device is a plug-in (VST2, VST3 or CLAP) the framework can give a shell. */
    public static boolean isPlugin(Object device) {
        return ShellEditing.isPlugin(device);
    }

    /**
     * Makes the plug-in's parameter sheet and hands it, with the shell used for the plug-in, to {@code then} on Bitwig's
     * UI thread a moment later (up to 3 seconds). The sheet is also saved in the framework's {@code sheets/} folder.
     * {@code what} names the action in the log when it fails (then nothing is handed over).
     */
    public static void edit(Object device, String what, java.util.function.Consumer<Edit> then) {
        ShellEditing.edit(device, what, (plugin, sheet, panel, panelFile) -> then.accept(new Edit(plugin, sheet, panel, panelFile)));
    }

    /**
     * Checks a shell as the framework reads shells and saves it as {@code <name>.json} in a shell folder (the file of
     * that name where it is, else the framework's own {@code panels/}); devices that use it show it at once.
     * {@code source} names where it came from in the log; {@code subject} starts the message when it isn't valid.
     */
    public static Saved save(String panelJson, String source, String subject) {
        String[] s = ShellEditing.save(panelJson, source, subject);
        return new Saved(Boolean.parseBoolean(s[0]), s[1], s[2]);
    }

    /** Whether the theme sheet is offered (Patchbay's Debug Mode: a developer tool). */
    public static boolean themeSheetOffered() {
        return ShellEditing.themeSheetOffered();
    }

    /** The theme sheet of the widget's theme: copied to the clipboard and saved in the framework's {@code sheets/}. */
    public static void themeSheet(Object widget) {
        ShellEditing.themeSheet(widget);
    }

    /** Shows Bitwig's notification (else logs it). */
    public static void notify(String message) {
        ShellEditing.notify(message);
    }
}
