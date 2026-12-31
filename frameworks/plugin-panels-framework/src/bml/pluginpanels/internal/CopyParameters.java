package bml.pluginpanels.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import bitwig.obf.dpN; // Bitwig's UI thread
import bitwig.obf.uUk; // a plug-in parameter
import com.bitwig.flt.document.core.master.device.dKO; // a plug-in parameter, as stored (asks the plug-in for value texts)

/**
 * The plug-in's parameter sheet, for Designer: Shell (its format is in the framework's README): the plug-in's
 * identity, and for every parameter its position, ID, name, current value and text, steps and step names, and the
 * plug-in's text at 0 and at 1. Designer: Shell's Edit Shell makes it ({@link ShellEditing#edit}), hands it to the
 * designer and writes it to {@code sheets/<plug-in> <format>.parameters.json} in the framework's settings folder.
 */
final class CopyParameters {
    static final String SHEET = "plugin-panels-parameter-sheet";
    static final int SHEET_VERSION = 1;
    static final String CURRENT_ONLY = "current_only"; // the plug-in gave its current text for 0 and 1
    private static final long WAIT_S = 3; // for the plug-in's texts at 0 and 1

    /**
     * Makes the plug-in's parameter sheet and hands it, with the number of parameters, to {@code then} on
     * Bitwig's UI thread, a moment later (up to 3 seconds), once the plug-in has answered for each
     * parameter's texts at 0 and 1. A failure is reported as {@code what} failed.
     */
    static void generate(Plugin plugin, String key, String what, java.util.function.ObjIntConsumer<String> then) {
        try {
            List<uUk> params = plugin.parameters();
            List<CompletableFuture<Object>> ends = new ArrayList<>(); // per parameter: its text at 0, at 1
            for (uUk p : params) {
                ends.add(textAt(p, 0));
                ends.add(textAt(p, 1));
            }
            CompletableFuture.allOf(ends.toArray(new CompletableFuture[0])).orTimeout(WAIT_S, TimeUnit.SECONDS)
                    .whenComplete((ignored, failure) -> dpN.TVZ().asyncExec(() -> {
                        try {
                            then.accept(sheet(plugin, params, ends), params.size());
                        } catch (Throwable t) {
                            Panels.report(key, what + " failed", t);
                        }
                    }));
        } catch (Throwable t) {
            Panels.report(key, what + " failed", t);
        }
    }

    /** The plug-in's text for a normalised value, or a future of null. */
    @SuppressWarnings("unchecked")
    private static CompletableFuture<Object> textAt(uUk p, double value) {
        try {
            if (p instanceof dKO stored) return ((CompletionStage<Object>) stored.nVd(value)).toCompletableFuture(); // the plug-in's text for that value
        } catch (Throwable ignored) {
            // no text
        }
        return CompletableFuture.completedFuture(null);
    }

    private static Object answer(CompletableFuture<Object> f) {
        return f.isDone() && !f.isCompletedExceptionally() ? f.getNow(null) : null;
    }

    static String sheet(Plugin plugin, List<uUk> params, List<CompletableFuture<Object>> ends) {
        int n = params.size();
        String[] texts = new String[n], mins = new String[n], maxs = new String[n];
        boolean[] current = new boolean[n];
        boolean allCurrent = n > 0;
        for (int i = 0; i < n; i++) {
            texts[i] = Plugin.display(params.get(i));
            Object min = answer(ends.get(2 * i)), max = answer(ends.get(2 * i + 1));
            mins[i] = min == null ? null : min.toString();
            maxs[i] = max == null ? null : max.toString();
            current[i] = currentOnly(texts[i], mins[i], maxs[i]);
            allCurrent &= current[i];
        }
        String nl = System.lineSeparator();
        StringBuilder out = new StringBuilder("{").append(nl);
        out.append("  \"sheet\": ").append(str(SHEET)).append(", \"version\": ").append(SHEET_VERSION).append(',').append(nl);
        out.append("  \"plugin\": { \"name\": ").append(str(plugin.name())).append(", \"vendor\": ").append(str(plugin.vendor()))
           .append(", \"format\": ").append(str(plugin.format())).append(", \"id\": ").append(str(plugin.pluginId()))
           .append(", \"category\": ").append(str(plugin.category())).append(" },").append(nl);
        if (allCurrent) out.append("  \"texts\": ").append(str(CURRENT_ONLY)).append(',').append(nl);
        out.append("  \"parameters\": [").append(nl);
        for (int i = 0; i < n; i++) {
            uUk p = params.get(i);
            out.append("    { \"index\": ").append(i + 1)
               .append(", \"id\": ").append(str(Plugin.paramId(p)))
               .append(", \"name\": ").append(str(Plugin.paramName(p)))
               .append(", \"value\": ").append(num(Plugin.normalized(p)))
               .append(", \"text\": ").append(str(texts[i]))
               .append(", \"steps\": ").append(Plugin.steps(p))
               .append(", \"step_names\": [");
            String[] names = Plugin.stepNames(p);
            for (int k = 0; k < names.length; k++) out.append(k == 0 ? "" : ", ").append(str(names[k]));
            out.append("], \"min_text\": ").append(current[i] || mins[i] == null ? "null" : str(mins[i]))
               .append(", \"max_text\": ").append(current[i] || maxs[i] == null ? "null" : str(maxs[i]));
            if (current[i]) out.append(", \"texts\": ").append(str(CURRENT_ONLY));
            out.append(" }").append(i < n - 1 ? "," : "").append(nl);
        }
        out.append("  ]");
        // the custom views offered now (Framework: Nitro Devices' registry), for the designer's Custom view dropdown
        java.util.List<java.util.Map<String, Object>> views = CustomViews.offered();
        if (!views.isEmpty()) {
            out.append(',').append(nl).append("  \"custom_views\": [").append(nl);
            for (int v = 0; v < views.size(); v++) {
                var m = views.get(v);
                out.append("    { \"kind\": ").append(str((String) m.get("kind"))).append(", \"label\": ").append(str((String) m.get("label")))
                   .append(", \"mod\": ").append(str((String) m.get("mod")))
                   .append(", \"width\": ").append(m.get("width")).append(", \"height\": ").append(m.get("height")).append(", \"levels\": [");
                java.util.List<?> levels = (java.util.List<?>) m.get("levels");
                for (int k = 0; k < levels.size(); k++) out.append(k == 0 ? "" : ", ").append(str(String.valueOf(levels.get(k))));
                out.append("], \"roles\": [");
                java.util.List<?> roles = (java.util.List<?>) m.get("roles");
                for (int k = 0; k < roles.size(); k++) {
                    var r = (java.util.Map<?, ?>) roles.get(k);
                    out.append(k == 0 ? "" : ", ").append("{ \"name\": ").append(str(String.valueOf(r.get("name"))));
                    if (r.get("hint") != null) out.append(", \"hint\": ").append(str(String.valueOf(r.get("hint"))));
                    if (r.get("unit") != null) out.append(", \"unit\": ").append(str(String.valueOf(r.get("unit"))));
                    if (r.get("min") != null) out.append(", \"min\": ").append(num(((Number) r.get("min")).doubleValue()))
                                                 .append(", \"max\": ").append(num(((Number) r.get("max")).doubleValue()))
                                                 .append(", \"scale\": ").append(str(String.valueOf(r.get("scale"))));
                    out.append(" }");
                }
                out.append("] }").append(v < views.size() - 1 ? "," : "").append(nl);
            }
            out.append("  ]");
        }
        out.append(nl).append('}').append(nl);
        return out.toString();
    }

    /**
     * Whether the plug-in answered with its current text for both ends: some plug-ins (those on JUCE's old
     * parameter API, for one) ignore the value they are asked about, so their texts at 0 and 1 say nothing.
     */
    static boolean currentOnly(String text, String min, String max) {
        return text != null && text.equals(min) && text.equals(max);
    }

    private static String num(double d) {
        return d == Math.rint(d) && Math.abs(d) < 1e9 ? Long.toString((long) d) : String.format(Locale.ROOT, "%.6f", d);
    }

    /** A JSON string. */
    static String str(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : (s == null ? "" : s).toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }

    /** {@code <name> <format>.parameters.json}, from the plug-in's name with only safe characters. */
    static String sheetName(Plugin plugin) {
        String safe = plugin.name().replaceAll("[^A-Za-z0-9 ._-]", "_").trim();
        if (safe.isEmpty()) safe = "plugin";
        return safe + " " + plugin.format() + ".parameters.json";
    }

    /** {@code sheets/<file>} in the framework's settings folder; null when it can't be written. */
    static Path write(String fileName, String text) {
        try {
            Path folder = Components.dataFolder().resolve("sheets");
            Files.createDirectories(folder);
            Path file = folder.resolve(fileName);
            Files.writeString(file, text, StandardCharsets.UTF_8);
            return file;
        } catch (Throwable t) {
            Panels.report("copy-file", "writing " + fileName + " failed", t);
            return null;
        }
    }
}
