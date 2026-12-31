package patchbay.loader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class EnabledModStore {
    private final BmlPaths paths;
    EnabledModStore(BmlPaths paths) { this.paths = paths; }

    Map<String,Boolean> load(List<ModInfo> mods) throws IOException { return load(mods, Set.of()); }

    /** A mod with no saved tick (newly found) starts ticked, unless it is in {@code cantLoad} (not available on
     *  the installed Bitwig, or with an error of its own), so finding one never blocks Load. */
    Map<String,Boolean> load(List<ModInfo> mods, Set<String> cantLoad) throws IOException {
        Properties p = new Properties();
        if (Files.isRegularFile(paths.enabledModsFile)) {
            try (Reader r = Files.newBufferedReader(paths.enabledModsFile, StandardCharsets.UTF_8)) { p.load(r); }
        }
        LinkedHashMap<String,Boolean> out = new LinkedHashMap<>();
        for (ModInfo mod : mods) {
            String raw = p.getProperty("mod." + mod.id());
            out.put(mod.id(), raw == null ? !cantLoad.contains(mod.id()) : Boolean.parseBoolean(raw));
        }
        return out;
    }

    /** The IDs that have a saved tick; a mod without one is newly found. */
    Set<String> saved() throws IOException {
        Properties p = new Properties();
        if (Files.isRegularFile(paths.enabledModsFile)) {
            try (Reader r = Files.newBufferedReader(paths.enabledModsFile, StandardCharsets.UTF_8)) { p.load(r); }
        }
        Set<String> ids = new HashSet<>();
        for (String k : p.stringPropertyNames()) if (k.startsWith("mod.")) ids.add(k.substring(4));
        return ids;
    }

    /** Keeps the ticks of mods not in {@code state}: another copy of Patchbay may have them, and they aren't newly found there. */
    void save(Map<String,Boolean> state) throws IOException {
        Files.createDirectories(paths.enabledModsFile.getParent());
        Properties p = new Properties();
        if (Files.isRegularFile(paths.enabledModsFile)) {
            try (Reader r = Files.newBufferedReader(paths.enabledModsFile, StandardCharsets.UTF_8)) { p.load(r); }
        }
        state.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> p.setProperty("mod." + e.getKey(), Boolean.toString(Boolean.TRUE.equals(e.getValue()))));
        try (Writer w = Files.newBufferedWriter(paths.enabledModsFile, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            p.store(w, "Patchbay enabled mod state. New discovered mods default to enabled.");
        }
    }
}
