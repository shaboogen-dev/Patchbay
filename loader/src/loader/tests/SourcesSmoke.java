package patchbay.loader;

import com.sun.net.httpserver.HttpServer;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.*;

/**
 * Get Mods (GitHub sources), without GitHub or Bitwig: a stand-in for GitHub's API on 127.0.0.1
 * (jdk.httpserver) serves a source's releases, over a test install (one with config/portable):
 *
 * 1. Add Source's parsing (owner/repo, github.com addresses) and its public-repository check.
 * 2. A release's ZIPs: mods are listed; an "all mods" ZIP, a non-ZIP asset and a pre-release are left out;
 *    a ZIP whose digest doesn't match GitHub's is refused; each ZIP is downloaded once.
 * 3. Statuses: Install (with its prerequisite planned first), Installed (Non-Patchbay Install), Needs Patchbay X.
 * 4. Install as the window does (check, install, origin), then Installed; an unchanged release is a 304.
 * 5. A new release: Update a → b only from the mod's own source; another source's copy shows where it came from.
 * 6. Include pre-releases; Track updates from… finds the sources that have a mod; Remove Mod keeps settings.
 * 7. The window: Get Mods lists the rows (PNGs of the page, a selected row and Settings).
 *
 * The mods are made from a real mod ZIP (renamed, versions changed). Everything it adds is removed after.
 *   javac -cp patchbay.jar -d tests-classes loader/tests/SourcesSmoke.java loader/tests/PatchbayScreenshot.java
 *   java -cp "patchbay.jar;tests-classes" patchbay.loader.SourcesSmoke <test install> <a mod ZIP> [png folder]
 * Prints SOURCES_SMOKE_OK.
 */
public class SourcesSmoke {
    static final List<String> failures = new ArrayList<>();
    static void check(boolean ok, String what) { if (!ok) failures.add(what); }

    // ---- the stand-in GitHub ----
    static final Map<String, byte[]> files = new HashMap<>();
    static final AtomicInteger downloads = new AtomicInteger(), notModified = new AtomicInteger(), builtInReads = new AtomicInteger();
    static volatile int delay;
    /** The stand-in sends whole files only (as a server without Range support would). */
    static volatile boolean noRanges;
    static final AtomicInteger releaseReads = new AtomicInteger();
    static final AtomicInteger rangeReads = new AtomicInteger();
    static final Map<String, AtomicInteger> fullGets = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile String releases = "[]";
    static int port;

    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]), modZip = Path.of(a[1]);
        Path out = a.length > 2 ? Path.of(a[2]) : null;
        if (!Files.exists(root.resolve("config/portable"))) throw new IllegalStateException("not a test install: " + root);
        BmlPaths paths = new BmlPaths(root);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            if (path.endsWith("/releases")) releaseReads.incrementAndGet();
            if (path.endsWith("/releases") && delay > 0) try { Thread.sleep(delay); } catch (InterruptedException ignored) { }
            byte[] body; int status = 200; String etag = null;
            if (path.equals("/repos/test/mods")) body = "{\"private\":false,\"owner\":{\"login\":\"Test\"}}".getBytes();
            else if (path.equals("/repos/test/secret")) body = "{\"private\":true,\"owner\":{\"login\":\"test\"}}".getBytes();
            else if (path.endsWith("/releases") && path.startsWith("/repos/test/mods")) {
                etag = "\"" + Integer.toHexString(releases.hashCode()) + "\"";
                if (etag.equals(ex.getRequestHeaders().getFirst("If-None-Match"))) { notModified.incrementAndGet(); status = 304; body = null; }
                else body = releases.getBytes(StandardCharsets.UTF_8);
            } else if (path.endsWith("/releases")) { builtInReads.incrementAndGet(); body = "[]".getBytes(); }
            else if (path.startsWith("/dl/") && files.containsKey(path.substring(4))) {
                // Like GitHub: the download address redirects to where the file is stored.
                ex.getResponseHeaders().add("Location", "/blob/" + path.substring(4));
                status = 302; body = null;
            } else if (path.startsWith("/blob/") && files.containsKey(path.substring(6))) {
                byte[] f = files.get(path.substring(6));
                String range = ex.getRequestHeaders().getFirst("Range");
                java.util.regex.Matcher m = range == null ? null : java.util.regex.Pattern.compile("bytes=(\\d+)-(\\d+)").matcher(range);
                if (m != null && m.matches() && !noRanges) {
                    int from = Integer.parseInt(m.group(1)), to = Math.min(f.length - 1, Integer.parseInt(m.group(2)));
                    rangeReads.incrementAndGet();
                    status = 206; body = Arrays.copyOfRange(f, from, to + 1);
                    ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + to + "/" + f.length);
                } else {
                    downloads.incrementAndGet(); fullGets.computeIfAbsent(path.substring(6), k -> new AtomicInteger()).incrementAndGet();
                    body = f;
                }
            }
            else { status = 404; body = "{}".getBytes(); }
            if (etag != null) ex.getResponseHeaders().add("ETag", etag);
            ex.sendResponseHeaders(status, body == null ? -1 : body.length);
            if (body != null) try (OutputStream o = ex.getResponseBody()) { o.write(body); }
            ex.close();
        });
        server.start();
        System.setProperty("patchbay.github.api", "http://127.0.0.1:" + port);

        Path sourcesDir = paths.configDir.resolve("sources");
        Path keptSettings = paths.modData("smoke-src-b").resolve("settings.properties");
        List<String> made = List.of("smoke-src-a", "smoke-src-b");
        try {
            // ---- 1. parsing and the public check ----
            check("a/b".equals(GitHub.repo("a/b")), "repo a/b");
            check("o/r".equals(GitHub.repo("https://github.com/o/r")), "repo url");
            check("o/r".equals(GitHub.repo("github.com/o/r.git")), "repo .git");
            check("o/r".equals(GitHub.repo("https://github.com/o/r/releases/tag/v1")), "repo deep url");
            check(GitHub.repo("not a repo") == null && GitHub.repo("https://gitlab.com/o/r") == null, "repo refuses others");
            check("Test".equals(Sources.checkPublic("test/mods")), "public check");
            try { Sources.checkPublic("test/secret"); failures.add("private repository accepted"); } catch (IOException expected) { }
            try { Sources.checkPublic("test/none"); failures.add("missing repository accepted"); } catch (IOException expected) { }

            // ---- the mods ----
            String modId = topFolder(modZip);
            byte[] modA = remake(modZip, "smoke-src-a", "1.0.0", "smoke-src-b", "1.0.0", null);
            byte[] modB = remake(modZip, "smoke-src-b", "1.0.0", null, null, null);
            byte[] modB2 = remake(modZip, "smoke-src-b", "1.1.0", null, null, null);
            byte[] newer = remake(modZip, "smoke-src-new", "1.0.0", null, null, "9.0.0");
            byte[] pre = remake(modZip, "smoke-src-pre", "2.0.0", null, null, null);
            byte[] bad = remake(modZip, "smoke-src-bad", "1.0.0", null, null, null);
            byte[] all = allMods(modA, modB);
            byte[] original = Files.readAllBytes(modZip);
            files.putAll(Map.of("a", modA, "b", modB, "b2", modB2, "new", newer, "pre", pre, "bad", bad, "all", all, "orig", original,
                "notes", "text".getBytes()));
            releases = "[" + release(91, "v2-beta", true, asset(9, "pre", "smoke-src-pre.zip", pre, true)) + ","
                + release(90, "v1", false, asset(1, "a", "smoke-src-a.zip", modA, true), asset(2, "b", "smoke-src-b.zip", modB, true),
                    asset(3, "orig", modId + ".zip", original, false), asset(4, "new", "smoke-src-new.zip", newer, true),
                    asset(5, "all", "all-mods.zip", all, true), asset(6, "notes", "notes.txt", "text".getBytes(), true),
                    asset(7, "bad", "smoke-src-bad.zip", bad, false).replace("\"digest\":\"\"", "\"digest\":\"sha256:" + "0".repeat(64) + "\"")) + "]";

            // ---- 2. reading the source ----
            Sources sources = new Sources(paths);
            sources.load();
            check(sources.sources().size() == 1 && sources.sources().get(0).builtIn(), "built-in source only at first");
            sources.add("test/mods");
            Sources.Catalog c = sources.refresh(sources.sources(), true);
            List<String> ids = c.offerings().stream().map(Sources.Offering::id).sorted().toList();
            check(ids.equals(List.of(modId, "smoke-src-a", "smoke-src-b", "smoke-src-bad", "smoke-src-new").stream().sorted().toList()), "offerings: " + ids);
            Sources.Status s = c.status().get("test/mods");
            check(s != null && "v1".equals(s.release()) && s.error() == null, "read: " + s);
            check(downloads.get() == 0, "a check downloads no mod: " + downloads.get());
            // A file that doesn't match GitHub's checksum is refused at Install, and never fetched again.
            Sources.Offering badOne = c.offerings().stream().filter(o -> o.id().equals("smoke-src-bad")).findFirst().orElseThrow();
            for (int attempt = 0; attempt < 2; attempt++)
                try { sources.fetch(badOne, x -> { }); failures.add("bad digest accepted"); }
                catch (IOException expected) { check(expected.getMessage().contains("checksum"), "bad digest refused: " + expected.getMessage()); }
            check(fullGets.get("bad").get() == 1, "a refused file isn't fetched again: " + fullGets.get("bad"));
            check(Files.isRegularFile(sourcesDir.resolve("unpacked/" + badOne.asset() + "/smoke-src-bad/mod.json")), "the check read the mod's files");
            check(c.status().get(Sources.BUILT_IN) != null && c.status().get(Sources.BUILT_IN).error() == null, "built-in read: " + c.status());
            int firstDownloads = downloads.get();
            check(!fullGets.containsKey("all"), "a ZIP that isn't one mod is read, never downloaded");
            check(rangeReads.get() > 0, "files are read in parts");

            // ---- 3. statuses ----
            BmlService service = new BmlService(paths);
            ModsState st = new ModsState(service);
            st.apply(ModsState.read(service));
            List<Sources.Row> rows = Sources.rows(c, sources.origins(), st.snapshot, st.maps.inUse());
            Sources.Row ra = row(rows, "smoke-src-a"), rb = row(rows, "smoke-src-b"), rn = row(rows, "smoke-src-new"), ro = row(rows, modId);
            check(ra.kind() == Sources.Kind.INSTALL && ra.plan().stream().map(Sources.Offering::id).toList().equals(List.of("smoke-src-b", "smoke-src-a")),
                "A: install with B first: " + ra);
            check(rb.kind() == Sources.Kind.INSTALL, "B: install: " + rb);
            check(rn.kind() == Sources.Kind.NEEDS && rn.status().equals("Needs Patchbay 9.0.0"), "new: " + rn.status());
            check(ro.kind() == Sources.Kind.HAND && ro.status().equals("Installed (Non-Patchbay Install) · different build") && ro.installable() && ro.replaces(),
                "installed by hand, another build, can replace: " + ro.status());
            check(Sources.SHIPPED.contains("panel-management-framework") && Sources.SHIPPED.size() >= 10, "the shipped frameworks: " + Sources.SHIPPED);

            // ---- 4. install A (and B), as the window does ----
            Files.createDirectories(keptSettings.getParent());
            Files.writeString(keptSettings, "kept=yes\n");
            for (Sources.Offering o : ra.plan()) {
                check(!Files.isRegularFile(o.zip()), "a check doesn't download the mod: " + o.id());
                int before = downloads.get();
                sources.fetch(o, x -> { });
                check(downloads.get() == before + 1, "Install downloads the mod once: " + o.id());
                ModInstaller.Checked ch = ModInstaller.check(o.zip(), paths.mods);
                ModInstaller.install(ch, paths.mods);
                sources.setOrigin(o.id(), new Sources.Origin(o.repo(), ch.version(), GitHub.sha256(o.zip())));
            }
            st.apply(ModsState.read(service));
            c = sources.refresh(sources.sources(), true);
            check(notModified.get() >= 1, "unchanged release asked with its ETag (304)");
            check(downloads.get() == firstDownloads + 2, "a check downloads nothing; Install downloaded A and B: " + downloads.get() + " vs " + firstDownloads);
            rows = Sources.rows(c, sources.origins(), st.snapshot, st.maps.inUse());
            check(row(rows, "smoke-src-a").kind() == Sources.Kind.INSTALLED && row(rows, "smoke-src-b").kind() == Sources.Kind.INSTALLED, "installed: " + rows);
            // Check Now: one source from GitHub, the others from the cache.
            int before = builtInReads.get();
            Sources.Catalog one = sources.refresh(sources.sources(), new TreeSet<>(Set.of("test/mods")), x -> { });
            check(builtInReads.get() == before, "Check Now reads only its source");
            check(one.offerings().size() == c.offerings().size(), "the other sources come from the cache");
            Sources fresh = new Sources(paths);
            fresh.load();
            check(fresh.origin("smoke-src-b") != null && fresh.origin("smoke-src-b").repo().equals("test/mods"), "origin saved");

            // ---- 5. a new release ----
            releases = "[" + release(92, "v2", false, asset(11, "a", "smoke-src-a.zip", modA, true), asset(12, "b2", "smoke-src-b.zip", modB2, true)) + "]";
            c = sources.refresh(sources.sources(), true);
            rows = Sources.rows(c, sources.origins(), st.snapshot, st.maps.inUse());
            check(row(rows, "smoke-src-b").kind() == Sources.Kind.UPDATE && row(rows, "smoke-src-b").status().equals("Update 1.0.0 → 1.1.0"),
                "update: " + row(rows, "smoke-src-b").status());
            check(!Files.exists(sourcesDir.resolve("assets/2.zip")), "the old release's ZIP is pruned");
            sources.setOrigin("smoke-src-b", new Sources.Origin("other/repo", "1.0.0", ""));
            rows = Sources.rows(c, sources.origins(), st.snapshot, st.maps.inUse());
            check(row(rows, "smoke-src-b").kind() == Sources.Kind.ELSEWHERE && row(rows, "smoke-src-b").status().equals("Installed from other/repo · different build"),
                "pinned elsewhere: " + row(rows, "smoke-src-b").status());
            sources.setOrigin("smoke-src-b", new Sources.Origin("test/mods", "1.0.0", ""));

            // ---- 6. pre-releases, Track updates from…, Remove Mod ----
            releases = "[" + release(91, "v2-beta", true, asset(9, "pre", "smoke-src-pre.zip", pre, true)) + ","
                + release(92, "v2", false, asset(11, "a", "smoke-src-a.zip", modA, true), asset(13, "orig", modId + ".zip", original, false)) + "]";
            sources.set(new Sources.Source("test/mods", true, true));
            c = sources.refresh(sources.sources(), true);
            check(c.offerings().stream().anyMatch(o -> o.id().equals("smoke-src-pre")), "pre-release offered when allowed");
            sources.set(new Sources.Source("test/mods", true, false));
            c = sources.refresh(sources.sources(), true);
            check(c.offerings().stream().noneMatch(o -> o.id().equals("smoke-src-pre")), "pre-release left out by default");
            check(Sources.offering(c, modId).equals(List.of("test/mods")), "Track updates from… finds the source");
            sources.setOrigin(modId, new Sources.Origin("test/mods", "0.0.1", ""));
            rows = Sources.rows(c, sources.origins(), st.snapshot, st.maps.inUse());
            check(row(rows, modId).kind() == Sources.Kind.INSTALLED, "a tracked mod counts as from its source: " + row(rows, modId).status());
            sources.setOrigin(modId, null);

            // ---- 6b. one release per mod (several versions of a mod, pre-releases, a draft) ----
            byte[] x100 = remake(modZip, "smoke-rel-x", "1.0.0", null, null, null), x110 = remake(modZip, "smoke-rel-x", "1.1.0", null, null, null);
            byte[] x120 = remake(modZip, "smoke-rel-x", "1.2.0-dev.1", null, null, null), y100 = remake(modZip, "smoke-rel-y", "1.0.0", null, null, null);
            byte[] z100 = remake(modZip, "smoke-rel-z", "1.0.0", null, null, null);
            files.putAll(Map.of("x100", x100, "x110", x110, "x120", x120, "y100", y100, "z100", z100));
            releases = "[" + release(205, "z-v1.0.0", false, asset(25, "z100", "smoke-rel-z-1.0.0.zip", z100, true)).replace("\"draft\":false", "\"draft\":true") + ","
                + release(204, "x-v1.2.0-dev.1", true, asset(24, "x120", "smoke-rel-x-1.2.0-dev.1.zip", x120, true)) + ","
                + release(203, "y-v1.0.0", false, asset(23, "y100", "smoke-rel-y-1.0.0.zip", y100, true)) + ","
                + release(202, "x-v1.1.0", false, asset(22, "x110", "smoke-rel-x-1.1.0.zip", x110, true)) + ","
                + release(201, "x-v1.0.0", false, asset(21, "x100", "smoke-rel-x-1.0.0.zip", x100, true)) + "]";
            List<Sources.Progress> heard = new ArrayList<>();
            c = sources.refresh(sources.sources(), new TreeSet<>(Set.of("test/mods")), heard::add);
            Map<String, String> versions = new TreeMap<>();
            for (Sources.Offering o : c.offerings()) if (o.repo().equals("test/mods")) versions.put(o.id(), o.entry().version);
            check(versions.equals(Map.of("smoke-rel-x", "1.1.0", "smoke-rel-y", "1.0.0")), "per-mod releases, highest full release: " + versions);
            check(c.status().get("test/mods").releases() == 3 && c.status().get("test/mods").mods() == 2, "3 releases, 2 mods: " + c.status().get("test/mods"));
            check(heard.stream().anyMatch(h -> h.reading() && h.total() == 3 && h.done() == 3), "progress counts the files read: " + heard);
            check(heard.stream().anyMatch(h -> h.details() && h.total() == 2), "only the two mods chosen are read in full: " + heard);
            check(!fullGets.containsKey("x100"), "an older version is read, never downloaded");
            check(c.offerings().stream().filter(o -> o.id().equals("smoke-rel-x")).findFirst().map(o -> o.tag().equals("x-v1.1.0")).orElse(false),
                "a mod's notes and tag are its own release's");
            int got = downloads.get();
            sources.set(new Sources.Source("test/mods", true, true));
            c = sources.refresh(sources.sources(), new TreeSet<>(Set.of("test/mods")), x -> { });
            versions.clear();
            for (Sources.Offering o : c.offerings()) if (o.repo().equals("test/mods")) versions.put(o.id(), o.entry().version);
            check(versions.equals(Map.of("smoke-rel-x", "1.2.0-dev.1", "smoke-rel-y", "1.0.0")), "with pre-releases: " + versions);
            check(downloads.get() == got, "a check downloads no mod, pre-releases included: " + (downloads.get() - got));
            sources.set(new Sources.Source("test/mods", true, false));
            got = downloads.get();
            c = sources.refresh(sources.sources(), new TreeSet<>(Set.of("test/mods")), x -> { });
            check(downloads.get() == got, "switching pre-releases off downloads nothing");
            // A server that sends whole files only: everything still works, by downloading.
            noRanges = true;
            ModInstaller.deleteTree(sourcesDir.resolve("unpacked")); ModInstaller.deleteTree(sourcesDir.resolve("assets"));
            c = sources.refresh(sources.sources(), new TreeSet<>(Set.of("test/mods")), x -> { });
            versions.clear();
            for (Sources.Offering o : c.offerings()) if (o.repo().equals("test/mods")) versions.put(o.id(), o.entry().version);
            check(versions.equals(Map.of("smoke-rel-x", "1.1.0", "smoke-rel-y", "1.0.0")), "without ranges: " + versions);
            check(fullGets.containsKey("x100"), "without ranges the files are downloaded");
            noRanges = false;
            // A source's build of a framework this Patchbay ships: listed, never installable.
            byte[] fork = remake(modZip, "panel-management-framework", "0.2.0-dev.2.bo.5", null, null, null);
            files.put("fork", fork);
            releases = "[" + release(301, "fork-v1", false, asset(31, "fork", "panel-management-framework-0.2.0.zip", fork, true)) + "]";
            c = sources.refresh(sources.sources(), new TreeSet<>(Set.of("test/mods")), x -> { });
            Sources.Row fr = row(Sources.rows(c, sources.origins(), st.snapshot, st.maps.inUse()), "panel-management-framework");
            check(fr != null && fr.kind() == Sources.Kind.SHIPPED && !fr.installable() && fr.status().equals("Ships with Patchbay"),
                "a shipped framework from a source: " + (fr == null ? null : fr.status()));
            releases = "[" + release(92, "v2", false, asset(11, "a", "smoke-src-a.zip", modA, true), asset(13, "orig", modId + ".zip", original, false)) + "]";

            // ---- 7. the window ----
            if (out != null) {
                Files.createDirectories(out);
                // Opened with nothing read yet and GitHub slow: Get Mods shows the centred message.
                ModInstaller.deleteTree(sourcesDir.resolve("cache"));
                delay = 2500;
                PatchbayWindow[] win = new PatchbayWindow[1];
                SwingUtilities.invokeAndWait(() -> { try {
                    BmlService ws = new BmlService(paths);
                    Skins.applyChosen(ws);
                    PatchbayStyle.install();
                    win[0] = new PatchbayWindow(ws);
                    win[0].show();
                    PatchbayScreenshot.frame(win[0]).setSize(1250, 835);
                } catch (Exception e) { throw new RuntimeException(e); } });
                SwingUtilities.invokeAndWait(() -> { try { PatchbayScreenshot.activate(win[0], "GET_MODS"); } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(1500);
                shot(win[0], out.resolve("get-mods-first-check.png"));
                JPanel cards = (JPanel) PatchbayScreenshot.field(win[0], "getContent");
                boolean[] centred = new boolean[1];
                SwingUtilities.invokeAndWait(() -> { for (java.awt.Component k : cards.getComponents()) if (k.isVisible() && !(k instanceof JScrollPane)) centred[0] = true; });
                check(centred[0], "an empty list shows the centred checking message");
                delay = 0;
                Thread.sleep(6000);
                JTable get = (JTable) PatchbayScreenshot.field(win[0], "getTable");
                check(PatchbayWindow.Page.MODS.title.equals("Mods") && PatchbayWindow.Page.GET_MODS.nav() == PatchbayWindow.Page.MODS, "Installed and Available are tabs of Mods");
                // Check All, then Check Now while it runs: the second waits, then runs; rows say Checking… meanwhile.
                delay = 1500;
                SwingUtilities.invokeAndWait(() -> { try {
                    java.lang.reflect.Method every = PatchbayWindow.class.getDeclaredMethod("refreshSources", boolean.class, boolean.class);
                    every.setAccessible(true); every.invoke(win[0], true, false);
                    java.lang.reflect.Method now = PatchbayWindow.class.getDeclaredMethod("checkSources", Set.class, boolean.class);
                    now.setAccessible(true); now.invoke(win[0], Set.of("test/mods"), false);
                } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(400);
                shot(win[0], out.resolve("get-mods-checking.png"));
                JPanel strip = (JPanel) PatchbayScreenshot.field(win[0], "progressStrip");
                boolean[] shown = new boolean[1];
                SwingUtilities.invokeAndWait(() -> shown[0] = strip.isVisible());
                check(shown[0], "the progress strip shows while checking a list that has mods");
                JButton checkAll = (JButton) PatchbayScreenshot.field(win[0], "checkAll");
                String[] during = new String[1];
                SwingUtilities.invokeAndWait(() -> during[0] = checkAll.getText());
                check("Checking…".equals(during[0]), "Check All says Checking… while it runs: " + during[0]);
                int reads = builtInReads.get();
                Thread.sleep(6000);
                delay = 0;
                boolean[] idle = new boolean[1];
                SwingUtilities.invokeAndWait(() -> { try {
                    idle[0] = !(boolean) PatchbayScreenshot.field(win[0], "sourcesRefreshing") && !(boolean) PatchbayScreenshot.field(win[0], "pendingRead");
                } catch (Exception e) { throw new RuntimeException(e); } });
                check(idle[0], "the waiting check ran");
                check(notModified.get() >= 2, "the waiting check asked GitHub");
                check(get.getRowCount() == 2, "Get Mods lists the release's two mods: " + get.getRowCount());
                shot(win[0], out.resolve("get-mods.png"));
                // The bar floats over Sources: the list doesn't move or shrink, and the selected row stays above the bar.
                int[] listBefore = new int[2];
                SwingUtilities.invokeAndWait(() -> { listBefore[0] = get.getParent().getHeight(); listBefore[1] = get.getLocationOnScreen().y; });
                SwingUtilities.invokeAndWait(() -> { if (get.getRowCount() > 0) get.setRowSelectionInterval(1, 1); });
                Thread.sleep(700);
                shot(win[0], out.resolve("get-mods-selected.png"));
                int[] after = new int[2];
                boolean[] floating = new boolean[2];
                SwingUtilities.invokeAndWait(() -> { try {
                    after[0] = get.getParent().getHeight(); after[1] = get.getLocationOnScreen().y;
                    JPanel bar = (JPanel) PatchbayScreenshot.field(win[0], "selectionBar");
                    floating[0] = bar.isVisible() && bar.getParent() instanceof JLayeredPane;
                    java.awt.Rectangle cell = get.getCellRect(1, 0, true);
                    int rowBottom = SwingUtilities.convertPoint(get, 0, cell.y + cell.height, bar.getParent()).y;
                    floating[1] = rowBottom <= bar.getY();
                } catch (Exception e) { throw new RuntimeException(e); } });
                check(floating[0], "the Get Mods bar floats over the page");
                check(listBefore[0] == after[0] && listBefore[1] == after[1], "the list neither moves nor shrinks: " + Arrays.toString(listBefore) + " " + Arrays.toString(after));
                check(floating[1], "the selected row is above the bar");
                // Clicks over the bar are the bar's: a click opens the description.
                JFrame fr0 = PatchbayScreenshot.frame(win[0]);
                java.awt.Point[] over = new java.awt.Point[1];
                SwingUtilities.invokeAndWait(() -> { try {
                    JPanel bar = (JPanel) PatchbayScreenshot.field(win[0], "selectionBar");
                    over[0] = SwingUtilities.convertPoint(bar, 40, bar.getHeight() - 12, fr0);
                } catch (Exception e) { throw new RuntimeException(e); } });
                SwingUtilities.invokeAndWait(() -> {
                    long now = System.currentTimeMillis();
                    for (int id : new int[]{java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.MOUSE_CLICKED})
                        fr0.dispatchEvent(new java.awt.event.MouseEvent(fr0, id, now, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, over[0].x, over[0].y, 1, false, java.awt.event.MouseEvent.BUTTON1));
                });
                Thread.sleep(500);
                boolean[] bar2 = new boolean[3];
                SwingUtilities.invokeAndWait(() -> { try {
                    bar2[0] = true;
                    bar2[1] = (boolean) PatchbayScreenshot.field(win[0], "barExpanded");
                    bar2[2] = get.getSelectedRow() == 1;
                } catch (Exception e) { throw new RuntimeException(e); } });
                check(bar2[1], "a click on the bar opens the description");
                check(bar2[2], "the selection stays");
                shot(win[0], out.resolve("get-mods-bar-open.png"));
                SwingUtilities.invokeAndWait(() -> { try {
                    java.lang.reflect.Method t = PatchbayWindow.class.getDeclaredMethod("toggleBar", boolean.class);
                    t.setAccessible(true); t.invoke(win[0], false);
                } catch (Exception e) { throw new RuntimeException(e); } });
                SwingUtilities.invokeAndWait(() -> { try { PatchbayScreenshot.activate(win[0], "SETTINGS"); } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(700);
                shot(win[0], out.resolve("settings.png"));
                // Sources… on Available: Settings, at its Sources; the list says what each source gives.
                SwingUtilities.invokeAndWait(() -> { try {
                    java.lang.reflect.Method show = PatchbayWindow.class.getDeclaredMethod("showSources"); show.setAccessible(true); show.invoke(win[0]);
                } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(700);
                shot(win[0], out.resolve("settings-sources.png"));
                // Each source a row with its on/off switch; the Sources heading scrolled into view.
                String[] gives = new String[1];
                SwingUtilities.invokeAndWait(() -> { try {
                    java.util.Map<?, ?> switches = (java.util.Map<?, ?>) PatchbayScreenshot.field(win[0], "sourceSwitches");
                    JComponent heading = (JComponent) PatchbayScreenshot.field(win[0], "sourcesHeading");
                    java.awt.Rectangle seen = heading.getVisibleRect();
                    gives[0] = switches.size() + " " + switches.values().stream().allMatch(w -> ((JComponent) w).isShowing()) + " " + (heading.isShowing() && seen.height > 0);
                } catch (Exception e) { throw new RuntimeException(e); } });
                check(gives[0].matches("[1-9][0-9]* true true"), "Settings shows each source as a row with a switch, at the Sources heading: " + gives[0]);
                SwingUtilities.invokeAndWait(() -> { try { PatchbayScreenshot.activate(win[0], "MODS"); } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(500);
                shot(win[0], out.resolve("mods.png"));
                JTable mods = (JTable) PatchbayScreenshot.field(win[0], "modsTable");
                int[] modsBefore = new int[2];
                SwingUtilities.invokeAndWait(() -> { modsBefore[0] = mods.getParent().getParent().getHeight(); modsBefore[1] = mods.getLocationOnScreen().y; });
                int last = mods.getRowCount() - 1;
                SwingUtilities.invokeAndWait(() -> mods.setRowSelectionInterval(last, last));
                Thread.sleep(700);
                shot(win[0], out.resolve("mods-selected.png"));
                boolean[] modsBar = new boolean[2];
                int[] modsAfter = new int[2];
                SwingUtilities.invokeAndWait(() -> { try {
                    JPanel bar = (JPanel) PatchbayScreenshot.field(win[0], "selectionBar");
                    modsBar[0] = bar.isVisible() && bar.getParent() instanceof JLayeredPane;
                    java.awt.Rectangle cell = mods.getCellRect(last, 0, true);
                    modsBar[1] = SwingUtilities.convertPoint(mods, 0, cell.y + cell.height, bar.getParent()).y <= bar.getY();
                    modsAfter[0] = mods.getParent().getParent().getHeight(); modsAfter[1] = mods.getLocationOnScreen().y;
                } catch (Exception e) { throw new RuntimeException(e); } });
                check(modsBar[0], "the Mods › Installed bar floats over the page");
                check(modsBar[1], "the selected last row is above the bar");
                check(modsBefore[0] == modsAfter[0], "the Installed Mods list doesn't shrink: " + modsBefore[0] + " " + modsAfter[0]);
                int[] heights = new int[2];
                SwingUtilities.invokeAndWait(() -> { try {
                    Object model = PatchbayScreenshot.field(win[0], "modsModel");
                    java.lang.reflect.Method g = model.getClass().getDeclaredMethod("get", int.class); g.setAccessible(true);
                    for (int i = 0; i < mods.getRowCount(); i++)
                        if (((PackageInventory.Entry) g.invoke(model, i)).id.equals("panel-management-framework")) mods.setRowSelectionInterval(i, i);
                } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(600);
                SwingUtilities.invokeAndWait(() -> { try { heights[0] = ((JPanel) PatchbayScreenshot.field(win[0], "selectionBar")).getHeight();
                    java.lang.reflect.Method t = PatchbayWindow.class.getDeclaredMethod("toggleBar", boolean.class);
                    t.setAccessible(true); t.invoke(win[0], true);
                } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(600);
                shot(win[0], out.resolve("mods-bar-open.png"));
                SwingUtilities.invokeAndWait(() -> { try { heights[1] = ((JPanel) PatchbayScreenshot.field(win[0], "selectionBar")).getHeight();
                    java.lang.reflect.Method t = PatchbayWindow.class.getDeclaredMethod("toggleBar", boolean.class);
                    t.setAccessible(true); t.invoke(win[0], false);
                } catch (Exception e) { throw new RuntimeException(e); } });
                check(heights[1] > heights[0], "an opened bar shows the whole description: " + Arrays.toString(heights));
                // Going back to Get Mods shows what was read; it doesn't check again.
                int readsBefore = releaseReads.get();
                SwingUtilities.invokeAndWait(() -> { try { PatchbayScreenshot.activate(win[0], "GET_MODS"); } catch (Exception e) { throw new RuntimeException(e); } });
                Thread.sleep(1500);
                check(releaseReads.get() == readsBefore, "returning to Get Mods doesn't check: " + (releaseReads.get() - readsBefore));
                // The source filter, with Show and the search.
                @SuppressWarnings("unchecked") JComboBox<String> from = (JComboBox<String>) PatchbayScreenshot.field(win[0], "getSource");
                int[] counts = new int[3]; String[] items = new String[1];
                SwingUtilities.invokeAndWait(() -> {
                    StringBuilder listed = new StringBuilder();
                    for (int i = 0; i < from.getItemCount(); i++) listed.append(from.getItemAt(i)).append('|');
                    items[0] = listed.toString();
                    from.setSelectedItem("test/mods"); counts[0] = get.getRowCount();
                    from.setSelectedItem("shaboogen-dev/Mods"); counts[1] = get.getRowCount();
                    from.setSelectedItem("All sources"); counts[2] = get.getRowCount();
                });
                check(items[0].equals("All sources|shaboogen-dev/Mods|test/mods|"), "the filter lists the sources: " + items[0]);
                check(counts[0] == 2 && counts[1] == 0 && counts[2] == 2, "the source filter filters: " + Arrays.toString(counts));
                SwingUtilities.invokeAndWait(() -> from.setSelectedItem("test/mods"));
                Thread.sleep(400);
                shot(win[0], out.resolve("get-mods-source-filter.png"));
                SwingUtilities.invokeAndWait(() -> from.setSelectedItem("All sources"));
            }

            // Remove Mod: the folder goes, the settings stay.
            for (String id : List.of("smoke-src-a", "smoke-src-b")) ModInstaller.remove(id, paths.mods);
            check(!Files.exists(paths.mods.resolve("smoke-src-a")) && !Files.exists(paths.mods.resolve("smoke-src-b")), "removed");
            check(Files.exists(keptSettings), "settings kept after Remove Mod");
        } finally {
            server.stop(0);
            for (String id : made) if (Files.isDirectory(paths.mods.resolve(id))) ModInstaller.remove(id, paths.mods);
            ModInstaller.deleteTree(paths.modData("smoke-src-b"));
            ModInstaller.deleteTree(sourcesDir);
        }
        if (!failures.isEmpty()) {
            failures.forEach(f -> System.out.println("SOURCES_SMOKE_FAIL " + f));
            System.exit(1);
        }
        System.out.println("SOURCES_SMOKE_OK");
        System.exit(0);
    }

    static Sources.Row row(List<Sources.Row> rows, String id) {
        return rows.stream().filter(r -> r.offering().id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no row for " + id + " in " + rows));
    }
    static String release(int id, String tag, boolean pre, String... assets) {
        return "{\"id\":" + id + ",\"tag_name\":\"" + tag + "\",\"name\":\"Release " + tag + "\",\"draft\":false,\"prerelease\":" + pre
            + ",\"html_url\":\"https://github.com/test/mods/releases/tag/" + tag + "\",\"body\":\"## Changes\\n\\n- Something for " + tag + "\",\"assets\":["
            + String.join(",", assets) + "]}";
    }
    static String asset(int id, String file, String name, byte[] bytes, boolean digest) throws Exception {
        String sha = digest ? "sha256:" + java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) : "";
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"size\":" + bytes.length + ",\"digest\":\"" + sha
            + "\",\"browser_download_url\":\"http://127.0.0.1:" + port + "/dl/" + file + "\"}";
    }
    static String topFolder(Path zip) throws IOException {
        try (ZipFile z = new ZipFile(zip.toFile())) { return z.entries().nextElement().getName().split("/")[0]; }
    }
    /** The mod ZIP under another ID and version; {@code needs} (at least {@code min}) and a minimum Patchbay are optional. */
    static byte[] remake(Path zip, String id, String version, String needs, String min, String loader) throws IOException {
        String top = topFolder(zip);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipFile z = new ZipFile(zip.toFile()); ZipOutputStream o = new ZipOutputStream(bytes)) {
            for (ZipEntry e : Collections.list(z.entries())) {
                String name = id + e.getName().substring(top.length());
                o.putNextEntry(new ZipEntry(name));
                if (!e.isDirectory()) {
                    byte[] data = z.getInputStream(e).readAllBytes();
                    if (e.getName().equals(top + "/mod.json")) {
                        Map<String, Object> m = SimpleJson.object(SimpleJson.parse(new String(data, StandardCharsets.UTF_8)));
                        Map<String, Object> mod = new LinkedHashMap<>(SimpleJson.object(m.get("mod")));
                        mod.put("id", id); mod.put("version", version); mod.put("name", "Smoke: " + id);
                        m = new LinkedHashMap<>(m); m.put("mod", mod);
                        List<Object> req = new ArrayList<>();
                        if (needs != null) req.add(Map.of("id", needs, "min_version", min));
                        if (!req.isEmpty()) m.put("requires", req); else m.remove("requires");
                        if (loader != null) m.put("loader", Map.of("min_version", loader));
                        data = SimpleJson.write(m).getBytes(StandardCharsets.UTF_8);
                    }
                    o.write(data);
                }
                o.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    /** Two mods in one ZIP (two top folders): not a single mod, so left out. */
    static byte[] allMods(byte[]... mods) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream o = new ZipOutputStream(bytes)) {
            for (byte[] m : mods) try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(m))) {
                for (ZipEntry e; (e = in.getNextEntry()) != null; ) { o.putNextEntry(new ZipEntry(e.getName())); o.write(in.readAllBytes()); o.closeEntry(); }
            }
        }
        return bytes.toByteArray();
    }
    static void shot(PatchbayWindow w, Path file) throws Exception {
        JFrame f = PatchbayScreenshot.frame(w);
        java.awt.image.BufferedImage[] img = new java.awt.image.BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            f.validate();
            java.awt.Container c = f.getContentPane();
            img[0] = new java.awt.image.BufferedImage(c.getWidth(), c.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = img[0].createGraphics();
            c.paint(g);
            g.dispose();
        });
        ImageIO.write(img[0], "png", file.toFile());
    }
}
