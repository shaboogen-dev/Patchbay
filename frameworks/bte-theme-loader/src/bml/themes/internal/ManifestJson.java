package bml.themes.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Enough JSON to read a theme folder's {@code mod.json}: objects (as maps), arrays (as lists),
 * strings, numbers (as doubles), true, false and null. Throws on anything else.
 */
final class ManifestJson {
    private final String s;
    private int i;

    private ManifestJson(String s) {
        this.s = s;
    }

    static Object parse(String text) {
        ManifestJson p = new ManifestJson(text);
        Object v = p.value();
        p.space();
        if (p.i != p.s.length()) throw p.error("text after the value");
        return v;
    }

    private IllegalArgumentException error(String what) {
        return new IllegalArgumentException(what + " at " + i);
    }

    private void space() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
    }

    private Object value() {
        space();
        if (i >= s.length()) throw error("no value");
        char c = s.charAt(i);
        if (c == '{') return object();
        if (c == '[') return array();
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        int start = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (start == i) throw error("unexpected '" + c + "'");
        return Double.parseDouble(s.substring(start, i));
    }

    private Map<String, Object> object() {
        Map<String, Object> out = new LinkedHashMap<>();
        i++; // {
        space();
        if (i < s.length() && s.charAt(i) == '}') { i++; return out; }
        while (true) {
            space();
            if (i >= s.length() || s.charAt(i) != '"') throw error("a key");
            String key = string();
            space();
            if (i >= s.length() || s.charAt(i) != ':') throw error("':'");
            i++;
            out.put(key, value());
            space();
            if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
            if (i < s.length() && s.charAt(i) == '}') { i++; return out; }
            throw error("',' or '}'");
        }
    }

    private List<Object> array() {
        List<Object> out = new ArrayList<>();
        i++; // [
        space();
        if (i < s.length() && s.charAt(i) == ']') { i++; return out; }
        while (true) {
            out.add(value());
            space();
            if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
            if (i < s.length() && s.charAt(i) == ']') { i++; return out; }
            throw error("',' or ']'");
        }
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        i++; // "
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) break;
            char e = s.charAt(i++);
            switch (e) {
                case 'n' -> b.append('\n');
                case 't' -> b.append('\t');
                case 'r' -> b.append('\r');
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'u' -> {
                    if (i + 4 > s.length()) throw error("a \\u escape");
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                }
                default -> b.append(e);
            }
        }
        throw error("an unterminated string");
    }
}
