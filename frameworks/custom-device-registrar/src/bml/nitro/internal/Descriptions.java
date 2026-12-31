package bml.nitro.internal;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import bitwig.obf.Cal; // a text Bitwig shows, in its forms (label, tooltip...)
import bitwig.obf.iG; // the device descriptions (bundle "Device-descriptions")
import bitwig.obf.iJ; // the modulator descriptions (bundle "Modulator-descriptions")
import bitwig.obf.iK; // the module descriptions (bundle "Module-descriptions")
import bitwig.obf.sO3; // a literal text
import bitwig.obf.uJF; // a translation bundle

/**
 * Descriptions from the file. Bitwig shows a device's, modulator's or module's description (in the
 * Inspector and the browser) only from its own translation bundles, looked up by the name in the
 * file's metadata ({@code device_name}). A file of the user's or a mod's has no entry there, so it shows
 * none. For a name that belongs to a file the framework registered, and that Bitwig's bundle has no
 * entry for, the lookup returns the file's own metadata {@code device_description}. Bitwig's own text
 * always wins, even for a file with the same name as one of Bitwig's.
 */
public final class Descriptions {
    /** DEVICE, MODULATOR or MODULE -> metadata device_name -> metadata device_description. */
    private static volatile Map<String, Map<String, String>> byKind = Map.of();

    private Descriptions() {
    }

    /** Bitwig looked up a module's description by name ({@code text}): the file's own when Bitwig has none. */
    public static Cal module(Cal text, String name) {
        String own = forName("MODULE", name);
        if (own == null) return text;
        try {
            return inBundle(iK.MRY, iK.Hnt(name)) ? text : literal(own);
        } catch (Throwable t) {
            RegistrarConfig.report("module description", t);
            return text;
        }
    }

    /** Bitwig looked up a device's description by name ({@code text}): the file's own when Bitwig has none. */
    public static Cal device(Cal text, String name) {
        String own = forName("DEVICE", name);
        if (own == null) return text;
        try {
            return inBundle(iG.cfM, iG.Hnt(name)) ? text : literal(own);
        } catch (Throwable t) {
            RegistrarConfig.report("device description", t);
            return text;
        }
    }

    /** Bitwig looked up a modulator's description by name ({@code text}): the file's own when Bitwig has none. */
    public static Cal modulator(Cal text, String name) {
        String own = forName("MODULATOR", name);
        if (own == null) return text;
        try {
            return inBundle(iJ.cfM, iJ.Hnt(name)) ? text : literal(own);
        } catch (Throwable t) {
            RegistrarConfig.report("modulator description", t);
            return text;
        }
    }

    /** Whether Bitwig's bundle has a description for the key the lookup builds from the name. */
    static boolean inBundle(uJF bundle, String key) {
        if (bundle == null || key == null) return false;
        String value = bundle.cfM(key + ".desc", false);
        return value != null && !value.isEmpty();
    }

    /** Bitwig's literal text with both forms filled: the one-form constructor leaves the Inspector's form empty. */
    static Cal literal(String text) {
        return new sO3(text, text);
    }

    /** The registered file's description for a kind and metadata name, or null. */
    static String forName(String kind, String name) {
        if (name == null) return null;
        Map<String, String> names = byKind.get(kind);
        return names == null ? null : names.get(name);
    }

    /**
     * Makes the descriptions those of the registered entries, in registration order (the first of a
     * kind and name wins), as the scan in {@code config} read them from each entry's current file.
     */
    static void update(List<RegistrarConfig.Entry> registered, Map<UUID, File> files, RegistrarConfig config) {
        Map<String, Map<String, String>> next = new HashMap<>();
        int count = 0;
        for (RegistrarConfig.Entry entry : registered) {
            DeviceScan.Found found = config.scanned(files.get(entry.uuid()));
            if (found == null || found.description() == null) continue;
            String name = found.deviceName() != null ? found.deviceName() : entry.name();
            if (next.computeIfAbsent(entry.kind(), k -> new HashMap<>()).putIfAbsent(name, found.description()) == null) count++;
        }
        Map<String, Map<String, String>> frozen = new HashMap<>();
        next.forEach((kind, names) -> frozen.put(kind, Map.copyOf(names)));
        byKind = Map.copyOf(frozen);
        RegistrarConfig.MOD.log("descriptions from files: " + count);
    }
}
