package patchbay.loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Where installed devices go (Settings > Device folders), without GitHub or Bitwig, in a folder of its own that it
 * deletes after. Each part starts from an empty install that keeps its settings in its own config folder.
 *
 * 1. Kinds: one ZIP with a device, a module and a modulator, each to its own kind's folder; nothing chosen, the
 *    framework's own; all three in one folder. The scan and its order; devices made with mods listed, no record.
 * 2. The same file name from two sources; the same device again, replaced.
 * 3. A changed file, and one Patchbay didn't install: never replaced, moved or removed. Only subfolders Patchbay made go.
 * 4. A chosen folder that isn't there: refused, nothing written, nothing made, a mixed ZIP whole or not at all.
 * 5. Another folder, moved: checked copies, the record, the old subfolder gone; and back to the default.
 * 6. Declined: still loaded, listed, replaceable, removable.
 * 7. Interrupted: before the record, and after it but before the original is deleted.
 * 8. A subfolder that is a junction or link; a folder reached by two paths.
 * 9. Devices installed in the settings folder's devices/ (records relative to it): loaded, listed, replaced, removed, moved.
 * 10. The folder used before is checked while it holds a device: after moving, after declining, with nothing to move;
 *     chosen again or covered, no entry is left; an entry the user added stays.
 *
 *   java -cp "patchbay.jar;tests-classes" patchbay.loader.DeviceInstallFoldersSmoke     (with DevicesSmoke compiled)
 * Prints DEVICE_INSTALL_FOLDERS_SMOKE_OK.
 */
public class DeviceInstallFoldersSmoke {
    static int bad, uuids;
    static Path top, files;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }
    interface Act { void run() throws Exception; }
    static String refused(Act a, String says) throws Exception {
        try { a.run(); check(false, "refused: " + says); return ""; }
        catch (IOException e) { check(String.valueOf(e.getMessage()).contains(says), "refused, saying \"" + e.getMessage() + "\""); return e.getMessage(); }
    }
    static String uuid() { return String.format("%032x", ++uuids + 0xabc000); }
    static byte[] dev(String name, String uuid) throws IOException { return dev(name, uuid, ""); }
    static byte[] dev(String name, String uuid, String text) throws IOException { return DevicesSmoke.device(name, "", uuid, text, "6.1.7"); }
    static Path file(String name, byte[] b) throws IOException { return Files.write(files.resolve(name), b); }

    /** One throwaway install. */
    static final class Inst {
        final Path root; final BmlPaths paths; Devices d; final FolderListConfig c;
        Inst(String name) throws Exception {
            root = Files.createDirectories(top.resolve(name)); DevicesSmoke.scratch(root);
            paths = new BmlPaths(root); c = DeviceFoldersTool.config(paths.mods); again();
        }
        /** As Patchbay started again: the records read from the file. */
        void again() { Sources s = new Sources(paths); d = new Devices(paths, s); d.load(); }
        List<Devices.Found> scan() throws IOException { return d.scan(c.scanned()); }
        Devices.Found found(String file) throws IOException { return scan().stream().filter(f -> f.file().getFileName().toString().equals(file)).findFirst().orElse(null); }
        Path own(String kind) { return c.ownFolder(kind); }
        Path dir(String name) throws IOException { return Files.createDirectories(top.resolve(root.getFileName() + "-" + name)).toAbsolutePath().normalize(); }
        Devices.Record rec(String file) { return d.records().values().stream().filter(r -> r.file().getFileName().toString().equals(file)).findFirst().orElse(null); }
        /** As installed from a source: the file and its record, through the same code (a stand-in for the download). */
        Path source(String repo, String file, byte[] bytes) throws Exception {
            Devices.Meta m = Devices.read(bytes, file);
            long asset = ++uuids;
            Path got = Files.write(Files.createDirectories(d.cache).resolve(asset + ".file"), bytes);
            Devices.Offering o = new Devices.Offering(repo, asset, file, "", file, "v1." + asset + ".0", "", "", false, "", "", bytes.length, null, m, Devices.Extra.NONE);
            return d.install(o, new HashMap<>(Map.of(asset, got)), null, x -> { }).file();
        }
        long all(Path in) throws IOException { if (!Files.exists(in)) return 0; try (var s = Files.walk(in)) { return s.filter(p -> Devices.kindOf(p.getFileName().toString()) != null).count(); } }
    }

    public static void main(String[] a) throws Exception {
        top = Files.createTempDirectory("device-folders").toAbsolutePath().normalize();
        files = Files.createDirectories(top.resolve("downloads"));
        try { kinds(); names(); changed(); missing(); moved(); declined(); interrupted(); links(); before(); kept(); }
        catch (Throwable t) { t.printStackTrace(System.out); bad++; }
        finally { ModInstaller.deleteTree(top); }
        System.out.println(bad == 0 ? "DEVICE_INSTALL_FOLDERS_SMOKE_OK" : "DEVICE_INSTALL_FOLDERS_SMOKE_FAIL " + bad);
        System.exit(bad == 0 ? 0 : 1);
    }

    static Path mixed(String name) throws IOException {
        return file(name + ".zip", DevicesSmoke.zip(Map.of("p/" + name + ".bwdevice", dev(name + " D", uuid()), "p/" + name + ".bwmodule", dev(name + " M", uuid()), name + ".bwmodulator", dev(name + " R", uuid()))));
    }
    static void kinds() throws Exception {
        System.out.println("-- 1. kinds");
        Inst i = new Inst("kinds");
        i.d.installFile(mixed("Mix"));
        for (String k : FolderListConfig.KINDS) check(Files.isRegularFile(i.own(k).resolve("files").resolve("Mix.bw" + k)), "nothing chosen: the " + k + " is in the framework's own " + k + "s folder");
        check(i.c.read().isEmpty(), "nothing is added to the additional folders");
        check(i.scan().size() == 3 && i.scan().stream().allMatch(f -> f.record() != null && f.skipped() == null), "all three listed, each once, with their record");
        Path dv = i.dir("dv"), md = i.dir("md");
        i.c.target("device", dv); i.c.target("module", md);
        i.d.installFile(mixed("Two"));
        check(Files.exists(dv.resolve("files/Two.bwdevice")) && Files.exists(md.resolve("files/Two.bwmodule")) && Files.exists(i.own("modulator").resolve("files/Two.bwmodulator")) && i.all(dv) == 1 && i.all(md) == 1, "chosen folders: one ZIP, each file in its kind's folder");
        i.again();
        check(i.d.records().size() == 6, "six records read again");
        String json = Files.readString(i.d.records);
        check(json.contains("${settings}/mods/nitro/generated/modulators/files/Two.bwmodulator"), "a place in the settings folder is saved relative to it");
        Files.write(dv.resolve("Made.bwdevice"), dev("Made", uuid()));
        Devices.Found made = i.found("Made.bwdevice");
        check(made != null && made.record() == null && made.skipped() == null, "a device made with a mod is listed, without a record");
        Path extra = i.dir("extra"); DeviceFoldersTool.add(i.c, extra);
        DeviceFoldersTool.add(i.c, dv.resolve("files"));
        Files.write(extra.resolve("Again.bwdevice"), Files.readAllBytes(dv.resolve("files/Two.bwdevice")));
        check(i.c.scanned().equals(List.of(dv, md, i.own("modulator"), extra)), "scanned: the save folders, then the list, without what is inside another: " + i.c.scanned());
        check(i.found("Again.bwdevice").skipped() != null && i.found("Two.bwdevice").skipped() == null, "a second copy is listed as not used");

        Inst o = new Inst("one");
        Path one = o.dir("all");
        for (String k : FolderListConfig.KINDS) o.c.target(k, one);
        o.d.installFile(mixed("All"));
        check(o.all(one.resolve("files")) == 3 && o.scan().size() == 3 && o.c.scanned().equals(List.of(one)), "all three kinds in one folder, scanned once");
        Path next = o.dir("next");
        Devices.FolderChange ch = o.d.choose("device", next);
        check(ch.movable().size() == 1 && o.c.read().isEmpty() && o.scan().size() == 3, "one kind leaves it: the device still loads, as the folder is still the modules'");
        o.d.choose("module", next);
        Devices.FolderChange last = o.d.choose("modulator", next);
        check(o.scan().size() == 3 && o.c.read().size() == 1, "the last kind leaves it: it joins the additional folders, all three load: " + o.c.read());
        check(o.d.move(last.movable()).moved() == 1 && o.c.read().size() == 1 && o.d.move(o.d.movable("device", next)).moved() == 1 && o.d.move(o.d.movable("module", next)).moved() == 1
            && o.c.read().isEmpty() && !Files.exists(one.resolve("files")) && Files.isDirectory(one) && o.scan().size() == 3, "moved kind by kind: the shared subfolder goes with the last, the folder stays");
    }
    static void names() throws Exception {
        System.out.println("-- 2. the same name");
        Inst i = new Inst("names");
        Path dv = i.dir("dv"); i.c.target("device", dv);
        String u = uuid();
        Path a = i.source("ann/one", "Same.bwdevice", dev("Same", u)), b = i.source("bob/two", "Same.bwdevice", dev("Same", uuid()));
        check(a.equals(dv.resolve("ann~one/Same.bwdevice")) && b.equals(dv.resolve("bob~two/Same.bwdevice")) && Files.exists(a) && Files.exists(b), "one per source, neither lost");
        check(i.scan().stream().filter(f -> f.skipped() == null).count() == 1 && i.scan().size() == 2, "both listed, one used");
        byte[] newer = dev("Same", u, "newer");
        i.source("ann/one", "Renamed.bwdevice", newer);
        check(!Files.exists(a) && Arrays.equals(Files.readAllBytes(dv.resolve("ann~one/Renamed.bwdevice")), newer) && i.d.records().size() == 2, "a new version under another name replaces the old one");
        refused(() -> i.d.installFile(file("twice.zip", DevicesSmoke.zip(Map.of("a/X.bwdevice", dev("X", uuid()), "b/x.bwdevice", dev("x", uuid()))))), "two device files named");
    }
    static void changed() throws Exception {
        System.out.println("-- 3. changed and foreign files");
        Inst i = new Inst("changed");
        Path dv = i.dir("dv"); i.c.target("device", dv);
        String u = uuid();
        Path f = i.source("ann/one", "Mine.bwdevice", dev("Mine", u));
        byte[] edited = dev("Mine", u, "edited by the user"); Files.write(f, edited);
        refused(() -> i.source("ann/one", "Mine.bwdevice", dev("Mine", u, "v2")), "was changed after Patchbay installed it");
        refused(() -> i.source("ann/one", "Other name.bwdevice", dev("Mine", u, "v2")), "was changed after Patchbay installed it");
        refused(() -> i.d.remove(i.rec("Mine.bwdevice")), "was changed after Patchbay installed it");
        check(Arrays.equals(Files.readAllBytes(f), edited) && i.all(dv) == 1, "the changed file is as the user left it, and no second copy");
        Path to = i.dir("to");
        Devices.FolderChange ch = i.d.choose("device", to);
        check(ch.movable().isEmpty() && i.found("Mine.bwdevice") != null && Arrays.equals(Files.readAllBytes(f), edited), "another folder: the changed file isn't moved, and still loads");
        Path sub = Files.createDirectories(to.resolve("bob~two"));
        byte[] foreign = dev("Foreign", uuid()); Files.write(sub.resolve("F.bwdevice"), foreign);
        refused(() -> i.source("bob/two", "F.bwdevice", dev("F", uuid())), "didn't install it");
        check(Arrays.equals(Files.readAllBytes(sub.resolve("F.bwdevice")), foreign), "a file Patchbay didn't install stays");
        Files.delete(sub.resolve("F.bwdevice"));
        i.source("bob/two", "F.bwdevice", dev("F", uuid()));
        i.d.remove(i.rec("F.bwdevice"));
        check(Files.isDirectory(sub), "a subfolder that was there before stays, empty");
        i.source("cat/three", "C.bwdevice", dev("C", uuid()));
        i.again();
        Files.writeString(to.resolve("cat~three/notes.txt"), "mine");
        i.d.remove(i.rec("C.bwdevice"));
        check(Files.exists(to.resolve("cat~three/notes.txt")), "a subfolder with a file of the user's stays");
        i.source("dan/four", "D.bwdevice", dev("D", uuid()));
        i.again(); i.d.remove(i.rec("D.bwdevice"));
        check(!Files.exists(to.resolve("dan~four")) && Files.isDirectory(to), "an empty one Patchbay made goes, the chosen folder never");
        Path gone = i.source("dan/four", "E.bwdevice", dev("E", uuid())); Files.delete(gone);
        i.source("dan/four", "E.bwdevice", dev("E", uuid()));
        check(Files.exists(gone), "a file the user deleted can be installed again");
    }
    static void missing() throws Exception {
        System.out.println("-- 4. a chosen folder that isn't there");
        Inst i = new Inst("missing");
        Path drive = i.dir("drive"), dv = Files.createDirectories(drive.resolve("devices"));
        i.c.target("device", dv);
        String u = uuid();
        i.source("ann/one", "Away.bwdevice", dev("Away", u));
        Path off = drive.resolveSibling("unplugged"); Files.move(drive, off);
        refused(() -> i.source("ann/one", "New.bwdevice", dev("New", uuid())), "isn't there. Reconnect it, or choose another");
        refused(() -> i.source("ann/one", "Away.bwdevice", dev("Away", u, "v2")), "isn't there. Reconnect it, or choose another");
        refused(() -> i.d.installFile(mixed("Whole")), "isn't there. Reconnect it, or choose another");
        check(!Files.exists(drive) && i.d.records().size() == 1 && i.all(i.own("device")) == 0 && i.all(i.own("module")) == 0, "nothing made, nothing written, not even the ZIP's module; the record stays");
        refused(() -> i.d.remove(i.rec("Away.bwdevice")), "isn't there now");
        i.source("ann/one", "M.bwmodule", dev("M", uuid()));
        check(i.found("M.bwmodule") != null, "a kind whose folder is there installs");
        Path other = i.dir("other");
        Devices.FolderChange ch = i.d.choose("device", other);
        check(ch.away().size() == 1 && ch.movable().isEmpty() && i.c.read().isEmpty(), "another folder meanwhile: told which can't be reached, and Load isn't blocked by it");
        Devices.Meta m = Devices.read(dev("Away", u), "Away.bwdevice"); check(m != null, "header");
        Path two = i.source("ann/one", "Away.bwdevice", dev("Away", u, "v2"));
        check(i.d.records().size() == 3 && Files.exists(two), "installed again: the copy that is away keeps its record");
        Files.move(off, drive); i.again();
        DeviceFoldersTool.add(i.c, dv);
        List<Devices.Found> both = i.scan().stream().filter(f -> f.meta().name().equals("Away")).toList();
        check(both.size() == 2 && both.get(0).skipped() == null && both.get(0).file().equals(two) && both.get(1).skipped() != null && both.get(1).record() != null, "back and listed: one used, the old one shown as not used");
        i.d.remove(both.get(1).record());
        check(i.d.records().size() == 2 && !Files.exists(dv.resolve("ann~one")), "and removable");
        refused(() -> i.d.choose("device", drive.resolve("no/such")), "isn't there");
        check(!Files.exists(drive.resolve("no")), "choosing never makes a folder");
    }
    static void moved() throws Exception {
        System.out.println("-- 5. moved");
        Inst i = new Inst("moved");
        byte[] a = dev("A", uuid()), b = dev("B", uuid());
        i.source("ann/one", "A.bwdevice", a); i.source("ann/one", "B.bwdevice", b); i.source("ann/one", "M.bwmodule", dev("M", uuid()));
        i.d.installFile(file("L.bwdevice", dev("L", uuid())));
        Path made = Files.write(i.own("device").resolve("Made.bwdevice"), dev("Made", uuid()));
        Path to = i.dir("to");
        Devices.FolderChange ch = i.d.choose("device", to);
        check(ch.movable().size() == 3 && ch.kept() && ch.loads(), "three to move (the module isn't one), and the old folder is still checked");
        check(i.scan().stream().filter(f -> f.record() != null).count() == 4, "all still load before the answer");
        check(i.found("Made.bwdevice") != null && i.found("Made.bwdevice").skipped() == null, "the one made with a mod still loads from the old folder");
        Devices.Moved m = i.d.move(ch.movable());
        check(m.moved() == 3 && m.stayed().isEmpty() && Arrays.equals(Files.readAllBytes(to.resolve("ann~one/A.bwdevice")), a) && Files.exists(to.resolve("files/L.bwdevice")), "moved, each in its source's subfolder");
        check(!Files.exists(i.own("device").resolve("ann~one")) && !Files.exists(i.own("device").resolve("files")) && Files.exists(made) && i.c.kept().size() == 1 && i.c.read().equals(i.c.kept()) && i.found("Made.bwdevice").skipped() == null, "the emptied subfolders are gone; the one made with a mod stays and still loads: " + i.c.read());
        i.again();
        check(i.scan().size() == 5 && i.scan().stream().filter(f -> f.record() != null).count() == 4 && i.scan().stream().allMatch(f -> f.skipped() == null), "listed once each, still Patchbay's");
        i.source("ann/one", "A.bwdevice", dev("A", i.rec("A.bwdevice").key(), "v2")); i.d.remove(i.rec("B.bwdevice"));
        check(i.d.records().size() == 3 && i.all(to) == 2, "replaced and removed there");
        ch = i.d.choose("device", null);
        check(ch.folder().equals(i.own("device")) && i.c.targets().isEmpty() && i.d.move(ch.movable()).moved() == 2 && i.found("Made.bwdevice") != null && i.all(to) == 0 && i.c.read().isEmpty() && i.scan().size() == 4, "back to the default, moved back, and no entry is left in the list");
        i.source("ann/one", "A.bwdevice", dev("A", i.rec("A.bwdevice").key(), "v3"));
        Path clash = Files.createDirectories(to.resolve("ann~one")).resolve("A.bwdevice"); Files.write(clash, b);
        ch = i.d.choose("device", to); m = i.d.move(ch.movable());
        check(m.stayed().size() == 1 && m.stayed().get(0).contains("another file is already at") && Arrays.equals(Files.readAllBytes(clash), b) && i.scan().stream().anyMatch(f -> f.record() != null && f.meta().name().equals("A") && f.file().startsWith(i.own("device"))), "another file at the new place: both stay, and it still loads: " + m.stayed());
    }
    static void declined() throws Exception {
        System.out.println("-- 6. declined");
        Inst i = new Inst("declined");
        Path one = i.dir("one"), two = i.dir("two"); i.c.target("device", one);
        String u = uuid();
        i.source("ann/one", "A.bwdevice", dev("A", u)); i.source("ann/one", "B.bwdevice", dev("B", uuid()));
        i.d.choose("device", two); i.again();
        check(i.c.read().equals(List.of(one.toString())), "the old folder is an additional folder, once: " + i.c.read());
        check(i.found("A.bwdevice") != null && i.found("A.bwdevice").record() != null && i.found("A.bwdevice").skipped() == null, "still loaded and listed as Patchbay's");
        i.source("ann/one", "A.bwdevice", dev("A", u, "v2")); i.d.prune();
        check(Files.exists(two.resolve("ann~one/A.bwdevice")) && !Files.exists(one.resolve("ann~one/A.bwdevice")) && i.scan().size() == 2, "an update goes to the folder set now, and the old copy goes");
        i.d.remove(i.rec("B.bwdevice")); i.d.prune();
        check(i.c.read().isEmpty() && !Files.exists(one.resolve("ann~one")) && i.scan().size() == 1, "removed there; the old folder, with nothing left, leaves the list");
        i.d.choose("device", one); i.d.choose("device", two);
        check(i.c.read().isEmpty() && i.scan().size() == 1, "chosen back: it leaves the list, as the save folder covers it");
        Path out = i.dir("out");
        Files.writeString(i.root.resolve("config/x"), "");
        i.d.choose("device", out); DeviceFoldersTool.remove(i.c, two.toString());
        i.d.choose("device", i.dir("three"));
        check(i.c.read().isEmpty() && i.scan().isEmpty(), "a folder the user took out of the list isn't put back");
    }
    static void interrupted() throws Exception {
        System.out.println("-- 7. interrupted");
        Inst i = new Inst("cut");
        Path to = i.dir("to");
        byte[] a = dev("A", uuid()), b = dev("B", uuid());
        Path fa = i.source("ann/one", "A.bwdevice", a), fb = i.source("ann/one", "B.bwdevice", b);
        List<Devices.Record> list = i.d.choose("device", to).movable();
        // Stopped after copying A, before the record.
        Files.createDirectories(to.resolve("ann~one")); Files.write(to.resolve("ann~one/A.bwdevice"), a);
        i.again();
        check(i.scan().stream().filter(f -> f.skipped() == null).count() == 2, "stopped before the record: both devices load");
        // Stopped after the record of B, before the original went.
        Files.write(to.resolve("ann~one/B.bwdevice"), b);
        String json = Files.readString(i.d.records);
        String entry = json.replaceAll("(?s).*(\"[^\"]*/B\\.bwdevice\"\\s*:\\s*\\{[^}]*\\}).*", "$1");
        String place = SimpleJson.write(to.resolve("ann~one/B.bwdevice").toString()).strip();
        Files.writeString(i.d.records, json.replace(entry, entry + "," + place + entry.substring(entry.indexOf("\":") + 1)), StandardCharsets.UTF_8);
        i.again();
        check(i.d.records().size() == 3 && i.scan().stream().filter(f -> f.skipped() == null).count() == 2, "stopped after the record: both devices load, B recorded in both places: " + i.d.records().size());
        Devices.Moved m = i.d.move(i.d.movable("device", to));
        check(m.moved() == 2 && !Files.exists(fa) && !Files.exists(fb) && i.scan().size() == 2 && i.d.records().size() == 2 && i.c.read().isEmpty(), "moving again finishes it: " + m);
        check(Arrays.equals(Files.readAllBytes(to.resolve("ann~one/A.bwdevice")), a) && Arrays.equals(Files.readAllBytes(to.resolve("ann~one/B.bwdevice")), b), "the files are whole");
        // An install stopped after the file, before its record.
        byte[] c = dev("C", uuid()); Files.write(to.resolve("ann~one/C.bwdevice"), c);
        i.source("ann/one", "C.bwdevice", c);
        check(i.rec("C.bwdevice") != null, "an install stopped before its record: installing again finishes it");
    }
    static void link(Path at, Path to) throws Exception {
        if (BmlPaths.WINDOWS) { Process p = new ProcessBuilder("cmd", "/c", "mklink", "/J", at.toString(), to.toString()).redirectErrorStream(true).start(); p.getInputStream().readAllBytes(); p.waitFor(); }
        else Files.createSymbolicLink(at, to);
        if (!Files.isDirectory(at)) throw new IOException("the link couldn't be made: " + at);
    }
    static void links() throws Exception {
        System.out.println("-- 8. links");
        Inst i = new Inst("links");
        Path dv = i.dir("dv"), outside = i.dir("outside"), alias = top.resolve("links-alias");
        i.c.target("device", dv);
        try {
            link(dv.resolve("ann~one"), outside);
            refused(() -> i.source("ann/one", "A.bwdevice", dev("A", uuid())), "is a link to another place");
            check(i.all(outside) == 0, "nothing is written through it");
            Files.delete(dv.resolve("ann~one"));
            Path f = i.source("ann/one", "A.bwdevice", dev("A", uuid()));
            Files.move(f, outside.resolve("A.bwdevice")); Files.delete(f.getParent()); link(f.getParent(), outside);
            refused(() -> i.d.remove(i.rec("A.bwdevice")), "so it stays");
            check(Files.exists(outside.resolve("A.bwdevice")) && i.d.movable("device", outside).isEmpty(), "nothing is deleted or moved through it");
            Files.delete(f.getParent()); Files.createDirectory(f.getParent()); Files.move(outside.resolve("A.bwdevice"), f);
            link(alias, dv);
            Devices.FolderChange ch = i.d.choose("device", alias);
            check(Files.exists(f) && ch.movable().isEmpty() && i.scan().size() == 1 && i.scan().get(0).record() != null, "the same folder by another path: nothing moves, still listed once as Patchbay's");
            Devices.Record r = i.d.records().values().iterator().next();
            i.d.move(List.of(r)); check(Files.exists(f), "and a move there never deletes it");
        } finally { Files.deleteIfExists(alias); if (Files.exists(dv.resolve("ann~one")) && !dv.resolve("ann~one").toRealPath().startsWith(dv.toRealPath())) Files.delete(dv.resolve("ann~one")); }
    }
    static void before() throws Exception {
        System.out.println("-- 9. devices in the settings folder's devices/");
        Inst i = new Inst("settings");
        String ua = uuid();
        byte[] a = dev("A", ua), b = dev("B", uuid()), l = dev("L", uuid());
        Path root = i.d.root;
        Map<String, Object> json = new LinkedHashMap<>();
        for (var e : Map.of("ann~one/A.bwdevice", a, "ann~one/B.bwmodule", b, "links/L.bwdevice", l).entrySet()) {
            Path f = root.resolve(e.getKey()); Files.createDirectories(f.getParent()); Files.write(f, e.getValue());
            json.put(e.getKey(), Map.of("repo", e.getKey().startsWith("links") ? "link" : "ann/one", "url", "", "version", "v1.0.0", "sha256", GitHub.sha256(f), "asset", 5, "asset_digest", "", "key", Devices.read(f).uuid()));
        }
        Files.writeString(i.d.records, SimpleJson.write(json));
        DeviceFoldersTool.add(i.c, root.resolve("ann~one")); DeviceFoldersTool.add(i.c, root.resolve("links"));
        i.again();
        check(i.scan().size() == 3 && i.scan().stream().allMatch(f -> f.record() != null && f.skipped() == null), "loaded and listed as Patchbay's");
        i.source("ann/one", "A.bwdevice", dev("A", ua, "v2")); i.d.prune(); i.again();
        check(!Files.exists(root.resolve("ann~one/A.bwdevice")) && Files.exists(i.own("device").resolve("ann~one/A.bwdevice")) && i.scan().size() == 3, "an update goes to the device folder, and the old copy goes");
        Devices.FolderChange ch = i.d.choose("device", i.dir("to"));
        check(ch.movable().size() == 2 && i.d.move(ch.movable()).moved() == 2 && !Files.exists(root.resolve("links")) && i.scan().size() == 3, "moved with the rest");
        i.d.remove(i.rec("B.bwmodule")); i.d.prune();
        check(!Files.exists(root.resolve("ann~one")) && Files.exists(i.d.records) && i.c.read().isEmpty() && i.scan().size() == 2, "removed; its emptied folder leaves the list");
    }
    static void kept() throws Exception {
        System.out.println("-- 10. the folder used before");
        for (String how : List.of("moved", "left", "nothing to move")) {
            Inst i = new Inst("kept-" + how.replace(' ', '-'));
            Path own = i.own("device"), to = i.dir("to");
            Files.createDirectories(own.resolve("mine")); Files.write(own.resolve("mine/Made.bwdevice"), dev("Made", uuid()));
            if (!how.startsWith("nothing")) i.source("ann/one", "A.bwdevice", dev("A", uuid()));
            int all = i.scan().size();
            Devices.FolderChange ch = i.d.choose("device", to);
            check(ch.kept() && ch.movable().size() == all - 1, how + ": told that the old folder is still checked");
            if (how.equals("moved")) i.d.move(ch.movable());
            i.again();
            check(i.c.read().size() == 1 && i.c.kept().size() == 1 && i.c.scanned().contains(own) && i.scan().size() == all && i.scan().stream().allMatch(f -> f.skipped() == null), how + ": everything still loads, once, through one entry: " + i.c.read());
            i.d.choose("device", null);
            boolean inNew = i.all(to) > 0;   // moved there and not back: then that folder is the one used before
            check(i.found("Made.bwdevice") != null && i.c.read().stream().noneMatch(x -> i.c.names(x, own)) && i.c.read().size() == (inNew ? 1 : 0), how + ": the old folder chosen again leaves no entry for it: " + i.c.read());
            check(i.scan().size() == all, how + ": and everything still loads");
        }
        Inst u = new Inst("kept-user");
        Path a = u.dir("a"), b = u.dir("b"); u.c.target("device", a);
        Files.write(a.resolve("Made.bwdevice"), dev("Made", uuid()));
        DeviceFoldersTool.add(u.c, a);
        u.d.choose("device", b); u.d.prune();
        check(u.c.read().equals(List.of(a.toString())) && u.c.kept().isEmpty() && u.scan().size() == 1, "listed by the user already: one entry, theirs");
        u.d.choose("device", a); Files.delete(a.resolve("Made.bwdevice")); u.d.choose("device", b); u.d.prune();
        check(u.c.read().equals(List.of(a.toString())), "and it stays, chosen again or empty");
        Inst v = new Inst("kept-own");
        Path c = v.dir("c"), e = v.dir("e"); v.c.target("device", c);
        Files.write(c.resolve("Made.bwdevice"), dev("Made", uuid()));
        v.d.choose("device", e); check(v.c.kept().size() == 1, "added by Patchbay");
        DeviceFoldersTool.add(v.c, c); v.d.choose("device", c);
        check(v.c.kept().isEmpty() && v.c.read().equals(List.of(c.toString())), "then added by the user: it is theirs, and stays");
        Inst n = new Inst("kept-inside");
        Path out = n.dir("out"), in = Files.createDirectories(out.resolve("in")); n.c.target("device", out);
        n.source("ann/one", "A.bwdevice", dev("A", uuid())); Files.write(out.resolve("Made.bwdevice"), dev("Made", uuid()));
        Devices.FolderChange ch = n.d.choose("device", in); n.d.move(ch.movable());
        check(n.scan().size() == 2 && n.scan().stream().allMatch(f -> f.skipped() == null) && n.c.scanned().equals(List.of(out)), "a folder inside the old one: both load, scanned once");
        n.d.choose("device", out);
        check(n.c.read().isEmpty() && n.scan().size() == 2, "and back: covered, so no entry is left");
        n.d.choose("module", in); n.d.choose("module", null);
        check(n.c.read().isEmpty(), "a folder another one covers isn't added");
    }
}
