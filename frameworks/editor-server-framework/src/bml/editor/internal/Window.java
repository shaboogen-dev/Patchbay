package bml.editor.internal;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import bml.editor.Reply;
import com.sun.net.httpserver.HttpExchange;

/**
 * The Designer windows: one browser tab per designer (per mod) that its opens reuse. Each designer page (any page
 * that loads the editor core from this server) keeps one request waiting here ({@code api/window/wait}, with its
 * mod's ID); an open of a mod's page hands the new address to that mod's page focused last, which answers ({@code api/window/answer}) that it switched, or that it is asking first
 * because it has unsaved work. When no page answers in time, the open makes a new tab, as before.
 */
public final class Window {
    /** How long a page's request waits before it is answered with nothing (the page asks again at once). */
    static final long WAIT_S = 25;
    /** How long an open waits for the page's answer. */
    static final long ANSWER_MS = 2500;
    /** A page seen this recently may be reloading: an open waits for it this long before making a new tab. */
    static final long RELOAD_MS = 4000;

    private record Parked(String id, String mod, HttpExchange x, long focus) { }

    private final Map<String, Parked> parked = new HashMap<>();     // guarded by this
    private final Map<String, Long> seen = new HashMap<>();         // page id -> when it last asked; guarded by this
    private final Map<String, String> modOf = new HashMap<>();      // page id -> its mod; guarded by this
    private final Map<String, CompletableFuture<String>> answers = new HashMap<>(); // page id -> its answer to an offer
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "editor-server-window");
        t.setDaemon(true);
        return t;
    });

    /** A page waits: its request is kept open until an open comes or {@link #WAIT_S} passes. Not closed here. */
    void waitFor(HttpExchange x, String id, String mod, long focus) {
        Parked old;
        Parked p = new Parked(id, mod, x, focus);
        synchronized (this) {
            old = parked.put(id, p);
            seen.put(id, System.currentTimeMillis());
            modOf.put(id, mod);
            notifyAll();
        }
        if (old != null) reply(old.x, "{}"); // its earlier request (the page asked again, after a focus)
        timer.schedule(() -> {
            synchronized (this) {
                if (parked.get(id) != p) return;
                parked.remove(id);
            }
            reply(p.x, "{}");
        }, WAIT_S, TimeUnit.SECONDS);
    }

    /** A page's answer to an offer: "switched" or "asking". */
    void answer(String id, String result) {
        CompletableFuture<String> f;
        synchronized (this) {
            f = answers.remove(id);
        }
        if (f != null) f.complete(result);
    }

    /**
     * Offers {@code url} to the open page of {@code mod} focused last. Returns its answer ("switched" or "asking"), or null when no
     * page took it (the caller opens a new tab). Blocks for at most {@link #RELOAD_MS} plus {@link #ANSWER_MS} a page
     * tried; call it off Bitwig's UI thread.
     */
    public String offer(String mod, String url) {
        long until = System.currentTimeMillis() + RELOAD_MS;
        List<String> tried = new ArrayList<>();
        while (true) {
            Parked p;
            CompletableFuture<String> f = new CompletableFuture<>();
            synchronized (this) {
                p = parked.values().stream().filter(x -> x.mod.equals(mod) && !tried.contains(x.id)).max(Comparator.comparingLong(Parked::focus)).orElse(null);
                if (p == null) {
                    long now = System.currentTimeMillis();
                    boolean reloading = seen.entrySet().stream().anyMatch(e -> mod.equals(modOf.get(e.getKey())) && !tried.contains(e.getKey()) && now - e.getValue() < RELOAD_MS);
                    if (!reloading || now >= until) return null;
                    try {
                        wait(Math.max(1, Math.min(250, until - now)));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                    continue;
                }
                parked.remove(p.id);
                tried.add(p.id);
                answers.put(p.id, f);
            }
            reply(p.x, "{\"go\":" + Reply.quote(url) + "}");
            try {
                return f.get(ANSWER_MS, TimeUnit.MILLISECONDS);
            } catch (Exception e) { // no answer: the tab was closed, or its page is stuck
                synchronized (this) {
                    answers.remove(p.id);
                    seen.remove(p.id);
                }
                Server.LOG.log("a designer page didn't answer the open; trying another or a new tab");
            }
        }
    }

    private static void reply(HttpExchange x, String json) {
        try (x) {
            byte[] b = json.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            x.sendResponseHeaders(200, b.length);
            try (OutputStream o = x.getResponseBody()) {
                o.write(b);
            }
        } catch (IOException | RuntimeException e) {
            // the page has gone: nothing to tell it
        }
    }

    void stop() {
        timer.shutdownNow();
    }
}
