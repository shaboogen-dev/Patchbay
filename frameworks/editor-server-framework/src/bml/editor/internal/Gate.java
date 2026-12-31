package bml.editor.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * The server's checks on a request, before anything of a mod's is reached. Pure functions of the
 * request's method, headers and path, so they can be tested without a server.
 */
final class Gate {
    /** The largest POST body accepted, in bytes. */
    static final int MAX_BODY = 2 * 1024 * 1024;

    private Gate() {
    }

    /** A refusal: the status to answer with and why (logged, not sent). */
    record Refusal(int status, String why) {
    }

    /**
     * Whether a request may go on to routing: {@code null} when it may, else the refusal. {@code rest}
     * receives nothing; the caller strips the token with {@link #afterToken}.
     */
    static Refusal check(String method, String host, String origin, String contentType, String secFetchSite,
                         String rawPath, String token, int port) {
        if (!hostAllowed(host, port)) return new Refusal(403, "Host " + host + " is not this server");
        if (afterToken(rawPath, token) == null) return new Refusal(404, "no or wrong token");
        if ("GET".equals(method)) return null;
        if (!"POST".equals(method)) return new Refusal(405, method + " is not served");
        // a POST changes something: only from a page of this server
        if (origin == null || origin.isEmpty() || origin.equals("null")) return new Refusal(403, "POST without an Origin");
        if (!origin.equals("http://" + host)) return new Refusal(403, "POST from another origin: " + origin);
        if (secFetchSite != null && !secFetchSite.equals("same-origin")) return new Refusal(403, "POST from another site (" + secFetchSite + ")");
        if (!isJson(contentType)) return new Refusal(415, "POST that isn't application/json");
        return null;
    }

    /** Exactly {@code 127.0.0.1:<port>} or {@code localhost:<port>} (a DNS-rebound name is refused). */
    static boolean hostAllowed(String host, int port) {
        return host != null && (host.equals("127.0.0.1:" + port) || host.equalsIgnoreCase("localhost:" + port));
    }

    /** {@code application/json}, with or without parameters such as {@code charset=utf-8}. */
    static boolean isJson(String contentType) {
        if (contentType == null) return false;
        int semi = contentType.indexOf(';');
        String type = (semi < 0 ? contentType : contentType.substring(0, semi)).trim().toLowerCase(Locale.ROOT);
        if (!type.equals("application/json")) return false;
        if (semi < 0) return true;
        String params = contentType.substring(semi + 1).trim().toLowerCase(Locale.ROOT).replace(" ", "");
        return params.isEmpty() || params.equals("charset=utf-8") || params.equals("charset=\"utf-8\"");
    }

    /**
     * The raw path after {@code /<token>/}, or {@code null} when the first segment isn't the token.
     * The token is compared in constant time.
     */
    static String afterToken(String rawPath, String token) {
        if (rawPath == null || !rawPath.startsWith("/")) return null;
        int slash = rawPath.indexOf('/', 1);
        String first = slash < 0 ? rawPath.substring(1) : rawPath.substring(1, slash);
        boolean same = MessageDigest.isEqual(first.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
        if (!same || slash < 0) return null;
        return rawPath.substring(slash + 1);
    }

    /**
     * The decoded segments of a raw path under a mod's prefix, or {@code null} when one of them could
     * leave the mod's folder or name something odd: empty, {@code .}, {@code ..}, or holding a slash,
     * backslash, colon, NUL or other control character once decoded.
     */
    static String[] segments(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String[] parts = raw.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            String s;
            try {
                s = decode(parts[i]);
            } catch (IllegalArgumentException e) {
                return null;
            }
            if (s.isEmpty() || s.equals(".") || s.equals("..")) return null;
            for (char c : s.toCharArray()) if (c < 0x20 || c == 0x7f || c == '/' || c == '\\' || c == ':') return null;
            parts[i] = s;
        }
        return parts;
    }

    /** Percent-decoding of a path segment ({@code +} stays a plus); throws on a malformed escape. */
    static String decode(String s) {
        if (s.indexOf('%') < 0) return s;
        byte[] out = new byte[s.length()];
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%') {
                if (i + 2 >= s.length()) throw new IllegalArgumentException("bad escape");
                int hi = Character.digit(s.charAt(i + 1), 16), lo = Character.digit(s.charAt(i + 2), 16);
                if (hi < 0 || lo < 0) throw new IllegalArgumentException("bad escape");
                out[n++] = (byte) (hi * 16 + lo);
                i += 2;
            } else if (c < 0x80) {
                out[n++] = (byte) c;
            } else {
                throw new IllegalArgumentException("not ASCII");
            }
        }
        var decoder = StandardCharsets.UTF_8.newDecoder();
        try {
            return decoder.decode(java.nio.ByteBuffer.wrap(out, 0, n)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IllegalArgumentException("not UTF-8");
        }
    }
}
