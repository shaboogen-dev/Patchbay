package bml.nitro.internal;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import bml.nitro.PanelItem;
import bml.nitro.internal.items.PanelItems;

/**
 * Hot reload, for developing devices, Grid modules and panel items without restarting Bitwig. Off unless turned on in
 * Settings > Patchbay > Nitro Devices ({@link NitroSettings}), kept in the framework's settings. It takes effect at once:
 * turning it on starts the watcher, turning it off stops the watcher's thread and closes its watch on every folder.
 *
 * <p>While it is on, the framework watches the device folders: a device, modulator or module file written, changed or
 * deleted there runs a refresh by itself, as Check for New Devices does, and with hot reload on a refresh also swaps
 * every inserted instance of a changed {@code .bwmodule} for the new file in place ({@link ModuleReload}).
 *
 * <p>It also watches the folder {@code hot-reload} next to its config. Creating or touching the file {@code reload}
 * there:
 *
 * <ol>
 *   <li>loads the panel item classes compiled into {@code hot-reload/classes} (package folders), each in a fresh class
 *       loader that prefers that folder, and puts each {@link PanelItem} in place of the kind whose declared factory has
 *       the same class name;</li>
 *   <li>runs a refresh, as Check for New Devices does, and with hot reload on a refresh also swaps every inserted
 *       instance of a changed {@code .bwmodule} for the new file in place ({@link ModuleReload}): the modules whose
 *       files use a reloaded kind count as changed.</li>
 * </ol>
 *
 * <p>Classes in {@code bml.}, {@code patchbay.} and {@code com.bitwig.} always come from Bitwig and the mods, never from the folder: a
 * hot class sees the same API as everybody. BML renames Bitwig's names only in the classes it loads, so a hot class can
 * use the framework's API only (the widget API, {@code bml.nitro}), no Bitwig classes.
 */
public final class HotReload {
    private HotReload() {
    }

    /** The setting's key in the framework's settings. */
    static final String KEY = "hot_reload";

    private static volatile boolean enabled;
    private static WatchService watcher; // the running watcher's service, or null: closing it ends the thread
    private static int generation;

    /** Whether hot reload is on. */
    public static boolean enabled() {
        return enabled;
    }

    /** The setting: whether hot reload is on. Off when never set. */
    static boolean setting() {
        try {
            return RegistrarConfig.MOD.settings().getBoolean(KEY, false);
        } catch (Throwable t) {
            RegistrarConfig.report("hot reload setting", t);
            return false;
        }
    }

    /** Settings > Patchbay: keeps the setting and applies it at once. Never throws. */
    static void setSetting(boolean on) {
        try {
            RegistrarConfig.MOD.settings().putBoolean(KEY, on);
        } catch (Throwable t) {
            RegistrarConfig.report("hot reload setting", t);
        }
        update();
    }

    /** Applies the setting: starts the watcher when it is on, stops it when it is off. Never throws. */
    static void update() {
        boolean on = setting();
        if (on != enabled) RegistrarConfig.MOD.log("hot reload " + (on ? "on: watching the device folders and " + folder() : "off: watcher stopped"));
        enabled = on;
        if (on) startWatching();
        else stopWatching();
    }

    /** The folder the framework watches: {@code hot-reload} next to its config. */
    public static Path folder() {
        return RegistrarConfig.MOD.resource("config").toAbsolutePath().normalize().getParent().resolve("hot-reload");
    }

    private static synchronized void startWatching() {
        if (watcher != null) return;
        try {
            WatchService ws = FileSystems.getDefault().newWatchService();
            watcher = ws;
            Thread t = new Thread(() -> watch(ws), "custom-device-registrar hot reload");
            t.setDaemon(true);
            t.start();
        } catch (Throwable t) {
            watcher = null;
            RegistrarConfig.report("hot reload watcher", t);
        }
    }

    /** Closes the watch service: every folder's watch is cancelled and the thread ends at once. */
    private static synchronized void stopWatching() {
        WatchService ws = watcher;
        watcher = null;
        if (ws == null) return;
        try {
            ws.close();
        } catch (Throwable t) {
            RegistrarConfig.report("hot reload: stopping the watcher", t);
        }
    }

    private static void watch(WatchService ws) {
        try (ws) {
            Path dir = folder();
            Files.createDirectories(dir);
            WatchKey reloadKey = dir.register(ws, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            watchFolders(ws);
            while (true) {
                WatchKey key = ws.take();
                boolean reload = false, files = false;
                do {
                    for (WatchEvent<?> e : key.pollEvents()) {
                        String name = e.context() == null ? "" : e.context().toString();
                        if (key == reloadKey) reload |= name.equals("reload");
                        else files |= DeviceScan.kindOf(name) != null;
                    }
                    key.reset();
                    if (!reload && !files) break;
                    Thread.sleep(500); // the writer finishes; what changed meanwhile goes with this reload
                } while ((key = ws.poll()) != null);
                if (!enabled || (!reload && !files)) continue;
                try {
                    if (reload) reload();
                    else LiveRefresh.refresh().get();
                } catch (Throwable t) {
                    RegistrarConfig.report("hot reload", t);
                }
                watchFolders(ws); // folders added to the list, or new subfolders
            }
        } catch (ClosedWatchServiceException e) {
            // turned off: stopWatching closed the service
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            RegistrarConfig.report("hot reload watcher", t);
        } finally {
            synchronized (HotReload.class) {
                if (watcher == ws) watcher = null; // a failed watcher: the next update starts a new one
            }
        }
    }

    /**
     * Watches the listed folders and every folder that holds a registered or found file, so a device, modulator or
     * module written there is applied with no Check for New Devices. Registering a folder twice is harmless.
     */
    private static void watchFolders(WatchService ws) {
        java.util.Set<Path> folders = new java.util.LinkedHashSet<>();
        try {
            RegistrarConfig config = RegistrarConfig.get();
            for (String folder : config.listed()) folders.add(Path.of(folder));
            for (File file : config.files()) if (file.getParentFile() != null) folders.add(file.getParentFile().toPath());
        } catch (Throwable t) {
            RegistrarConfig.report("hot reload: listing the folders", t);
        }
        for (Path folder : folders) {
            try {
                if (Files.isDirectory(folder))
                    folder.register(ws, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
            } catch (ClosedWatchServiceException e) {
                return; // turned off meanwhile
            } catch (Throwable t) {
                RegistrarConfig.report("hot reload: watching " + folder, t);
            }
        }
    }

    /** Loads the classes in the folder, then refreshes; the modules that use a reloaded kind are swapped too. */
    private static void reload() throws Exception {
        List<String> kinds = loadClasses(folder().resolve("classes"));
        Map<UUID, File> using = kinds.isEmpty() ? Map.of() : modulesUsing(kinds);
        LiveRefresh.refresh(using);
    }

    /** Child-first for the classes in the folder, except Bitwig's and the mods' API; the rest from the framework. */
    private static final class Loader extends URLClassLoader {
        private final Path root;

        Loader(Path root, ClassLoader parent) throws Exception {
            super(new URL[]{root.toUri().toURL()}, parent);
            this.root = root;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null && ours(name) && Files.isRegularFile(root.resolve(name.replace('.', '/') + ".class"))) c = findClass(name);
                if (c == null) return super.loadClass(name, resolve);
                if (resolve) resolveClass(c);
                return c;
            }
        }
    }

    /** Whether a class may come from the hot folder: not Bitwig's, Patchbay's, the frameworks' or our mods'. */
    static boolean ours(String name) {
        return !name.startsWith("bml.") && !name.startsWith("patchbay.") && !name.startsWith("com.bitwig.") && !name.startsWith("bitwig.") && !name.startsWith("java");
    }

    /** Loads the factories in the folder and puts them in place of their kinds; returns the kinds replaced. */
    private static synchronized List<String> loadClasses(Path root) throws Exception {
        List<String> replaced = new ArrayList<>();
        if (!Files.isDirectory(root)) return replaced;
        Map<String, String> factories = PanelItems.factories(); // kind -> declared factory class
        if (factories.isEmpty()) return replaced;
        Loader loader = new Loader(root, PanelItems.class.getClassLoader());
        generation++;
        for (Map.Entry<String, String> kind : factories.entrySet()) {
            String factory = kind.getValue();
            if (factory == null || !ours(factory) || !Files.isRegularFile(root.resolve(factory.replace('.', '/') + ".class"))) continue;
            try {
                Object made = loader.loadClass(factory).getConstructor().newInstance();
                if (!(made instanceof PanelItem item)) {
                    RegistrarConfig.MOD.log("hot reload: " + factory + " is not a PanelItem");
                    continue;
                }
                PanelItems.replace(kind.getKey(), item);
                replaced.add(kind.getKey());
                RegistrarConfig.MOD.log("hot reload: panel item kind '" + kind.getKey() + "' from " + factory + " (generation " + generation + ")");
            } catch (Throwable t) {
                RegistrarConfig.report("hot reload of " + factory, t);
            }
        }
        if (replaced.isEmpty()) RegistrarConfig.MOD.log("hot reload: no declared factory among the classes in " + root);
        return replaced;
    }

    /** The registered {@code .bwmodule} files that place one of these kinds. */
    private static Map<UUID, File> modulesUsing(List<String> kinds) {
        Map<UUID, File> out = new HashMap<>();
        for (Map.Entry<UUID, Path> e : NitroRegistration.registeredFiles("MODULE").entrySet()) {
            try {
                String text = new String(Files.readAllBytes(e.getValue()), StandardCharsets.ISO_8859_1);
                for (String kind : kinds) {
                    if (text.contains(PanelItems.PREFIX + kind)) {
                        out.put(e.getKey(), e.getValue().toFile());
                        break;
                    }
                }
            } catch (Throwable t) {
                RegistrarConfig.report("hot reload: reading " + e.getValue(), t);
            }
        }
        return out;
    }
}
