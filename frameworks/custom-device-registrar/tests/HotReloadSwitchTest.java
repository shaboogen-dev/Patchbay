package bml.nitro.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Offline test of the hot reload switch (Settings > Mods > Nitro Devices), with no Bitwig: the setting is off when never
 * set; turning it on starts the watcher thread; turning it off closes its watch service, which cancels every folder's
 * watch and ends the thread, so the thread ending is the proof; the folder can then be renamed (Windows may allow that
 * even while it is watched, so the rename alone proves nothing);
 * on again starts a new watcher; and the setting is kept in the framework's settings file.
 *
 * Run against the release's helper.jar and bml-api.jar, with BML_MOD_CONFIG pointing at a properties file holding
 * {@code mod.custom-device-registrar.name}, {@code .resource.config.path=<work>/config.json} and
 * {@code .data.path=<work>}; args[0] is that work folder, empty. Prints HOT_RELOAD_SWITCH_OK when every check passes.
 */
public final class HotReloadSwitchTest {
    static int n, bad;

    static void ok(boolean c, String what) {
        n++;
        if (!c) bad++;
        System.out.println((c ? "ok   " : "FAIL ") + what);
    }

    static Thread watcher() {
        for (Thread t : Thread.getAllStackTraces().keySet())
            if (t.getName().equals("custom-device-registrar hot reload") && t.isAlive()) return t;
        return null;
    }

    static boolean waitFor(java.util.function.BooleanSupplier c) throws InterruptedException {
        for (int i = 0; i < 100 && !c.getAsBoolean(); i++) Thread.sleep(20);
        return c.getAsBoolean();
    }

    public static void main(String[] a) throws Exception {
        Path work = Path.of(a[0]).toAbsolutePath().normalize();
        Path folder = work.resolve("devices");
        Files.createDirectories(folder);
        String json = "{ \"schema_version\": 1, \"folders\": [\"" + folder.toString().replace("\\", "\\\\") + "\"] }";
        Files.writeString(work.resolve("config.json"), json, StandardCharsets.UTF_8);

        HotReload.update();
        ok(!HotReload.enabled() && !HotReload.setting(), "off when never set");
        ok(watcher() == null, "no watcher while off");

        HotReload.setSetting(true);
        ok(HotReload.enabled() && HotReload.setting(), "on: enabled at once");
        ok(waitFor(() -> watcher() != null), "on: the watcher thread runs");
        Thread.sleep(300); // the watcher registers the folders
        Path renamed = work.resolve("devices-renamed");
        boolean heldWhileOn;
        try {
            Files.move(folder, renamed);
            Files.move(renamed, folder);
            heldWhileOn = false;
        } catch (Exception e) {
            heldWhileOn = true;
        }
        System.out.println("     (while on, the folder is " + (heldWhileOn ? "held by the watch, as Windows does" : "not locked on this system") + ")");

        Thread first = watcher();
        HotReload.setSetting(false);
        ok(!HotReload.enabled() && !HotReload.setting(), "off: disabled at once");
        ok(waitFor(() -> first == null || !first.isAlive()), "off: the watcher thread ends (its watch service, with every folder's watch, is closed)");
        boolean released;
        try {
            Files.move(folder, renamed);
            Files.move(renamed, folder);
            released = true;
        } catch (Exception e) {
            released = false;
            System.out.println("     " + e);
        }
        ok(released, "off: the folder can be renamed");

        HotReload.setSetting(true);
        ok(waitFor(() -> watcher() != null && watcher() != first), "on again: a new watcher runs");
        HotReload.update(); // what each Check for New Devices does: no second watcher
        long count = Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().equals("custom-device-registrar hot reload") && t.isAlive()).count();
        ok(count == 1, "a refresh keeps one watcher (" + count + ")");
        HotReload.setSetting(false);
        ok(waitFor(() -> watcher() == null), "off again: no watcher");

        Thread.sleep(1500); // the settings file is written a moment later
        Path file = work.resolve("settings.properties");
        String kept = Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.ISO_8859_1) : "";
        ok(kept.contains("hot_reload=false"), "the setting is kept in the framework's settings file");
        String config = Files.readString(work.resolve("config.json"), StandardCharsets.UTF_8);
        ok(!config.contains("hot_reload"), "nothing written into config.json");

        System.out.println((bad == 0 ? "HOT_RELOAD_SWITCH_OK " : "HOT_RELOAD_SWITCH_FAIL ") + (n - bad) + "/" + n);
        System.exit(bad == 0 ? 0 : 1);
    }
}
