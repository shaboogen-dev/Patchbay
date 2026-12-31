package patchbay.loader;

import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.*;

/**
 * Devices (device files from sources and links), without GitHub or Bitwig: a stand-in for GitHub on 127.0.0.1
 * (jdk.httpserver), in a folder of its own that it deletes after.
 *
 * 1. The header reader: a device file's meta block; not a device file; a file with no readable block; real files
 *    (optional: a folder of Bitwig's own device files, read only).
 * 2. A source's release: a loose device file, a ZIP of device files (read in parts, never downloaded whole), a mod's
 *    ZIP (left out) and the optional patchbay-devices.json (requires: Needs).
 * 3. Install (digest checked), Installed; the same tag with a changed file is an update; semantic versions compare.
 * 4. Device Folders order: the first copy of a device is used, later ones are "not used"; the user's own copy makes
 *    the source's row "Non-Patchbay Install".
 * 5. Remove: the file, its record and its emptied folder go.
 * 6. Install from Link: a device file, a GitHub file page's address, a ZIP of devices; a mod's ZIP and other files are
 *    refused; the same device from a new link replaces the old one. Install from File: a device file on this computer.
 * 7. A server that sends whole files only: the ZIP is read after downloading it.
 *
 *   javac -cp patchbay.jar -d tests-classes loader/tests/DevicesSmoke.java
 *   java -cp "patchbay.jar;tests-classes" patchbay.loader.DevicesSmoke [a folder of real device files]
 * Prints DEVICES_SMOKE_OK.
 */
public class DevicesSmoke {
    static final List<String> failures = new ArrayList<>();
    static void check(boolean ok, String what) { if (!ok) failures.add(what); }

    static final Map<String, byte[]> files = new HashMap<>();
    static final AtomicInteger rangeReads = new AtomicInteger();
    static final Map<String, AtomicInteger> fullGets = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile boolean noRanges;
    static volatile String releases = "[]";
    static int port;

    public static void main(String[] a) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            byte[] body; int status = 200;
            if (path.equals("/repos/test/devices/releases")) body = releases.getBytes(StandardCharsets.UTF_8);
            else if (path.endsWith("/releases")) body = "[]".getBytes();
            else if (path.startsWith("/dl/") && files.containsKey(path.substring(4))) {
                byte[] f = files.get(path.substring(4));
                String range = ex.getRequestHeaders().getFirst("Range");
                java.util.regex.Matcher m = range == null ? null : java.util.regex.Pattern.compile("bytes=(\\d+)-(\\d+)").matcher(range);
                if (m != null && m.matches() && !noRanges) {
                    int from = Integer.parseInt(m.group(1)), to = Math.min(f.length - 1, Integer.parseInt(m.group(2)));
                    rangeReads.incrementAndGet();
                    status = 206; body = Arrays.copyOfRange(f, from, to + 1);
                    ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + to + "/" + f.length);
                } else { fullGets.computeIfAbsent(path.substring(4), k -> new AtomicInteger()).incrementAndGet(); body = f; }
            } else { status = 404; body = "{}".getBytes(); }
            ex.sendResponseHeaders(status, body == null ? -1 : body.length);
            if (body != null) try (OutputStream o = ex.getResponseBody()) { o.write(body); }
            ex.close();
        });
        server.start();
        System.setProperty("patchbay.github.api", "http://127.0.0.1:" + port);
        Path root = Files.createTempDirectory("devices-smoke");
        try {
            run(root, a.length > 0 ? Path.of(a[0]) : null);
        } finally {
            server.stop(0);
            ModInstaller.deleteTree(root);
        }
        if (!failures.isEmpty()) { failures.forEach(f -> System.out.println("FAIL " + f)); System.exit(1); }
        System.out.println("DEVICES_SMOKE_OK");
        System.exit(0);
    }

    static void run(Path root, Path real) throws Exception {
        scratch(root);
        BmlPaths paths = new BmlPaths(root, null);

        // ---- 1. the header reader ----
        String uA = "0123456789abcdef0123456789abcdef", uB = "fedcba9876543210fedcba9876543210";
        byte[] alpha = device("Alpha", "Delays", uA, "A delay", "6.1.7");
        Devices.Meta m = Devices.read(Arrays.copyOf(alpha, Devices.HEAD), "Alpha.bwdevice");
        check(m != null && m.name().equals("Alpha") && m.kind().equals("Device") && m.category().equals("Delays") && uA.equals(m.uuid())
            && m.description().equals("A delay") && m.creator().equals("Tester") && m.revision() == 164824 && m.bitwig().equals("6.1.7"), "header: " + m);
        check(Devices.read(alpha, "Alpha.txt") == null, "no device extension");
        check(Devices.read("PK\3\4 not a device".getBytes(), "X.bwdevice") == null, "not BtWg");
        byte[] sealed = ("BtWg" + "0".repeat(36) + "\0\0\0\0encrypted").getBytes(StandardCharsets.US_ASCII);
        Devices.Meta s = Devices.read(sealed, "Spectral Multiply.bwmodule");
        check(s != null && s.name().equals("Spectral Multiply") && s.kind().equals("Module") && s.uuid() == null, "no readable block: " + s);
        String uG = "aaaabbbbccccddddeeeeffff00001111";
        byte[] withId = device("Gamma", "", null, "", "6.1.10", "module:" + uG.substring(0, 8) + "-" + uG.substring(8, 12) + "-" + uG.substring(12, 16) + "-" + uG.substring(16, 20) + "-" + uG.substring(20));
        Devices.Meta g = Devices.read(withId, "Gamma.bwmodule");
        check(g != null && uG.equals(g.uuid()), "device_id read as a UUID: " + g);
        if (real != null && Files.isDirectory(real)) {
            int read = 0, named = 0;
            try (var list = Files.list(real)) {
                for (Path f : list.filter(p -> Devices.kindOf(p.getFileName().toString()) != null).limit(40).toList()) {
                    Devices.Meta r = Devices.read(f);
                    if (r != null) { read++; if (r.uuid() != null && !r.name().isEmpty()) named++; }
                }
            }
            // Bitwig's own library files are encrypted (named after the file); files saved by users have the block.
            System.out.println("real files: " + read + " read, " + named + " with a name and UUID");
            check(read > 0, "real files read: " + read);
        }

        // ---- 2. a source's release ----
        check("https://raw.githubusercontent.com/o/r/main/dir/A%20B.bwdevice".equals(GitHub.fileLink("https://github.com/o/r/blob/main/dir/A%20B.bwdevice")), "file page to raw");
        check("https://example.com/x.bwdevice".equals(GitHub.fileLink("https://example.com/x.bwdevice")), "other links unchanged");
        byte[] beta = device("Beta", "Modulation", uB, "", "6.1.7");
        // Bigger than one head read, so a whole download would show.
        byte[] padded = Arrays.copyOf(beta, 300_000);
        byte[] pack = zip(Map.of("pack/Beta.bwmodule", padded, "pack/readme.txt", "hi".getBytes()));
        byte[] mod = zip(Map.of("a-mod/mod.json", "{}".getBytes(), "a-mod/Extra.bwdevice", alpha));
        String manifest = "{\"Beta.bwmodule\":{\"requires\":[{\"id\":\"needed-mod\",\"min_version\":\"2.0.0\"}],\"description\":\"From the manifest\"}}";
        files.putAll(Map.of("alpha", alpha, "pack", pack, "mod", mod, "manifest", manifest.getBytes()));
        releases = "[" + release(1, "downloads", asset(11, "alpha", "Alpha.bwdevice", alpha), asset(12, "pack", "pack.zip", pack),
            asset(13, "mod", "a-mod.zip", mod), asset(14, "manifest", Devices.MANIFEST, manifest.getBytes())) + "]";
        Sources sources = new Sources(paths);
        sources.load();
        sources.add("test/devices");
        Set<String> online = new TreeSet<>(Set.of("test/devices"));
        sources.refresh(sources.sources(), online, x -> { });
        Devices devices = new Devices(paths, sources);
        devices.load();
        Devices.Catalog c = devices.refresh(sources.sources(), online);
        List<String> names = c.offerings().stream().map(o -> o.meta().name()).sorted().toList();
        check(names.equals(List.of("Alpha", "Beta")), "offerings: " + names);
        check(c.counts().getOrDefault("test/devices", 0) == 2, "counts: " + c.counts());
        check(fullGets.getOrDefault("pack", new AtomicInteger()).get() == 0, "the ZIP is read in parts");
        Devices.Offering oBeta = c.offerings().stream().filter(o -> o.meta().name().equals("Beta")).findFirst().orElseThrow();
        check(oBeta.path().equals("pack/Beta.bwmodule") && oBeta.description().equals("From the manifest"), "Beta from the ZIP: " + oBeta.path());
        // Read once: offline (the cache only) gives the same.
        int before = rangeReads.get();
        Devices.Catalog again = devices.refresh(sources.sources(), Set.of());
        check(again.offerings().size() == 2 && rangeReads.get() == before, "kept: " + again.offerings().size());

        // ---- 3. install, installed, an update ----
        Path user = Files.createDirectories(root.resolve("user devices"));
        Path srcFolder = devices.folderFor("test/devices", "Device");
        PackageInventory.Snapshot none = new PackageInventory.Snapshot(List.of(), List.of());
        List<Devices.Row> rows = Devices.rows(c, devices.scan(List.of(user, srcFolder)), none, "6.1.10", true);
        check(kind(rows, "Alpha") == Devices.Kind.INSTALL, "Alpha installable: " + rows);
        check(kind(rows, "Beta") == Devices.Kind.NEEDS, "Beta needs a mod: " + rows);
        check(Devices.rows(c, List.of(), none, "6.1.10", false).stream().allMatch(r -> r.kind() == Devices.Kind.NEEDS), "Nitro Devices needed");
        Devices.Offering oAlpha = c.offerings().stream().filter(o -> o.meta().name().equals("Alpha")).findFirst().orElseThrow();
        Path installed = devices.install(oAlpha, new HashMap<>(), null, x -> { }).file();
        check(installed.equals(srcFolder.resolve("Alpha.bwdevice")) && Arrays.equals(Files.readAllBytes(installed), alpha), "installed: " + installed);
        Devices.Record rec = devices.record(installed);
        check(rec != null && rec.repo().equals("test/devices") && rec.version().equals("downloads") && !rec.assetDigest().isEmpty(), "record: " + rec);
        Devices fresh = new Devices(paths, sources);fresh.load();
        check(fresh.records().size() == 1, "records saved");
        rows = Devices.rows(c, devices.scan(List.of(user, srcFolder)), none, "6.1.10", true);
        check(kind(rows, "Alpha") == Devices.Kind.INSTALLED, "Alpha installed: " + rows);
        byte[] alpha2 = device("Alpha", "Delays", uA, "A better delay", "6.1.7");
        files.put("alpha2", alpha2);
        releases = "[" + release(1, "downloads", asset(21, "alpha2", "Alpha.bwdevice", alpha2), asset(12, "pack", "pack.zip", pack)) + "]";
        sources.refresh(sources.sources(), online, x -> { });
        c = devices.refresh(sources.sources(), online);
        rows = Devices.rows(c, devices.scan(List.of(user, srcFolder)), none, "6.1.10", true);
        check(kind(rows, "Alpha") == Devices.Kind.UPDATE, "changed file is an update: " + rows);
        Devices.Offering a2 = c.offerings().stream().filter(o -> o.meta().name().equals("Alpha")).findFirst().orElseThrow();
        devices.install(a2, new HashMap<>(), null, x -> { });
        check(Arrays.equals(Files.readAllBytes(installed), alpha2), "updated in place");
        rows = Devices.rows(c, devices.scan(List.of(user, srcFolder)), none, "6.1.10", true);
        check(kind(rows, "Alpha") == Devices.Kind.INSTALLED, "after the update: " + rows);
        Devices.Record r1 = new Devices.Record(root.resolve("a/b/x.bwdevice"), "o/r", "", "1.0.0", "", 1, "", "k");
        check(Devices.newer(offering(a2, "v1.1.0"), r1) && !Devices.newer(offering(a2, "1.0.0"), r1), "versions compare");
        check(Devices.rows(c, List.of(), none, "5.3.13", true).stream().filter(r -> r.offering().meta().name().equals("Alpha")).findFirst().orElseThrow().kind() == Devices.Kind.NEEDS,
            "a file from a later Bitwig needs it");

        // ---- 4. Device Folders order ----
        Files.write(user.resolve("My Alpha.bwdevice"), alpha);
        List<Devices.Found> found = devices.scan(List.of(user, srcFolder));
        Devices.Found mine = found.stream().filter(f -> f.file().getFileName().toString().equals("My Alpha.bwdevice")).findFirst().orElseThrow();
        Devices.Found theirs = found.stream().filter(f -> f.file().equals(installed)).findFirst().orElseThrow();
        check(mine.skipped() == null && theirs.skipped() != null && theirs.record() != null, "first copy used: " + theirs.skipped());
        check(devices.scan(List.of(srcFolder, user)).stream().filter(f -> f.skipped() != null).allMatch(f -> f.record() == null), "order decides");
        Files.write(user.resolve("Beta.bwmodule"), beta);
        rows = Devices.rows(c, devices.scan(List.of(user, srcFolder)), none, "6.1.10", true);
        check(kind(rows, "Beta") == Devices.Kind.YOURS, "Beta a Non-Patchbay Install: " + rows);
        Files.write(user.resolve("Beta.bwmodule"), device("Other", "", "11112222333344445555666677778888", "", "6.1.7"));
        found = devices.scan(List.of(user, srcFolder));
        check(found.stream().anyMatch(f -> f.skipped() == null && f.meta().name().equals("Other")), "a different device of the same name is first");

        // ---- 5. remove ----
        devices.remove(devices.record(installed));
        check(!Files.exists(installed) && devices.records().isEmpty() && !Files.exists(srcFolder), "removed with its folder");

        // ---- 6. install from a link ----
        files.put("Link One.bwdevice", alpha);
        Devices.LinkResult l = devices.installLink("http://127.0.0.1:" + port + "/dl/Link%20One.bwdevice");
        check(l.installed().equals(List.of("Alpha")) && Files.isRegularFile(devices.folderFor(Devices.LINK, "Device").resolve("Link One.bwdevice")), "link: " + l);
        files.put("Link Two.bwdevice", alpha2);
        devices.installLink("http://127.0.0.1:" + port + "/dl/Link%20Two.bwdevice");
        check(!Files.exists(devices.folderFor(Devices.LINK, "Device").resolve("Link One.bwdevice")) && devices.records().size() == 1, "the same device from a new link replaces it");
        check(devices.records().values().iterator().next().link() && devices.records().values().iterator().next().url().contains("Link%20Two"), "link recorded");
        files.put("devs.zip", zip(Map.of("x/Beta.bwmodule", beta, "x/Gamma.bwmodule", withId)));
        l = devices.installLink("http://127.0.0.1:" + port + "/dl/devs.zip");
        check(new HashSet<>(l.installed()).equals(Set.of("Beta", "Gamma")), "ZIP link: " + l.installed());
        files.put("mod.zip", mod);
        refused(devices, "mod.zip", "mod");
        files.put("notes.txt", "hello".getBytes());
        refused(devices, "notes.txt", "isn't a device");
        files.put("fake.bwdevice", "BtWgzzzz".getBytes());
        refused(devices, "fake.bwdevice", "isn't a");
        files.put("bad.zip", zip(Map.of("x/Fake.bwdevice", "BtWg not hex at all, nothing here at all at all".getBytes())));
        refused(devices, "bad.zip", "isn't a Bitwig device file");
        check(devices.records().size() == 3, "refusals change nothing: " + devices.records().size());
        Path local = Files.createDirectories(root.resolve("chosen")).resolve("Delta.bwdevice");
        Files.write(local, device("Delta", "", "99998888777766665555444433332222", "", "6.1.7"));
        l = devices.installFile(local);
        check(l.installed().equals(List.of("Delta")) && Files.isRegularFile(devices.folderFor(Devices.FILE, "Device").resolve("Delta.bwdevice")) && Files.isRegularFile(local), "a file: " + l);
        check(devices.records().values().stream().anyMatch(r -> r.fromFile() && r.link() && r.from().equals("Installed from a file")), "file recorded, no updates");
        devices.remove(devices.records().values().stream().filter(Devices.Record::fromFile).findFirst().orElseThrow());

        // ---- 7. a server without parts ----
        noRanges = true;
        ModInstaller.deleteTree(devices.cache);
        c = devices.refresh(sources.sources(), online);
        check(c.offerings().size() == 2, "whole files: " + c.offerings().size());
        check(!Files.exists(devices.cache.resolve("12.zip")), "the downloaded ZIP isn't kept");
        noRanges = false;
    }

    /** An install that keeps its settings in its own config folder, with a mod declaring Device Folders as Nitro Devices does. */
    static void scratch(Path root) throws IOException {
        Files.createDirectories(root.resolve("config"));
        Files.writeString(root.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER), "");
        Files.writeString(Files.createDirectories(root.resolve("mods/nitro")).resolve("mod.json"), "{\"mod\":{\"id\":\"nitro\",\"name\":\"Nitro\",\"version\":\"1.0.0\"},"
            + "\"bml_tools\":{\"device-folders\":{\"resource\":\"config\",\"key\":\"folders\",\"paths\":\"portable\"}},"
            + "\"resources\":{\"config\":{\"kind\":\"file\",\"path\":\"config.json\",\"persistence\":\"created\"}}}");
    }
    static void refused(Devices d, String file, String says) {
        try { d.installLink("http://127.0.0.1:" + port + "/dl/" + file); failures.add(file + " accepted"); }
        catch (IOException expected) { check(expected.getMessage().contains(says), file + ": " + expected.getMessage()); }
    }
    static Devices.Kind kind(List<Devices.Row> rows, String name) {
        return rows.stream().filter(r -> r.offering().meta().name().equals(name)).map(Devices.Row::kind).findFirst().orElse(null);
    }
    static Devices.Offering offering(Devices.Offering o, String tag) {
        return new Devices.Offering(o.repo(), o.asset(), o.assetName(), o.path(), o.file(), tag, o.release(), o.releaseUrl(), o.prerelease(), o.notes(),
            o.url(), o.size(), o.digest(), o.meta(), o.extra());
    }

    /** A device file's start as Bitwig writes it: BtWg, 36 hex characters, then a meta block (keys in order). */
    static byte[] device(String name, String category, String uuid, String description, String bitwig) throws IOException { return device(name, category, uuid, description, bitwig, null); }
    static byte[] device(String name, String category, String uuid, String description, String bitwig, String id) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        o.write(("BtWg" + "00010000000000a1" + "0".repeat(20)).getBytes(StandardCharsets.US_ASCII));
        o.write(new byte[]{0, 0, 0, 4});
        o.write("meta".getBytes(StandardCharsets.US_ASCII));
        TreeMap<String, Object> m = new TreeMap<>();
        m.put("application_version_name", bitwig);
        m.put("creator", "Tester");
        m.put("device_category", category);
        m.put("device_description", description);
        if (id != null) m.put("device_id", id);
        m.put("device_name", name);
        if (uuid != null) m.put("device_uuid", uuid);
        m.put("has_audio_input", Boolean.TRUE);
        m.put("revision_no", 164824);
        m.put("tags", List.of("one", "two"));
        for (var e : m.entrySet()) {
            byte[] k = e.getKey().getBytes(StandardCharsets.US_ASCII);
            o.writeInt(1); o.writeInt(k.length); o.write(k);
            Object v = e.getValue();
            if (v instanceof String s) { byte[] t = s.getBytes(StandardCharsets.UTF_8); o.write(8); o.writeInt(t.length); o.write(t); }
            else if (v instanceof Boolean x) { o.write(5); o.write(x ? 1 : 0); }
            else if (v instanceof Integer x) { o.write(3); o.writeInt(x); }
            else if (v instanceof List<?> l) { o.write(0x19); o.writeInt(l.size()); for (Object x : l) { byte[] t = ((String) x).getBytes(StandardCharsets.UTF_8); o.writeInt(t.length); o.write(t); } }
        }
        o.writeInt(0);
        o.write(new byte[200]);
        return b.toByteArray();
    }
    static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (var e : new TreeMap<>(entries).entrySet()) { z.putNextEntry(new ZipEntry(e.getKey())); z.write(e.getValue()); z.closeEntry(); }
        }
        return b.toByteArray();
    }
    static String release(int id, String tag, String... assets) {
        return "{\"id\":" + id + ",\"tag_name\":\"" + tag + "\",\"name\":\"Release " + tag + "\",\"draft\":false,\"prerelease\":false"
            + ",\"html_url\":\"https://github.com/test/devices/releases/tag/" + tag + "\",\"body\":\"Notes\",\"assets\":[" + String.join(",", assets) + "]}";
    }
    static String asset(int id, String file, String name, byte[] bytes) throws Exception {
        String sha = "sha256:" + HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"size\":" + bytes.length + ",\"digest\":\"" + sha
            + "\",\"browser_download_url\":\"http://127.0.0.1:" + port + "/dl/" + file + "\"}";
    }
}
