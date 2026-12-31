package bml.api;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Paths a mod keeps in its settings, written so they still work after Patchbay's folders move: a new
 * computer, another user name, an install unzipped somewhere else. A path inside one of Patchbay's
 * folders is saved relative to it, as a token and the rest with forward slashes:
 *
 * <ul>
 * <li>{@code ${settings}/...}: Patchbay's settings folder (each mod's data folder is {@code ${settings}/mods/<mod-id>});</li>
 * <li>{@code ${components}/...}: Patchbay's components folder ({@link Bml#componentsFolder()});</li>
 * <li>{@code ${install}/...}: the Patchbay install itself.</li>
 * </ul>
 *
 * Any other path is saved as it is, absolute. Save with {@link #portable}, read with {@link #resolve}:
 *
 * <pre>{@code
 * MOD.settings().put("folder", Paths.portable(chosen));
 * Path folder = Paths.resolve(MOD.settings().get("folder", ""));
 * }</pre>
 *
 * {@link #resolve} also reads what was saved before: absolute paths as they are, and a plain relative
 * path from the components folder. A value saved absolute is written in the new form the next time
 * the mod saves it. Loader 0.37.0-dev.47 or later.
 */
public final class Paths {
    /** The tokens, and the bindings naming their folders. When folders nest, the innermost one is used. */
    private static final String[] NAMES = {"settings", "components", "install"};
    private static final String[] KEYS = {"loader.settings.path", "loader.components.path", "loader.install.path"};

    private Paths() {
    }

    /**
     * The path as it should be saved: relative to the innermost of Patchbay's folders it is inside
     * ({@code ${settings}/mods/my-mod/panels}), otherwise absolute. Null for null.
     */
    public static String portable(Path path) {
        return portable(path, bases());
    }

    /**
     * A saved path read back as an absolute path: a {@code ${...}} token's folder and the rest, an
     * absolute path as it is, and a plain relative one from the components folder. Null when it can't
     * be used: blank, an unknown token, a path leading out of its folder, or one that isn't a path.
     */
    public static Path resolve(String saved) {
        return resolve(saved, bases());
    }

    static String portable(Path path, Path[] bases) {
        if (path == null) return null;
        Path p = path.toAbsolutePath().normalize();
        int best = -1;
        for (int i = 0; i < bases.length; i++) {
            Path base = bases[i];
            if (base == null || !p.startsWith(base)) continue;
            if (best < 0 || base.getNameCount() > bases[best].getNameCount()) best = i;
        }
        if (best < 0) return p.toString();
        int skip = bases[best].getNameCount();
        String rest = p.getNameCount() > skip ? p.subpath(skip, p.getNameCount()).toString().replace('\\', '/') : "";
        return "${" + NAMES[best] + "}" + (rest.isEmpty() ? "" : "/" + rest);
    }

    static Path resolve(String saved, Path[] bases) {
        if (saved == null) return null;
        String s = saved.trim();
        if (s.isEmpty()) return null;
        try {
            if (s.startsWith("${")) {
                int end = s.indexOf('}');
                if (end < 0) return null;
                String name = s.substring(2, end), rest = s.substring(end + 1);
                int i = java.util.Arrays.asList(NAMES).indexOf(name);
                if (i < 0 || bases[i] == null) return null;
                if (rest.isEmpty()) return bases[i];
                if (rest.charAt(0) != '/' && rest.charAt(0) != '\\') return null;
                return inside(bases[i], rest.substring(1));
            }
            Path p = Path.of(s);
            if (p.isAbsolute() || p.getRoot() != null) return p.toAbsolutePath().normalize();
            return bases[1] == null ? null : inside(bases[1], s);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static Path inside(Path base, String relative) {
        Path p = base.resolve(relative).normalize();
        return p.startsWith(base) ? p : null;
    }

    /** Patchbay's folders, from its bindings; a folder it didn't name (an older Patchbay, or none) is null. */
    private static Path[] bases() {
        Path[] out = new Path[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            try {
                String v = Bml.binding(KEYS[i]);
                if (v != null) out[i] = Path.of(v).toAbsolutePath().normalize();
            } catch (RuntimeException e) {
                // not running under Patchbay, or a value that isn't a path: that folder is unknown
            }
        }
        return out;
    }
}
