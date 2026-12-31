package bml.editor;

/**
 * A route's answer: a status and JSON text, sent as {@code application/json; charset=utf-8}. The
 * framework doesn't check the text.
 */
public record Reply(int status, String json) {
    public Reply {
        if (status < 200 || status > 599) throw new IllegalArgumentException("status " + status);
        json = json == null ? "null" : json;
    }

    /** 200 with {@code json}. */
    public static Reply json(String json) {
        return new Reply(200, json);
    }

    /** {@code status} with {@code {"error": message}}. */
    public static Reply error(int status, String message) {
        return new Reply(status, "{\"error\":" + quote(message) + "}");
    }

    /** {@code text} as a JSON string, quotes included. */
    public static String quote(String text) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : (text == null ? "" : text).toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                case '<' -> b.append("\\u003c"); // never closes a script tag, wherever the text ends up
                default -> {
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }
}
