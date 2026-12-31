package bml.pluginpanels.internal;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import bitwig.obf.dve; // a widget
import bitwig.obf.v3U; // a parameter (value atom)

/**
 * For other mods: Shell controls on another device's parameters, such as a Grid device's module
 * parameters. Designer: Grid builds each of its regions with it. Typed {@code Object}, so that the interface names
 * no Bitwig class (a mod passes Bitwig's objects and gets a widget back). This method is the whole interface; the
 * rest of the package may change. UI thread.
 */
public final class DevicePanels {
    private DevicePanels() {
    }

    /** Layout-wide keys a region may carry, as a shell layout has them. */
    private static final List<String> LAYOUT_KEYS = List.of("label_font", "label_color", "value_font", "value_color",
            "header_font", "header_color", "refresh", "typing", "min_resolved");

    /**
     * A region's controls, as a Bitwig widget of exactly {@code width} by {@code height} layout units.
     *
     * @param host    a Bitwig widget the theme comes from (the region's own widget)
     * @param owner   the device's name, for the log
     * @param region  {@code {"width", "height", "canvas": [items]}}: Framework: Shell items standing on a canvas, in
     *                the shell format, plus any layout-wide text keys ({@code label_font}, ...)
     * @param source  names the region in the log
     * @param resolve a reference (as the items write it) to Bitwig's value atom, or null when the device has none
     * @throws IllegalArgumentException with the reason, when the region can't be built
     */
    public static Object build(Object host, String owner, Map<String, Object> region, String source, Function<String, Object> resolve) {
        return build(host, owner, region, source, resolve, null);
    }

    /**
     * As {@link #build(Object, String, Map, String, Function)}, with the device's contents (a Grid device's, say), which
     * its meters read the device's levels through: a meter's {@code output} is the device's output, {@code input} what
     * reaches it. Null: meters have no device.
     */
    public static Object build(Object host, String owner, Map<String, Object> region, String source, Function<String, Object> resolve, Object contents) {
        Map<String, Object> layout = new java.util.LinkedHashMap<>();
        layout.put("match", Map.of("name", "region"));
        layout.put("title", false);
        layout.put("toolbar", false);
        for (String k : LAYOUT_KEYS) if (region.containsKey(k)) layout.put(k, region.get(k));
        Map<String, Object> canvas = new java.util.LinkedHashMap<>();
        canvas.put("canvas", region.get("canvas"));
        canvas.put("width", region.get("width"));
        canvas.put("height", region.get("height"));
        layout.put("columns", List.of(Map.of("items", List.of(canvas))));
        Layouts.Layout parsed;
        try {
            parsed = Layouts.parse(Json.write(layout), source).get(0);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
        try {
            return Panels.region((dve) host, owner, parsed, ref -> {
                Object atom = resolve.apply(ref);
                return atom instanceof v3U a ? Param.of(a) : null;
            }, contents);
        } catch (Panels.LayoutError e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }
}
