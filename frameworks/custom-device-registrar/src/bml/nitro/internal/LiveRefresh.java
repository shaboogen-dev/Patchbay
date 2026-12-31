package bml.nitro.internal;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import bitwig.obf.EE; // the native libraries' owner
import bitwig.obf.EX; // a native library
import bitwig.obf.GDf; // a cache of loaded documents, by file
import bitwig.obf.dpN; // Bitwig's application: its UI thread
import bitwig.obf.fIx; // an observable value: the licence service's current entitlement state
import bitwig.obf.iJW; // the application context facade: the device document caches
import bitwig.obf.pYi; // the entitlement state
import com.bitwig.base.io.z2y; // a file key of the document caches
import com.bitwig.flt.app.CHR; // the application
import com.bitwig.flt.packaging.core.Wkj; // the native device registry

/**
 * Applies what is new in the configured folders while Bitwig runs. One refresh at a time:
 *
 * <ol>
 *   <li>On the refresh thread: wait until Bitwig's libraries have started, read the config again
 *       (which scans the folders), and work out what is new, changed or gone.</li>
 *   <li>On the libraries' thread, as the registry's readers use it: register the new entries, and
 *       update the framework's registered list, files and stamps.</li>
 *   <li>On Bitwig's UI thread: publish a copy of the entitlement state, the way Bitwig publishes one,
 *       so every open project rechecks its devices against rows that now include the new ones (the
 *       copy hook adds them); add a library for each folder and kind that has none, which indexes it;
 *       drop the cached documents of changed files; and reindex the libraries that gained, changed or
 *       lost files, as Bitwig's "Reindex location" does.</li>
 * </ol>
 *
 * Removing a folder and renaming a device under the same UUID still need a restart.
 */
public final class LiveRefresh {
    /** What a refresh did: files registered in all and per kind, libraries added or reindexed, problems. */
    public record Outcome(int added, int devices, int modulators, int modules, int rescanned, List<String> problems,
                          boolean restartNeeded) {
        static Outcome failed(String problem, boolean restartNeeded) {
            return new Outcome(0, 0, 0, 0, 0, List.of(problem), restartNeeded);
        }
    }

    private static final long START_WAIT_MILLIS = 120_000;
    private static final long STEP_WAIT_MILLIS = 60_000;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "custom-device-registrar refresh");
        t.setDaemon(true);
        return t;
    });

    private LiveRefresh() {
    }

    /** Starts a refresh; the future completes when it is applied. Never completes exceptionally. */
    public static CompletableFuture<Outcome> refresh() {
        return refresh(Map.of());
    }

    /**
     * A refresh that also counts these Grid module files as changed: with hot reload on, their inserted instances are
     * swapped for the file ({@link HotReload}).
     */
    static CompletableFuture<Outcome> refresh(Map<UUID, File> alsoChanged) {
        CompletableFuture<Outcome> done = new CompletableFuture<>();
        WORKER.execute(() -> {
            try {
                run(done, alsoChanged);
                done.get(STEP_WAIT_MILLIS, TimeUnit.MILLISECONDS); // the next refresh starts after this one
            } catch (Throwable t) {
                RegistrarConfig.report("refresh", t);
                done.complete(Outcome.failed("The check failed: " + t, false));
            }
        });
        return done;
    }

    private static void run(CompletableFuture<Outcome> done, Map<UUID, File> alsoChanged) throws Exception {
        EE libraries = waitForLibraries();
        if (libraries == null) {
            done.complete(Outcome.failed("Bitwig's device libraries haven't started yet.", false));
            return;
        }
        RegistrarConfig config;
        try {
            config = RegistrarConfig.reload();
        } catch (Throwable t) {
            RegistrarConfig.report("config", t);
            done.complete(Outcome.failed("The framework's config can't be read; see the mod log.", false));
            return;
        }
        HotReload.update();
        Plan plan = plan(config);
        plan.changedFiles.addAll(alsoChanged.values());
        libraries.MRY(() -> { // the libraries' thread
            int added;
            try {
                added = registerNew(plan);
            } catch (Throwable t) {
                RegistrarConfig.report("refresh registration", t);
                done.complete(Outcome.failed("Registering the new devices failed; see the mod log.", plan.restartNeeded));
                return;
            }
            dpN.TVZ().asyncExec(() -> { // Bitwig's UI thread
                try {
                    done.complete(apply(plan, added, libraries));
                } catch (Throwable t) {
                    RegistrarConfig.report("refresh apply", t);
                    done.complete(new Outcome(added, plan.added("DEVICE"), plan.added("MODULATOR"), plan.added("MODULE"), 0,
                        List.of("Updating the browser failed; see the mod log."), plan.restartNeeded));
                }
            });
        });
    }

    /** The libraries' owner once Bitwig has started them, waiting up to a limit; null if it hasn't. */
    private static EE waitForLibraries() throws InterruptedException {
        long deadline = System.currentTimeMillis() + START_WAIT_MILLIS;
        while (true) {
            EE libraries = NitroRegistration.owner;
            if (libraries == null) libraries = EE.UNj(); // the owner Bitwig created
            if (libraries != null && libraries.E3()) return libraries; // started
            if (System.currentTimeMillis() > deadline) return null;
            Thread.sleep(250);
        }
    }

    /** What a refresh will do, worked out from the config and what is registered. */
    private static final class Plan {
        final RegistrarConfig config;
        final List<RegistrarConfig.Entry> candidates = new ArrayList<>();
        final Map<UUID, File> files = new HashMap<>();
        final Map<UUID, String> stamps = new HashMap<>();
        final Set<File> changedFiles = new LinkedHashSet<>();
        /** Files new, changed, moved or gone: their libraries are reindexed. */
        final Set<File> touchedFiles = new LinkedHashSet<>();
        /** Folders per kind that need a library. */
        final Map<String, List<String>> folders = new LinkedHashMap<>();
        final List<String> problems = new ArrayList<>();
        /** Files registered per kind, set on the libraries' thread. */
        final Map<String, Integer> addedByKind = new java.util.concurrent.ConcurrentHashMap<>();
        boolean restartNeeded;

        Plan(RegistrarConfig config) {
            this.config = config;
        }

        int added(String kind) {
            return addedByKind.getOrDefault(kind, 0);
        }
    }

    private static Plan plan(RegistrarConfig config) {
        Plan plan = new Plan(config);
        Map<UUID, RegistrarConfig.Entry> known = new HashMap<>();
        for (RegistrarConfig.Entry entry : NitroRegistration.registered) known.put(entry.uuid(), entry);
        Map<UUID, File> oldFiles = NitroRegistration.scannedFiles;
        Map<UUID, String> oldStamps = NitroRegistration.stamps;
        plan.files.putAll(oldFiles);
        plan.stamps.putAll(oldStamps);
        Set<UUID> found = new HashSet<>();
        for (RegistrarConfig.Entry entry : config.entries()) {
            found.add(entry.uuid());
            File file = entry.file() == null ? null : entry.file().toFile();
            RegistrarConfig.Entry was = known.get(entry.uuid());
            CodeCheck.Refusal refused = file == null ? null : CodeCheck.refusal(file);
            if (refused != null) {
                plan.problems.add(refused.message() + ".");
                if (was == null) continue; // not registered
            }
            if (was == null) {
                plan.candidates.add(entry);
                if (file != null) plan.touchedFiles.add(file);
                continue;
            }
            if (!was.kind().equals(entry.kind()) || !was.name().equals(entry.name())) {
                plan.restartNeeded = true;
                plan.problems.add("\"" + was.name() + "\" is now \"" + entry.name() + "\" with the same UUID: restart Bitwig to see the new name.");
                RegistrarConfig.MOD.log("refresh: " + was.kind() + " " + was.name() + " is now " + entry.kind() + " " + entry.name()
                    + " uuid=" + entry.uuid() + "; the registry keeps the old name until a restart");
            }
            if (file == null) continue;
            File oldFile = oldFiles.get(entry.uuid());
            String stamp = NitroRegistration.stamp(file);
            if (oldFile == null || !samePath(oldFile, file)) { // moved: Bitwig finds it through the new file
                if (oldFile != null) plan.touchedFiles.add(oldFile);
                plan.touchedFiles.add(file);
                plan.changedFiles.add(file);
            } else if (!stamp.equals(oldStamps.get(entry.uuid()))) {
                plan.touchedFiles.add(file);
                plan.changedFiles.add(file);
            }
            plan.files.put(entry.uuid(), file);
            plan.stamps.put(entry.uuid(), stamp);
        }
        // Any file added, removed or changed since the last scan, registered or not (a refused file
        // too), gets its library reindexed, so the browser matches the folder.
        Map<String, String> filesNow = NitroRegistration.snapshot(config.files());
        Map<String, String> filesBefore = NitroRegistration.folderFiles;
        for (Map.Entry<String, String> now : filesNow.entrySet())
            if (!now.getValue().equals(filesBefore.get(now.getKey()))) plan.touchedFiles.add(new File(now.getKey()));
        for (String before : filesBefore.keySet())
            if (!filesNow.containsKey(before)) plan.touchedFiles.add(new File(before));
        NitroRegistration.folderFiles = filesNow;
        for (Map.Entry<UUID, File> old : oldFiles.entrySet()) {
            if (!found.contains(old.getKey())) plan.touchedFiles.add(old.getValue()); // gone: the reindex drops it
        }
        // A library stays wanted while its folder is listed, even when it no longer holds files of its kind.
        Set<String> wanted = new HashSet<>();
        for (String folder : config.listed()) wanted.add(new File(folder).getAbsoluteFile().toPath().normalize().toString());
        for (String kind : List.of("DEVICE", "MODULATOR", "MODULE")) {
            List<String> directories = config.directories(kind);
            plan.folders.put(kind, directories);
            for (String directory : directories) wanted.add(new File(directory).getAbsoluteFile().toPath().normalize().toString());
        }
        for (String key : NitroRegistration.ROOTS.keySet()) {
            String rootFolder = key.substring(key.indexOf('|') + 1);
            if (wanted.stream().noneMatch(folder -> java.nio.file.Path.of(rootFolder).startsWith(java.nio.file.Path.of(folder)))) {
                plan.restartNeeded = true;
                String folder = key.substring(key.indexOf('|') + 1);
                if (plan.problems.stream().noneMatch(p -> p.contains(folder)))
                    plan.problems.add(folder + " is no longer listed: restart Bitwig to remove its devices.");
            }
        }
        return plan;
    }

    /** On the libraries' thread: registers the new entries Bitwig doesn't have, and records the state. */
    private static int registerNew(Plan plan) {
        List<RegistrarConfig.Entry> taken = new ArrayList<>(NitroRegistration.registered);
        int added = 0;
        for (RegistrarConfig.Entry entry : plan.candidates) {
            if (Wkj.cfM(entry.uuid())) {
                RegistrarConfig.MOD.log("refresh: skipping " + entry.name() + ", Bitwig already has uuid=" + entry.uuid());
                continue;
            }
            NitroRegistration.register(entry);
            taken.add(entry);
            added++;
            plan.addedByKind.merge(entry.kind(), 1, Integer::sum);
            if (entry.file() != null) {
                File file = entry.file().toFile();
                plan.files.put(entry.uuid(), file);
                plan.stamps.put(entry.uuid(), NitroRegistration.stamp(file));
            }
        }
        NitroRegistration.registered = List.copyOf(taken);
        NitroRegistration.scannedFiles = Map.copyOf(plan.files);
        NitroRegistration.stamps = Map.copyOf(plan.stamps);
        try {
            Descriptions.update(NitroRegistration.registered, NitroRegistration.scannedFiles, plan.config);
        } catch (Throwable t) {
            RegistrarConfig.report("refresh descriptions", t);
        }
        return added;
    }

    /** On Bitwig's UI thread: entitlements, new libraries, caches and reindexing. */
    private static Outcome apply(Plan plan, int added, EE libraries) {
        if (added > 0) publishEntitlements();
        Set<String> bound = new HashSet<>();
        for (Map.Entry<String, List<String>> kind : plan.folders.entrySet()) {
            for (String directory : kind.getValue()) {
                if (NitroRegistration.bindRoot(kind.getKey(), directory, libraries))
                    bound.add(NitroRegistration.rootKey(kind.getKey(), new File(directory)));
            }
        }
        for (File file : plan.changedFiles) forget(file);
        int swapped = 0;
        if (HotReload.enabled()) {
            Map<UUID, File> modules = new HashMap<>();
            for (Map.Entry<UUID, File> e : plan.files.entrySet())
                if (e.getValue().getName().endsWith(".bwmodule") && contains(plan.changedFiles, e.getValue())) modules.put(e.getKey(), e.getValue());
            try {
                swapped = ModuleReload.reload(modules);
            } catch (Throwable t) {
                RegistrarConfig.report("hot reload", t);
                plan.problems.add("Swapping the inserted modules failed; see the mod log.");
            }
        }
        Set<String> reindex = new LinkedHashSet<>();
        for (File file : plan.touchedFiles) {
            String key = rootOf(file);
            if (key != null && !bound.contains(key)) reindex.add(key);
        }
        for (String key : reindex) {
            EX root = NitroRegistration.ROOTS.get(key);
            try {
                root.cfM(false, true); // Bitwig's "Reindex location"
                RegistrarConfig.MOD.log("refresh: reindexing " + key);
            } catch (Throwable t) {
                RegistrarConfig.report("reindex " + key, t);
                plan.problems.add("Reindexing " + key.substring(key.indexOf('|') + 1) + " failed; see the mod log.");
            }
        }
        int rescanned = bound.size() + reindex.size();
        RegistrarConfig.MOD.log("refresh complete: added=" + added + " new folders=" + bound.size() + " reindexed=" + reindex.size()
            + " changed files=" + plan.changedFiles.size() + (swapped > 0 ? " swapped=" + swapped : "") + (plan.restartNeeded ? " (restart needed for the rest)" : ""));
        return new Outcome(added, plan.added("DEVICE"), plan.added("MODULATOR"), plan.added("MODULE"), rescanned,
            List.copyOf(plan.problems), plan.restartNeeded);
    }

    /**
     * Publishes a copy of the current entitlement state, as Bitwig does when it changes a flag: every
     * consumer, each open project's device check included, follows the licence service's value.
     */
    private static void publishEntitlements() {
        bitwig.obf.Wkj licence = CHR.Grk().sut(); // the licence service
        fIx value = (fIx) licence.TtY(); // its current entitlement state
        Object current = value.getValue();
        if (!(current instanceof pYi state)) {
            RegistrarConfig.MOD.log("refresh: no entitlement state to publish yet");
            return;
        }
        value.setValue(new pYi(state)); // the copy hook adds the new rows
        RegistrarConfig.MOD.log("refresh: published the entitlement state");
    }

    /** Drops a file's loaded documents from Bitwig's device, modulator and module caches. */
    private static void forget(File file) {
        z2y key = new z2y(file);
        for (GDf cache : List.of(iJW.wGc(), iJW.TtY(), iJW.fJR())) {
            try {
                cache.UNj(key);
            } catch (Throwable t) {
                RegistrarConfig.report("forget " + file, t);
            }
        }
    }

    /** The key of the library a file is in, or null. */
    private static String rootOf(File file) {
        String kind = DeviceScan.kindOf(file.getName());
        if (kind == null) return null;
        Path path = file.getAbsoluteFile().toPath().normalize();
        String best = null;
        int bestLength = -1;
        for (String key : NitroRegistration.ROOTS.keySet()) {
            if (!key.startsWith(kind + "|")) continue;
            Path folder = Path.of(key.substring(kind.length() + 1));
            if (path.startsWith(folder) && folder.getNameCount() > bestLength) {
                best = key;
                bestLength = folder.getNameCount();
            }
        }
        return best;
    }

    private static boolean contains(Set<File> files, File file) {
        for (File f : files) if (samePath(f, file)) return true;
        return false;
    }

    private static boolean samePath(File a, File b) {
        return a.getAbsoluteFile().toPath().normalize().equals(b.getAbsoluteFile().toPath().normalize());
    }
}
