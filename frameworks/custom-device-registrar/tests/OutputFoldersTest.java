package bml.nitro.internal;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Where mods save what they generate (Framework: Nitro Devices 1.9.0-dev.22, NitroDevices.outputFolder / outputFile /
 * outputWritten / removeOutput): with nothing chosen, the framework's own generated/devices, generated/modules and
 * generated/modulators (as Bitwig's library keeps them); the folder chosen for a kind in Patchbay ("save_to", by the entry
 * listed or not) for that kind only, files straight in it; one that isn't there falls back. The
 * save folders are scanned first, each once. A name taken by a
 * file the mod didn't write, or changed since, is refused; only a file the mod wrote and nobody changed is removed.
 * Run as RelativeFoldersTest is (BML_MOD_CONFIG with loader.settings.path=<args[0]>, the other paths anywhere), against
 * the release's helper.jar and patchbay-api.jar. Prints OUTPUT_FOLDERS_OK when every check passes.
 */
public final class OutputFoldersTest {
    static int n, bad;
    static void ok(boolean c, String what) { n++; System.out.println((c ? "ok   " : "FAIL ") + what); if (!c) bad++; }

    public static void main(String[] a) throws Exception {
        Path settings = Path.of(a[0]).toAbsolutePath().normalize();
        Path data = settings.resolve("mods").resolve("custom-device-registrar"), config = data.resolve("config.json");
        Files.createDirectories(data);
        Path mine = Files.createDirectories(settings.resolve("devices").resolve("mine"));
        List<String> log = new ArrayList<>();
        ok(OutputFolders.folder(data, "device", log::add).equals(data.resolve("generated").resolve("devices")), "devices by default: generated/devices");
        ok(OutputFolders.folder(data, "Module", log::add).equals(data.resolve("generated").resolve("modules")), "modules by default: generated/modules");
        ok(OutputFolders.folder(data, "modulator", log::add).equals(data.resolve("generated").resolve("modulators")), "modulators by default: generated/modulators");
        ok(OutputFolders.scanned(data, log::add).equals(List.of(data.resolve("generated").resolve("devices").toString(), data.resolve("generated").resolve("modules").toString(), data.resolve("generated").resolve("modulators").toString())),
            "scanned with nothing chosen: the three own folders, devices, modules, modulators");
        Files.writeString(config, "{\"schema_version\": 1, \"folders\": [\"${settings}/devices/listed\"], \"save_to\": {\"device\": \"${settings}/devices/mine\", \"module\": \"${settings}/devices/gone\", \"modulator\": \"${settings}/devices/mine\"}}");
        ok(OutputFolders.folder(data, "device", log::add).equals(mine), "devices: straight into the chosen folder, though it isn't listed");
        ok(OutputFolders.folder(data, "module", log::add).equals(data.resolve("generated").resolve("modules")) && log.stream().anyMatch(s -> s.contains("isn't there")), "modules: a chosen folder that isn't there falls back");
        ok(OutputFolders.scanned(data, log::add).equals(List.of(mine.toString(), data.resolve("generated").resolve("modules").toString())),
            "scanned: each save folder once (one folder for devices and modulators), a gone one replaced by the own folder: " + OutputFolders.scanned(data, log::add));
        Path listed = Files.createDirectories(settings.resolve("devices").resolve("listed"));
        List<String> union = RegistrarConfig.saveFirst(config, List.of(listed.toString(), mine.toString()));
        ok(union.equals(List.of(mine.toString(), data.resolve("generated").resolve("modules").toString(), listed.toString())),
            "the scan: the save folders first, then the listed ones in order, none twice: " + union);
        Files.writeString(config, "{\"schema_version\": 1, \"folders\": [\"${settings}/devices/mine\"], \"save_to\": {\"device\": \"${settings}/devices/mine\"}}");
        ok(OutputFolders.folder(data, "modulator", log::add).equals(data.resolve("generated").resolve("modulators")), "modulators: nothing chosen");
        try { OutputFolders.folder(data, "preset", log::add); ok(false, "an unknown kind is refused"); } catch (IllegalArgumentException e) { ok(true, "an unknown kind is refused"); }

        // names: the folder is shared by every mod
        Path p = OutputFolders.claim(data, "mod-a", "device", "Pad.bwdevice", log::add);
        ok(p.equals(mine.resolve("Pad.bwdevice")), "a free name can be written");
        Files.writeString(p, "a1"); OutputFolders.written(data, "mod-a", p);
        ok(OutputFolders.claim(data, "mod-a", "device", "Pad.bwdevice", log::add).equals(p), "the mod's own unchanged file can be rewritten");
        try { OutputFolders.claim(data, "mod-b", "device", "Pad.bwdevice", log::add); ok(false, "another mod's name is refused"); } catch (FileAlreadyExistsException e) { ok(true, "another mod's name is refused"); }
        Files.writeString(mine.resolve("Hand.bwdevice"), "the user's");
        try { OutputFolders.claim(data, "mod-a", "device", "Hand.bwdevice", log::add); ok(false, "a file nobody recorded is refused"); } catch (FileAlreadyExistsException e) { ok(true, "a file nobody recorded is refused"); }
        try { OutputFolders.claim(data, "mod-a", "device", "Pad.bwmodule", log::add); ok(false, "the wrong extension is refused"); } catch (IllegalArgumentException e) { ok(true, "the wrong extension is refused"); }
        try { OutputFolders.claim(data, "mod-a", "device", "../x.bwdevice", log::add); ok(false, "a path is refused"); } catch (IllegalArgumentException e) { ok(true, "a path is refused"); }
        ok(OutputFolders.writtenBy(data, "mod-a").equals(List.of(p)) && OutputFolders.writtenBy(data, "mod-b").isEmpty(), "the record lists the mod's files");

        // removal: only the mod's own, unchanged
        ok(!OutputFolders.removeIfUnchanged(data, "mod-b", p) && Files.exists(p), "another mod can't remove it");
        Files.writeString(p, "edited by hand");
        ok(!OutputFolders.removeIfUnchanged(data, "mod-a", p) && Files.exists(p), "changed since: left");
        try { OutputFolders.claim(data, "mod-a", "device", "Pad.bwdevice", log::add); ok(false, "changed since: not overwritten"); } catch (FileAlreadyExistsException e) { ok(true, "changed since: not overwritten"); }
        ok(!OutputFolders.removeIfUnchanged(data, "mod-a", mine.resolve("Hand.bwdevice")), "a file it didn't write: left");
        Path q = OutputFolders.claim(data, "mod-a", "device", "Lead.bwdevice", log::add);
        Files.writeString(q, "a2"); OutputFolders.written(data, "mod-a", q);
        ok(OutputFolders.removeIfUnchanged(data, "mod-a", q) && !Files.exists(q) && !OutputFolders.writtenBy(data, "mod-a").contains(q), "its own unchanged file goes, and leaves the record");
        System.out.println((bad == 0 ? "OUTPUT_FOLDERS_OK " : "OUTPUT_FOLDERS_FAIL ") + (n - bad) + "/" + n);
        if (bad != 0) System.exit(1);
    }
}
