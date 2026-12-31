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
 * Themes, font sets and icon sets (Library › Themes, Fonts, Icons), without GitHub or Bitwig: a stand-in for GitHub
 * on 127.0.0.1 (jdk.httpserver), in a folder of its own that it deletes after.
 *
 * 1. The .bte check: colours, comments and the Gradient flag only; a line that is none of these, a colour of the
 *    wrong length, no colours, text that isn't UTF-8 are refused.
 * 2. A ZIP sorted as Framework: Themes reads folders: a theme with overlays, a font set, an icon set, a loose .bte, a
 *    theme mod.json naming its files, loose font files (named after the folder above static/, its licence kept), and
 *    a mod's ZIP left out.
 * 3. A source's release (read in parts, never downloaded whole): a ZIP, a loose .bte, loose font files with a
 *    licence, and patchbay-themes.json (a description, a family for a font).
 * 4. Install: a theme folder; loose fonts sorted into Bitwig's families (fonts.properties written, licence copied);
 *    the same tag with a changed file is an update; an update of loose fonts keeps the families chosen.
 * 5. The theme folders: Framework: Themes' saved list, its order (the first of a name is used), the user's own copy
 *    of a name (the row is "Non-Patchbay Install", installing over it is refused).
 * 6. Files and links: a .bte, font files (a coverage warning), a ZIP; refused: a broken .bte, a ZIP with nothing in
 *    it, a mod's ZIP, a file that isn't a font, a font that can't be read.
 * 7. Remove.
 *
 *   javac -cp patchbay.jar -d tests-classes loader/tests/ThemesSmoke.java
 *   java -cp "patchbay.jar;tests-classes" patchbay.loader.ThemesSmoke
 * Prints THEMES_SMOKE_OK.
 */
public class ThemesSmoke {
    static final List<String> failures = new ArrayList<>();
    static void check(boolean ok, String what) { if (!ok) failures.add(what); }

    static final Map<String, byte[]> files = new HashMap<>();
    static final Map<String, AtomicInteger> fullGets = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile String releases = "[]";
    static int port;

    public static void main(String[] a) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            byte[] body; int status = 200;
            if (path.equals("/repos/test/themes/releases")) body = releases.getBytes(StandardCharsets.UTF_8);
            else if (path.endsWith("/releases")) body = "[]".getBytes();
            else if (path.startsWith("/dl/") && files.containsKey(path.substring(4))) {
                byte[] f = files.get(path.substring(4));
                String range = ex.getRequestHeaders().getFirst("Range");
                java.util.regex.Matcher m = range == null ? null : java.util.regex.Pattern.compile("bytes=(\\d+)-(\\d+)").matcher(range);
                if (m != null && m.matches()) {
                    int from = Integer.parseInt(m.group(1)), to = Math.min(f.length - 1, Integer.parseInt(m.group(2)));
                    status = 206; body = Arrays.copyOfRange(f, from, to + 1);
                    ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + to + "/" + f.length);
                } else { fullGets.computeIfAbsent(path.substring(4), k -> new AtomicInteger()).incrementAndGet(); body = f; }
            } else { status = 404; body = "{}".getBytes(); }
            ex.sendResponseHeaders(status, body.length);
            try (OutputStream o = ex.getResponseBody()) { o.write(body); }
            ex.close();
        });
        server.start();
        System.setProperty("patchbay.github.api", "http://127.0.0.1:" + port);
        Path root = Files.createTempDirectory("themes-smoke");
        try {
            run(root);
        } finally {
            server.stop(0);
            ModInstaller.deleteTree(root);
        }
        if (!failures.isEmpty()) { failures.forEach(f -> System.out.println("FAIL " + f)); System.exit(1); }
        System.out.println("THEMES_SMOKE_OK");
        System.exit(0);
    }

    static final byte[] BTE = "// Dark Neon\nGradient: false\nWindow background: #2B2D30\nSelection: #E68E4366  // a comment\nAccent (default): #fa0\n\n".getBytes(StandardCharsets.UTF_8);

    static void run(Path root) throws Exception {
        Files.createDirectories(root.resolve("config"));
        BmlPaths paths = new BmlPaths(root, null);

        // ---- 1. the .bte check ----
        check(Themes.checkBte(BTE, "t.bte") == 3, "a good .bte");
        refusedBte("Window background #222222\n", "line 1");
        refusedBte("A: #12345\n", "isn't a colour");
        refusedBte("// only a comment\nGradient: true\n", "sets no colours");
        refusedBte("A: #222\nB: rgb(1,2,3)\n", "line 2");
        try { Themes.checkBte(new byte[]{'A', ':', ' ', '#', '2', '2', '2', '\n', (byte) 0xC3, (byte) 0x28}, "x.bte"); failures.add("not UTF-8 accepted"); }
        catch (IOException expected) { check(expected.getMessage().contains("UTF-8"), "not UTF-8: " + expected.getMessage()); }

        // ---- 2. a ZIP sorted into items ----
        byte[] sans = font(true), noDigits = font(false);
        Map<String, byte[]> packFiles = new TreeMap<>();
        packFiles.put("Dark Neon/Dark Neon.bte", BTE);
        packFiles.put("Dark Neon/overlays/icons/browser/x.svg", "<svg/>".getBytes());
        packFiles.put("Clean Type/fonts.properties", "Regular = fonts/Clean.ttf\nRegular.size = 1.05\n".getBytes());
        packFiles.put("Clean Type/fonts/Clean.ttf", sans);
        packFiles.put("Line Icons/overlays/images/y.png", new byte[]{1, 2, 3});
        packFiles.put("Loose One.bte", BTE);
        packFiles.put("Fancy/mod.json", ("{\"manifest_version\":3,\"package_type\":\"component\",\"component\":{\"id\":\"fancy\",\"name\":\"Fancy Theme\",\"author\":\"Fancy Maker\",\"description\":\"Fancy colours\",\"parent\":\"bte-theme-loader\"},"
            + "\"resources\":{\"theme\":{\"kind\":\"file\",\"path\":\"res/f.bte\"}}}").getBytes());
        packFiles.put("Fancy/res/f.bte", BTE);
        packFiles.put("Inter/OFL.txt", "licence".getBytes());
        packFiles.put("Inter/Inter[wght].ttf", sans);
        packFiles.put("Inter/static/Inter-Regular.ttf", sans);
        packFiles.put("Inter/static/Inter-Bold.ttf", sans);
        packFiles.put("readme.md", "hi".getBytes());
        byte[] pack = zip(packFiles);
        Path packFile = root.resolve("pack.zip");Files.write(packFile, pack);
        Themes.Contents in = Themes.items(packFile, "pack");
        Map<String, Themes.Item> byName = new TreeMap<>();
        for (Themes.Item it : in.items()) byName.put(it.name(), it);
        check(byName.keySet().equals(Set.of("Dark Neon", "Clean Type", "Line Icons", "Loose One", "Fancy Theme", "Inter")), "items: " + byName.keySet() + " " + in.refused());
        check(byName.get("Dark Neon").parts().equals(EnumSet.of(Themes.Part.THEME, Themes.Part.ICONS)), "Dark Neon: " + byName.get("Dark Neon"));
        check(byName.get("Clean Type").main() == Themes.Part.FONTS && byName.get("Line Icons").main() == Themes.Part.ICONS, "font set, icon set");
        check(byName.get("Fancy Theme").path().equals("Fancy/") && byName.get("Fancy Theme").main() == Themes.Part.THEME, "mod.json: " + byName.get("Fancy Theme"));
        check(byName.get("Fancy Theme").author().equals("Fancy Maker") && byName.get("Fancy Theme").description().equals("Fancy colours"), "mod.json's author and description");
        Themes.Item inter = byName.get("Inter");
        check(inter.loose() && inter.fonts().size() == 2 && inter.fonts().stream().allMatch(f -> f.startsWith("Inter/static/")) && inter.licences().equals(List.of("Inter/OFL.txt")), "loose fonts: " + inter);
        check(Themes.items(List.of("a-mod/mod.json", "a-mod/x.bte"), n -> "{\"mod\":{\"id\":\"a-mod\"}}".getBytes(), "m").mod(), "a mod's ZIP is a mod");

        // Bitwig's families by the weight in the names.
        Map<String, String> roles = Themes.guessRoles(List.of("Inter-Light.ttf", "Inter-Regular.ttf", "Inter-Medium.ttf", "Inter-SemiBold.ttf", "Inter-Bold.ttf",
            "Inter-Italic.ttf", "Inter-BoldItalic.ttf", "Inter-ExtraLight.ttf", "InterMono-Regular.ttf"));
        check("Inter-Light.ttf".equals(roles.get("Light")) && "Inter-Regular.ttf".equals(roles.get("Regular")) && "Inter-Medium.ttf".equals(roles.get("Medium"))
            && "Inter-SemiBold.ttf".equals(roles.get("Semibold")) && "Inter-Italic.ttf".equals(roles.get("Italic"))
            && "InterMono-Regular.ttf".equals(roles.get("Numbers")) && "InterMono-Regular.ttf".equals(roles.get("Code")), "roles: " + roles);
        check("Sans-Bold.ttf".equals(Themes.guessRoles(List.of("Sans-Regular.ttf", "Sans-Bold.ttf")).get("Semibold")), "Bold stands in for Semibold");
        // Adobe's names (It for Italic), and the family they share.
        List<String> adobe = List.of("SourceSans3-ExtraLight.ttf", "SourceSans3-Light.ttf", "SourceSans3-Regular.ttf", "SourceSans3-Medium.ttf", "SourceSans3-Semibold.ttf",
            "SourceSans3-Bold.ttf", "SourceSans3-It.ttf", "SourceSans3-LightIt.ttf", "SourceSans3-SemiboldIt.ttf");
        Map<String, String> ar = Themes.guessRoles(adobe);
        check("SourceSans3-Light.ttf".equals(ar.get("Light")) && "SourceSans3-Semibold.ttf".equals(ar.get("Semibold")) && "SourceSans3-It.ttf".equals(ar.get("Italic")), "Adobe roles: " + ar);
        check("SourceSans3".equals(Themes.familyName(adobe)) && Themes.familyName(List.of("A-Regular.ttf", "B-Regular.ttf")) == null, "family name");

        // ---- 3. a source's release ----
        String manifest = "{\"Dark Neon\":{\"description\":\"Neon on dark\",\"author\":\"Neon Co\"},\"fonts\":{\"name\":\"Sans Family\",\"fonts\":{\"numbers\":\"Mono.ttf\"}}}";
        files.putAll(Map.of("pack", pack, "solo", BTE, "sansR", sans, "sansL", sans, "mono", sans, "lic", "OFL".getBytes(), "manifest", manifest.getBytes()));
        releases = "[" + release(1, "downloads", asset(11, "pack", "pack.zip", pack), asset(12, "solo", "Solo.bte", BTE),
            asset(13, "sansR", "Sans-Regular.ttf", sans), asset(14, "sansL", "Sans-Light.ttf", sans), asset(15, "mono", "Mono.ttf", sans),
            asset(16, "lic", "LICENSE.txt", "OFL".getBytes()), asset(17, "manifest", Themes.MANIFEST, manifest.getBytes())) + "]";
        Sources sources = new Sources(paths);
        sources.load();
        sources.add("test/themes");
        Set<String> online = new TreeSet<>(Set.of("test/themes"));
        sources.refresh(sources.sources(), online, x -> { });
        Themes themes = new Themes(paths, sources);
        themes.load();
        Themes.Catalog c = themes.refresh(sources.sources(), online);
        List<String> names = c.offerings().stream().map(Themes.Offering::name).sorted().toList();
        check(names.equals(List.of("Clean Type", "Dark Neon", "Fancy Theme", "Inter", "Line Icons", "Loose One", "Sans Family", "Solo")), "offerings: " + names);
        check(fullGets.getOrDefault("pack", new AtomicInteger()).get() == 0, "the ZIP is read in parts");
        check(offering(c, "Dark Neon").extra().description().equals("Neon on dark"), "manifest description");
        check(offering(c, "Dark Neon").author().equals("Neon Co") && offering(c, "Dark Neon").description().equals("Neon on dark"), "manifest author");
        Themes.Offering family = offering(c, "Sans Family");
        check(family.assets().size() == 4 && family.item().fonts().size() == 3 && family.item().licences().equals(List.of("LICENSE.txt")), "loose fonts in a release: " + family);
        check(themes.refresh(sources.sources(), Set.of()).offerings().size() == 8, "kept for offline");

        // ---- 4. install ----
        PackageInventory.Snapshot none = new PackageInventory.Snapshot(List.of(), List.of());
        Path comps = themes.components();
        List<Themes.Row> rows = Themes.rows(c, themes.scan(themes.folders()), none, true);
        check(kind(rows, "Dark Neon") == Themes.Kind.INSTALL, "installable: " + rows);
        check(Themes.rows(c, List.of(), none, false).stream().allMatch(r -> r.kind() == Themes.Kind.NEEDS), "Framework: Themes needed");
        install(themes, offering(c, "Dark Neon"), null);
        check(Files.isRegularFile(comps.resolve("Dark Neon/Dark Neon.bte")) && Files.isRegularFile(comps.resolve("Dark Neon/overlays/icons/browser/x.svg")), "theme folder installed");
        install(themes, offering(c, "Solo"), null);
        check(Arrays.equals(Files.readAllBytes(comps.resolve("Solo.bte")), BTE), "loose .bte installed");
        Map<String, String> chosen = new LinkedHashMap<>(Themes.guessRoles(family.item().fonts()));
        chosen.put("Numbers", "Mono.ttf");
        install(themes, family, new Themes.Plan("Sans Family", chosen));
        String props = Files.readString(comps.resolve("Sans Family/fonts.properties"));
        check(props.contains("Light = fonts/Sans-Light.ttf") && props.contains("Regular = fonts/Sans-Regular.ttf") && props.contains("Numbers = fonts/Mono.ttf"), "fonts.properties: " + props);
        check(Files.isRegularFile(comps.resolve("Sans Family/LICENSE.txt")) && Files.isRegularFile(comps.resolve("Sans Family/fonts/Mono.ttf")), "licence and fonts copied");
        check(themes.records().size() == 3, "records: " + themes.records().keySet());
        List<Themes.Found> found = themes.scan(themes.folders());
        check(found.stream().filter(f -> f.record() != null).count() == 3, "found as installed: " + found);
        Themes.Found neon = found.stream().filter(f -> f.name().equals("Dark Neon")).findFirst().orElseThrow();
        check(neon.shownAuthor().equals("Neon Co") && neon.shownDescription().equals("Neon on dark") && neon.parts().contains(Themes.Part.ICONS),
            "an installed theme keeps its source's author and description, and has its icons: " + neon);
        rows = Themes.rows(c, found, none, true);
        check(kind(rows, "Dark Neon") == Themes.Kind.INSTALLED && kind(rows, "Sans Family") == Themes.Kind.INSTALLED, "installed rows: " + rows);
        // The same tag with changed files: an update; loose fonts keep the families chosen.
        byte[] bte2 = "Window background: #000000\n".getBytes();
        files.put("solo2", bte2);files.put("mono2", Arrays.copyOf(sans, sans.length + 4));
        releases = "[" + release(1, "downloads", asset(11, "pack", "pack.zip", pack), asset(22, "solo2", "Solo.bte", bte2),
            asset(13, "sansR", "Sans-Regular.ttf", sans), asset(14, "sansL", "Sans-Light.ttf", sans), asset(25, "mono2", "Mono.ttf", files.get("mono2")),
            asset(16, "lic", "LICENSE.txt", "OFL".getBytes()), asset(17, "manifest", Themes.MANIFEST, manifest.getBytes())) + "]";
        sources.refresh(sources.sources(), online, x -> { });
        c = themes.refresh(sources.sources(), online);
        found = themes.scan(themes.folders());
        rows = Themes.rows(c, found, none, true);
        check(kind(rows, "Solo") == Themes.Kind.UPDATE && kind(rows, "Sans Family") == Themes.Kind.UPDATE && kind(rows, "Dark Neon") == Themes.Kind.INSTALLED, "updates: " + rows);
        install(themes, offering(c, "Solo"), null);
        check(Arrays.equals(Files.readAllBytes(comps.resolve("Solo.bte")), bte2), "updated in place");
        Themes.Found sansFound = found.stream().filter(f -> f.name().equals("Sans Family")).findFirst().orElseThrow();
        install(themes, offering(c, "Sans Family"), themes.keepRoles(sansFound.record(), offering(c, "Sans Family").item()));
        check(Files.readString(comps.resolve("Sans Family/fonts.properties")).contains("Numbers = fonts/Mono.ttf"), "the families chosen are kept");
        Themes.Record r1 = new Themes.Record("x", "o/r", "", "1.0.0", "1", "", "k", "", "");
        check(Themes.newer(withTag(offering(c, "Solo"), "v1.1.0"), r1) && !Themes.newer(withTag(offering(c, "Solo"), "1.0.0"), r1), "versions compare");

        // ---- 5. the theme folders ----
        Path mine = Files.createDirectories(root.resolve("my themes"));
        Files.write(mine.resolve("Solo.bte"), BTE);
        Path settings = paths.modData(Themes.FRAMEWORK).resolve("settings.properties");
        Files.createDirectories(settings.getParent());
        Properties p = new Properties();
        p.setProperty("theme_folders", mine + "\n${components}");
        try (Writer w = Files.newBufferedWriter(settings)) { p.store(w, null); }
        check(themes.folders().equals(List.of(mine, comps)), "folders: " + themes.folders());
        found = themes.scan(themes.folders());
        Themes.Found yours = found.stream().filter(f -> f.name().equals("Solo") && f.record() == null).findFirst().orElseThrow();
        Themes.Found ours = found.stream().filter(f -> f.name().equals("Solo") && f.record() != null).findFirst().orElseThrow();
        check(yours.skipped() == null && ours.skipped() != null, "the first of a name is used: " + ours.skipped());
        rows = Themes.rows(c, found, none, true);
        check(kind(rows, "Solo") == Themes.Kind.YOURS, "your own copy: " + rows);
        Files.write(comps.resolve("Clean Type"), "in the way".getBytes());
        try { install(themes, offering(c, "Clean Type"), null); failures.add("installed over the user's file"); }
        catch (IOException expected) { check(expected.getMessage().contains("isn't one Patchbay installed"), "in the way: " + expected.getMessage()); }
        Files.delete(comps.resolve("Clean Type"));
        Files.delete(settings);

        // ---- 6. files and links ----
        Path dl = Files.createDirectories(root.resolve("downloads"));
        Path bteFile = dl.resolve("Mine.bte");Files.write(bteFile, BTE);
        Themes.Package pk = Themes.open(List.of(bteFile), null);
        check(pk.items().size() == 1 && pk.items().get(0).name().equals("Mine"), "a .bte file: " + pk.items());
        themes.install(pk.items().get(0), pk.source(), null, Themes.FILE, bteFile.toString(), "", "", "", null);
        check(themes.records().get("Mine.bte").file(), "from a file");
        Path f1 = dl.resolve("Odd-Regular.ttf"), f2 = dl.resolve("Odd-Italic.otf");
        Files.write(f1, sans);Files.write(f2, noDigits);Files.write(dl.resolve("OFL.txt"), "OFL".getBytes());
        pk = Themes.open(List.of(f1, f2), null);
        Themes.Item odd = pk.items().get(0);
        check(odd.loose() && odd.name().equals("Odd") && odd.licences().equals(List.of("OFL.txt")), "font files: " + odd);
        List<String> warnings = themes.install(odd, pk.source(), new Themes.Plan("Odd", Themes.guessRoles(odd.fonts())), Themes.FILE, dl.toString(), "", "", "", null);
        check(warnings.stream().anyMatch(w -> w.contains("Italic") && w.contains("0–9")), "coverage warning: " + warnings);
        check(Files.readString(comps.resolve("Odd/fonts.properties")).contains("Italic = fonts/Odd-Italic.otf"), "italic from its name");
        files.put("link.zip", zip(Map.of("Linked/Linked.bte", BTE, "Linked/overlays/images/a.png", new byte[]{1})));
        pk = themes.openLink("http://127.0.0.1:" + port + "/dl/link.zip", root.resolve("link-tmp"));
        check(pk.items().size() == 1 && pk.items().get(0).name().equals("Linked"), "a link: " + pk.items());
        themes.install(pk.items().get(0), pk.source(), null, Themes.LINK, "http://x/link.zip", "", "", "", null);
        pk.close().close();
        check(themes.records().get("Linked").link(), "from a link");
        refusedFile(root, "broken.bte", "Nope\n".getBytes(), "isn't a colour");
        refusedFile(root, "empty.zip", zip(Map.of("x/readme.txt", "hi".getBytes())), "holds no theme");
        refusedFile(root, "a-mod.zip", zip(Map.of("a-mod/mod.json", "{\"mod\":{\"id\":\"a-mod\"}}".getBytes(), "a-mod/x.bte", BTE)), "it is a mod");
        refusedFile(root, "notes.txt", "hi".getBytes(), "isn't a theme");
        Path bad = dl.resolve("Bad-Regular.ttf");Files.write(bad, "not a font at all, not even close to one".getBytes());
        pk = Themes.open(List.of(bad), null);
        try { themes.install(pk.items().get(0), pk.source(), new Themes.Plan("Bad", Themes.guessRoles(pk.items().get(0).fonts())), Themes.FILE, "", "", "", "", null); failures.add("a broken font accepted"); }
        catch (IOException expected) { check(expected.getMessage().contains("can't be read as a TrueType"), "broken font: " + expected.getMessage()); }
        check(!Files.exists(comps.resolve("Bad")) && !Files.exists(comps.resolve(".patchbay-install")), "a refusal leaves nothing");

        // ---- 7. remove ----
        themes.remove(themes.records().get("Dark Neon"));
        check(!Files.exists(comps.resolve("Dark Neon")) && !themes.records().containsKey("Dark Neon"), "removed");
        Themes reread = new Themes(paths, sources);reread.load();
        check(reread.records().keySet().equals(themes.records().keySet()), "records saved: " + reread.records().keySet());
    }

    static void install(Themes t, Themes.Offering o, Themes.Plan plan) throws IOException {
        Themes.Package p = t.fetch(o, new HashMap<>());
        try { t.install(o, p, plan, null); } finally { try { p.close().close(); } catch (Exception ignored) { } }
    }
    static void refusedBte(String text, String says) {
        try { Themes.checkBte(text.getBytes(StandardCharsets.UTF_8), "x.bte"); failures.add("accepted: " + text.strip()); }
        catch (IOException expected) { check(expected.getMessage().contains(says), text.strip() + ": " + expected.getMessage()); }
    }
    static void refusedFile(Path root, String name, byte[] bytes, String says) throws IOException {
        Path f = Files.createDirectories(root.resolve("refused")).resolve(name);
        Files.write(f, bytes);
        try {
            Themes.Package p = Themes.open(List.of(f), null);
            // A package that opens is checked when it is installed.
            for (Themes.Item it : p.items()) Themes.check(stage(root, p, it));
            failures.add(name + " accepted");
        } catch (IOException expected) { check(expected.getMessage().contains(says), name + ": " + expected.getMessage()); }
    }
    /** Lays a .bte item out on its own, to check it as install does. */
    static Path stage(Path root, Themes.Package p, Themes.Item it) throws IOException {
        Path f = Files.createDirectories(root.resolve("stage")).resolve(it.name() + ".bte");
        Files.write(f, p.source().read(it.path().isEmpty() ? null : it.path()));
        return f;
    }
    static Themes.Offering offering(Themes.Catalog c, String name) {
        return c.offerings().stream().filter(o -> o.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError("no offering " + name));
    }
    static Themes.Offering withTag(Themes.Offering o, String tag) {
        return new Themes.Offering(o.repo(), o.assets(), o.item(), tag, o.release(), o.releaseUrl(), o.prerelease(), o.notes(), o.extra());
    }
    static Themes.Kind kind(List<Themes.Row> rows, String name) {
        return rows.stream().filter(r -> r.offering().name().equals(name)).map(Themes.Row::kind).findFirst().orElse(null);
    }

    /** A TrueType font's start with only a cmap (format 4, Windows Unicode): A–Z, a–z and, when asked, 0–9. */
    static byte[] font(boolean digits) throws IOException {
        int[][] ranges = digits ? new int[][]{{'0', '9'}, {'A', 'Z'}, {'a', 'z'}} : new int[][]{{'A', 'Z'}, {'a', 'z'}};
        int seg = ranges.length + 1;
        ByteArrayOutputStream sub = new ByteArrayOutputStream();
        DataOutputStream s = new DataOutputStream(sub);
        int length = 16 + seg * 8;
        s.writeShort(4); s.writeShort(length); s.writeShort(0); s.writeShort(seg * 2);
        s.writeShort(0); s.writeShort(0); s.writeShort(0);
        for (int[] r : ranges) s.writeShort(r[1]); s.writeShort(0xFFFF);
        s.writeShort(0);
        for (int[] r : ranges) s.writeShort(r[0]); s.writeShort(0xFFFF);
        for (int[] r : ranges) s.writeShort(1); s.writeShort(1);
        for (int i = 0; i < seg; i++) s.writeShort(0);
        ByteArrayOutputStream cmap = new ByteArrayOutputStream();
        DataOutputStream c = new DataOutputStream(cmap);
        c.writeShort(0); c.writeShort(1); c.writeShort(3); c.writeShort(1); c.writeInt(12);
        c.write(sub.toByteArray());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(out);
        o.writeInt(0x00010000); o.writeShort(1); o.writeShort(16); o.writeShort(0); o.writeShort(0);
        o.writeInt(0x636D6170); o.writeInt(0); o.writeInt(12 + 16); o.writeInt(cmap.size());
        o.write(cmap.toByteArray());
        return out.toByteArray();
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
            + ",\"html_url\":\"https://github.com/test/themes/releases/tag/" + tag + "\",\"body\":\"Notes\",\"assets\":[" + String.join(",", assets) + "]}";
    }
    static String asset(int id, String file, String name, byte[] bytes) throws Exception {
        String sha = "sha256:" + HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"size\":" + bytes.length + ",\"digest\":\"" + sha
            + "\",\"browser_download_url\":\"http://127.0.0.1:" + port + "/dl/" + file + "\"}";
    }
}
