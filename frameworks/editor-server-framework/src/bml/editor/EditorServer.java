package bml.editor;

import java.util.Map;

import bml.editor.internal.Bitwig;
import bml.editor.internal.Browser;
import bml.editor.internal.Editors;
import bml.editor.internal.Server;

/**
 * Opens a mod's editor page in its Designer window: the mod's page already open in the browser (a page of the mod
 * that loads the shared editor core from this server, focused last; each mod has its own) switches to it, and Bitwig says "The Designer
 * window has been updated"; with none open, the default browser opens it in a new tab. The first call starts the
 * session's one server (loopback only, an ephemeral port, a fresh 128-bit token in every address); it stops when
 * Bitwig closes. Safe from any thread: the work is done on a thread of its own.
 *
 * <pre>
 * EditorServer.open("my-mod", "index.html", Map.of("device", id), context.widget());
 * </pre>
 */
public final class EditorServer {
    private static Server server;
    private static Throwable failure;

    private EditorServer() {
    }

    /** As {@link #open(String, String, Map, Object)} without a widget: no Copy URL if the browser can't be opened. */
    public static void open(String modId, String page, Map<String, String> params) {
        open(modId, page, params, null);
    }

    /**
     * Opens {@code page} (a path under the mod's {@code static.root}, such as {@code index.html}) with
     * {@code params} as its query. When the browser can't be opened, a notification gives the address,
     * with a Copy URL button that copies it to the clipboard of {@code widget}'s window (Bitwig's widget
     * object, as Actions and Menus' {@code ActionContext.widget()} gives it; may be {@code null}).
     *
     * @throws IllegalArgumentException when the mod has no editor with pages registered, or the page
     *                                  isn't a plain relative path
     * @throws IllegalStateException    when the server couldn't start
     */
    public static void open(String modId, String page, Map<String, String> params, Object widget) {
        if (page == null || page.isEmpty() || page.startsWith("/") || page.contains("\\")
                || java.util.Arrays.stream(page.split("/", -1)).anyMatch(s -> s.isEmpty() || s.equals(".") || s.equals("..")))
            throw new IllegalArgumentException("page must be a relative path inside the mod's static root: " + page);
        Server s = server();
        if (!s.hasRoot(modId) || modId.equals(Editors.FRAMEWORK)) throw new IllegalArgumentException("mod " + modId + " has no editor pages registered with " + Editors.FRAMEWORK);
        String url = s.url(modId, page, params);
        String logged = s.loggedUrl(modId, page, params);
        Thread t = new Thread(() -> {
            String reused = s.window().offer(modId, url);
            if (reused != null) {
                Editors.log("the Designer window " + (reused.equals("asking") ? "asks first (unsaved work) before it opens " : "opened ") + logged);
                try {
                    Bitwig.windowUpdated(reused.equals("asking"));
                } catch (Throwable e) {
                    Editors.log("the notification failed: " + e);
                }
            } else if (Browser.open(url)) {
                Editors.log("opened " + logged);
            } else {
                Editors.log("couldn't open the browser for " + logged + "; the address is offered in a notification");
                try {
                    Bitwig.couldNotOpen(url, widget);
                } catch (Throwable e) {
                    Editors.log("the notification failed too: " + e);
                }
            }
        }, "editor-server-browser");
        t.setDaemon(true);
        t.start();
    }

    private static synchronized Server server() {
        if (server != null) return server;
        if (failure != null) throw new IllegalStateException("the editor server couldn't start: " + failure.getMessage(), failure);
        try {
            server = Server.start(Editors.load(), Bitwig::onUiThread);
            return server;
        } catch (Throwable t) {
            failure = t;
            Editors.log("the editor server couldn't start: " + t);
            throw new IllegalStateException("the editor server couldn't start: " + t.getMessage(), t);
        }
    }
}
