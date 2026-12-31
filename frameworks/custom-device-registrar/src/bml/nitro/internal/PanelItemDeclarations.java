package bml.nitro.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import bml.api.Bml;

/**
 * The panel item kinds that enabled mods declare: each registration with this framework as its consumer whose JSON
 * descriptor has {@code "panel_items"}, an object from kind to factory class:
 *
 * <pre>{"schema_version": 1, "panel_items": {"piano-roll": "com.example.PianoRollItem", "scope": "com.example.ScopeItem"}}</pre>
 *
 * <p>And the module views they offer ({@code "module_views"}, from 1.8.0): one of the mod's own kinds offered as a view
 * of a Grid module type, for tools that place a module's views (Grid Device Builder's View list):
 *
 * <pre>"module_views": {"&lt;module type UUID&gt;": [{"kind": "wavetable-2d", "label": "2D wavetable", "w": 21, "h": 21, "grows": ""}]}</pre>
 *
 * <p>A view of one of Bitwig's own modules may add {@code "replaces"} (from 1.9.0): the item of that module's panel it can stand in
 * for, by its document class or its help ID, with the module's name for Settings. It only offers the view; the user picks it on
 * Settings > Grid Views:
 *
 * <pre>"replaces": {"item": "float_core.wavetable_panel_item", "name": "Wavetable display", "module": "Wavetable"}</pre>
 *
 * <p>And the custom views they offer ({@code "custom_views"}, from 1.9.0): one of the mod's own kinds offered as a view
 * that any host can supply with data (Plug-in Panels' Custom view), with the levels it reads and its parameter roles:
 *
 * <pre>"custom_views": [{"kind": "adsr", "label": "ADSR", "width": 160, "height": 60, "levels": ["input", "output"],
 *                    "roles": [{"name": "Attack", "hint": "continuous"}, {"name": "Sustain"}]}]</pre>
 *
 * A role may also declare its real units (1.9.0): {@code "min"}, {@code "max"}, {@code "scale"} ({@code "linear"}, the
 * default, or {@code "log"}) and {@code "unit"} (its name, "Hz"), the map from 0..1 a host's own overrides.
 */
public final class PanelItemDeclarations {
    private PanelItemDeclarations() {
    }

    /** Every declaration, in Patchbay's order (by mod ID, then registration ID), as {mod ID, kind, factory class}. Never throws. */
    public static List<String[]> list(Consumer<String> log) {
        List<String[]> out = new ArrayList<>();
        List<Bml.Registration> registrations;
        try {
            registrations = Bml.registrations(ModFolders.CONSUMER);
        } catch (Throwable t) {
            log.accept("panel items: the mods' registrations can't be listed: " + t);
            return out;
        }
        for (Bml.Registration r : registrations) out.addAll(read(r.modId(), r.descriptor(), log));
        return out;
    }

    /**
     * A module view a mod declares: one of its own kinds offered for a Grid module type, with the label tools show, its
     * own size in grid cells, the directions it stretches in and the item of the module's panel it can stand in for (null for none).
     */
    public record View(String modId, UUID module, String kind, String label, int w, int h, boolean growsW, boolean growsH, Replaces replaces) {
    }

    /**
     * An item of a module's panel: by its help ID or by its document class (the other is null), what Settings calls it, and the
     * module's name as Settings shows it (null: not given).
     */
    public record Replaces(String help, String item, String name, String module) {
    }

    /** Every module view the enabled mods declare, in Patchbay's order. Never throws. */
    public static List<View> views(Consumer<String> log) {
        List<View> out = new ArrayList<>();
        List<Bml.Registration> registrations;
        try {
            registrations = Bml.registrations(ModFolders.CONSUMER);
        } catch (Throwable t) {
            log.accept("module views: the mods' registrations can't be listed: " + t);
            return out;
        }
        for (Bml.Registration r : registrations) out.addAll(readViews(r.modId(), r.descriptor(), log));
        return out;
    }

    /** One descriptor's module views. Never throws: a block that can't be read is logged and gives none. */
    static List<View> readViews(String modId, Path descriptor, Consumer<String> log) {
        List<View> out = new ArrayList<>();
        try {
            Object parsed = RegistrarConfig.parseJson(Files.readString(descriptor, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> raw)) return out;
            Object views = RegistrarConfig.stringObjectMap(raw, "root").get("module_views");
            if (views == null) return out;
            if (!(views instanceof Map<?, ?> m)) throw new IllegalStateException("\"module_views\" must be an object from module type UUID to a list of views");
            for (var e : RegistrarConfig.stringObjectMap(m, "module_views").entrySet()) {
                UUID module = UUID.fromString(e.getKey().trim());
                if (!(e.getValue() instanceof List<?> list)) throw new IllegalStateException("the views of " + module + " must be a list");
                for (Object o : list) {
                    if (!(o instanceof Map<?, ?> vm)) throw new IllegalStateException("a view of " + module + " must be an object");
                    Map<String, Object> v = RegistrarConfig.stringObjectMap(vm, "view");
                    String kind = v.get("kind") instanceof String s ? s.trim() : "";
                    if (kind.isEmpty()) throw new IllegalStateException("a view of " + module + " has no \"kind\"");
                    String label = v.get("label") instanceof String s && !s.isBlank() ? s.trim() : kind;
                    String grows = v.get("grows") instanceof String s ? s : "";
                    out.add(new View(modId, module, kind, label, cells(v.get("w")), cells(v.get("h")), grows.contains("w"), grows.contains("h"),
                                     replaces(modId, module, kind, v.get("replaces"), log)));
                }
            }
        } catch (Throwable t) {
            log.accept("mod " + modId + ": the module views in " + descriptor + " can't be read, so they are left out: " + t.getMessage());
            return List.of();
        }
        return out;
    }

    /** A view's {@code "replaces"}, or null when it has none. One that can't be used is logged, and the view is offered without it. */
    private static Replaces replaces(String modId, UUID module, String kind, Object o, Consumer<String> log) {
        if (o == null) return null;
        Map<?, ?> m = o instanceof Map<?, ?> x ? x : Map.of();
        String help = text(m.get("help")), item = text(m.get("item")), name = text(m.get("name")), moduleName = text(m.get("module"));
        if ((help == null) == (item == null)) {
            log.accept("mod " + modId + ": \"replaces\" of the module view '" + kind + "' for " + module + " must name either \"item\" or \"help\"; left out");
            return null;
        }
        return new Replaces(help, item, name != null ? name : help != null ? help : item, moduleName);
    }

    private static String text(Object o) {
        return o instanceof String s && !s.isBlank() ? s.trim() : null;
    }

    /**
     * A parameter role a custom view declares: its name, how the parameter should behave (continuous, stepped, toggle, or
     * ""), and its real units (null: none declared).
     */
    public record Role(String name, String hint, bml.nitro.widget.ViewSource.Units units) {
        public Role(String name, String hint) { this(name, hint, null); }
    }

    /**
     * A custom view a mod declares: one of its own kinds, the label tools show, its size in layout units, the audio levels
     * it reads ("input", "output") and its parameter roles, in order.
     */
    public record CustomView(String modId, String kind, String label, int width, int height, List<String> levels, List<Role> roles) {
    }

    /** Every custom view the enabled mods declare, in Patchbay's order. Never throws. */
    public static List<CustomView> customViews(Consumer<String> log) {
        List<CustomView> out = new ArrayList<>();
        List<Bml.Registration> registrations;
        try {
            registrations = Bml.registrations(ModFolders.CONSUMER);
        } catch (Throwable t) {
            log.accept("custom views: the mods' registrations can't be listed: " + t);
            return out;
        }
        for (Bml.Registration r : registrations) out.addAll(readCustomViews(r.modId(), r.descriptor(), log));
        return out;
    }

    static final List<String> LEVELS = List.of("input", "output");
    static final List<String> SCALES = List.of("linear", "log");

    /** A role's declared real units, or null when it declares none: min and max both or neither, a known scale, log above 0. */
    static bml.nitro.widget.ViewSource.Units roleUnits(Map<String, Object> m, String what) {
        Object lo = m.get("min"), hi = m.get("max"), sc = m.get("scale"), un = m.get("unit");
        if (lo == null && hi == null && sc == null && un == null) return null;
        if (!(lo instanceof Number) || !(hi instanceof Number)) throw new IllegalStateException("custom view " + what + ": real units need a numeric min and max");
        String scale = sc == null ? "linear" : sc instanceof String s ? s.trim().toLowerCase(java.util.Locale.ROOT) : "";
        if (!SCALES.contains(scale)) throw new IllegalStateException("custom view " + what + ": unknown scale '" + sc + "' (linear, log)");
        String unit = un instanceof String s ? s.trim() : "";
        var u = new bml.nitro.widget.ViewSource.Units(((Number) lo).doubleValue(), ((Number) hi).doubleValue(), scale, unit);
        if (!u.usable()) throw new IllegalStateException("custom view " + what + ": min and max must differ" + (u.log() ? " and be above 0 for a log scale" : ""));
        return u;
    }
    static final List<String> HINTS = List.of("", "continuous", "stepped", "toggle");

    /** One descriptor's custom views. Never throws: a block that can't be read is logged and gives none. */
    static List<CustomView> readCustomViews(String modId, Path descriptor, Consumer<String> log) {
        List<CustomView> out = new ArrayList<>();
        try {
            Object parsed = RegistrarConfig.parseJson(Files.readString(descriptor, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> raw)) return out;
            Object views = RegistrarConfig.stringObjectMap(raw, "root").get("custom_views");
            if (views == null) return out;
            if (!(views instanceof List<?> list)) throw new IllegalStateException("\"custom_views\" must be a list of views");
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> vm)) throw new IllegalStateException("a custom view must be an object");
                Map<String, Object> v = RegistrarConfig.stringObjectMap(vm, "custom view");
                String kind = v.get("kind") instanceof String s ? s.trim() : "";
                if (kind.isEmpty()) throw new IllegalStateException("a custom view has no \"kind\"");
                String label = v.get("label") instanceof String s && !s.isBlank() ? s.trim() : kind;
                List<String> levels = new ArrayList<>();
                if (v.get("levels") instanceof List<?> ls) for (Object l : ls) {
                    String s = l instanceof String x ? x.trim().toLowerCase(java.util.Locale.ROOT) : "";
                    if (!LEVELS.contains(s)) throw new IllegalStateException("custom view " + kind + ": unknown level '" + l + "' (input, output)");
                    if (!levels.contains(s)) levels.add(s);
                }
                List<Role> roles = new ArrayList<>();
                if (v.get("roles") instanceof List<?> rs) for (Object r : rs) {
                    String name, hint = "";
                    bml.nitro.widget.ViewSource.Units units = null;
                    if (r instanceof String s) name = s.trim();
                    else if (r instanceof Map<?, ?> rm) {
                        Map<String, Object> m = RegistrarConfig.stringObjectMap(rm, "role");
                        name = m.get("name") instanceof String s ? s.trim() : "";
                        hint = m.get("hint") instanceof String s ? s.trim().toLowerCase(java.util.Locale.ROOT) : "";
                        units = roleUnits(m, kind + ": role " + name);
                    } else throw new IllegalStateException("custom view " + kind + ": a role must be a name or an object");
                    if (name.isEmpty()) throw new IllegalStateException("custom view " + kind + ": a role has no name");
                    if (!HINTS.contains(hint)) throw new IllegalStateException("custom view " + kind + ": role " + name + " has an unknown hint '" + hint + "' (continuous, stepped, toggle)");
                    for (Role x : roles) if (x.name().equals(name)) throw new IllegalStateException("custom view " + kind + ": role " + name + " is declared twice");
                    roles.add(new Role(name, hint, units));
                }
                out.add(new CustomView(modId, kind, label, units(v.get("width"), 120), units(v.get("height"), 60), List.copyOf(levels), List.copyOf(roles)));
            }
        } catch (Throwable t) {
            log.accept("mod " + modId + ": the custom views in " + descriptor + " can't be read, so they are left out: " + t.getMessage());
            return List.of();
        }
        return out;
    }

    /** A size in layout units: 8 to 2000, the fallback when not given. */
    private static int units(Object v, int fallback) {
        int n = v instanceof Number x ? x.intValue() : fallback;
        return Math.max(8, Math.min(2000, n));
    }

    /** A size in grid cells: 2 to 127, 16 when not given. */
    private static int cells(Object v) {
        int n = v instanceof Number x ? x.intValue() : 16;
        return Math.max(2, Math.min(127, n));
    }

    /** One descriptor's declarations. Never throws: a descriptor that can't be read is logged and gives none. */
    static List<String[]> read(String modId, Path descriptor, Consumer<String> log) {
        List<String[]> out = new ArrayList<>();
        try {
            Object parsed = RegistrarConfig.parseJson(Files.readString(descriptor, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> raw)) return out;
            Map<String, Object> root = RegistrarConfig.stringObjectMap(raw, "root");
            Object items = root.get("panel_items");
            if (items == null) return out;
            if (!(items instanceof Map<?, ?> m)) throw new IllegalStateException("\"panel_items\" must be an object from kind to factory class");
            for (var e : RegistrarConfig.stringObjectMap(m, "panel_items").entrySet())
                out.add(new String[]{modId, e.getKey(), e.getValue() instanceof String s ? s.trim() : null});
        } catch (Throwable t) {
            log.accept("mod " + modId + ": the panel items in " + descriptor + " can't be read, so they are left out: " + t.getMessage());
            return List.of();
        }
        return out;
    }
}
