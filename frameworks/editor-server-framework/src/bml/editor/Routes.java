package bml.editor;

import java.nio.file.Path;

/**
 * Where a mod declares its JSON routes. A route {@code name} is served at {@code api/<name>} beside the
 * mod's editor pages: a page at {@code index.html} reaches it as {@code fetch("api/<name>")}. Names are
 * letters, digits, {@code -}, {@code _} and {@code /}; each name once per method.
 */
public interface Routes {
    /** A GET route. Its handler runs on one of the server's threads. */
    Routes get(String name, Handler handler);

    /**
     * A POST route: a JSON body from one of the mod's own pages (see the README for what the server
     * checks). Its handler runs on one of the server's threads.
     */
    Routes post(String name, Handler handler);

    /**
     * A POST route whose handler runs on Bitwig's UI thread, for one that reads or changes Bitwig's
     * model. The request waits for it, up to 10 seconds (then 504).
     */
    Routes postOnUiThread(String name, Handler handler);

    /**
     * A POST route that shows {@code folder} in the system's file manager (Explorer, Finder, the Linux
     * desktop's), making it first when it isn't there. The folder is fixed here: nothing in the request
     * is read, so a page can't choose what is opened. Answers {@code {"ok":true}}, or an error when the
     * folder can't be made or the file manager can't be started.
     */
    Routes folder(String name, Path folder);
}
