package patchbay.loader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Device Folders' save folders ("save_to" in Framework: Nitro Devices' config, 0.37.0-dev.51): one folder per kind
 * (devices, modules, modulators) where mods save what they make, chosen apart from the list of additional folders: a
 * chosen folder isn't added to the list, and removing a listed folder leaves the save folders alone. With none chosen,
 * the framework's own generated/<kind>s. In a scratch install (config/portable) with the framework's real manifest.
 *
 * <pre>java -cp "loader/app/patchbay.jar;tests" patchbay.loader.FolderTargetsSmoke &lt;custom-device-registrar mod.json&gt;</pre>
 * Prints FOLDER_TARGETS_SMOKE_OK.
 */
public final class FolderTargetsSmoke {
    static int bad;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }

    static Path file(Path install) throws Exception {
        try (var s = Files.walk(install.resolve("config"))) { return s.filter(p -> p.getFileName().toString().equals("config.json")).findFirst().orElseThrow(); }
    }

    public static void main(String[] args) throws Exception {
        Path install = Files.createTempDirectory("patchbay-targets").toAbsolutePath().normalize();
        Files.createDirectories(install.resolve("config"));
        Files.writeString(install.resolve("config").resolve("portable"), "");
        Path mods = install.resolve("mods"), nd = mods.resolve("custom-device-registrar");
        Files.createDirectories(nd);
        Files.copy(Path.of(args[0]), nd.resolve("mod.json"));
        Path a = Files.createDirectories(install.resolve("config").resolve("devices").resolve("mine"));
        Path b = Files.createTempDirectory("patchbay-elsewhere").toAbsolutePath().normalize();
        FolderListConfig c = DeviceFoldersTool.config(mods);
        check(c != null, "the framework's Device Folders list is found");
        check(c.targets().isEmpty(), "nothing chosen: no save folders");
        c.target("device", a);
        check(c.ownFolder("modulator").equals(file(install).getParent().resolve("generated").resolve("modulators")), "the framework's own folder: generated/modulators beside its config");
        c.target("module", b);
        c.target("modulator", a);
        Map<String, String> t = c.targets();
        check(t.get("device").startsWith("${settings}") && t.get("device").equals(t.get("modulator")), "a folder in the settings folder is saved portable, one folder for two kinds: " + t);
        check(Path.of(c.absolute(t.get("module"))).equals(b), "a folder elsewhere is saved absolute: " + t.get("module"));
        check(c.read().isEmpty(), "choosing save folders adds nothing to the list");
        String json = Files.readString(file(install));
        check(json.contains("\"save_to\""), "stored in the framework's config.json");
        String ea = DeviceFoldersTool.add(c, a);
        DeviceFoldersTool.remove(c, ea);
        check(c.targets().equals(t) && c.read().isEmpty(), "adding and removing a listed folder leaves the save folders alone");
        c.target("device", b);
        check(t.get("module").equals(c.targets().get("device")), "choosing another folder changes that kind only");
        c.target("module", null);
        check(!c.targets().containsKey("module"), "back to the framework's own folder");
        c.target("device", null); c.target("modulator", null);
        check(c.targets().isEmpty() && !Files.readString(file(install)).contains("save_to"), "none chosen: the key goes");
        try { c.target("preset", b); check(false, "an unknown kind is refused"); } catch (IllegalArgumentException e) { check(true, "an unknown kind is refused"); }
        System.out.println(bad == 0 ? "FOLDER_TARGETS_SMOKE_OK" : "FOLDER_TARGETS_SMOKE_FAIL");
        if (bad != 0) System.exit(1);
    }
}
