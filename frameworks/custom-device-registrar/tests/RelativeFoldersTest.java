package bml.nitro.internal;

import java.nio.file.Path;
import java.util.List;

/**
 * Relative Device Folders (Framework: Nitro Devices 1.5.0-dev.9 and later): an entry such as nitro/pitches-plus is read from
 * Patchbay's components folder; an absolute one is kept; one leading out of the components folder is left out.
 * From 1.9.0-dev.14, {@code ${settings}/...}, {@code ${components}/...} and {@code ${install}/...} (bml.api.Paths) are read
 * from those Patchbay folders, and an unknown one is left out.
 * Run against the release's helper.jar and patchbay-api.jar, with BML_MOD_CONFIG pointing at a properties file holding
 * {@code loader.components.path=<args[0]>}, {@code loader.settings.path=<args[2]>} and {@code loader.install.path=<args[3]>};
 * args[1] is any absolute folder. Prints RELATIVE_OK when every check passes.
 */
public final class RelativeFoldersTest {
    static int n, bad;
    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) {
        Path comp = Path.of(a[0]).toAbsolutePath().normalize();
        String abs = Path.of(a[1]).toAbsolutePath().normalize().toString();
        String back = java.io.File.separatorChar == '\\' ? "nitro\\oscilloscope" : "nitro/oscilloscope"; // a backslash separates folders on Windows alone
        List<String> out = RegistrarConfig.fromComponents(List.of("nitro/pitches-plus", back, abs, "../outside", "nitro/../nitro/x", "."));
        System.out.println(out);
        ok(out.get(0).equals(comp.resolve("nitro").resolve("pitches-plus").toString()), "nitro/pitches-plus -> components/nitro/pitches-plus: " + out.get(0));
        ok(out.get(1).equals(comp.resolve("nitro").resolve("oscilloscope").toString()), back + " -> components/nitro/oscilloscope: " + out.get(1));
        ok(out.get(2).equals(abs), "absolute kept as it is");
        ok(out.size() == 5, "../outside left out: " + out.size());
        ok(out.get(3).equals(comp.resolve("nitro").resolve("x").toString()), "normalised inside: " + out.get(3));
        ok(out.get(4).equals(comp.toString()), "\".\" is the components folder itself: " + out.get(4));
        Path settings = Path.of(a[2]).toAbsolutePath().normalize(), install = Path.of(a[3]).toAbsolutePath().normalize();
        List<String> tokens = RegistrarConfig.fromComponents(List.of("${settings}/mods/grid-device-builder/devices", "${components}/nitro/scope",
                "${install}", "${nowhere}/x", "${settings}/../outside"));
        System.out.println(tokens);
        ok(tokens.size() == 3, "an unknown folder and one leading out are left out: " + tokens.size());
        ok(tokens.get(0).equals(settings.resolve("mods/grid-device-builder/devices").toString()), "${settings}/... in the settings folder: " + tokens.get(0));
        ok(tokens.get(1).equals(comp.resolve("nitro/scope").toString()), "${components}/... in the components folder: " + tokens.get(1));
        ok(tokens.get(2).equals(install.toString()), "${install} is the install: " + tokens.get(2));
        System.out.println((bad == 0 ? "RELATIVE_OK " : "RELATIVE_FAIL ") + (n - bad) + "/" + n);
    }
}
