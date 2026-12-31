package patchbay.loader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Function;

final class BmlPaths {
    /** Windows runs the .cmd scripts; every other platform runs the .sh scripts beside them. */
    static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    static final String SCRIPT_EXTENSION = WINDOWS ? ".cmd" : ".sh";
    /** macOS ("Mac OS X"): Bitwig is an app bundle, laid out unlike its Windows and Linux folders. */
    static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac");

    /** In an install's config folder: this install keeps its settings in its own folders, never the per-user one.
     *  patchbay_build.py suite writes it; a release doesn't have it. */
    static final String TEST_INSTALL_MARKER = "portable";

    /** Where components chosen in Patchbay were kept before 1.0 (the config or state folder); deleted when found. */
    static final String OLD_SELECTED_COMPONENTS = "selected-components.properties";

    /** Patchbay's own settings file, in the config folder; {@link #OLD_CONFIG_FILE} before 1.0 (renamed when found). */
    static final String CONFIG_FILE = "patchbay.properties", OLD_CONFIG_FILE = "bml.properties";
    /** The control jar (the window, the command line, the preparer), in loader/app; {@link #OLD_CONTROL_JAR} before 1.0. */
    static final String CONTROL_JAR = "patchbay.jar", OLD_CONTROL_JAR = "bml-control.jar";

    final Path root;
    /** True when settings live in the per-user folder; false when in this install's own folders. */
    final boolean perUser;
    final Path loader;
    final Path mods;
    final Path configDir;
    final Path stateDir;
    final Path configFile;
    final Path enabledModsFile;
    final Path currentSessionFile;
    final Path agentActiveSessionFile;
    final Path reportsDir;
    final Path launchScript;
    final Path runtimeDir;
    final Path buildInfoFile;
    final Path sessionsDir;
    final Path sessionExportsDir;

    BmlPaths(Path root) {
        this(root, perUserRootFor(root.toAbsolutePath().normalize()));
    }

    /** {@code perUserRoot}: the folder for what outlasts a release; null to keep it in this install's own folders. */
    BmlPaths(Path root, Path perUserRoot) {
        this.root = root.toAbsolutePath().normalize();
        this.perUser = perUserRoot != null;
        this.loader = this.root.resolve("loader");
        this.mods = this.root.resolve("mods");
        this.configDir = perUser ? perUserRoot : this.root.resolve("config");
        this.stateDir = this.root.resolve("state");
        this.configFile = configFile(configDir);
        this.enabledModsFile = (perUser ? configDir : stateDir).resolve("enabled-mods.properties");
        this.currentSessionFile = stateDir.resolve("current-session.properties");
        this.agentActiveSessionFile = loader.resolve("jvmti").resolve("active-session.txt");
        this.reportsDir = loader.resolve("jvmti").resolve("reports");
        this.launchScript = this.root.resolve("patchbay-launch" + SCRIPT_EXTENSION);
        this.runtimeDir = loader.resolve("mod-runtime");
        this.buildInfoFile = runtimeDir.resolve("build-info.txt");
        this.sessionsDir = this.root.resolve("sessions");
        this.sessionExportsDir = this.sessionsDir.resolve("exports");
    }

    /**
     * The settings file in {@code dir}: {@value #CONFIG_FILE}. A {@value #OLD_CONFIG_FILE} from before 1.0 is renamed
     * to it when it is the only one; when the rename fails, it is read where it is.
     */
    static Path configFile(Path dir) {
        Path now = dir.resolve(CONFIG_FILE), old = dir.resolve(OLD_CONFIG_FILE);
        if (Files.exists(now) || !Files.isRegularFile(old)) return now;
        try {
            Files.move(old, now, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            return now;
        } catch (IOException | RuntimeException ex) {
            return Files.exists(now) ? now : old;
        }
    }

    /** What the mod keeps: its settings and "preserve" resources, apart from the mod's folder. */
    Path modData(String modId) {
        return configDir.resolve("mods").resolve(modId);
    }

    /**
     * The per-user folder for this install, or null when it keeps its settings itself: a test install, marked
     * as one; a folder that isn't a Patchbay install, such as a test's temporary one; and an install that has been
     * unpacked into the per-user folder's own place, whose mods folder would be the same folder.
     */
    private static Path perUserRootFor(Path installRoot) {
        if (Files.exists(installRoot.resolve("config").resolve(TEST_INSTALL_MARKER))) return null;
        Path app = installRoot.resolve("loader").resolve("app");
        if (!Files.isRegularFile(app.resolve(CONTROL_JAR)) && !Files.isRegularFile(app.resolve(OLD_CONTROL_JAR))) return null;
        String os = System.getProperty("os.name", ""), home = System.getProperty("user.home", "");
        Path root = perUserRoot(os, System::getenv, home);
        if (root == null || root.toAbsolutePath().normalize().equals(installRoot)) return null;
        Path old = legacyPerUserRoot(os, System::getenv, home);
        if (old != null && !old.toAbsolutePath().normalize().equals(installRoot)) return moveOnce(old, root);
        return root;
    }

    /** Windows: %LOCALAPPDATA%/Patchbay. macOS: ~/Library/Application Support/Patchbay. Others: $XDG_CONFIG_HOME/patchbay, else ~/.config/patchbay. */
    static Path perUserRoot(String osName, Function<String, String> env, String home) {
        return userFolder(osName, env, home, "Patchbay", "patchbay");
    }
    /** Where the settings were before they moved to Patchbay's folder: the same places, named BML (bml on Linux). */
    static Path legacyPerUserRoot(String osName, Function<String, String> env, String home) {
        return userFolder(osName, env, home, "BML", "bml");
    }
    private static Path userFolder(String osName, Function<String, String> env, String home, String name, String linuxName) {
        String os = osName.toLowerCase(Locale.ROOT);
        boolean noHome = home == null || home.isBlank() || home.equals("?");
        if (os.contains("win")) {
            String local = env.apply("LOCALAPPDATA");
            if (local != null && local.matches("(?s)([A-Za-z]:[\\\\/]|\\\\\\\\).*")) return Path.of(local, name);
            return noHome ? null : Path.of(home, "AppData", "Local", name);
        }
        if (os.startsWith("mac")) return noHome ? null : Path.of(home, "Library", "Application Support", name);
        // The XDG spec: a variable that is unset, empty or not absolute is ignored.
        String xdg = env.apply("XDG_CONFIG_HOME");
        if (xdg != null && xdg.startsWith("/")) return Path.of(xdg, linuxName);
        return noHome ? null : Path.of(home, ".config", linuxName);
    }

    /**
     * The settings folder's move from BML's folder to Patchbay's, so that only one copy is ever kept:
     * <ul>
     * <li>only BML's exists: it is renamed to Patchbay's. When it can't be renamed (another drive, a file in use, no
     *     permission) it is copied into a temporary folder beside Patchbay's, every file checked against the original,
     *     the copy renamed into place, and BML's deleted;</li>
     * <li>both exist (Patchbay's is the one in use, BML's a copy left by an earlier version, or one whose delete
     *     failed): BML's is deleted.</li>
     * </ul>
     * A delete that fails is logged and tried again at the next start. What happens is logged in Patchbay's folder
     * ({@value #MOVE_LOG}). Returns Patchbay's folder; BML's when it could be neither renamed nor copied, so nothing is lost.
     */
    static Path moveOnce(Path old, Path root) {
        if (!Files.isDirectory(old) || Files.isSymbolicLink(old)) return root;
        clearLeftovers(root);
        if (Files.exists(root)) {
            rewritePaths(old, root); // an earlier version copied the folder and left paths into BML's in it
            removeOld(old, root, "both folders exist; " + root + " is the one in use");
            return root;
        }
        try {
            if (renameFailsForTests) throw new IOException("test: the rename fails");
            Files.move(old, root, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            moveLog(root, "moved " + old + " to " + root + " (renamed)");
            rewritePaths(old, root);
            return root;
        } catch (IOException | RuntimeException renameFailed) {
            if (Files.exists(root)) return root; // another Patchbay moved it first
            Path tmp = root.resolveSibling(root.getFileName() + ".copying-" + ProcessHandle.current().pid());
            try {
                copyTree(old, tmp);
                String differs = differs(old, tmp);
                if (differs != null) throw new IOException("the copy doesn't match: " + differs);
                try { Files.move(tmp, root, java.nio.file.StandardCopyOption.ATOMIC_MOVE); }
                catch (IOException taken) { if (!Files.exists(root)) throw taken; }
            } catch (IOException | RuntimeException copyFailed) {
                deleteQuietly(tmp);
                return Files.exists(root) ? root : old;
            }
            moveLog(root, "copied " + old + " to " + root + " and checked every file (the rename failed: " + renameFailed + ")");
            rewritePaths(old, root);
            removeOld(old, root, "copied across");
            return root;
        }
    }
    /**
     * Mods keep absolute paths into their own settings folder (Device Folders, panel choices, layouts). After the
     * move those still name BML's folder, so in Patchbay's folder's text files ({@code .json}, {@code .properties},
     * {@code .txt}; not {@code traces/}, which are records) BML's folder is replaced by Patchbay's wherever it begins
     * a path: written plainly, with backslashes doubled (JSON, properties), with forward slashes, and as Java's
     * properties writer spells it ({@code C\:\\...}). Case is ignored on Windows. Every other byte stays as it
     * was; each file changed is logged.
     */
    static void rewritePaths(Path old, Path root) {
        String from = old.toAbsolutePath().normalize().toString(), to = root.toAbsolutePath().normalize().toString();
        boolean windows = from.contains("\\") || System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        java.util.Map<String, String> forms = new java.util.LinkedHashMap<>();
        java.util.function.BiConsumer<String, String> add = (a, z) -> { if (!a.isEmpty()) forms.putIfAbsent(a, z); };
        add.accept(from.replace("\\", "\\\\").replace(":", "\\:"), to.replace("\\", "\\\\").replace(":", "\\:")); // properties writer
        add.accept(from.replace("\\", "\\\\"), to.replace("\\", "\\\\"));                                       // JSON, doubled backslashes
        add.accept(from, to);                                                                                     // plain
        add.accept(from.replace('\\', '/'), to.replace('\\', '/'));                                             // forward slashes
        java.util.List<java.util.Map.Entry<java.util.regex.Pattern, String>> subs = new java.util.ArrayList<>();
        for (var e : forms.entrySet()) {
            // Strings of the files' UTF-8 bytes read one byte a character, so every other byte is written back as it was.
            String needle = latin1(e.getKey()), with = latin1(e.getValue());
            subs.add(java.util.Map.entry(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(needle) + "(?![A-Za-z0-9._-])",
                windows ? java.util.regex.Pattern.CASE_INSENSITIVE : 0), java.util.regex.Matcher.quoteReplacement(with)));
        }
        Path traces = root.resolve("traces");
        try (java.util.stream.Stream<Path> all = Files.walk(root)) {
            for (Path f : all.filter(Files::isRegularFile).toList()) {
                String name = f.getFileName().toString().toLowerCase(Locale.ROOT);
                if (f.startsWith(traces) || name.equals(MOVE_LOG) || !(name.endsWith(".json") || name.endsWith(".properties") || name.endsWith(".txt"))) continue;
                try {
                    if (Files.size(f) > 16_000_000L) continue;
                    String text = new String(Files.readAllBytes(f), java.nio.charset.StandardCharsets.ISO_8859_1), was = text;
                    int n = 0;
                    for (var s : subs) {
                        java.util.regex.Matcher m = s.getKey().matcher(text);
                        StringBuilder out = new StringBuilder();
                        while (m.find()) { n++; m.appendReplacement(out, s.getValue()); }
                        m.appendTail(out);
                        text = out.toString();
                    }
                    if (text.equals(was)) continue;
                    Path tmp = f.resolveSibling(f.getFileName() + ".rewriting-" + ProcessHandle.current().pid());
                    Files.write(tmp, text.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
                    Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                    moveLog(root, "rewrote " + n + (n == 1 ? " path" : " paths") + " from " + old + " to " + root + " in " + root.relativize(f));
                } catch (IOException | RuntimeException ex) {
                    moveLog(root, "couldn't rewrite the paths in " + root.relativize(f) + ": " + ex);
                }
            }
        } catch (IOException | RuntimeException ex) {
            moveLog(root, "couldn't look for paths to rewrite: " + ex);
        }
    }
    private static String latin1(String s) {
        return new String(s.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.ISO_8859_1);
    }
    /** The log of the settings folder's move, in Patchbay's folder. */
    static final String MOVE_LOG = "settings-move.log";
    /** Tests only: the rename fails, as from one drive to another; the delete of BML's folder fails. */
    static boolean renameFailsForTests, deleteFailsForTests;
    private static void removeOld(Path old, Path root, String why) {
        long[] files = {0};
        try (java.util.stream.Stream<Path> all = Files.walk(old)) { all.filter(Files::isRegularFile).forEach(f -> files[0]++); }
        catch (IOException | RuntimeException ignored) { }
        if (!deleteFailsForTests) deleteQuietly(old);
        if (Files.exists(old)) moveLog(root, "couldn't delete " + old + " (" + why + "); it is tried again at the next start");
        else moveLog(root, "deleted " + old + ", " + files[0] + (files[0] == 1 ? " file" : " files") + " (" + why + ")");
    }
    /** Temporary copies left by a copy that stopped halfway (named .copying-<pid>; never used). */
    private static void clearLeftovers(Path root) {
        Path dir = root.getParent();
        if (dir == null || !Files.isDirectory(dir)) return;
        String prefix = root.getFileName() + ".copying-";
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toList()) if (p.getFileName().toString().startsWith(prefix) && Files.isDirectory(p)) deleteQuietly(p);
        } catch (IOException | RuntimeException ignored) { }
    }
    /** The first file that the copy doesn't hold as the original does (missing, or different bytes), or null. */
    private static String differs(Path from, Path to) throws IOException {
        try (java.util.stream.Stream<Path> all = Files.walk(from)) {
            for (Path p : all.toList()) {
                if (Files.isSymbolicLink(p) || !Files.isRegularFile(p)) continue;
                String rel = from.relativize(p).toString();
                Path t = to.resolve(rel);
                if (!Files.isRegularFile(t) || Files.size(t) != Files.size(p) || Files.mismatch(p, t) != -1) return rel;
            }
        }
        return null;
    }
    private static void moveLog(Path root, String line) {
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve(MOVE_LOG), java.time.LocalDateTime.now().withNano(0) + " " + line + System.lineSeparator(),
                java.nio.charset.StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException ignored) { }
    }
    private static void copyTree(Path from, Path to) throws IOException {
        try (java.util.stream.Stream<Path> all = Files.walk(from)) {
            for (Path p : all.toList()) {
                if (Files.isSymbolicLink(p)) continue;
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else Files.copy(p, t, java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
    }
    private static void deleteQuietly(Path dir) {
        if (!Files.exists(dir)) return;
        try (java.util.stream.Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        } catch (IOException | RuntimeException ignored) { }
    }

    static BmlPaths fromRuntime() {
        String explicit = System.getProperty("patchbay.root");
        if (explicit == null || explicit.isBlank()) explicit = System.getProperty("bml.root"); // launchers from before 1.0
        if (explicit != null && !explicit.isBlank()) {
            return new BmlPaths(Path.of(explicit));
        }
        try {
            Path jar = Path.of(BmlPaths.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path p = jar.toAbsolutePath().normalize();
            if (java.nio.file.Files.isRegularFile(p)) {
                // <root>/loader/app/patchbay.jar
                Path app = p.getParent();
                Path loader = app == null ? null : app.getParent();
                Path root = loader == null ? null : loader.getParent();
                if (root != null) return new BmlPaths(root);
            }
        } catch (Exception ignored) {
        }
        return new BmlPaths(Path.of("."));
    }
}
