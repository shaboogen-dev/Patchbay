package patchbay.loader;

import com.sun.net.httpserver.HttpServer;

import javax.swing.*;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Patchbay's own releases without GitHub: a stand-in for GitHub's API on 127.0.0.1 serves a Patchbay
 * repository with a newer release, a pre-release and the permanent maps release. Checks which release is
 * "newer" and the sidebar's version and Update available line, then the Maps page's states: (b) the installed
 * Bitwig needs its map and Get Map is offered (a download not matching GitHub's checksum is refused), (c) no
 * map published, (a) supported after Get Map; then Debug Mode's list of the release's maps (another version's
 * map imported from it) and, back in normal mode, that map under Other maps installed with Remove. Takes the
 * installed Bitwig's real map ZIP and one other version's; the install's own copy of its map is moved aside
 * for the run and put back after, and the other map is removed. Prints MAPS_RELEASE_SMOKE_OK:
 *   java -cp "patchbay.jar;tests-classes" patchbay.loader.MapsReleaseSmoke <test install> <map ZIP for the installed Bitwig> <another version's map ZIP> [png folder]
 */
public final class MapsReleaseSmoke {
    /** A map ZIP's Bitwig version and pack version, from its release name (patchbay-map-windows-6.1.10-2.0.0-dev.15.zip)
     *  or the older one (...-6.1.10-map...-v2.0.0-dev.12.zip). */
    static String[] mapName(Path zip) {
        String n = zip.getFileName().toString();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^patchbay-map-[a-z]+-(\\d+(?:\\.\\d+)*)-(.+)\\.zip$").matcher(n);
        if (m.matches()) return new String[]{m.group(1), m.group(2)};
        return new String[]{n.replaceAll("^\\D*-(\\d+(?:\\.\\d+)*)-map.*$", "$1"), n.replaceAll("^.*-v(.+)\\.zip$", "$1")};
    }
    static final List<String> failures = new ArrayList<>();
    static final Map<String, byte[]> files = new ConcurrentHashMap<>();
    static void check(boolean ok, String what) { System.out.println((ok ? "ok  " : "FAIL ") + what); if (!ok) failures.add(what); }

    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]), mapZip = Path.of(a[1]), otherZip = Path.of(a[2]);
        Path out = a.length > 3 ? Path.of(a[3]) : null;
        String otherVersion = mapName(otherZip)[0];
        if (!Files.exists(root.resolve("config/portable"))) throw new IllegalStateException("not a test install: " + root);
        BmlPaths paths = new BmlPaths(root);
        String platform = UnsupportedBitwig.platform();

        // ---- 1. which release is newer ----
        String rel = "[" + release("99.0.0", true, "") + "," + release("9.0.0", false, "") + "," + release("0.36.0-dev.17", false, "") + "]";
        PatchbayReleases.Info info = PatchbayReleases.parse(rel, 1);
        check("9.0.0".equals(info.latest()), "the newest release, pre-releases left out: " + info.latest());
        check("9.0.0".equals(PatchbayReleases.update(info, JavaPreparer.LOADER_VERSION)), "a newer release is an update");
        PatchbayReleases.Info old = PatchbayReleases.parse("[" + release("0.36.0-dev.17", false, "") + "]", 1);
        check(PatchbayReleases.update(old, JavaPreparer.LOADER_VERSION) == null, "an older release isn't");

        // ---- 2. the stand-in: a newer Patchbay and the maps release ----
        String version = mapName(mapZip)[0];
        String packVersion = mapName(mapZip)[1];
        Path packDir = null;
        for (MapPacks.Pack p : MapPacks.packs(root.resolve("maps"))) if (p.targetKey().equals(platform + "-" + version)) packDir = p.directory();
        if (packDir == null) throw new IllegalStateException("the install has no map for " + platform + "-" + version);
        byte[] good = Files.readAllBytes(mapZip), other = Files.readAllBytes(otherZip);
        files.put("good.zip", good); files.put("other.zip", other);
        files.put("bad.zip", "not the file GitHub describes".getBytes(StandardCharsets.UTF_8));
        String goodName = "patchbay-map-" + platform + "-" + version + "-" + packVersion + ".zip";
        String otherName = "patchbay-map-" + platform + "-" + otherVersion + "-" + packVersion + ".zip";
        String badName = "patchbay-map-" + platform + "-6.0.1-9.9.9.zip";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        String base = "http://127.0.0.1:" + port;
        String assets = asset(otherName, base + "/dl/other.zip", other.length, sha(other)) + ","
            + asset(badName, base + "/dl/bad.zip", 29, "0".repeat(64)) + ","
            + asset("patchbay-map-linux-" + version + "-" + packVersion + ".zip", base + "/dl/none", 70_000_000, "0".repeat(64)) + ","
            + asset("maps-SHA256SUMS-" + version + ".txt", base + "/dl/none", 10, "");
        String withMine = body("[" + asset(goodName, base + "/dl/good.zip", good.length, sha(good)) + "," + assets + "]");
        String without = body("[" + assets + "]");
        String[] serving = {withMine};
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            byte[] body; int status = 200;
            if (path.equals("/repos/test/patchbay/releases")) body = serving[0].getBytes(StandardCharsets.UTF_8);
            else if (path.endsWith("/releases")) body = "[]".getBytes();
            else if (path.startsWith("/dl/") && files.containsKey(path.substring(4))) body = files.get(path.substring(4));
            else { status = 404; body = "{}".getBytes(); }
            ex.sendResponseHeaders(status, body.length);
            try (OutputStream o = ex.getResponseBody()) { o.write(body); }
            ex.close();
        });
        server.start();
        System.setProperty("patchbay.github.api", base);
        System.setProperty("patchbay.repo", "test/patchbay");

        Path aside = root.resolve("maps-aside-" + packDir.getFileName());
        Path sourcesDir = paths.configDir.resolve("sources");
        java.util.Set<Path> before = new java.util.HashSet<>();
        try (var l = Files.list(root.resolve("maps"))) { l.forEach(before::add); }
        before.remove(packDir);
        Files.move(packDir, aside, StandardCopyOption.ATOMIC_MOVE);
        if (out != null) Files.createDirectories(out);
        try {
            // ---- 3. (b): the installed Bitwig needs its map, and the release has it ----
            PatchbayWindow[] win = new PatchbayWindow[1];
            SwingUtilities.invokeAndWait(() -> { try {
                BmlService ws = new BmlService(paths);
                Skins.applyChosen(ws);
                PatchbayStyle.install();
                win[0] = new PatchbayWindow(ws);
                win[0].show();
                PatchbayScreenshot.frame(win[0]).setSize(1250, 835);
                PatchbayScreenshot.activate(win[0], "MAPS");
            } catch (Exception e) { throw new RuntimeException(e); } });
            PatchbayWindow w = win[0];
            for (int i = 0; i < 600 && ((PatchbayReleases.Info) PatchbayScreenshot.field(w, "releaseInfo")).checked() <= 0; i++) Thread.sleep(100); // reading the mods comes first
            waitFor(w, "releasesChecking");
            Thread.sleep(800);
            JLabel update = (JLabel) PatchbayScreenshot.field(w, "updateLabel");
            JLabel versionLabel = (JLabel) PatchbayScreenshot.field(w, "versionLabel");
            check(versionLabel.getText().equals("Version " + JavaPreparer.LOADER_VERSION), "the version under the logo: " + versionLabel.getText());
            check(update.isVisible() && update.getText().equals("Update available") && String.valueOf(update.getToolTipText()).contains("9.0.0"), "the update line: " + update.isVisible() + " " + update.getText());
            check(card(w).contains("Bitwig Studio " + version + " needs its map"), "(b) the card: " + card(w));
            check(buttons(w).stream().anyMatch(t -> t.startsWith("Get Map (")), "(b) Get Map is offered: " + buttons(w));
            check(!((java.awt.Component) PatchbayScreenshot.field(w, "mapsList")).isVisible() || listHidden(w), "(b) no list of other versions");
            check(FAULT_DOT(w), "(b) the sidebar's Maps item has a dot");
            shot(w, out, "maps-b-needs-map.png");

            // A download that doesn't match GitHub's checksum is refused and installs nothing.
            PatchbayReleases.Info got = (PatchbayReleases.Info) PatchbayScreenshot.field(w, "releaseInfo");
            importFrom(w, got.map(platform + "-6.0.1"));
            String status = ((JLabel) PatchbayScreenshot.field(w, "status")).getText();
            check(status.contains("checksum"), "a mismatched download is refused: " + status);
            check(!Files.exists(root.resolve("maps/" + platform + "-6.0.1-map1")), "and nothing is installed");

            // ---- 4. (c): no map published for it ----
            serving[0] = without;
            checkNow(w);
            check(card(w).contains("Bitwig Studio " + version + " isn't supported yet"), "(c) the card: " + card(w));
            check(buttons(w).contains("Open Maps Release"), "(c) a link to the maps release: " + buttons(w));
            shot(w, out, "maps-c-not-supported.png");

            // ---- 5. (a): Get Map installs it ----
            serving[0] = withMine;
            checkNow(w);
            got = (PatchbayReleases.Info) PatchbayScreenshot.field(w, "releaseInfo");
            importFrom(w, got.map(platform + "-" + version));
            Thread.sleep(2500);
            status = ((JLabel) PatchbayScreenshot.field(w, "status")).getText();
            check(Files.isDirectory(packDir), "Get Map installs the map: " + status);
            check(!Files.exists(sourcesDir.resolve("maps").resolve(goodName)), "the download isn't kept");
            ModsState st = (ModsState) PatchbayScreenshot.field(w, "st");
            check(st.maps.inUse() != null, "the installed Bitwig is supported again");
            check(card(w).contains("is supported") && card(w).contains(AppText.MAP_PROVIDES), "(a) the card: " + card(w));
            check(!FAULT_DOT(w), "(a) no dot when the map is there and current");
            shot(w, out, "maps-a-supported.png");

            // ---- 6. Debug Mode: every map on the release, with Import ----
            debug(w, true);
            JTable table = (JTable) PatchbayScreenshot.field(w, "mapsTable");
            int[] n = new int[1]; String[] listed = new String[1];
            SwingUtilities.invokeAndWait(() -> { n[0] = table.getRowCount(); StringBuilder s = new StringBuilder();
                for (int i = 0; i < n[0]; i++) s.append(table.getValueAt(i, 0)).append('|'); listed[0] = s.toString(); });
            check(n[0] >= 3 && listShown(w), "Debug Mode lists the release's maps: " + n[0]);
            check(!listed[0].contains("targetKey=linux-") && !listed[0].contains("targetKey=macos-") || platform.equals("linux") || platform.equals("macos"),
                "Debug Mode lists only this platform's maps from the release");
            importFrom(w, got.map(platform + "-" + otherVersion));
            Thread.sleep(2500);
            shot(w, out, "maps-debug.png");
            debug(w, false);
            Thread.sleep(500);
            check(listHidden(w), "Debug Mode off hides the list straight away");
            check(buttons(w).contains("Remove"), "another version's installed map is listed, with Remove: " + buttons(w));
            shot(w, out, "maps-a-other-map.png");
        } finally {
            server.stop(0);
            if (Files.isDirectory(packDir)) ModInstaller.deleteTree(aside);
            else Files.move(aside, packDir, StandardCopyOption.ATOMIC_MOVE);
            try (var l = Files.list(root.resolve("maps"))) { for (Path p : l.toList()) if (!before.contains(p) && !p.equals(packDir)) ModInstaller.deleteTree(p); }
            ModInstaller.deleteTree(sourcesDir);
        }
        if (!failures.isEmpty()) { failures.forEach(f -> System.out.println("MAPS_RELEASE_SMOKE_FAIL " + f)); System.exit(1); }
        System.out.println("MAPS_RELEASE_SMOKE_OK");
        System.exit(0);
    }

    static String sha(byte[] b) throws Exception { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b)); }
    static String body(String mapAssets) {
        return "[{\"tag_name\":\"maps\",\"draft\":false,\"prerelease\":false,\"html_url\":\"x\",\"assets\":" + mapAssets + "},"
            + release("99.0.0", true, "") + "," + release("9.0.0", false, "") + "]";
    }
    static void shot(PatchbayWindow w, Path out, String name) throws Exception { if (out != null) { Thread.sleep(400); SourcesSmoke.shot(w, out.resolve(name)); } }
    /** What the Maps page says: Debug Mode's card, or (outside it) the status page's headline and line. */
    static String card(PatchbayWindow w) throws Exception {
        StringBuilder s = new StringBuilder();
        text((java.awt.Container) PatchbayScreenshot.field(w, "mapsStatus"), s);
        JComponent page = (JComponent) PatchbayScreenshot.field(w, "mapsPage");
        String[] said = new String[2];
        SwingUtilities.invokeAndWait(() -> { said[0] = page.getAccessibleContext().getAccessibleName(); said[1] = page.getAccessibleContext().getAccessibleDescription(); });
        if (page.isShowing()) s.append(said[0]).append(" | ").append(said[1]).append(" | ");
        return s.toString().replaceAll("\\s+", " ");
    }
    static void text(java.awt.Container c, StringBuilder s) {
        for (java.awt.Component x : c.getComponents()) {
            if (x instanceof JLabel l) s.append(l.getText()).append(" | ");
            else if (x instanceof JTextArea t) s.append(t.getText()).append(" | ");
            if (x instanceof java.awt.Container k) text(k, s);
        }
    }
    static List<String> buttons(PatchbayWindow w) throws Exception {
        List<String> out = new ArrayList<>();
        collect(w, (JComponent) PatchbayScreenshot.field(w, "mapsStatus"), out);
        collect(w, (JComponent) PatchbayScreenshot.field(w, "mapsBar"), out);
        collect(w, (JComponent) PatchbayScreenshot.field(w, "mapsPage"), out);
        collect(w, (JComponent) PatchbayScreenshot.field(w, "mapsOthers"), out);
        return out;
    }
    static boolean listShown(PatchbayWindow w) throws Exception {
        JTable t = (JTable) PatchbayScreenshot.field(w, "mapsTable");
        boolean[] v = new boolean[1]; SwingUtilities.invokeAndWait(() -> v[0] = t.isShowing()); return v[0];
    }
    static boolean listHidden(PatchbayWindow w) throws Exception { return !listShown(w); }
    @SuppressWarnings("unchecked")
    static boolean FAULT_DOT(PatchbayWindow w) throws Exception {
        Object item = ((Map<Object, Object>) PatchbayScreenshot.field(w, "nav")).entrySet().stream()
            .filter(e -> e.getKey().toString().equals("MAPS")).findFirst().orElseThrow().getValue();
        return PatchbayScreenshot.field(item, "dot") != null;
    }
    static void checkNow(PatchbayWindow w) throws Exception {
        SwingUtilities.invokeAndWait(() -> { try { ((JButton) PatchbayScreenshot.field(w, "getMap")).doClick(); } catch (Exception e) { throw new RuntimeException(e); } });
        waitFor(w, "releasesChecking");
        Thread.sleep(500);
    }
    static void debug(PatchbayWindow w, boolean on) throws Exception {
        SwingUtilities.invokeAndWait(() -> { try {
            JCheckBox d = (JCheckBox) PatchbayScreenshot.field(w, "debugMode");
            d.setVisible(true);
            if (d.isSelected() != on) d.doClick();
        } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(500);
    }
    static void importFrom(PatchbayWindow w, PatchbayReleases.MapAsset m) throws Exception {
        if (m == null) throw new IllegalStateException("no such map on the stand-in");
        SwingUtilities.invokeAndWait(() -> { try {
            java.lang.reflect.Method i = PatchbayWindow.class.getDeclaredMethod("importFromGitHub", PatchbayReleases.MapAsset.class);
            i.setAccessible(true); i.invoke(w, m);
        } catch (Exception e) { throw new RuntimeException(e); } });
        waitFor(w, "mapDownloading");
    }
    static void waitFor(PatchbayWindow w, String flag) throws Exception {
        for (int i = 0; i < 1200; i++) {
            boolean[] busy = new boolean[1];
            SwingUtilities.invokeAndWait(() -> { try { busy[0] = (boolean) PatchbayScreenshot.field(w, flag); } catch (Exception e) { throw new RuntimeException(e); } });
            if (!busy[0] && i > 2) return;
            Thread.sleep(100);
        }
        throw new IllegalStateException(flag + " never finished");
    }
    static void collect(PatchbayWindow w, java.awt.Container c, List<String> out) {
        for (java.awt.Component x : c.getComponents()) { if (x instanceof JButton b) out.add(b.getText()); else if (x instanceof java.awt.Container k) collect(w, k, out); }
    }
    static String release(String tag, boolean pre, String assets) {
        return "{\"tag_name\":\"" + tag + "\",\"draft\":false,\"prerelease\":" + pre + ",\"html_url\":\"https://github.com/test/patchbay/releases/tag/" + tag + "\",\"assets\":[" + assets + "]}";
    }
    static String asset(String name, String url, long size, String sha) {
        return "{\"name\":\"" + name + "\",\"size\":" + size + ",\"digest\":\"" + (sha.isEmpty() ? "" : "sha256:" + sha) + "\",\"browser_download_url\":\"" + url + "\"}";
    }
}
