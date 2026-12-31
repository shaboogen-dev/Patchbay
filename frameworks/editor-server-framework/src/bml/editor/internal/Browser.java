package bml.editor.internal;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Opens an address in the default browser with the system's own command, without AWT:
 * {@code rundll32 url.dll,FileProtocolHandler} on Windows, {@code open} on macOS, {@code xdg-open}
 * elsewhere. Shows a folder in the system's file manager the same way ({@code explorer} on Windows).
 */
public final class Browser {
    private Browser() {
    }

    static List<String> command(String os, String url) {
        String o = os.toLowerCase(Locale.ROOT);
        if (o.startsWith("windows")) {
            String root = System.getenv("SystemRoot");
            String rundll = root == null || root.isBlank() ? "rundll32" : root + File.separator + "System32" + File.separator + "rundll32.exe";
            return List.of(rundll, "url.dll,FileProtocolHandler", url);
        }
        if (o.startsWith("mac")) return List.of("/usr/bin/open", url);
        return List.of("xdg-open", url);
    }

    static List<String> folderCommand(String os, String folder) {
        String o = os.toLowerCase(Locale.ROOT);
        if (o.startsWith("windows")) {
            String root = System.getenv("SystemRoot");
            // quoted always: Explorer splits a bare path at a comma (ProcessBuilder quotes only one with spaces)
            return List.of(root == null || root.isBlank() ? "explorer.exe" : root + File.separator + "explorer.exe", "\"" + folder + "\"");
        }
        if (o.startsWith("mac")) return List.of("/usr/bin/open", folder);
        return List.of("xdg-open", folder);
    }

    /**
     * Whether the file manager was started on {@code folder}. Waits up to 3 seconds for a failure (a Linux file
     * manager may run on under {@code xdg-open}); Explorer's exit code says nothing (1 when it opened), so it isn't read.
     */
    static boolean openFolder(Path folder) {
        try {
            String os = System.getProperty("os.name", "");
            Process p = new ProcessBuilder(folderCommand(os, folder.toString()))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (os.toLowerCase(Locale.ROOT).startsWith("windows") || !p.waitFor(3, TimeUnit.SECONDS)) return true;
            int code = p.exitValue();
            if (code != 0) Server.LOG.log("opening a folder: the command exited with " + code);
            return code == 0;
        } catch (Throwable t) {
            Server.LOG.log("opening a folder failed: " + t);
            return false;
        }
    }

    /**
     * Whether the command ran and didn't report a failure. Waits up to 10 seconds for its exit; one still
     * running then counts as opened (some launchers stay until the browser does).
     */
    public static boolean open(String url) {
        try {
            Process p = new ProcessBuilder(command(System.getProperty("os.name", ""), url))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) return true;
            int code = p.exitValue();
            if (code != 0) Server.LOG.log("opening the browser: the command exited with " + code);
            return code == 0;
        } catch (Throwable t) {
            Server.LOG.log("opening the browser failed: " + t);
            return false;
        }
    }
}
