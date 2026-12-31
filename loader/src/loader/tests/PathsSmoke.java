package patchbay.loader;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * bml.api.Paths (what mods use in Bitwig) and PortablePaths (what Patchbay writes into Device folders) give
 * the same answers: the same saved form for each path, and the same full path for each saved form, with
 * Patchbay's folders nested as in a test install (settings and components inside the install).
 *
 * <pre>java -cp "loader/app/patchbay.jar;loader/api/patchbay-api.jar;tests" patchbay.loader.PathsSmoke</pre>
 * Prints PATHS_SMOKE_OK.
 */
public final class PathsSmoke {
    public static void main(String[] args) throws Exception {
        Path install = Files.createTempDirectory("patchbay-paths").toAbsolutePath().normalize();
        Path settings = install.resolve("config"), components = install.resolve("components");
        Path elsewhere = Files.createTempDirectory("patchbay-elsewhere").toAbsolutePath().normalize();
        Path[] bases = {settings, components, install};
        PortablePaths loader = new PortablePaths(settings, components, install);
        Class<?> api = Class.forName("bml.api.Paths");
        Method portable = api.getDeclaredMethod("portable", Path.class, Path[].class);
        Method resolve = api.getDeclaredMethod("resolve", String.class, Path[].class);
        portable.setAccessible(true);
        resolve.setAccessible(true);

        List<String> failures = new ArrayList<>();
        Object[][] saves = {
            {settings.resolve("mods/plugin-panels-framework/panels"), "${settings}/mods/plugin-panels-framework/panels"},
            {components.resolve("nitro/oscilloscope"), "${components}/nitro/oscilloscope"},
            {install.resolve("nitro"), "${install}/nitro"},
            {settings, "${settings}"},
            {install, "${install}"},
            {settings.resolve("a/../b"), "${settings}/b"},
            {elsewhere.resolve("Devices"), elsewhere.resolve("Devices").toString()},
        };
        for (Object[] c : saves) {
            Path p = (Path) c[0];
            String a = (String) portable.invoke(null, p, bases), l = loader.portable(p);
            if (!c[1].equals(a) || !c[1].equals(l)) failures.add("portable " + p + ": api " + a + ", loader " + l + ", expected " + c[1]);
        }
        Object[][] reads = {
            {"${settings}/mods/plugin-panels-framework/panels", settings.resolve("mods/plugin-panels-framework/panels")},
            {"${components}/nitro/oscilloscope", components.resolve("nitro/oscilloscope")},
            {"${components}\\nitro\\oscilloscope", components.resolve("nitro/oscilloscope")},
            {"${install}", install},
            {"nitro/pitches-plus", components.resolve("nitro/pitches-plus")},
            {elsewhere.toString(), elsewhere},
            {"  " + elsewhere + "  ", elsewhere},
            {"${settings}/../x", null},
            {"nitro/../../outside", null},
            {"${nowhere}/x", null},
            {"${settings", null},
            {"${settings}x", null},
            {"", null},
            {"   ", null},
            {null, null},
        };
        for (Object[] c : reads) {
            String s = (String) c[0];
            Path a = (Path) resolve.invoke(null, s, bases), l = loader.resolve(s);
            if (!Objects.equals(c[1], a) || !Objects.equals(c[1], l)) failures.add("resolve " + s + ": api " + a + ", loader " + l + ", expected " + c[1]);
        }
        // every saved form reads back to the path it was saved from
        for (Object[] c : saves) {
            Path p = ((Path) c[0]).toAbsolutePath().normalize();
            if (!p.equals(loader.resolve(loader.portable(p)))) failures.add("round trip " + p);
        }
        Path[] none = new Path[3];
        if (!Objects.equals(portable.invoke(null, settings, none), settings.toString())) failures.add("api: with no folders known, a path is saved absolute");
        if (resolve.invoke(null, "${settings}/x", none) != null || resolve.invoke(null, "nitro/x", none) != null)
            failures.add("api: with no folders known, a relative form can't be read");
        Files.delete(install);
        Files.delete(elsewhere);
        if (!failures.isEmpty()) {
            failures.forEach(System.out::println);
            System.out.println("PATHS_SMOKE_FAIL " + failures.size());
            System.exit(1);
        }
        System.out.println("PATHS_SMOKE_OK " + (saves.length + reads.length) + " cases");
    }
}
