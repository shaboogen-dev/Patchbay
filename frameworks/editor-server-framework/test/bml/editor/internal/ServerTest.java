package bml.editor.internal;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import bml.editor.Reply;

/**
 * Offline test of the editor server's request filter, against a real server on loopback: the token,
 * the Host check, the POST checks (Origin, Sec-Fetch-Site, Content-Type, size), no CORS, the path
 * guard, the headers, and the routes. Raw sockets, so every header is exactly what the test sends.
 *
 *   python test/run_test.py   (from the framework's folder; builds and runs this)
 */
public final class ServerTest {
    private static int failures;
    private static int passed;

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("editor-server-test");
        Path mod = tmp.resolve("mod");
        Path root = Files.createDirectories(mod.resolve("editor"));
        Files.writeString(root.resolve("index.html"), "<p>hello</p>");
        Files.writeString(mod.resolve("secret.txt"), "outside the root");
        Files.writeString(tmp.resolve("descriptor-free.txt"), "x");

        Site site = new Site("test-mod", root.toRealPath());
        AtomicInteger posts = new AtomicInteger();
        List<String> uiRan = new ArrayList<>();
        site.get("echo", r -> Reply.json("{\"id\":" + Reply.quote(r.param("id")) + "}"));
        site.post("save", r -> { posts.incrementAndGet(); return Reply.json("{\"got\":" + r.body().length() + "}"); });
        site.postOnUiThread("ui", r -> { uiRan.add(Thread.currentThread().getName()); return Reply.json("{\"ui\":true}"); });
        List<Path> opened = java.util.Collections.synchronizedList(new ArrayList<>());
        boolean[] opens = { true };
        site.opener = p -> { opened.add(p); return opens[0]; };
        Path saved = tmp.toRealPath().resolve("data, mine").resolve("layouts"); // not there yet
        site.folder("open-folder", saved);
        site.get("boom", r -> { throw new IllegalStateException("kaboom"); });

        // the framework's own folder, as installed: the core is served, the rest of the folder isn't
        Path own = tmp.resolve("editor-server-framework");
        Path core = Files.createDirectories(own.resolve("core"));
        Files.writeString(core.resolve("base.js"), "window.core = 1;");
        Files.writeString(core.resolve("core.css"), "body { margin: 0 }");
        Files.createDirectories(core.resolve("sub"));
        Files.writeString(own.resolve("helper.jar"), "outside the core");
        boolean linked = link(core.resolve("out"), own);

        Server s = Server.start(Map.of("test-mod", site, Editors.FRAMEWORK, Editors.core(core)), r -> { Thread t = new Thread(r, "fake-ui"); t.start(); });
        int port = s.port();
        String tok = s.token();
        String host = "127.0.0.1:" + port;
        String origin = "http://" + host;
        String base = "/" + tok + "/test-mod/";

        // --- the URL the framework opens, and the logged one
        String url = s.url("test-mod", "index.html", Map.of("sheet", "a b&c"));
        check("url has the token", url.contains("/" + tok + "/test-mod/index.html?sheet=a+b%26c"));
        check("logged url has no token", !s.loggedUrl("test-mod", "index.html", Map.of()).contains(tok));
        check("token is 128 bits (32 hex)", tok.matches("[0-9a-f]{32}"));

        // --- token
        expect("GET with the token", get(port, base + "index.html", host), 200);
        expect("GET without a token", get(port, "/test-mod/index.html", host), 404);
        expect("GET with a wrong token", get(port, "/" + "0".repeat(32) + "/test-mod/index.html", host), 404);
        expect("GET with a token one char short", get(port, "/" + tok.substring(1) + "/test-mod/index.html", host), 404);
        expect("GET with the token as a prefix only", get(port, "/" + tok + "x/test-mod/index.html", host), 404);
        expect("GET of the server root", get(port, "/", host), 404);

        // --- Host
        expect("Host localhost:<port>", get(port, base + "index.html", "localhost:" + port), 200);
        expect("wrong Host (DNS rebinding)", get(port, base + "index.html", "evil.example:" + port), 403);
        expect("Host without the port", get(port, base + "index.html", "127.0.0.1"), 403);
        expect("Host with another port", get(port, base + "index.html", "127.0.0.1:" + (port + 1)), 403);
        String noHost = raw(port, "GET " + base + "index.html HTTP/1.1\r\nConnection: close\r\n\r\n");
        expect("no Host", noHost, status(noHost) == 400 ? 400 : 403); // 400: Java's own server refuses it first (25.0.5 does, 21 doesn't)

        // --- POST checks
        String json = "{\"a\":1}";
        expect("POST from the server's own page", post(port, base + "api/save", host, origin, "application/json", null, json), 200);
        expect("POST with charset", post(port, base + "api/save", host, origin, "application/json; charset=utf-8", null, json), 200);
        expect("POST Sec-Fetch-Site same-origin", post(port, base + "api/save", host, origin, "application/json", "same-origin", json), 200);
        int before = posts.get();
        expect("POST from a foreign Origin", post(port, base + "api/save", host, "http://evil.example", "application/json", null, json), 403);
        expect("POST from localhost Origin to 127.0.0.1 Host", post(port, base + "api/save", host, "http://localhost:" + port, "application/json", null, json), 403);
        expect("POST from another port's Origin", post(port, base + "api/save", host, "http://127.0.0.1:" + (port + 1), "application/json", null, json), 403);
        expect("POST from https Origin", post(port, base + "api/save", host, "https://" + host, "application/json", null, json), 403);
        expect("POST with Origin null", post(port, base + "api/save", host, "null", "application/json", null, json), 403);
        expect("POST without Origin", post(port, base + "api/save", host, null, "application/json", null, json), 403);
        expect("POST Sec-Fetch-Site cross-site", post(port, base + "api/save", host, origin, "application/json", "cross-site", json), 403);
        expect("POST Sec-Fetch-Site same-site", post(port, base + "api/save", host, origin, "application/json", "same-site", json), 403);
        expect("POST as a form", post(port, base + "api/save", host, origin, "application/x-www-form-urlencoded", null, "a=1"), 415);
        expect("POST as text/plain", post(port, base + "api/save", host, origin, "text/plain", null, json), 415);
        expect("POST with no Content-Type", post(port, base + "api/save", host, origin, null, null, json), 415);
        expect("POST without the token", post(port, "/test-mod/api/save", host, origin, "application/json", null, json), 404);
        expect("POST with a wrong token", post(port, "/" + "f".repeat(32) + "/test-mod/api/save", host, origin, "application/json", null, json), 404);
        expect("POST with a wrong Host", post(port, base + "api/save", "evil.example", "http://evil.example", "application/json", null, json), 403);
        check("no refused POST reached the route", posts.get() == before);
        // chunked, so the server reads up to its limit and the rest is only the closing chunk
        byte[] big = new byte[Gate.MAX_BODY + 1];
        java.util.Arrays.fill(big, (byte) 'x');
        byte[] chunked = concat((Integer.toHexString(big.length) + "\r\n").getBytes(StandardCharsets.US_ASCII), big, "\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        expect("POST over 2 MB", raw(port, "POST " + base + "api/save HTTP/1.1\r\nHost: " + host + "\r\nOrigin: " + origin
                + "\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n", chunked), 413);
        check("the oversized POST didn't reach the route", posts.get() == before);
        expect("POST to a file", post(port, base + "index.html", host, origin, "application/json", null, json), 405);

        // --- no CORS, no preflight
        String pre = raw(port, "OPTIONS " + base + "api/save HTTP/1.1\r\nHost: " + host + "\r\nOrigin: http://evil.example\r\n"
                + "Access-Control-Request-Method: POST\r\nConnection: close\r\n\r\n");
        expect("OPTIONS preflight", pre, 405);
        check("preflight has no Access-Control headers", !pre.toLowerCase().contains("access-control-"));
        String cross = raw(port, "GET " + base + "api/echo?id=1 HTTP/1.1\r\nHost: " + host + "\r\nOrigin: http://evil.example\r\nConnection: close\r\n\r\n");
        check("GET has no Access-Control headers", !cross.toLowerCase().contains("access-control-"));
        expect("PUT", raw(port, "PUT " + base + "api/save HTTP/1.1\r\nHost: " + host + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"), 405);
        expect("DELETE", raw(port, "DELETE " + base + "index.html HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n"), 405);

        // --- headers
        String ok = get(port, base + "index.html", host);
        String lower = ok.toLowerCase();
        check("Cache-Control: no-store", lower.contains("cache-control: no-store"));
        check("X-Content-Type-Options: nosniff", lower.contains("x-content-type-options: nosniff"));
        check("Referrer-Policy: no-referrer", lower.contains("referrer-policy: no-referrer"));
        check("X-Frame-Options: DENY", lower.contains("x-frame-options: deny"));
        check("html served as text/html", lower.contains("content-type: text/html; charset=utf-8"));
        check("refusals also no-store", get(port, "/nope", host).toLowerCase().contains("cache-control: no-store"));

        // --- path guard
        expect("..", get(port, base + "../secret.txt", host), 404);
        expect("encoded ..", get(port, base + "%2e%2e/secret.txt", host), 404);
        expect("encoded slash", get(port, base + "..%2fsecret.txt", host), 404);
        expect("encoded backslash", get(port, base + "..%5csecret.txt", host), 404);
        expect("double-encoded ..", get(port, base + "%252e%252e/secret.txt", host), 404);
        expect("absolute Windows path", get(port, base + "C:%5cWindows%5cwin.ini", host), 404);
        expect("NUL", get(port, base + "index.html%00.png", host), 404);
        expect("folder listing", get(port, base, host), 404);
        expect("another mod", get(port, "/" + tok + "/other-mod/index.html", host), 404);
        expect("malformed escape (refused by the HTTP parser)", get(port, base + "%zz", host), 400);

        // --- the shared editor core: the same checks as a mod's files, its own folder only
        String coreBase = "/" + tok + "/editor-server-framework/";
        String coreJs = get(port, coreBase + "base.js", host);
        expect("core script", coreJs, 200);
        check("core script is the core's file, as JavaScript", coreJs.endsWith("window.core = 1;") && coreJs.toLowerCase().contains("content-type: text/javascript; charset=utf-8"));
        check("core script: no-store, nosniff, no Access-Control", coreJs.toLowerCase().contains("cache-control: no-store")
                && coreJs.toLowerCase().contains("x-content-type-options: nosniff") && !coreJs.toLowerCase().contains("access-control-"));
        check("core stylesheet as CSS", get(port, coreBase + "core.css", host).toLowerCase().contains("content-type: text/css; charset=utf-8"));
        expect("core with Host localhost:<port>", get(port, coreBase + "base.js", "localhost:" + port), 200);
        expect("core without a token", get(port, "/editor-server-framework/base.js", host), 404);
        expect("core with a wrong token", get(port, "/" + "0".repeat(32) + "/editor-server-framework/base.js", host), 404);
        expect("core with a token one char short", get(port, "/" + tok.substring(1) + "/editor-server-framework/base.js", host), 404);
        expect("core with the token as a prefix only", get(port, "/" + tok + "x/editor-server-framework/base.js", host), 404);
        expect("core with a wrong Host", get(port, coreBase + "base.js", "evil.example:" + port), 403);
        expect("core: ..", get(port, coreBase + "../helper.jar", host), 404);
        expect("core: encoded ..", get(port, coreBase + "%2e%2e/helper.jar", host), 404);
        expect("core: encoded slash", get(port, coreBase + "..%2fhelper.jar", host), 404);
        expect("core: encoded backslash", get(port, coreBase + "..%5chelper.jar", host), 404);
        expect("core: double-encoded ..", get(port, coreBase + "%252e%252e/helper.jar", host), 404);
        expect("core: .. through a folder", get(port, coreBase + "sub/../../helper.jar", host), 404);
        expect("core: absolute Windows path", get(port, coreBase + "C:%5cWindows%5cwin.ini", host), 404);
        expect("core: to a mod's page through ..", get(port, coreBase + "../test-mod/index.html", host), 404);
        expect("core: NUL", get(port, coreBase + "base.js%00.css", host), 404);
        expect("core: the rest of the framework's folder", get(port, coreBase + "helper.jar", host), 404);
        expect("core: its folder", get(port, coreBase, host), 404);
        expect("core: a folder in it", get(port, coreBase + "sub", host), 404);
        expect("core: no file", get(port, coreBase + "nothing.js", host), 404);
        expect("core has no routes", get(port, coreBase + "api/echo", host), 404);
        expect("core takes no POST", post(port, coreBase + "base.js", host, origin, "application/json", null, json), 405);
        expect("core takes no POST to a route", post(port, coreBase + "api/save", host, origin, "application/json", null, json), 404);
        expect("core takes no POST from a foreign Origin", post(port, coreBase + "base.js", host, "http://evil.example", "application/json", null, json), 403);
        if (linked) expect("core: a link out of it", get(port, coreBase + "out/helper.jar", host), 404);
        else System.out.println("  skip  core: a link out of it (this system won't make one)");
        expect("a mod's page can't reach the core through ..", get(port, base + "../editor-server-framework/base.js", host), 404);

        // --- routes
        String echo = get(port, base + "api/echo?id=%3Cb%3E", host);
        expect("GET route", echo, 200);
        check("GET route gets its query, quoted safely", echo.contains("{\"id\":\"\\u003cb>\"}"));
        check("route answers application/json", echo.toLowerCase().contains("content-type: application/json; charset=utf-8"));
        expect("unknown route", get(port, base + "api/nothing", host), 404);
        expect("GET to a POST route", get(port, base + "api/save", host), 404);
        expect("throwing route", get(port, base + "api/boom", host), 500);
        expect("UI-thread route", post(port, base + "api/ui", host, origin, "application/json", null, json), 200);
        check("UI-thread route ran on the UI executor", uiRan.equals(List.of("fake-ui")));

        // --- real browser-style client (HttpURLConnection sets Host itself)
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        check("HttpURLConnection GET of the opened URL", c.getResponseCode() == 200);
        c.disconnect();

        // --- the server's threads are daemons
        boolean daemons = Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().startsWith("HTTP-Dispatcher") || t.getName().startsWith("editor-server-"))
                .allMatch(Thread::isDaemon);
        check("every server thread is a daemon", daemons);

        // --- the Designer windows (one per mod): an open goes to its mod's waiting page focused last, which answers; else a new tab
        String win = coreBase + "api/window/";
        long t0 = System.currentTimeMillis();
        check("no page open: the open makes a new tab, at once", s.window().offer("test-mod", "http://x/a") == null && System.currentTimeMillis() - t0 < 1000);
        expect("a wait without a page id", get(port, win + "wait", host), 404);
        java.util.concurrent.ExecutorService pages = java.util.concurrent.Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "test-page"); t.setDaemon(true); return t; });
        var older = pages.submit(() -> get(port, win + "wait?id=pageolder1&mod=test-mod&focus=1", host));
        var newer = pages.submit(() -> get(port, win + "wait?id=pagenewer1&mod=test-mod&focus=9", host));
        Thread.sleep(300);
        expect("a wait for no designer", get(port, win + "wait?id=pagenomod1&mod=editor-server-framework&focus=1", host), 404);
        t0 = System.currentTimeMillis();
        check("another designer's open doesn't take this designer's window", s.window().offer("other-mod", "http://x/z") == null && !older.isDone() && !newer.isDone() && System.currentTimeMillis() - t0 < 1000);
        var offered = pages.submit(() -> s.window().offer("test-mod", "http://x/b?c=d"));
        String got = newer.get(5, java.util.concurrent.TimeUnit.SECONDS);
        check("the page focused last gets the address", got.contains("{\"go\":\"http://x/b?c=d\"}") && !older.isDone());
        expect("its answer", post(port, win + "answer", host, origin, "application/json", "same-origin", "{\"id\":\"pagenewer1\",\"result\":\"asking\"}"), 200);
        check("the open gets the page's answer (asking: unsaved work)", "asking".equals(offered.get(5, java.util.concurrent.TimeUnit.SECONDS)));
        expect("an answer from another site", post(port, win + "answer", host, "http://evil.example", "application/json", "cross-site", "{\"id\":\"pagenewer1\",\"result\":\"switched\"}"), 403);
        var second = pages.submit(() -> s.window().offer("test-mod", "http://x/e"));
        String toOlder = older.get(5, java.util.concurrent.TimeUnit.SECONDS);
        check("the next open goes to the page still waiting", toOlder.contains("http://x/e"));
        t0 = System.currentTimeMillis();
        check("a page that doesn't answer: a new tab after the wait", second.get(10, java.util.concurrent.TimeUnit.SECONDS) == null && System.currentTimeMillis() - t0 >= 2000);
        pages.shutdownNow();

        // --- a mod's own folder, shown in the file manager: always the declared one
        String route = base + "api/open-folder?path=C%3A%5CWindows";
        String folderReply = post(port, route, host, origin, "application/json", null, "{\"path\":\"C:\\\\Windows\",\"folder\":\"..\"}");
        check("folder route: opens the declared folder, whatever the page sends", folderReply.contains("{\"ok\":true}") && opened.equals(List.of(saved)));
        check("folder route: the folder is made when it isn't there", Files.isDirectory(saved));
        opens[0] = false;
        String failed = post(port, route, host, origin, "application/json", null, "{}");
        check("folder route: a file manager that doesn't start is said", status(failed) == 500 && failed.contains("{\"error\":"));
        expect("folder route: another site can't", post(port, route, host, "http://evil.example", "application/json", null, "{}"), 403);
        check("folder route: only this page's two presses opened it", opened.equals(List.of(saved, saved)));
        int before2 = opened.size();
        expect("folder route: not by GET", get(port, base + "api/open-folder", host), 404);
        check("folder route: GET opened nothing", opened.size() == before2);
        boolean relative = false;
        try { site.folder("other", Path.of("layouts")); } catch (IllegalArgumentException e) { relative = true; }
        check("folder route: a relative folder is refused when declared", relative);
        check("Windows folder command, quoted", Browser.folderCommand("Windows 11", "D:\\a, b").get(0).endsWith("explorer.exe") && Browser.folderCommand("Windows 11", "D:\\a, b").get(1).equals("\"D:\\a, b\""));
        check("macOS folder command", Browser.folderCommand("Mac OS X", "/a b").equals(List.of("/usr/bin/open", "/a b")));
        check("Linux folder command", Browser.folderCommand("Linux", "/a b").equals(List.of("xdg-open", "/a b")));

        // --- the browser commands
        check("Windows command", Browser.command("Windows 11", "http://x").subList(1, 3).equals(List.of("url.dll,FileProtocolHandler", "http://x")));
        check("macOS command", Browser.command("Mac OS X", "http://x").equals(List.of("/usr/bin/open", "http://x")));
        check("Linux command", Browser.command("Linux", "http://x").equals(List.of("xdg-open", "http://x")));

        s.stop();
        System.out.println();
        System.out.println(failures == 0 ? "EDITOR_SERVER_TEST_PASS " + passed + " checks" : "EDITOR_SERVER_TEST_FAIL " + failures + " of " + (passed + failures));
        System.exit(failures == 0 ? 0 : 1);
    }

    /** A link to a folder: a symbolic link, or on Windows without the right to make one, a junction. */
    private static boolean link(Path at, Path to) throws Exception {
        try {
            Files.createSymbolicLink(at, to);
            return true;
        } catch (java.io.IOException | UnsupportedOperationException | SecurityException e) {
            if (!System.getProperty("os.name").startsWith("Windows")) return false;
            return new ProcessBuilder("cmd", "/c", "mklink", "/J", at.toString(), to.toString()).start().waitFor() == 0 && Files.exists(at.resolve("helper.jar"));
        }
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else failures++;
        System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
    }

    private static void expect(String what, String response, int status) {
        int got = status(response);
        boolean ok = got == status;
        if (ok) passed++;
        else failures++;
        System.out.println((ok ? "  ok    " : "  FAIL  ") + what + ": " + got + (ok ? "" : " (expected " + status + ")"));
    }

    private static int status(String response) {
        if (response == null || !response.startsWith("HTTP/1.1 ")) return -1;
        return Integer.parseInt(response.substring(9, 12));
    }

    private static String get(int port, String path, String host) throws Exception {
        return raw(port, "GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n");
    }

    private static String post(int port, String path, String host, String origin, String type, String fetchSite, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        StringBuilder h = new StringBuilder("POST " + path + " HTTP/1.1\r\nHost: " + host + "\r\n");
        if (origin != null) h.append("Origin: ").append(origin).append("\r\n");
        if (type != null) h.append("Content-Type: ").append(type).append("\r\n");
        if (fetchSite != null) h.append("Sec-Fetch-Site: ").append(fetchSite).append("\r\n");
        h.append("Content-Length: ").append(b.length).append("\r\nConnection: close\r\n\r\n");
        return raw(port, h.toString(), b);
    }

    private static byte[] concat(byte[]... parts) {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        for (byte[] p : parts) b.writeBytes(p);
        return b.toByteArray();
    }

    private static String raw(int port, String head) throws Exception {
        return raw(port, head, new byte[0]);
    }

    private static String raw(int port, String head, byte[] body) throws Exception {
        try (Socket so = new Socket("127.0.0.1", port)) {
            so.setSoTimeout(15000);
            OutputStream o = so.getOutputStream();
            o.write(head.getBytes(StandardCharsets.ISO_8859_1));
            try {
                o.write(body);
                o.flush();
            } catch (java.io.IOException refusedEarly) {
                // the server may answer (413) and close before the whole body is sent
            }
            InputStream in = so.getInputStream();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.net.SocketException e) {
            return "HTTP/1.1 000 " + e;
        }
    }
}
