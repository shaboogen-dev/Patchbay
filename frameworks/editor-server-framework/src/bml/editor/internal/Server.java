package bml.editor.internal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import bml.api.Bml;
import bml.editor.Reply;
import bml.editor.Request;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The one editor server of a Bitwig session: loopback only, an ephemeral port, and every path under
 * {@code /<token>/<mod-id>/}. A mod's static files are served from its root; {@code api/<name>} goes to
 * its routes. Every request passes {@link Gate} first.
 */
public final class Server {
    static final Bml.Mod LOG = Bml.mod("editor-server-framework");
    static final long UI_WAIT_S = 10;

    private final Map<String, Site> sites;
    private final Executor uiThread;
    private final String token;
    private final HttpServer http;
    private final ExecutorService workers;
    private final int port;
    private final Window window = new Window();

    /**
     * Starts a server for {@code sites} (by mod ID). {@code uiThread} runs the routes declared with
     * {@code postOnUiThread}. The server's threads are daemon threads, and a shutdown hook stops it.
     */
    public static Server start(Map<String, Site> sites, Executor uiThread) throws IOException {
        Server[] made = new Server[1];
        IOException[] failed = new IOException[1];
        // HttpServer's dispatcher thread takes the daemon status of the thread that starts it
        Thread starter = new Thread(() -> {
            try {
                made[0] = new Server(sites, uiThread);
            } catch (IOException e) {
                failed[0] = e;
            }
        }, "editor-server-start");
        starter.setDaemon(true);
        starter.start();
        try {
            starter.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while starting", e);
        }
        if (failed[0] != null) throw failed[0];
        Server s = made[0];
        Runtime.getRuntime().addShutdownHook(new Thread(s::stop, "editor-server-stop"));
        return s;
    }

    private Server(Map<String, Site> sites, Executor uiThread) throws IOException {
        this.sites = Map.copyOf(sites);
        this.uiThread = uiThread;
        byte[] secret = new byte[16]; // 128 bits
        new SecureRandom().nextBytes(secret);
        this.token = HexFormat.of().formatHex(secret);
        this.http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        AtomicInteger n = new AtomicInteger();
        this.workers = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "editor-server-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        http.setExecutor(workers);
        http.createContext("/", this::handle);
        http.start();
        this.port = http.getAddress().getPort();
        LOG.log("editor server started on 127.0.0.1:" + port + " for " + String.join(", ", this.sites.keySet()));
    }

    public int port() {
        return port;
    }

    /** For the framework's own test only. */
    String token() {
        return token;
    }

    public void stop() {
        try {
            http.stop(0);
        } finally {
            workers.shutdownNow();
            window.stop();
        }
    }

    /** The Designer window: the open page every open reuses. */
    public Window window() {
        return window;
    }

    public boolean serves(String modId) {
        return sites.containsKey(modId);
    }

    public boolean hasRoot(String modId) {
        Site s = sites.get(modId);
        return s != null && s.root != null;
    }

    /** The full address of a page, token included. */
    public String url(String modId, String page, Map<String, String> params) {
        return base() + "/" + token + path(modId, page, params);
    }

    /** The address as logged: the token left out. */
    public String loggedUrl(String modId, String page, Map<String, String> params) {
        return base() + "/<token>" + path(modId, page, params);
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }

    private static String path(String modId, String page, Map<String, String> params) {
        StringBuilder b = new StringBuilder("/").append(segment(modId));
        for (String s : page.split("/")) b.append('/').append(segment(s));
        if (params != null && !params.isEmpty()) {
            char sep = '?';
            for (var e : params.entrySet()) {
                b.append(sep).append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8))
                 .append('=').append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), StandardCharsets.UTF_8));
                sep = '&';
            }
        }
        return b.toString();
    }

    private static String segment(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // ---------- requests ----------

    private void handle(HttpExchange x) throws IOException {
        boolean kept = false; // a designer page's request waiting for an open (Window): closed when answered
        try {
            Headers out = x.getResponseHeaders();
            out.set("Cache-Control", "no-store");
            out.set("X-Content-Type-Options", "nosniff");
            out.set("Referrer-Policy", "no-referrer"); // the token never leaves in a Referer
            out.set("X-Frame-Options", "DENY");
            out.set("Cross-Origin-Resource-Policy", "same-origin");
            Headers in = x.getRequestHeaders();
            String method = x.getRequestMethod();
            String rawPath = x.getRequestURI().getRawPath();
            Gate.Refusal no = Gate.check(method, in.getFirst("Host"), in.getFirst("Origin"), in.getFirst("Content-Type"),
                    in.getFirst("Sec-Fetch-Site"), rawPath, token, port);
            if (no != null) {
                refuse(x, no.status(), no.why());
                return;
            }
            String rest = Gate.afterToken(rawPath, token); // <mod-id>/<path>
            int slash = rest.indexOf('/');
            Site site = slash < 0 ? null : sites.get(rest.substring(0, slash));
            String[] segments = slash < 0 ? null : Gate.segments(rest.substring(slash + 1));
            if (site == null || segments == null) {
                refuse(x, 404, "nothing at " + safe(rest));
                return;
            }
            if (site.modId.equals(Editors.FRAMEWORK) && segments.length == 3 && segments[0].equals("api") && segments[1].equals("window")) {
                kept = window(x, segments[2], method);
            } else if (segments.length > 1 && segments[0].equals("api")) {
                route(x, site, String.join("/", java.util.Arrays.copyOfRange(segments, 1, segments.length)), method);
            } else if ("GET".equals(method)) {
                file(x, site, segments);
            } else {
                refuse(x, 405, method + " to a file");
            }
        } catch (Throwable t) {
            LOG.log("editor server: a request failed", t);
        } finally {
            if (!kept) x.close();
        }
    }

    /**
     * The Designer window's two routes: GET {@code wait?id=&mod=&focus=} (kept open until an open or a timeout: returns
     * true) and POST {@code answer} with {@code {"id": ..., "result": "switched" | "asking"}}.
     */
    private boolean window(HttpExchange x, String name, String method) throws IOException {
        Map<String, String> q = query(x.getRequestURI().getRawQuery());
        if (name.equals("wait") && "GET".equals(method)) {
            String id = q.getOrDefault("id", "");
            if (!id.matches("[0-9a-z]{8,40}")) {
                refuse(x, 404, "a window wait without a page id");
                return false;
            }
            String mod = q.getOrDefault("mod", "");
            if (!sites.containsKey(mod) || mod.equals(Editors.FRAMEWORK)) {
                refuse(x, 404, "a window wait for no designer");
                return false;
            }
            long focus;
            try {
                focus = Long.parseLong(q.getOrDefault("focus", "0"));
            } catch (NumberFormatException e) {
                focus = 0;
            }
            window.waitFor(x, id, mod, focus);
            return true;
        }
        if (name.equals("answer") && "POST".equals(method)) {
            String body = body(x);
            java.util.regex.Matcher id = body == null ? null : java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-z]{8,40})\"").matcher(body);
            java.util.regex.Matcher result = body == null ? null : java.util.regex.Pattern.compile("\"result\"\\s*:\\s*\"(switched|asking)\"").matcher(body);
            if (id == null || !id.find() || !result.find()) {
                refuse(x, 404, "a window answer without its page id and result");
                return false;
            }
            window.answer(id.group(1), result.group(1));
            send(x, 200, "application/json; charset=utf-8", "{}".getBytes(StandardCharsets.UTF_8));
            return false;
        }
        refuse(x, 404, "no window route " + safe(name));
        return false;
    }

    private void route(HttpExchange x, Site site, String name, String method) throws IOException {
        boolean post = "POST".equals(method);
        Site.Route route = (post ? site.posts : site.gets).get(name);
        if (route == null) {
            refuse(x, 404, site.modId + " has no " + method + " route " + name);
            return;
        }
        String body = "";
        if (post) {
            body = body(x);
            if (body == null) {
                refuse(x, 413, "body over " + Gate.MAX_BODY + " bytes");
                return;
            }
        }
        Request request = new Request(name, query(x.getRequestURI().getRawQuery()), body);
        Reply reply;
        if (route.uiThread()) {
            CompletableFuture<Reply> done = new CompletableFuture<>();
            uiThread.execute(() -> {
                try {
                    done.complete(route.handler().handle(request));
                } catch (Throwable t) {
                    done.completeExceptionally(t);
                }
            });
            try {
                reply = done.get(UI_WAIT_S, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                reply = Reply.error(504, "Bitwig didn't answer in time");
            } catch (java.util.concurrent.ExecutionException e) {
                reply = failed(site, name, e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                reply = Reply.error(503, "interrupted");
            }
        } else {
            try {
                reply = route.handler().handle(request);
            } catch (Throwable t) {
                reply = failed(site, name, t);
            }
        }
        if (reply == null) reply = Reply.error(500, "the route gave no reply");
        send(x, reply.status(), "application/json; charset=utf-8", reply.json().getBytes(StandardCharsets.UTF_8));
    }

    private static Reply failed(Site site, String name, Throwable t) {
        LOG.log("route " + site.modId + "/" + name + " failed", t);
        return Reply.error(500, String.valueOf(t.getMessage()));
    }

    /** The body as UTF-8, or null when it is longer than {@link Gate#MAX_BODY}. */
    private static String body(HttpExchange x) throws IOException {
        String length = x.getRequestHeaders().getFirst("Content-Length");
        if (length != null) {
            try {
                if (Long.parseLong(length.trim()) > Gate.MAX_BODY) return null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        try (InputStream in = x.getRequestBody()) {
            byte[] b = in.readNBytes(Gate.MAX_BODY + 1);
            if (b.length > Gate.MAX_BODY) return null;
            return new String(b, StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            try {
                String k = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                out.putIfAbsent(k, v);
            } catch (IllegalArgumentException ignored) {
                // a malformed pair is left out
            }
        }
        return out;
    }

    private void file(HttpExchange x, Site site, String[] segments) throws IOException {
        if (site.root == null) {
            refuse(x, 404, site.modId + " has no pages");
            return;
        }
        Path root = site.root;
        Path file = root;
        for (String s : segments) file = file.resolve(s);
        file = file.normalize();
        // the guard: inside the root, also once links are followed
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            refuse(x, 404, "no file " + String.join("/", segments) + " in " + site.modId);
            return;
        }
        Path real = file.toRealPath();
        if (!real.startsWith(root.toRealPath())) {
            refuse(x, 404, "file " + String.join("/", segments) + " of " + site.modId + " leads outside its root");
            return;
        }
        send(x, 200, Mime.of(real.getFileName().toString()), Files.readAllBytes(real));
    }

    private static void refuse(HttpExchange x, int status, String why) throws IOException {
        LOG.log("editor server refused " + x.getRequestMethod() + " (" + status + "): " + why);
        send(x, status, "application/json; charset=utf-8", Reply.error(status, statusText(status)).json().getBytes(StandardCharsets.UTF_8));
    }

    private static String statusText(int status) {
        return switch (status) {
            case 403 -> "Forbidden";
            case 404 -> "Not found";
            case 405 -> "Method not allowed";
            case 413 -> "Too large";
            case 415 -> "Unsupported media type";
            default -> "Refused";
        };
    }

    private static void send(HttpExchange x, int status, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream o = x.getResponseBody()) {
                o.write(body);
            }
        }
    }

    /** A path for the log: never the token (it isn't in {@code rest}), and no control characters. */
    private static String safe(String s) {
        String clean = s.replaceAll("\\p{Cntrl}", "?");
        return clean.length() > 200 ? clean.substring(0, 200) + "..." : clean;
    }
}
