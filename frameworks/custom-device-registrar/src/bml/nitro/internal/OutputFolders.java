package bml.nitro.internal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Where mods save the devices, modulators and Grid modules they generate, one folder per kind for every mod. With
 * nothing chosen: the framework's own {@code generated/devices}, {@code generated/modules} and
 * {@code generated/modulators} (as Bitwig's library keeps its own: {@code devices/*.bwdevice}, {@code modules/*.bwmodule},
 * {@code modulators/*.bwmodulator}), in its folder in Patchbay's settings folder. The folder the user chose in Patchbay's
 * Device Folders for a kind ({@code "save_to"}, absolute or {@code ${settings}/...}) takes its place; one that isn't
 * there falls back. The three save folders are scanned in their own right, before the additional folders
 * ({@link #scanned}), whether or not they are listed.
 *
 * <p>Files are saved into the folder itself, so two mods can name the same file: {@link #claim} refuses a name already
 * there unless that mod wrote it and it is unchanged since. Every write is recorded ({@code written.json}: path, mod,
 * SHA-256), and {@link #removeIfUnchanged} deletes only a file the mod wrote and nobody changed.
 */
public final class OutputFolders {
    private OutputFolders() { }
    static final Map<String, String> EXT = Map.of("device", ".bwdevice", "module", ".bwmodule", "modulator", ".bwmodulator");

    /** The framework's own folder (its config's). */
    static Path data() { return RegistrarConfig.MOD.resource("config").toAbsolutePath().normalize().getParent(); }

    /** The framework's own folder for generated files, always scanned. */
    static Path generated(Path data) { return data.resolve("generated"); }

    static String kind(String kind) {
        String k = kind == null ? "" : kind.toLowerCase(Locale.ROOT);
        if (!EXT.containsKey(k)) throw new IllegalArgumentException("kind must be device, modulator or module: " + kind);
        return k;
    }

    /** The folder for files of {@code kind} now, created. */
    public static Path folder(String kind) throws IOException { return folder(data(), kind, RegistrarConfig.MOD::log); }

    static Path folder(Path data, String kind, Consumer<String> log) throws IOException {
        String k = kind(kind);
        Path target = chosen(data.resolve("config.json"), k, log);
        Path out = target != null ? target : generated(data).resolve(k + "s");
        Files.createDirectories(out);
        return out;
    }

    /** The three save folders that exist, devices, modules, modulators, without repeats: scanned before the listed folders. */
    static List<String> scanned(Path data, Consumer<String> log) {
        List<String> out = new ArrayList<>();
        for (String k : List.of("device", "module", "modulator")) {
            Path chosen = chosen(data.resolve("config.json"), k, log);
            Path p = chosen != null ? chosen : generated(data).resolve(k + "s");
            if (Files.isDirectory(p) && !out.contains(p.toString())) out.add(p.toString());
        }
        return out;
    }

    /** The folder chosen for {@code kind}, as an existing absolute folder, or null. */
    static Path chosen(Path config, String kind, Consumer<String> log) {
        try {
            if (!Files.isRegularFile(config)) return null;
            Object parsed = RegistrarConfig.parseJson(Files.readString(config, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> raw)) return null;
            Map<String, Object> root = RegistrarConfig.stringObjectMap(raw, "config root");
            if (!(root.get("save_to") instanceof Map<?, ?> saveTo) || !(saveTo.get(kind) instanceof String entry) || entry.isBlank()) return null;
            List<String> resolved = RegistrarConfig.fromComponents(List.of(entry));
            if (resolved.isEmpty()) return null;
            Path p = Path.of(resolved.get(0));
            if (!Files.isDirectory(p)) { log.accept("save_to " + kind + ": " + p + " isn't there, using the framework's own folder"); return null; }
            return p;
        } catch (Exception e) {
            log.accept("save_to can't be read: " + e.getMessage());
            return null;
        }
    }

    /** Where {@code modId} may write {@code fileName} of {@code kind} now: refused when the name is taken by a file it didn't write, or changed since. */
    public static Path claim(String modId, String kind, String fileName) throws IOException { return claim(data(), modId, kind, fileName, RegistrarConfig.MOD::log); }

    static synchronized Path claim(Path data, String modId, String kind, String fileName, Consumer<String> log) throws IOException {
        modId(modId);
        String k = kind(kind);
        if (fileName == null || fileName.isBlank() || fileName.contains("/") || fileName.contains("\\") || fileName.startsWith(".") || !fileName.toLowerCase(Locale.ROOT).endsWith(EXT.get(k)))
            throw new IllegalArgumentException("not a " + k + " file name: " + fileName);
        Path p = folder(data, k, log).resolve(fileName).toAbsolutePath().normalize();
        if (Files.exists(p) && !unchanged(data, modId, p))
            throw new FileAlreadyExistsException(p.toString(), null, "already there, and not as " + modId + " saved it: rename yours, or move that file");
        return p;
    }

    /** Records that {@code modId} wrote {@code file} (now, as it is). */
    public static void written(String modId, Path file) throws IOException { written(data(), modId, file); }

    static synchronized void written(Path data, String modId, Path file) throws IOException {
        modId(modId);
        Map<String, Object> all = read(data);
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("mod", modId); e.put("sha256", sha(file));
        all.put(file.toAbsolutePath().normalize().toString(), e);
        write(data, all);
    }

    /** The files {@code modId} wrote that are still there, in the order written. */
    public static List<Path> writtenBy(String modId) { return writtenBy(data(), modId); }

    static synchronized List<Path> writtenBy(Path data, String modId) {
        List<Path> out = new ArrayList<>();
        try {
            for (var e : read(data).entrySet())
                if (e.getValue() instanceof Map<?, ?> m && modId.equals(m.get("mod")) && Files.isRegularFile(Path.of(e.getKey()))) out.add(Path.of(e.getKey()));
        } catch (IOException ignored) { }
        return out;
    }

    /** Deletes {@code file} if {@code modId} wrote it and it is unchanged since; else leaves it. Whether it went. */
    public static boolean removeIfUnchanged(String modId, Path file) throws IOException { return removeIfUnchanged(data(), modId, file); }

    static synchronized boolean removeIfUnchanged(Path data, String modId, Path file) throws IOException {
        Path p = file.toAbsolutePath().normalize();
        if (!Files.isRegularFile(p) || !unchanged(data, modId, p)) return false;
        Files.delete(p);
        Map<String, Object> all = read(data);
        all.remove(p.toString());
        write(data, all);
        return true;
    }

    private static boolean unchanged(Path data, String modId, Path p) throws IOException {
        Object e = read(data).get(p.toString());
        return e instanceof Map<?, ?> m && modId.equals(m.get("mod")) && sha(p).equals(m.get("sha256"));
    }

    private static void modId(String modId) {
        if (modId == null || !modId.matches("[a-z0-9][a-z0-9._-]*")) throw new IllegalArgumentException("not a mod ID: " + modId);
    }

    private static String sha(Path file) throws IOException {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }

    private static Map<String, Object> read(Path data) throws IOException {
        Path f = data.resolve("written.json");
        if (!Files.isRegularFile(f)) return new LinkedHashMap<>();
        try {
            Object parsed = RegistrarConfig.parseJson(Files.readString(f, StandardCharsets.UTF_8));
            Map<String, Object> out = new LinkedHashMap<>();
            if (parsed instanceof Map<?, ?> m && m.get("files") instanceof Map<?, ?> files)
                for (var e : files.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
            return out;
        } catch (RuntimeException e) { throw new IOException("written.json can't be read: " + e.getMessage(), e); }
    }

    private static void write(Path data, Map<String, Object> all) throws IOException {
        StringBuilder b = new StringBuilder("{\n  \"schema_version\": 1,\n  \"files\": {");
        boolean first = true;
        for (var e : all.entrySet()) {
            if (!(e.getValue() instanceof Map<?, ?> m)) continue;
            b.append(first ? "\n" : ",\n").append("    ").append(q(e.getKey())).append(": {\"mod\": ").append(q(String.valueOf(m.get("mod"))))
                    .append(", \"sha256\": ").append(q(String.valueOf(m.get("sha256")))).append("}");
            first = false;
        }
        b.append(first ? "}\n}\n" : "\n  }\n}\n");
        Files.createDirectories(data);
        Path f = data.resolve("written.json"), tmp = data.resolve(".written.json.tmp");
        Files.writeString(tmp, b, StandardCharsets.UTF_8);
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
