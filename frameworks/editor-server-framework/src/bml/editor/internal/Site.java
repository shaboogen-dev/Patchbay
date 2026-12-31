package bml.editor.internal;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import bml.editor.Handler;
import bml.editor.Reply;
import bml.editor.Routes;

/** One registered mod's editor: its static root (or none) and its routes. */
public final class Site implements Routes {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");

    /** A declared route. */
    record Route(Handler handler, boolean uiThread) {
    }

    final String modId;
    final Path root; // null: routes only
    final Map<String, Route> gets = new LinkedHashMap<>();
    final Map<String, Route> posts = new LinkedHashMap<>();
    Predicate<Path> opener = Browser::openFolder; // the test's own in its place

    Site(String modId, Path root) {
        this.modId = modId;
        this.root = root;
    }

    @Override
    public Routes get(String name, Handler handler) {
        add(gets, name, handler, false);
        return this;
    }

    @Override
    public Routes post(String name, Handler handler) {
        add(posts, name, handler, false);
        return this;
    }

    @Override
    public Routes postOnUiThread(String name, Handler handler) {
        add(posts, name, handler, true);
        return this;
    }

    @Override
    public Routes folder(String name, Path folder) {
        if (folder == null || !folder.isAbsolute()) throw new IllegalArgumentException(modId + ": the folder of route " + name + " must be an absolute path");
        Path fixed = folder.normalize();
        add(posts, name, request -> { // the request itself is never read
            Files.createDirectories(fixed);
            return opener.test(fixed) ? Reply.json("{\"ok\":true}") : Reply.error(500, "The file manager couldn't be started. The folder is " + fixed);
        }, false);
        return this;
    }

    private void add(Map<String, Route> to, String name, Handler handler, boolean ui) {
        if (name == null || !NAME.matcher(name).matches()) throw new IllegalArgumentException(modId + ": invalid route name " + name);
        if (handler == null) throw new IllegalArgumentException(modId + ": route " + name + " has no handler");
        if (to.putIfAbsent(name, new Route(handler, ui)) != null) throw new IllegalArgumentException(modId + ": route " + name + " is declared twice");
    }
}
