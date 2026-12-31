package bml.editor.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

import bml.api.Bml;
import bml.editor.EditorProvider;

/** Every registered mod's editor, read from its registration's descriptor. */
public final class Editors {
    public static final String FRAMEWORK = "editor-server-framework";

    private Editors() {
    }

    public static void log(String message) {
        Server.LOG.log(message);
    }

    /**
     * The sites of every mod registered with the framework, and the framework's own (the shared editor core);
     * one that fails is logged and left out.
     */
    public static Map<String, Site> load() {
        Map<String, Site> out = new LinkedHashMap<>();
        try {
            out.put(FRAMEWORK, core(Server.LOG.resource("core")));
        } catch (Throwable t) {
            Server.LOG.log("the shared editor core isn't served", t);
        }
        for (Bml.Registration reg : Bml.registrations(FRAMEWORK)) {
            if (out.containsKey(reg.modId())) {
                Server.LOG.log("mod " + reg.modId() + ": registration " + reg.id() + " skipped: a mod has one editor");
                continue;
            }
            try {
                out.put(reg.modId(), site(reg.modId(), reg.descriptor()));
            } catch (Throwable t) {
                Server.LOG.log("mod " + reg.modId() + ": editor skipped", t);
            }
        }
        return out;
    }

    /**
     * The shared editor core: the files of the framework's {@code core} folder and nothing else, as a site of its
     * own under the framework's ID, so every check on a mod's files is on these too. No routes.
     */
    static Site core(Path folder) throws IOException {
        return new Site(FRAMEWORK, folder.toRealPath());
    }

    /** A site from a descriptor: {@code api.version=1}, optional {@code static.root} and {@code provider.class}. */
    static Site site(String modId, Path descriptor) throws Exception {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(descriptor)) {
            p.load(in);
        }
        if (!"1".equals(p.getProperty("api.version", "").trim()))
            throw new IllegalArgumentException("api.version must be 1 in " + descriptor);
        String rootName = p.getProperty("static.root", "").trim();
        Path root = null;
        if (!rootName.isEmpty()) {
            Path base = descriptor.toAbsolutePath().normalize().getParent();
            root = base.resolve(rootName).normalize();
            if (!root.startsWith(base)) throw new IllegalArgumentException("static.root " + rootName + " leaves the mod's folder");
            if (!Files.isDirectory(root)) throw new IllegalArgumentException("static.root " + root + " is not a folder");
            root = root.toRealPath();
        }
        Site site = new Site(modId, root);
        String className = p.getProperty("provider.class", "").trim();
        if (!className.isEmpty()) {
            Class<?> type = Class.forName(className, true, Editors.class.getClassLoader());
            ((EditorProvider) type.getConstructor().newInstance()).declare(site);
        }
        if (root == null && site.gets.isEmpty() && site.posts.isEmpty())
            throw new IllegalArgumentException(descriptor + " declares neither static.root nor routes");
        return site;
    }
}
