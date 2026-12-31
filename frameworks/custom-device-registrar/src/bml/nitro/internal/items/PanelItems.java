package bml.nitro.internal.items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import bitwig.obf.RlL; // a panel item
import bitwig.obf.aQC; // the panel being built
import bitwig.obf.aPK; // a panel built for the help view or the panel editor
import bitwig.obf.aQl; // a panel's widget (the aQC its items are built for)
import bitwig.obf.aQr; // Bitwig's builder of one kind of panel item
import bitwig.obf.dWr; // a widget that makes its content from an item, with a factory
import bitwig.obf.der; // a document class (uYs(): its name, e.g. float_core.wavetable_panel_item)
import bitwig.obf.dfh; // a panel
import bitwig.obf.dnF; // Bitwig's pane around one widget, which fills it
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dve; // a widget
import bitwig.obf.off; // a document object that resolves a parameter or component by its ID
import bml.api.Bml;
import bml.nitro.PanelItem;
import bml.notifications.Notifications;
import bml.notifications.Severity;
import bml.nitro.internal.ComponentNames;
import bml.nitro.internal.PanelItemDeclarations;
import com.bitwig.flt.document.core.master.device.i2s; // a module's contents
import com.bitwig.ramona.core.oDc; // a document object (its parent: K_())
import com.bitwig.flt.document.core.master.device.rSf; // a module in a Grid patch (Pgx(): its type; Pgx().Hnt(): the type's UUID)

/**
 * Panel items: widgets a device, modulator or Grid module file places in its panels without code. The file places an
 * empty group (class 1681) whose help ID is {@code nitro.item:<kind>}, optionally followed by settings, {@code key=value}
 * separated by spaces. Bitwig builds every panel item through one factory call; for such a marker this calls the factory
 * a mod registered for the kind ({@link PanelItem}) and puts its widget in the group's place. Anything else, a kind no
 * enabled mod registers, a refused kind, a factory that returns null, or any failure gets Bitwig's own group, as without
 * the framework. The framework ships no items of its own.
 *
 * <p>A widget a factory returns is tested before Bitwig gets it ({@link #bindable}): Bitwig binds every panel item's
 * "shown", "enabled" and tooltip to its widget, through the widget's class, and a widget whose class can't give them
 * would throw on Bitwig's GUI thread, past this hook's reach. Such a widget is disposed and Bitwig's own group stands in.
 *
 * <p>Cost for everything else: one {@code startsWith} on the help ID Bitwig already holds. For an item of ours: the test
 * of its widget, three small property handles, once per build of the item.
 */
public final class PanelItems {
    /** The help ID prefix of a marker. */
    public static final String PREFIX = "nitro.item:";
    static final Bml.Mod MOD = Bml.mod("custom-device-registrar");
    /** Debug Mode: Patchbay sets the session's mod log; the items then trace what they do. */
    static final boolean DEBUG = debugMode();
    private static Map<String, PanelItem> kinds; // read from the mods' registrations at the first marker
    private static Map<String, String> kindMods = Map.of(); // kind -> the mod that registers it, for messages
    private static Map<String, String> kindFactories = Map.of(); // kind -> its declared factory class, for hot reload
    private static final Set<String> unbindable = new HashSet<>(); // kinds whose widget failed the test: logged once each
    private static boolean reported;

    private PanelItems() {
    }

    private static boolean debugMode() {
        String log = System.getenv("PATCHBAY_MOD_LOG");
        if (log == null) log = System.getenv("BITWIG_RE_MOD_LOG"); // the name before 1.0, from loaders before 0.37.0-dev.41
        return log != null && !log.isBlank();
    }

    /**
     * Bitwig's factory, building one panel item: an item of ours for a marker, Bitwig's for the rest. Called by the
     * framework's hook on the factory ({@code NitroRegistration.panelItem}).
     */
    public static dve build(final aQr builder, final RlL item, final aQC host) {
        try {
            String id = item.dnz(); // the help ID, never null
            if (host instanceof aPK) return builder.cfM(item, host); // the help view or the panel editor: Bitwig's own, always
            if (id.startsWith(PREFIX)) {
                dve widget = create(id, item);
                if (widget != null && bindable(widget, id)) return widget;
            } else {
                note(id, item, host);
                StandIns.Chosen picked = chosen();
                if (!picked.isEmpty() || DEBUG && !replaceable().isEmpty()) {
                    dve widget = standIn(picked, id, item, builder, host);
                    if (widget != null) return widget;
                }
            }
        } catch (Throwable t) {
            report("build", t);
        }
        return builder.cfM(item, host);
    }

    /** The item for a marker, or null (Bitwig's own group then). */
    static dve create(String id, RlL item) throws Exception {
        Marker marker = Marker.parse(id, item.iCS());
        PanelItem kind = kinds().get(marker.kind());
        if (kind == null) {
            trace("marker '" + id + "': no enabled mod registers the item kind '" + marker.kind() + "'; Bitwig's own group");
            return null;
        }
        Object made = kind.create(marker);
        dve widget = made instanceof dve w ? w : null;
        if (made != null && widget == null) trace("marker '" + id + "': the item kind '" + marker.kind() + "' made a " + made.getClass().getName() + ", not a widget");
        trace("marker '" + id + "' -> " + (widget != null ? marker.kind() : "not built (see above); Bitwig's own group"));
        return widget != null && "off".equals(marker.setting("mouse", "on")) ? shown(widget) : widget;
    }

    /** {@code widget} only shown ({@code mouse=off}): in a pane of Bitwig's whose content the mouse passes over, so a click is for what is behind it. */
    private static dve shown(dve widget) {
        dnF pane = dnF.FXc(); // FXc(): an empty one
        pane.cfM(widget); // its content
        pane.LzO(true); // LzO(true): the mouse leaves its content alone (iT_())
        return pane;
    }

    /**
     * Whether Bitwig can bind the panel item's "shown", "enabled" and tooltip to {@code widget}: the three property
     * handles Bitwig takes right after this hook returns, taken here first. When one throws, the widget is disposed, the
     * failure logged once for its kind (naming the mod and the marker), and false returned: Bitwig's own group then.
     */
    static boolean bindable(dve widget, String id) {
        try {
            widget.DQO(); // DQO(): the widget's "shown" (is_visible)
            widget.nOs(); // nOs(): its "enabled" (is_enabled)
            widget.skE(); // skE(): its tooltip (tooltip_text)
            return true;
        } catch (Throwable t) {
            try {
                widget.iy_(); // iy_(): dispose it, with whatever it built
            } catch (Throwable ignored) {
            }
            unbindable(id, widget, t);
            return false;
        }
    }

    private static void unbindable(String id, dve widget, Throwable t) {
        String kind = Marker.kindOf(id);
        synchronized (unbindable) {
            if (!unbindable.add(kind)) return;
        }
        String mod = kindMods.get(kind);
        log((mod == null ? "" : "mod " + mod + ": ") + "panel item kind '" + kind + "' returned a widget (" + widget.getClass().getName() + ") Bitwig can't bind its"
                + " shown, enabled and tooltip to (" + t + "), for marker '" + id + "'; Bitwig's own group stands in. Logged once for this kind.");
    }

    /** The factory of a kind in use, or null ({@link bml.nitro.NitroDevices#preview}). */
    public static PanelItem factory(String kind) { return kind == null ? null : kinds().get(kind); }

    /** The kinds in use: read once from the enabled mods' registrations, duplicates refused ({@link ItemKinds}). */
    static synchronized Map<String, PanelItem> kinds() {
        if (kinds == null) kinds = load(PanelItemDeclarations.list(PanelItems::log));
        return kinds;
    }

    /** The kinds for these declarations ({mod ID, kind, factory class}): factories made, problems logged and shown. */
    static Map<String, PanelItem> load(List<String[]> declarations) {
        List<ItemKinds.Declared> declared = new ArrayList<>();
        for (String[] d : declarations) declared.add(new ItemKinds.Declared(d[0], d[1], d[2]));
        ItemKinds.Result result = ItemKinds.resolve(declared);
        List<String> problems = new ArrayList<>(result.problems());
        Map<String, PanelItem> out = new LinkedHashMap<>();
        Map<String, String> mods = new LinkedHashMap<>();
        Map<String, String> factories = new LinkedHashMap<>();
        for (var e : result.used().entrySet()) {
            ItemKinds.Declared d = e.getValue();
            mods.put(e.getKey(), d.modId());
            if (d.factory() != null) factories.put(e.getKey(), d.factory());
            try {
                Class<?> type = Class.forName(d.factory(), true, PanelItems.class.getClassLoader());
                out.put(e.getKey(), (PanelItem) type.getConstructor().newInstance());
                log("panel item kind '" + e.getKey() + "' from mod " + d.modId());
            } catch (Throwable t) {
                problems.add("mod " + d.modId() + ": the panel item kind \"" + e.getKey() + "\" can't be made (" + d.factory() + ": " + t + ")");
            }
        }
        for (String p : problems) log(p);
        if (!problems.isEmpty()) {
            try {
                Notifications.post(Severity.WARNING, "Nitro panel items", String.join("\n", problems));
            } catch (Throwable t) {
                log("panel items: the problems couldn't be shown: " + t);
            }
        }
        kindMods = Map.copyOf(mods);
        kindFactories = Map.copyOf(factories);
        return Map.copyOf(out);
    }

    private static List<PanelItemDeclarations.View> views; // the enabled mods' module views, read with the kinds

    /**
     * The module views offered for a Grid module type: each a kind in use, declared by the mod that registers it (a view
     * of a refused kind, or of another mod's kind, is left out and logged). In Patchbay's order; one per kind.
     */
    public static synchronized List<PanelItemDeclarations.View> moduleViews(java.util.UUID module) {
        Map<String, PanelItem> in = kinds();
        if (views == null) {
            List<PanelItemDeclarations.View> ok = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (PanelItemDeclarations.View v : PanelItemDeclarations.views(PanelItems::log)) {
                if (!in.containsKey(v.kind()) || !v.modId().equals(kindMods.get(v.kind()))) {
                    log("mod " + v.modId() + ": module view '" + v.kind() + "' for " + v.module() + " is left out: the mod doesn't register that kind, or it is refused");
                    continue;
                }
                if (seen.add(v.module() + "|" + v.kind())) ok.add(v);
            }
            views = List.copyOf(ok);
        }
        List<PanelItemDeclarations.View> out = new ArrayList<>();
        for (PanelItemDeclarations.View v : views) if (v.module().equals(module)) out.add(v);
        return out;
    }

    /**
     * The widget of a kind for a module's panel, outside any marker: what a tool that places module views shows in
     * place of the module's display. Built as for a marker of that kind with these settings in that panel (its owner,
     * lookups, test before Bitwig binds it). Null when the kind isn't in use or the factory gives nothing; never throws.
     */
    public static dve item(String kind, Map<String, String> settings, Object panel) {
        try {
            PanelItem k = kinds().get(kind);
            if (k == null) {
                trace("item '" + kind + "': no enabled mod registers it");
                return null;
            }
            Marker marker = new Marker(kind, settings == null ? Map.of() : Map.copyOf(settings), panel instanceof dfh d ? d : null, null);
            Object made = k.create(marker);
            dve widget = made instanceof dve w ? w : null;
            trace("item '" + kind + "' -> " + (widget != null ? "built" : "not built"));
            return widget != null && bindable(widget, PREFIX + kind) ? widget : null;
        } catch (Throwable t) {
            report("item " + kind, t);
            return null;
        }
    }

    private static List<PanelItemDeclarations.CustomView> customViews; // the enabled mods' custom views, read with the kinds

    /**
     * The custom views offered: each a kind in use, declared by the mod that registers it (a view of a refused kind, or
     * of another mod's kind, is left out and logged; a kind's first view counts). In Patchbay's order. Since 1.9.0.
     */
    public static synchronized List<PanelItemDeclarations.CustomView> customViews() {
        Map<String, PanelItem> in = kinds();
        if (customViews == null) {
            List<PanelItemDeclarations.CustomView> ok = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (PanelItemDeclarations.CustomView v : PanelItemDeclarations.customViews(PanelItems::log)) {
                if (!in.containsKey(v.kind()) || !v.modId().equals(kindMods.get(v.kind()))) {
                    log("mod " + v.modId() + ": custom view '" + v.kind() + "' is left out: the mod doesn't register that kind, or it is refused");
                    continue;
                }
                if (seen.add(v.kind())) ok.add(v);
            }
            customViews = List.copyOf(ok);
        }
        return customViews;
    }

    /**
     * A custom view's widget for another host (Plug-in Panels): the kind's factory, given a place whose
     * {@link PanelItem.Place#viewSource()} is {@code source} and whose owner is {@code owner} (no panel, so no lookups).
     * Null when the kind isn't a custom view in use or the factory gives nothing; never throws. Since 1.9.0.
     */
    public static dve view(String kind, Map<String, String> settings, bml.nitro.widget.ViewSource source, Object owner) {
        try {
            PanelItemDeclarations.CustomView offered = null;
            for (PanelItemDeclarations.CustomView v : customViews()) if (v.kind().equals(kind)) offered = v;
            PanelItem k = kinds().get(kind);
            if (k == null || offered == null) {
                trace("view '" + kind + "': no enabled mod offers it");
                return null;
            }
            Map<String, bml.nitro.widget.ViewSource.Units> declared = new java.util.HashMap<>();
            for (PanelItemDeclarations.Role r : offered.roles()) if (r.units() != null) declared.put(r.name(), r.units());
            bml.nitro.widget.ViewSource src = source == null || declared.isEmpty() ? source : new DeclaredUnits(source, declared);
            Object made = k.create(new ViewPlace(kind, settings == null ? Map.of() : Map.copyOf(settings), src, owner));
            dve widget = made instanceof dve w ? w : null;
            trace("view '" + kind + "' -> " + (widget != null ? "built" : "not built"));
            return widget != null && bindable(widget, PREFIX + kind) ? widget : null;
        } catch (Throwable t) {
            report("view " + kind, t);
            return null;
        }
    }

    /**
     * A host's source with the view's declared real units under the host's own (ViewSource.units): everything else as the host's.
     * It must pass on every ViewSource method, or the default answers instead of the host (OfflineApiTest checks it does).
     */
    record DeclaredUnits(bml.nitro.widget.ViewSource host, Map<String, bml.nitro.widget.ViewSource.Units> declared) implements bml.nitro.widget.ViewSource {
        @Override public boolean has(String role) { return host.has(role); }
        @Override public double normalized(String role) { return host.normalized(role); }
        @Override public double modulated(String role) { return host.modulated(role); }
        @Override public String text(String role) { return host.text(role); }
        @Override public String parameterName(String role) { return host.parameterName(role); }
        @Override public boolean setNormalized(String role, double value) { return host.setNormalized(role, value); }
        @Override public Runnable observe(String role, Runnable changed) { return host.observe(role, changed); }
        @Override public double level(String which, boolean peak) { return host.level(which, peak); }
        @Override public void close() { host.close(); }
        @Override public void begin(String role) { host.begin(role); }
        @Override public void end(String role) { host.end(role); }
        @Override public boolean reset(String role) { return host.reset(role); }
        @Override public Units units(String role) {
            Units own = null;
            try { own = host.units(role); } catch (Throwable ignored) { }
            Units d = declared.get(role);
            return own == null ? d : own.over(d);
        }
    }

    /** Where a custom view is built for another host: its settings and source; no panel, so nothing to look up. */
    record ViewPlace(String kind, Map<String, String> settings, bml.nitro.widget.ViewSource source, Object owner) implements PanelItem.Place {
        @Override public String setting(String key, String fallback) { return settings.getOrDefault(key, fallback); }
        @Override public <T> T find(String id, Class<T> type) { return null; }
        @Override public Object panel() { return null; }
        @Override public void trace(String what) { PanelItems.trace(kind + ": " + what); }
        @Override public bml.nitro.widget.ViewSource viewSource() { return source; }
    }

    /** Each kind in use and the mod that registers it, in registration order. */
    public static synchronized Map<String, String> mods() {
        kinds();
        return kindMods;
    }

    /** Each kind in use and the factory class its mod declares (hot reload). */
    public static synchronized Map<String, String> factories() {
        kinds();
        return kindFactories;
    }

    /**
     * Puts a factory in place of a kind's, for the items built from now on (hot reload). Items already built keep
     * theirs until their panel is built again.
     */
    public static synchronized void replace(String kind, PanelItem factory) {
        Map<String, PanelItem> next = new LinkedHashMap<>(kinds());
        if (!next.containsKey(kind)) throw new IllegalArgumentException("no kind '" + kind + "' in use");
        next.put(kind, factory);
        kinds = Map.copyOf(next);
    }

    private static List<StandIns.Target> targets; // the items views can stand in for, read with the kinds
    private static volatile StandIns.Chosen chosen; // the views the user picked; null: not read yet

    /** The items of Bitwig's own modules that views in use can stand in for ({@code "replaces"}), for Settings. No factory is made for it. */
    public static synchronized List<StandIns.Target> replaceable() {
        if (targets == null) {
            List<ItemKinds.Declared> declared = new ArrayList<>();
            for (String[] d : PanelItemDeclarations.list(w -> { })) declared.add(new ItemKinds.Declared(d[0], d[1], d[2])); // logged by kinds()
            Map<String, ItemKinds.Declared> used = ItemKinds.resolve(declared).used();
            List<StandIns.View> views = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (PanelItemDeclarations.View v : PanelItemDeclarations.views(w -> { })) {
                ItemKinds.Declared kind = used.get(v.kind());
                if (kind == null || !kind.modId().equals(v.modId())) continue;
                if (!seen.add(v.module() + "|" + v.kind())) continue; // a kind's first view of a module counts, as in moduleViews
                PanelItemDeclarations.Replaces r = v.replaces();
                if (r != null) views.add(new StandIns.View(v.modId(), v.module(), v.kind(), v.label(), r.help(), r.item(), r.name(), r.module()));
            }
            targets = StandIns.targets(views);
        }
        return targets;
    }

    /** The saved choice for an item: the option Settings shows (0: Bitwig's own). Never throws. */
    public static int choice(StandIns.Target target) {
        return target.position(saved(target.setting()));
    }

    /** Keeps the user's choice for an item, and builds the open panels that hold it again, so it shows at once. */
    public static void choose(StandIns.Target target, int option) {
        if (option == choice(target)) return;
        MOD.settings().put(target.setting(), target.choice(option));
        chosen = null;
        dpN.TVZ().asyncExec(() -> rebuild(target.key())); // after the current event, on Bitwig's UI thread
    }

    /** The panels built with an item views can stand in for, and the keys of those items. UI thread only; weak: a panel that goes is forgotten. */
    private static final Map<aQl, Set<String>> PANELS = new java.util.WeakHashMap<>();

    /** Builds the content of the open panels holding an item again, as Bitwig does when a panel's content changes. Nothing else is touched. */
    private static void rebuild(String key) {
        List<aQl> panels = new ArrayList<>();
        for (var e : PANELS.entrySet()) if (e.getValue().contains(key)) panels.add(e.getKey());
        int rebuilt = 0;
        for (aQl panel : panels) {
            try {
                if (panel.L_()) continue; // L_(): disposed
                dWr content = content(panel, 0);
                if (content == null) continue;
                content.MYI(); // MYI(): makes the content's widget again, through the panel's own factory, in place of the old one
                rebuilt++;
            } catch (Throwable t) {
                report("showing a chosen view in an open panel", t);
            }
        }
        log("module views: " + rebuilt + " open panel(s) built again for " + key);
    }

    /** The widget that holds a panel's content: the first {@code dWr} under it. */
    private static dWr content(dve widget, int depth) {
        if (widget instanceof dWr content) return content;
        if (depth > 8) return null;
        for (Object child : widget.jm_()) // jm_(): the children
            if (child instanceof dve w) {
                dWr found = content(w, depth + 1);
                if (found != null) return found;
            }
        return null;
    }

    private static StandIns.Chosen offered; // a view per item views can stand in for, picked or not: to know the panels that hold one

    /** Notes the panel being built when the item is one a view can stand in for, so a choice can show in it at once. */
    private static void note(String id, RlL item, aQC host) {
        if (offered == null) offered = StandIns.offered(replaceable());
        if (offered.isEmpty() || !(host instanceof aQl panel)) return;
        String itemClass = offered.byItem().isEmpty() ? null : documentClass(item);
        if (!offered.byHelp().containsKey(id) && !offered.byItem().containsKey(itemClass)) return;
        java.util.UUID module = moduleType(item);
        for (StandIns.View v : offered.all(id, itemClass, module)) PANELS.computeIfAbsent(panel, p -> new HashSet<>()).add(v.key());
    }

    private static String saved(String setting) {
        try {
            return MOD.settings().get(setting, "");
        } catch (Throwable t) {
            report("the setting " + setting, t);
            return "";
        }
    }

    /** The views the user picked: read once, and again after a choice. */
    private static StandIns.Chosen chosen() {
        StandIns.Chosen c = chosen;
        if (c == null) {
            chosen = c = StandIns.chosen(replaceable(), PanelItems::saved);
            for (var map : List.of(c.byHelp(), c.byItem())) for (var list : map.values()) for (StandIns.View v : list)
                log("module view '" + v.kind() + "' from mod " + v.modId() + " stands in for " + v.key() + ", as chosen in Settings");
        }
        return c;
    }

    /**
     * An item of one of Bitwig's own modules that the user picked a view for: Bitwig's widget is built, the view's widget made with
     * it as {@link PanelItem.Place#original()}, and Bitwig's added as a hidden child of the view's (so it stays alive). Null when no
     * view was picked (Bitwig's own then). When the view's widget can't be made or bound, Bitwig's own widget is returned.
     */
    static dve standIn(StandIns.Chosen chosen, String id, RlL item, aQr builder, aQC host) throws Exception {
        if (DEBUG) traceItem(id, item);
        String itemClass = chosen.byItem().isEmpty() ? null : documentClass(item);
        if (!chosen.byHelp().containsKey(id) && (itemClass == null || !chosen.byItem().containsKey(itemClass))) return null;
        StandIns.View v = chosen.find(id, itemClass, moduleType(item));
        if (v == null) return null;
        PanelItem kind = kinds().get(v.kind());
        if (kind == null) return null;
        dve original = builder.cfM(item, host);
        Object made;
        try {
            made = kind.create(new Marker(v.kind(), Map.of(), item.iCS(), original));
        } catch (Throwable t) {
            report("item " + v.kind(), t);
            return original;
        }
        if (!(made instanceof dve widget) || widget == original) {
            trace(v.key() + ": the view '" + v.kind() + "' made " + made + "; Bitwig's own");
            return original;
        }
        if (!bindable(widget, PREFIX + v.kind())) return original;
        if (original != null) widget.HL(original); // HL(widget): add a child (it isn't laid out: hidden, but alive)
        trace(v.key() + " -> view '" + v.kind() + "'");
        return widget;
    }

    private static final Set<String> traced = new HashSet<>();

    /** Debug Mode: each item of a module some view can stand in on, once, with its help ID and class, to help write {@code "replaces"}. */
    private static void traceItem(String id, RlL item) {
        java.util.UUID type = moduleType(item);
        if (type == null) return;
        if (replaceable().stream().noneMatch(t -> t.views().get(0).module().equals(type))) return;
        String key = type + " " + id + " " + documentClass(item);
        synchronized (traced) {
            if (traced.size() > 2000 || !traced.add(key)) return;
        }
        trace("module " + type + " item: help '" + id + "', class " + documentClass(item));
    }

    /** The name of an item's document class (e.g. {@code float_core.wavetable_panel_item}), or null. */
    static String documentClass(RlL item) {
        try {
            der c = item.nh_(); // nh_(): the object's document class
            return c == null ? null : c.uYs(); // uYs(): its name
        } catch (Throwable t) {
            return null;
        }
    }

    /** The type of the Grid module the item's panel belongs to, or null (not in a module's panel). */
    static java.util.UUID moduleType(RlL item) {
        try {
            Object o = item.iCS() == null ? null : item.iCS().K_(); // iCS(): the item's panel; K_(): its owner
            for (int level = 0; o instanceof oDc d && level < 8; level++, o = d.K_()) // K_(): the parent
                if (o instanceof rSf module) return module.Pgx().Hnt(); // Pgx(): its type; Hnt(): the UUID
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void log(String what) {
        try {
            MOD.log(what);
        } catch (Throwable ignored) {
        }
    }

    /**
     * A marker: its kind, its settings and the panel it is in. Names in the settings are resolved against the panel's
     * owner: a Grid module's contents, or a device's or modulator's contents (whose parameters sit under
     * {@code CONTENTS/<ID>}), and at most one owner above it.
     */
    /** Owners a lookup looks at: the panel's owner and the one above it. */
    static final int MAX_OWNERS = 2;

    record Marker(String kind, Map<String, String> settings, dfh panel, dve original) implements PanelItem.Place {
        /** The kind a marker's help ID names. */
        static String kindOf(String id) {
            String[] parts = id.substring(Math.min(id.length(), PREFIX.length())).trim().split("\\s+");
            return parts.length > 0 ? parts[0] : "";
        }

        static Marker parse(String id, dfh panel) {
            String rest = id.substring(PREFIX.length()).trim();
            String[] parts = rest.split("\\s+");
            Map<String, String> settings = new LinkedHashMap<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq > 0) settings.put(parts[i].substring(0, eq), parts[i].substring(eq + 1));
            }
            return new Marker(parts.length > 0 ? parts[0] : "", settings, panel, null);
        }

        @Override
        public String setting(String key, String fallback) {
            return settings.getOrDefault(key, fallback);
        }

        /**
         * With {@code scope=M3} (the marker came from a module fused into this one) a name is that module's: {@code ROLL} is
         * {@code M3_ROLL}. One that is called something else in the fused module is given by {@code scope.<ID>=<name>}
         * ({@code scope.IN=IN2}, its input that is the fused module's second), or, where several keep one name, its place among them
         * ({@code scope.WAVETABLE=1}, the second). A name that isn't there is null: never another inner module's.
         */
        @Override
        public <T> T find(String id, Class<T> type) {
            String prefix = prefix();
            if (prefix == null || id == null || id.isEmpty() || id.startsWith(prefix)) return resolve(id, type);
            T own = resolve(prefix + id, type);
            String now = own != null ? null : settings.get("scope." + id);
            if (now == null) return own;
            if (!now.matches("\\d+")) return resolve(now, type);
            int place = Integer.parseInt(now);
            if (owner() instanceof i2s contents)
                for (Object c : contents.SQN()) // SQN(): the owner's components
                    if (id.equals(ComponentNames.of(c)) && type.isInstance(c) && place-- == 0) return type.cast(c);
            return null;
        }

        /** What the names of the inner module the marker came from start with ({@code "M3_"}), or null outside a fused module. */
        private String prefix() {
            String s = settings.get("scope");
            return s == null || s.isEmpty() ? null : s + "_";
        }

        @Override
        public <T> List<T> components(Class<T> type) {
            List<T> all = new ArrayList<>(), mine = new ArrayList<>();
            if (!(owner() instanceof i2s contents)) return all;
            String prefix = prefix();
            boolean told = false; // whether any of them says whose it is
            for (Object c : contents.SQN()) {
                if (!type.isInstance(c)) continue;
                all.add(type.cast(c));
                String name = prefix == null ? null : ComponentNames.of(c);
                if (name == null) continue;
                told |= name.matches("M\\d+_.*");
                if (name.startsWith(prefix)) mine.add(type.cast(c));
            }
            return told ? mine : all;
        }

        @Override
        public void trace(String what) {
            PanelItems.trace(kind + ": " + what);
        }

        /**
         * The object the file names {@code id}, of type {@code type}, or null. Looked up by Bitwig's path lookup in the
         * panel's owner and at most the owner above it, never past a module's contents: above those are lists (module
         * slots, device chains) whose path segments Bitwig reads as indices, and a name there makes Bitwig log a
         * NumberFormatException for every lookup.
         */
        <T> T resolve(String id, Class<T> type) {
            if (id == null || id.isEmpty() || panel == null) return null;
            int level = 0;
            for (Object o = panel.K_(); o != null && level < MAX_OWNERS; o = o instanceof oDc y ? y.K_() : null, level++) {
                if (o instanceof off paths) {
                    for (String path : new String[]{id, "CONTENTS/" + id}) {
                        try {
                            Object found = paths.cfM(path, Object.class);
                            if (type.isInstance(found)) {
                                trace("resolve '" + path + "': owner " + level);
                                return type.cast(found);
                            }
                        } catch (Exception notThere) { // an unknown path or index: try the next
                        }
                    }
                }
                if (o instanceof i2s contents) { // a module's contents: its IDs end here
                    for (Object c : contents.SQN()) // SQN(): its components; Bitwig's lookup doesn't know an observer's ID
                        if (type.isInstance(c) && id.equals(ComponentNames.of(c))) return type.cast(c);
                    break;
                }
            }
            trace("resolve '" + id + "': not found (" + (level + 1) + " owner(s) looked at)");
            return null;
        }

        /** The panel's owner, the module's or device's contents. */
        @Override
        public Object owner() {
            return panel == null ? null : panel.K_();
        }
    }

    /** One trace line, in Debug Mode only: "[custom-device-registrar] ... item: <what>". */
    static void trace(String what) {
        if (!DEBUG) return;
        try {
            MOD.log("item: " + what);
        } catch (Throwable ignored) {
        }
    }

    /** Logs a failure once per session: the item then shows less, or Bitwig's own group; Bitwig keeps running. */
    static void report(String where, Throwable t) {
        if (reported) return;
        reported = true;
        try {
            MOD.log("panel items: " + where + " failed (further failures not logged)", t);
        } catch (Throwable ignored) {
        }
    }
}
