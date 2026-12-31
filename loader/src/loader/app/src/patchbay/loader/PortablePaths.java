package patchbay.loader;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * The saved-path format of the mod API's {@code bml.api.Paths}, for what Patchbay itself writes into a
 * mod's files (Device folders): {@code ${settings}/...}, {@code ${components}/...} or {@code ${install}/...}
 * for a path inside one of Patchbay's folders (the innermost), otherwise absolute; read back with the
 * old forms too (absolute, and a plain relative path from the components folder). It must stay the same as
 * bml.api.Paths, which mods use in Bitwig: tests/PathsSmoke.java checks the two against each other.
 */
final class PortablePaths {
    private static final String[] NAMES = {"settings", "components", "install"};

    /** Patchbay's folders, in the order of {@link #NAMES}. */
    private final Path[] bases;

    PortablePaths(Path settings, Path components, Path install) {
        bases = new Path[]{norm(settings), norm(components), norm(install)};
    }

    /** The folders of the install whose mods folder this is. */
    static PortablePaths forMods(Path modsRoot) {
        Path root = modsRoot.toAbsolutePath().normalize().getParent();
        return new PortablePaths(new BmlPaths(root).configDir, root.resolve("components"), root);
    }

    private static Path norm(Path p) {
        return p == null ? null : p.toAbsolutePath().normalize();
    }

    Path components() {
        return bases[1];
    }

    /** The path as saved: relative to the innermost of Patchbay's folders it is in, otherwise absolute. */
    String portable(Path path) {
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

    /** A saved path as an absolute path; null when it can't be used (blank, unknown token, leading out, not a path). */
    Path resolve(String saved) {
        if (saved == null) return null;
        String s = saved.trim();
        if (s.isEmpty()) return null;
        try {
            if (s.startsWith("${")) {
                int end = s.indexOf('}');
                if (end < 0) return null;
                String name = s.substring(2, end), rest = s.substring(end + 1);
                int i = Arrays.asList(NAMES).indexOf(name);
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

    /** Which folder a saved path is kept relative to: "settings", "components" or "install" (also a plain relative
     *  path), the name in an unknown {@code ${...}}, or null when it is absolute. */
    static String base(String saved) {
        if (saved == null) return null;
        String s = saved.trim();
        if (s.startsWith("${")) {
            int end = s.indexOf('}');
            return end < 0 ? s.substring(2) : s.substring(2, end);
        }
        try {
            Path p = Path.of(s);
            return p.isAbsolute() || p.getRoot() != null ? null : "components";
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static Path inside(Path base, String relative) {
        Path p = base.resolve(relative).normalize();
        return p.startsWith(base) ? p : null;
    }
}
