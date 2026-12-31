package bml.nitro.internal;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RegistrarConfigTest {
    public static void main(String[] args) {
        UUID scanned = UUID.randomUUID();
        UUID manual = UUID.randomUUID();
        UUID unmatched = UUID.randomUUID();
        Path nested = Path.of("first", "releases", "Chord Arp.bwdevice");
        Path renamed = Path.of("second", "build", "Built Name.bwdevice");
        RegistrarConfig config = RegistrarConfig.withScan(Map.of(), List.of(
            new RegistrarConfig.Entry(manual, "DEVICE", "Configured Name", List.of("arp"), null),
            new RegistrarConfig.Entry(unmatched, "MODULE", "Unmatched", List.of(), null)
        ), List.of(
            new DeviceScan.Found(scanned, "DEVICE", "Chord Arp", nested, "first"),
            new DeviceScan.Found(scanned, "DEVICE", "Duplicate", Path.of("second", "Duplicate.bwdevice"), "second"),
            new DeviceScan.Found(UUID.randomUUID(), "DEVICE", "Chord Arp", Path.of("second", "Chord Arp.bwdevice"), "second"),
            new DeviceScan.Found(manual, "MODULATOR", "Wrong Kind", Path.of("first", "Wrong Kind.bwmodulator"), "first"),
            new DeviceScan.Found(manual, "DEVICE", "Built Name", renamed, "second"),
            new DeviceScan.Found(manual, "DEVICE", "Later Build", Path.of("second", "Later Build.bwdevice"), "second")
        ));

        List<RegistrarConfig.Entry> expected = List.of(
            new RegistrarConfig.Entry(manual, "DEVICE", "Configured Name", List.of("arp"), renamed.toAbsolutePath()),
            new RegistrarConfig.Entry(unmatched, "MODULE", "Unmatched", List.of(), null),
            new RegistrarConfig.Entry(scanned, "DEVICE", "Chord Arp", List.of("chord arp"), nested.toAbsolutePath())
        );
        if (!config.entries().equals(expected)) throw new AssertionError(config.entries());
        if (!config.directories("DEVICE").equals(List.of("first", "second"))) throw new AssertionError(config.directories("DEVICE"));
        modFolders();
        descriptions();
    }

    /** A mod's descriptor: folders inside its folder are taken, absolute ones and ones that leave it are not. */
    static void modFolders() {
        try {
            Path mod = Files.createTempDirectory("nitro-mod");
            Path descriptor = mod.resolve("nitro-content.json");
            String absolute = mod.getRoot().resolve("abs").toString().replace(java.io.File.separatorChar, '/');
            Files.writeString(descriptor, "{\"schema_version\": 1, \"folders\": [\"modules\", \"../elsewhere\", \"" + absolute
                + "\", \"sub/../more\", \"modules\"]}");
            List<String> log = new ArrayList<>();
            List<String> folders = ModFolders.folders("test-mod", descriptor, log::add);
            List<String> expected = List.of(mod.resolve("modules").normalize().toString(), mod.resolve("more").normalize().toString());
            if (!folders.equals(expected)) throw new AssertionError(folders + " " + log);
            if (log.stream().filter(l -> l.contains("must be inside")).count() != 2) throw new AssertionError(log);
            Files.writeString(descriptor, "{\"folders\": \"modules\"}");
            if (!ModFolders.folders("test-mod", descriptor, log::add).isEmpty()) throw new AssertionError("a bad descriptor gave folders");
            Files.writeString(descriptor, "{\"schema_version\": 2, \"folders\": []}");
            if (!ModFolders.folders("test-mod", descriptor, log::add).isEmpty()) throw new AssertionError("schema 2 accepted");
            if (!ModFolders.folders("test-mod", mod.resolve("missing.json"), log::add).isEmpty()) throw new AssertionError("a missing descriptor gave folders");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    /** The description map: keyed by the metadata name per kind, registered entries only, the first of a name wins. */
    static void descriptions() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID(), e = UUID.randomUUID();
        RegistrarConfig config = RegistrarConfig.withScan(Map.of(), List.of(), List.of(
            new DeviceScan.Found(a, "MODULE", "A File", Path.of("m", "A File.bwmodule"), "m", "Shared Name", "first text"),
            new DeviceScan.Found(b, "MODULE", "B File", Path.of("m", "B File.bwmodule"), "m", "Shared Name", "second text"),
            new DeviceScan.Found(c, "DEVICE", "C", Path.of("m", "C.bwdevice"), "m", "Shared Name", "device text"),
            new DeviceScan.Found(d, "MODULE", "D", Path.of("m", "D.bwmodule"), "m", null, "no metadata name"),
            new DeviceScan.Found(e, "MODULE", "E", Path.of("m", "E.bwmodule"), "m", "Unregistered", "not registered")));
        List<RegistrarConfig.Entry> registered = config.entries().stream().filter(x -> !x.uuid().equals(e)).toList();
        Map<UUID, java.io.File> files = new java.util.HashMap<>();
        for (RegistrarConfig.Entry x : registered) files.put(x.uuid(), x.file().toFile());
        Descriptions.update(registered, files, config);
        check(Descriptions.forName("MODULE", "Shared Name"), "first text");
        check(Descriptions.forName("DEVICE", "Shared Name"), "device text");
        check(Descriptions.forName("MODULATOR", "Shared Name"), null);
        check(Descriptions.forName("MODULE", "D"), "no metadata name");
        check(Descriptions.forName("MODULE", "Unregistered"), null);
        check(Descriptions.forName("MODULE", "A File"), null);
        check(Descriptions.forName("MODULE", null), null);
    }

    static void check(String got, String want) {
        if (!java.util.Objects.equals(got, want)) throw new AssertionError("got " + got + ", want " + want);
    }
}
