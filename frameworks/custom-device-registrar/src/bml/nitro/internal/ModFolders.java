package bml.nitro.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import bml.api.Bml;

/**
 * The folders that enabled mods ship devices, modulators and modules in. A mod declares a registration
 * with this framework as its consumer, and its descriptor lists folders relative to the descriptor's
 * own folder (the mod's folder when the descriptor is at the mod's root):
 *
 * <pre>{"schema_version": 1, "folders": ["modules"]}</pre>
 *
 * The same descriptor may declare panel items ({@code "panel_items"}, see {@link PanelItemDeclarations}), with or
 * without folders.
 *
 * A folder must stay inside the descriptor's folder. A descriptor that can't be read, and a folder
 * that is absolute or leaves it, are logged and left out. The folders are scanned like the user's
 * Device Folders, after them; Patchbay passes only enabled mods' registrations, so a mod's files come
 * and go with the mod.
 */
final class ModFolders {
    static final String CONSUMER = "custom-device-registrar";

    private ModFolders() {
    }

    /** Every enabled mod's folders, in Patchbay's order (by mod ID, then registration ID). Never throws. */
    static List<String> list(Consumer<String> log) {
        List<Bml.Registration> registrations;
        try {
            registrations = Bml.registrations(CONSUMER);
        } catch (Throwable t) {
            log.accept("mods' folders can't be listed: " + t);
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Bml.Registration registration : registrations)
            for (String folder : folders(registration.modId(), registration.descriptor(), log))
                if (!out.contains(folder)) out.add(folder);
        return List.copyOf(out);
    }

    /** One descriptor's folders, as absolute paths. Never throws: problems are logged and give no folders. */
    static List<String> folders(String modId, Path descriptor, Consumer<String> log) {
        List<String> out = new ArrayList<>();
        try {
            Object parsed = RegistrarConfig.parseJson(Files.readString(descriptor, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> raw)) throw new IllegalStateException("the root must be a JSON object");
            Map<String, Object> root = RegistrarConfig.stringObjectMap(raw, "root");
            int schemaVersion = RegistrarConfig.optionalInt(root.get("schema_version"), 1, "schema_version");
            if (schemaVersion != 1) throw new IllegalStateException("unsupported schema_version: " + schemaVersion);
            if (!root.containsKey("folders")) {
                if (root.containsKey("panel_items")) return List.of(); // a registration of panel items only
                throw new IllegalStateException("it lists no \"folders\" (or \"panel_items\")");
            }
            Path base = descriptor.toAbsolutePath().normalize().getParent();
            for (String folder : RegistrarConfig.stringList(root.get("folders"), "folders")) {
                Path relative;
                try {
                    relative = Path.of(folder);
                } catch (RuntimeException e) {
                    log.accept("mod " + modId + ": skipping folder \"" + folder + "\", not a usable path");
                    continue;
                }
                Path resolved = base.resolve(relative).normalize();
                if (relative.isAbsolute() || relative.getRoot() != null || !resolved.startsWith(base)) {
                    log.accept("mod " + modId + ": skipping folder \"" + folder + "\", it must be inside the mod's folder");
                    continue;
                }
                out.add(resolved.toString());
            }
            log.accept("mod " + modId + " ships folders " + out);
        } catch (Throwable t) {
            log.accept("mod " + modId + ": " + descriptor + " can't be read, so its folders are left out: " + t.getMessage());
            return List.of();
        }
        return out;
    }
}
