package bml.nitro.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import bitwig.obf.deH; // an int field of a document class
import bitwig.obf.deN; // a field of a document class
import bitwig.obf.dep; // a boolean field
import bitwig.obf.dey; // a double field
import bitwig.obf.dfa; // a number field with a range (Hnt(): min, FzB(): max)
import bitwig.obf.deV; // an action of a document class (cfM(obj, args): call it)
import bitwig.obf.dev; // the base of a document field (cfM: its name)
import bitwig.obf.det; // a colour field of a document class (TMF(obj): the colour)
import bitwig.obf.iok; // a colour (qoU(): 0xAARRGGBB)
import bitwig.obf.dpN; // Bitwig's UI event loop
import com.bitwig.flt.document.core.iface.NN; // a named document object (ay_(): its name)
import com.bitwig.flt.document.core.master.device.BVs; // a module (or component) whose children have names (SQN(): them)
import com.bitwig.ramona.core.oDc; // a document object
import bitwig.obf.eXY; // the scope a module's panel expressions read names from (the module)
import bitwig.obf.foz; // a listener
import bitwig.obf.fwH; // a polyphonic value observer (class 1815): 3 floats per voice, streamed only while listened to
import bitwig.obf.rMe; // a named, observable value of that scope
import bitwig.obf.w2G; // a data array's editing interface (a step data component)
import com.bitwig.flt.document.core.master.g2L; // a project document (iHb(): its files)
import bitwig.obf.lJz; // a module's wavetable component (TgI(): its table; cfM(ref, source, withMetadata): load one, undoable)
import bitwig.obf.sSW; // a wavetable reference (cfM(fileItem): one to a file; IwV(): its file item)
import bitwig.obf.qUk; // a file item of a wavetable reference (Hnt(): the file reference)
import com.bitwig.flt.document.core.master.oxY; // a file reference (LaE(): the local file, or null)
import com.bitwig.base.io.z2y; // a file path (cfM(String): from an absolute path)
import com.bitwig.flt.document.core.master.IbI; // a browser file result: path, metadata, origin
import com.bitwig.flt.document.core.master.XuI; // a file item reference (cfM(path))
import com.bitwig.flt.document.core.master.zbI; // where a loaded resource came from: item + file result
import com.bitwig.flt.document.file.iYN; // a project's files (cfM(): its folder)

/**
 * What a {@link CustomWidget} knows about its module, by name, as the panel's own expressions see it: the module's
 * parameters (and {@code MODULE_ACTIVE}), read, observed and set; the widget's
 * configuration (the marker's {@code key=value} settings); repainting. A widget on screen is redrawn on every display
 * frame, so it needs no timer to animate.
 */
public final class ModuleContext {
    private final java.util.List<eXY> scopes;   // the scopes up the widget's parents, nearest first (empty: names read as missing)
    private final Map<String, String> config;
    private final Runnable repaint;
    private final List<Runnable> cleanup = new ArrayList<>();
    private volatile boolean queued;

    private java.util.function.Consumer<String> log = s -> { };

    ModuleContext(java.util.List<eXY> scopes, Map<String, String> config, Runnable repaint) {
        this.scopes = scopes;
        this.config = config;
        this.repaint = repaint;
        this.off = null;
        this.src = null;
    }

    /**
     * A context on a {@link ViewSource} (a custom view in another host, such as Plug-in Panels): names are the view's
     * roles, read normalised (0..1) from the source; the audio levels it declared are {@link #level}. Since 1.9.0.
     */
    ModuleContext(ViewSource src, Map<String, String> config, Runnable repaint) {
        this.scopes = java.util.List.of();
        this.config = config;
        this.repaint = repaint;
        this.off = null;
        this.src = src;
    }

    private final ViewSource src;   // null: a module's (or offline) context

    /**
     * What a context outside Bitwig reads (a test): parameter values in their own units, their ranges, the
     * observers' buffers, the accent colour. Values the widget sets are written into {@code values()}, so it must be
     * a mutable map; a test changes a value there and paints again.
     */
    public interface Offline {
        Map<String, Object> values();
        double[] range(String name);        // null: no range
        float[] observer(int index);        // OBSERVER_LANES floats per voice, or null
        int observerVoices(int index);
        int accent();

        /** A colour of Bitwig's palette by its name, for {@link ModuleContext#themeColor}. 0: none, the widget's fallback. */
        default int themeColor(String name) { return 0; }

        /** A colour of Bitwig's interface theme by its name, for {@link ModuleContext#interfaceColor}. 0: none, the widget's fallback. */
        default int interfaceColor(String name) { return 0; }

        /** A data array by its ID, for {@link ModuleContext#array}; the widget's edits are written into it. Null: none. */
        default float[] array(String name) { return null; }

        /** The project's folder, for {@link ModuleContext#projectFolder}. Null: none. */
        default java.io.File projectFolder() { return null; }

        /** Whether the module has a wavetable, for {@link ModuleContext#hasWavetable}. */
        default boolean hasWavetable() { return false; }

        /** The module's wavetable file, for {@link ModuleContext#currentWavetable}. Null: none. */
        default java.io.File currentWavetable() { return null; }

        /** Loads a wavetable file, for {@link ModuleContext#loadWavetable}: null, or what went wrong. */
        default String loadWavetable(java.io.File file) { return "no wavetable offline"; }

        /** A named wavetable component's file, for {@link ModuleContext#currentWavetable(String)}. Null: none. */
        default java.io.File currentWavetable(String component) { return null; }

        /** A switch of a named wavetable component, for {@link ModuleContext#wavetableSwitch}. Null: not known. */
        default Boolean wavetableSwitch(String component, String name) { return null; }
    }

    private final Offline off;

    private ModuleContext(Offline off, Map<String, String> config) {
        this.scopes = java.util.List.of(); this.config = config; this.repaint = () -> { }; this.off = off; this.src = null;
    }

    /**
     * A context outside Bitwig, for testing a widget: {@code config} plays the marker's settings, {@code off} the module.
     * No listeners; {@link #repaint()} does nothing (the test paints, with {@link Canvas#on}); gestures, modulation and the
     * status bar are inert. Attach it to the widget ({@link CustomWidget#attach}) as the framework would. Since 1.9.0.
     */
    public static ModuleContext offline(Offline off, Map<String, String> config) {
        return new ModuleContext(java.util.Objects.requireNonNull(off, "off"), config == null ? Map.of() : config);
    }

    /**
     * A custom view's context outside Bitwig, for testing a view: its roles and levels read from {@code src} (a test's
     * {@link ViewSource}, which gives the real units too), {@code config} its settings. {@link #repaint()} does nothing;
     * {@link #begin} and {@link #end} reach the source. {@link #interfaceColor} and {@link #themeColor} give the fallbacks.
     * Since 1.9.0.
     */
    public static ModuleContext offlineView(ViewSource src, Map<String, String> config) {
        ModuleContext c = new ModuleContext(java.util.Objects.requireNonNull(src, "src"), config == null ? Map.of() : config, () -> { });
        c.inert = true;
        return c;
    }

    private boolean inert;   // a test's view context: no event loop to repaint on

    /** The same, with the widget's {@link #log} lines going to {@code log} (by default they go nowhere). */
    public static ModuleContext offline(Offline off, Map<String, String> config, java.util.function.Consumer<String> log) {
        ModuleContext c = offline(off, config);
        if (log != null) c.logTo(log);
        return c;
    }

    // ---------- configuration ----------

    /** The help id's {@code key=value} pairs. */
    public Map<String, String> config() { return config; }
    public String config(String key, String fallback) { return config.getOrDefault(key, fallback); }
    public double config(String key, double fallback) {
        try { return Double.parseDouble(config.get(key)); } catch (Exception e) { return fallback; }
    }

    /** Writes a line to the session log (Debug Mode). */
    public void log(String line) { log.accept(line); }
    void logTo(java.util.function.Consumer<String> l) { log = l; }

    /** Whether the widget found its module (the scope its names are read from). */
    public boolean hasScope() { return off != null || src != null || !scopes.isEmpty(); }

    // ---------- a custom view's source (Plug-in Panels); since 1.9.0 ----------

    /** Whether this context reads a custom view's roles ({@link ViewSource}) rather than a module's names. */
    public boolean isView() { return src != null; }

    /**
     * An audio level the view declared, linear (1 = 0 dBFS), RMS: {@code "input"} or {@code "output"}; NaN when the host
     * doesn't supply it (and always in a Grid module, for now).
     */
    public double level(String which) { return levelOf(which, false); }

    /** The same, peak. */
    public double levelPeak(String which) { return levelOf(which, true); }

    private double levelOf(String which, boolean peak) {
        if (src == null) return Double.NaN;
        try { return src.level(which, peak); } catch (Throwable t) { return Double.NaN; }
    }

    /** The text of a name's value as its parameter shows it ("300 ms"), or null. With a view source, the role's parameter's text. */
    public String text(String name) {
        if (src != null) try { return src.text(name); } catch (Throwable t) { return null; }
        Object v = get(name);
        return v == null ? null : v.toString();
    }

    /** The name of the parameter a view's role is assigned to (or the name itself in a module), or null when there is none. */
    public String parameterName(String name) {
        if (src != null) try { return src.parameterName(name); } catch (Throwable t) { return null; }
        if (!has(name)) return null;
        String sn = scoped(name);
        return sn != null && (paramNamed(sn) != null || propNamed(sn) != null) ? sn : name;
    }

    private static double viewValue(double v, double fallback) { return Double.isNaN(v) ? fallback : v; }
    // ---------- the module's names ----------

    // ---------- the inner module a widget came from (setting "scope"); since 1.9.0 ----------

    /**
     * The inner module a widget was copied from when modules were fused into one (Grid Device Builder writes {@code scope=M4}),
     * as the prefix fusion gave its names ({@code "M4_"}), or null. Its parameters, data arrays and observers are then read under
     * that prefix first ({@code POSITION} is {@code M4_POSITION}), so the widget's own settings need no rewriting and two copies of
     * one module in a fused module each find their own.
     */
    private String scopePrefix() {
        String s = config == null ? null : config.get("scope");
        return s == null || s.isEmpty() ? null : s + "_";
    }

    /** {@code name} under the widget's scope, or null when it has none. */
    private String scoped(String name) {
        String p = scopePrefix();
        return p == null || name == null || name.startsWith(p) ? null : p + name;
    }

    /**
     * Where the widget's inner module's component of that name stands among the fused module's components of that name
     * ({@code scope.WAVETABLE=1}: the second), or -1. Such components keep their name in a fused module (Bitwig keeps
     * their presets by it), so they are told apart by their place.
     */
    private int scopedPlace(String component) {
        String v = config == null || scopePrefix() == null ? null : config.get("scope." + component);
        try { return v == null ? -1 : Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return -1; }
    }

    /** The inner module the widget came from ({@code "M4"}), or null outside a fused module. */
    public String scope() { String p = scopePrefix(); return p == null ? null : p.substring(0, p.length() - 1); }

    /** A name's value in the nearest scope that knows it (a panel knows only its own names; the module knows its parameters). */
    private rMe prop(String name) {
        String sn = scoped(name);
        if (sn != null) { rMe p = propNamed(sn); if (p != null) return p; }
        return propNamed(name);
    }

    private rMe propNamed(String name) {
        if (name == null) return null;
        for (eXY s : scopes) {
            try { rMe p = s.e_(name); if (p != null) return p; } catch (Throwable ignored) { }   // e_: the name's value
        }
        return null;
    }

    /** The parameter object itself (Bitwig's), for the host; null offline or if there is none. */
    Object parameter(String name) { return off != null || name == null ? null : param(name); }

    private oDc param(String name) {
        String sn = scoped(name);
        if (sn != null) { oDc o = paramNamed(sn); if (o != null) return o; }
        return paramNamed(name);
    }

    private oDc paramNamed(String name) {
        if (name == null || name.isEmpty()) return null;
        for (eXY s : scopes) {
            if (!(s instanceof BVs b)) continue;
            try { for (Object c : b.SQN()) if (c instanceof NN n && c instanceof oDc o && name.equals(n.ay_())) return o; } catch (Throwable ignored) { }
        }
        return null;
    }

    /**
     * The values the engine sends to the module's value observers (class 1815, "polyphonic observer atom"): the
     * {@code index}-th observer among the module's children, in document order, as its float buffer (lanes per voice),
     * or null. The buffer is found by its type (the observer's only float[] field), not by an obfuscated name.
     * Observers don't expose NAME_x as module properties; only panel expressions see those names.
     */
    public float[] observer(int index) {
        if (off != null) return off.observer(index);
        fwH o = observerAtom(index);
        if (o == null) return null;
        try { return (float[]) floatBuffer(o.getClass()).get(o); } catch (Throwable t) { return null; }
    }

    /**
     * Number of voices the engine last sent for the {@code index}-th observer (0 until data arrives). Buffer layout
     * (fwH): {@code OBSERVER_LANES} floats per voice, voice by voice, up to 128 voices;
     * only the first {@code voices} are written.
     */
    public int observerVoices(int index) {
        if (off != null) return off.observerVoices(index);
        fwH o = observerAtom(index);
        try { return o == null ? 0 : o.cfM(); } catch (Throwable t) { return 0; }   // cfM(): the voice count of the last message
    }

    /** Lane {@code lane} (0..2) of voice {@code voice} of the {@code index}-th observer, or NaN. */
    public float observerValue(int index, int voice, int lane) {
        if (off != null) { float[] b = off.observer(index); int i = voice * OBSERVER_LANES + lane; return b == null || i >= b.length ? Float.NaN : b[i]; }
        fwH o = observerAtom(index);
        try { return o == null ? Float.NaN : o.cfM(voice, lane); } catch (Throwable t) { return Float.NaN; }
    }

    /** Floats per voice in an observer's buffer (QNk() in fwH). */
    public static final int OBSERVER_LANES = 3;

    // Bitwig streams an observer's values from the engine ONLY while something listens to it (fwH.Hnt(foz) adds a listener
    // and counts it in its HOU, which opens the engine channel at count 1 and closes it at 0). Native panels listen through
    // their expressions; a custom widget must do it too, or the buffer stays all zeros. Each observer is subscribed once per
    // context, repaints the widget when its values change, and is released on detach.
    private final Map<Integer, fwH> observed = new java.util.HashMap<>();

    /** Whether the component is one of the inner module's whose names start with {@code prefix}. */
    private static boolean named(Object component, String prefix) {
        String name = bml.nitro.internal.ComponentNames.of(component);
        return name != null && name.startsWith(prefix);
    }

    private fwH observerAtom(int index) {
        fwH known = observed.get(index);
        if (known != null) return known;
        String prefix = scopePrefix();
        for (eXY s : scopes) {
            if (!(s instanceof BVs b)) continue;
            int k = 0;
            try {
                if (prefix != null) {   // a fused module: count only the observers of the widget's inner module, if fusion named them so
                    boolean named = false;
                    for (Object c : b.SQN()) if (c instanceof fwH && named(c, prefix)) { named = true; break; }
                    if (!named) prefix = null;
                }
                for (Object c : b.SQN()) {
                    if (!(c instanceof fwH o)) continue;
                    if (prefix != null && !named(c, prefix)) continue;
                    if (k++ != index) continue;
                    foz l = e -> repaint();
                    o.Hnt(l);                                  // listen to lane 0's mean: opens the engine stream
                    cleanup.add(() -> { try { o.FzB(l); } catch (Throwable ignored) { } });
                    observed.put(index, o);
                    return o;
                }
            } catch (Throwable t) { log("observer " + index + ": " + t); }
            return null;
        }
        return null;
    }

    private static final Map<Class<?>, java.util.Optional<java.lang.reflect.Field>> FLOAT_BUFFER = new java.util.concurrent.ConcurrentHashMap<>();

    private static java.lang.reflect.Field floatBuffer(Class<?> c) {
        return FLOAT_BUFFER.computeIfAbsent(c, k -> {
            for (java.lang.reflect.Field f : k.getDeclaredFields())
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == float[].class) { f.setAccessible(true); return java.util.Optional.of(f); }
            return java.util.Optional.empty();
        }).orElse(null);
    }

    /** The parameter's "value" field (decimal, boolean or int), as its class describes it. */
    private static deN valueField(oDc o) {
        try { return o.nh_().cfM("value"); } catch (Throwable t) { return null; }   // nh_(): the class; cfM(name): a field
    }

    /**
     * A parameter's range {min, max}: its own "min"/"max" fields if it has them, else its value field's range, or
     * null when it has none (a value that isn't a ranged number).
     */
    public double[] range(String name) {
        if (src != null) return src.has(name) ? new double[]{ 0, 1 } : null;   // a view's roles are normalised
        if (off != null) return off.range(name);
        oDc o = param(name);
        if (o == null) return null;
        try {
            deN a = o.nh_().cfM("min"), b = o.nh_().cfM("max");
            if (a instanceof dey x && b instanceof dey y) { double lo = x.lYc(o), hi = y.lYc(o); if (hi > lo) return new double[]{ lo, hi }; }
        } catch (Throwable ignored) { }
        try {   // the value type (v3U.bS_(): gDs, wGc() min, qoU() max): our generated parameters have no min / max fields
            if (o instanceof bitwig.obf.v3U v && v.bS_() instanceof bitwig.obf.gDs t && t.qoU() > t.wGc()) return new double[]{ t.wGc(), t.qoU() };
        } catch (Throwable ignored) { }
        try {
            if (valueField(o) instanceof dfa f && f.Hnt() != null && f.FzB() != null) {
                double lo = f.Hnt().doubleValue(), hi = f.FzB().doubleValue();
                if (hi > lo && !Double.isInfinite(lo) && !Double.isInfinite(hi)) return new double[]{ lo, hi };
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** A parameter's action (get_normalized_value, started_adjusting...), or null. */
    private static deV action(oDc o, String name) {
        try { return o.nh_().cfM(name) instanceof deV a ? a : null; } catch (Throwable t) { return null; }
    }

    private final java.util.Set<String> reportedActions = new java.util.HashSet<>();

    /** Calls a parameter's action; null if it has none or it failed (logged once per action). */
    private Object call(oDc o, String name, Object... args) {
        deV a = action(o, name);
        if (a == null) return null;
        try { return a.cfM(o, java.util.Arrays.asList(args)); }
        catch (Throwable t) {
            if (reportedActions.add(name)) {
                StringBuilder sig = new StringBuilder();
                try { for (int i = 0; i < a.UNj(); i++) sig.append(i > 0 ? ", " : "").append(a.cfM(i).WVl()).append(':').append(a.cfM(i).P_()); } catch (Throwable ignored) { }
                log("custom widget: action " + name + "(" + sig + ") failed: " + t);
            }
            return null;
        }
    }

    /**
     * A name's value as 0..1, as its knob shows it (the parameter's own range and curve), or the fallback. A name
     * that isn't a parameter (no such scaling) gives its plain value.
     */
    public double normalized(String name, double fallback) {
        if (src != null) try { return viewValue(src.normalized(name), fallback); } catch (Throwable t) { return fallback; }
        if (off != null) {
            double v = number(name, Double.NaN), rr[] = off.range(name);
            return v != v ? fallback : rr == null ? v : (v - rr[0]) / (rr[1] - rr[0]);
        }
        oDc o = param(name);
        if (o != null && call(o, "get_normalized_value") instanceof Number n) return n.doubleValue();
        double[] r = range(name);
        double v = number(name, Double.NaN);
        if (Double.isNaN(v)) return fallback;
        return r == null ? v : (v - r[0]) / (r[1] - r[0]);
    }

    /**
     * Sets a name from 0..1, as moving its knob would (the parameter's own range and curve). Out of 0..1 is clamped; NaN
     * and infinity are refused (false).
     */
    public boolean setNormalized(String name, double n) {
        if (!Double.isFinite(n)) return false;
        double c = Math.max(0, Math.min(1, n));
        if (src != null) try { return src.setNormalized(name, c); } catch (Throwable t) { return false; }
        oDc o = param(name);
        if (o != null && action(o, "set_normalized_from_controller") != null) {
            call(o, "set_normalized_from_controller", c);
            return true;
        }
        double[] r = range(name);
        return set(name, r == null ? c : r[0] + c * (r[1] - r[0]));
    }

    /**
     * Starts a gesture on some names (their knobs show they're being touched; one undo step until {@link #end}). In a custom
     * view, on the roles' parameters through the host ({@link ViewSource#begin}): one undo step and one automation touch.
     */
    public void begin(String... names) {
        if (src != null) { for (String n : names) try { src.begin(n); } catch (Throwable t) { log("custom view: begin " + n + " failed: " + t); } return; }
        for (String n : names) { oDc o = param(n); if (o != null) call(o, "started_adjusting", true, true); }
    }
    // Both actions take (is_from_reliable_source, is_long_running_multi_event_adjustment); without arguments they fail.
    // begin and end must pass the same ones, or the adjustment never finishes and the display stops responding.

    /** #rrggbb or #rrggbbaa (alpha last, as layouts write it) as 0xAARRGGBB; the fallback for anything else. */
    static int hexColor(String s, int fallback) {
        if (s.length() != 7 && s.length() != 9) return fallback;
        try {
            long v = Long.parseLong(s.substring(1), 16);
            int a = 0xFF;
            if (s.length() == 9) { a = (int) (v & 0xFF); v >>= 8; }
            return (a << 24) | (int) (v & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Sets a custom view's role to its parameter's default, as a double-click on its knob does in the host ({@link
     * ViewSource#reset}): one undo step and one automation touch. False when it can't: no parameter, a host that can't, or
     * outside a view. Since 1.9.0.
     */
    public boolean reset(String name) {
        if (src == null) return false;
        try { return src.reset(name); } catch (Throwable t) { log("custom view: reset " + name + " failed: " + t); return false; }
    }

    /** Ends a gesture started with {@link #begin}. */
    public void end(String... names) {
        if (src != null) { for (String n : names) try { src.end(n); } catch (Throwable t) { log("custom view: end " + n + " failed: " + t); } return; }
        for (String n : names) { oDc o = param(n); if (o != null) call(o, "finished_adjusting", true, true); }
    }

    /**
     * A custom view's role in real units: the host's map for it (a panel's own) over the one the view declares
     * ({@code custom_views} roles' {@code min}, {@code max}, {@code scale}, {@code unit}). Null outside a view, or when
     * neither gives one. Since 1.9.0.
     */
    public ViewSource.Units units(String name) {
        if (src == null || name == null) return null;
        try { return src.units(name); } catch (Throwable t) { return null; }
    }

    /** A view role's value in its real units ({@link #units}), or the fallback (no map, nothing assigned). Since 1.9.0. */
    public double real(String name, double fallback) {
        ViewSource.Units u = units(name);
        double v = u == null ? Double.NaN : u.real(normalized(name, Double.NaN));
        return Double.isNaN(v) ? fallback : v;
    }

    /** Sets a view role from a value in its real units ({@link #units}); false when it has no map or can't be set. Since 1.9.0. */
    public boolean setReal(String name, double value) {
        ViewSource.Units u = units(name);
        double n = u == null ? Double.NaN : u.normalized(value);
        return !Double.isNaN(n) && setNormalized(name, n);
    }

    /** Whether the name has a value field, so the module knows it (a parameter, MODULE_ACTIVE, ...). */
    public boolean has(String name) { if (src != null) try { return src.has(name); } catch (Throwable t) { return false; }
        return off != null ? off.values().containsKey(name) : param(name) != null || prop(name) != null; }

    /**
     * A parameter's value with its modulation applied (its "modulated_value" field, as knobs draw their modulation ring), in the
     * parameter's units; the plain value when it has none, offline, or isn't a parameter. Compare with {@link #number} to see
     * whether something modulates it.
     */
    public double modulated(String name, double fallback) {
        if (src != null) try { return viewValue(src.modulated(name), fallback); } catch (Throwable t) { return fallback; }
        if (off != null) return number(name, fallback);
        oDc o = param(name);
        if (o != null) try {
            if (o.nh_().cfM("modulated_value") instanceof dey d) {   // nh_(): its class; cfM(name): a field; lYc(o): read
                if (modWatched.add(name)) {   // observed, as a knob observes it: the engine may only send live values of watched parameters
                    foz l = e -> { };
                    d.cfM(o, l); cleanup.add(() -> d.MRY(o, l));   // cfM(obj, listener): add; MRY: remove
                }
                double m = d.lYc(o);
                return m;
            }
        } catch (Throwable ignored) { }
        return number(name, fallback);
    }
    private final java.util.Set<String> modWatched = new java.util.HashSet<>();

    /**
     * The amounts of the modulations routed to a parameter (one per routing, in the parameter's units, as the knob's context menu
     * lists them: v3U.BBT() -> E2M, TMF() = amount), or an empty array. Grid modulators are per voice: their live value isn't in
     * the UI ({@link #modulated} stays still), so displays draw these ranges, as knobs draw their ring.
     */
    public double[] modulationAmounts(String name) {
        if (off != null) return new double[0];
        oDc o = param(name);
        if (!(o instanceof bitwig.obf.v3U v)) return new double[0];   // v3U: a parameter as the UI sees it
        try {
            java.util.List<?> l = v.BBT();                              // BBT(): its modulation routings (E2M)
            double[] a = new double[l == null ? 0 : l.size()];
            for (int i = 0; i < a.length; i++) a[i] = l.get(i) instanceof bitwig.obf.E2M m ? m.TMF() : 0;   // TMF(): the amount
            return a;
        } catch (Throwable t) { return new double[0]; }
    }

    /**
     * Whether a modulator is in mapping mode (its arrow clicked: a drag on a control sets that modulator's amount), seen from this
     * parameter (the parameter's mapping state, pHd.wIw().dnz(): the active source). Displays tint their modulatable parts then,
     * as Bitwig tints its controls.
     */
    public boolean mappingActive(String name) {
        if (off != null) return false;
        try {
            oDc o = param(name);
            return o instanceof bitwig.obf.v3U v && v.IwV(com.bitwig.flt.document.core.iface.pHd.class) instanceof com.bitwig.flt.document.core.iface.pHd ph
                && ph.wIw().dnz() != null;   // IwV(Class): a service; wIw(): the mapping state; dnz(): the active source
        } catch (Throwable t) { return false; }
    }

    /** A name's current value: a Double, Integer, Boolean, String... or null. */
    public Object get(String name) {
        if (src != null) { double v = normalized(name, Double.NaN); return Double.isNaN(v) ? null : v; }
        if (off != null) return off.values().get(name);
        oDc o = param(name);
        if (o != null) {
            deN f = valueField(o);
            try {
                if (f instanceof dey d) return d.lYc(o);   // lYc(obj): the value
                if (f instanceof dep d) return d.lYc(o);
                if (f instanceof deH d) return d.lYc(o);
            } catch (Throwable ignored) { }
        }
        rMe p = prop(name);
        try { return p == null ? null : p.getValue(); } catch (Throwable t) { return null; }
    }

    /** A name's value as a number (booleans as 0/1), or the fallback. */
    public double number(String name, double fallback) {
        Object v = get(name);
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof Boolean b) return b ? 1 : 0;
        return fallback;
    }

    /**
     * Sets a name's value, converted to the type it has now. A number outside the parameter's range is clamped to it.
     * False if it can't be set, or if the number is NaN or infinite.
     */
    public boolean set(String name, Object value) {
        if (value instanceof Number n) {
            double v = n.doubleValue();
            if (!Double.isFinite(v)) return false;
            double[] r = range(name);
            if (r != null && (v < r[0] || v > r[1])) value = Math.max(r[0], Math.min(r[1], v));
        }
        if (off != null) { if (!off.values().containsKey(name)) return false; off.values().put(name, value); return true; }
        if (src != null) return (value instanceof Number || value instanceof Boolean) && setNormalized(name, value instanceof Boolean b ? (b ? 1 : 0) : ((Number) value).doubleValue());
        oDc o = param(name);
        if (o != null && (value instanceof Number || value instanceof Boolean)) {
            deN f = valueField(o);
            double v = value instanceof Boolean b ? (b ? 1 : 0) : ((Number) value).doubleValue();
            try {
                if (f instanceof dey d) { d.cfM(o, v); return true; }            // cfM(obj, value): set it
                if (f instanceof dep d) { d.cfM(o, v >= 0.5); return true; }
                if (f instanceof deH d) { d.cfM(o, (int) Math.round(v)); return true; }
            } catch (Throwable t) { return false; }
        }
        rMe p = prop(name);
        if (p == null) return false;
        try {
            if (!p.isSettable()) return false;
            Object now = p.getValue();
            Object v = value;
            if (value instanceof Number n) {
                if (now instanceof Integer) v = (int) Math.round(n.doubleValue());
                else if (now instanceof Long) v = Math.round(n.doubleValue());
                else if (now instanceof Float) v = n.floatValue();
                else if (now instanceof Boolean) v = n.doubleValue() >= 0.5;
                else v = n.doubleValue();
            }
            p.setValue(v);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Calls {@code changed} on the UI thread when a name's value changes (until the widget is detached). */
    public void observe(String name, Runnable changed) {
        if (off != null) return;
        if (src != null) {
            try { Runnable stop = src.observe(name, () -> dpN.TVZ().asyncExec(changed)); if (stop != null) cleanup.add(stop); } catch (Throwable ignored) { }
            return;
        }
        oDc o = param(name);
        if (o != null) {
            deN f = valueField(o);
            foz l = e -> dpN.TVZ().asyncExec(changed);
            try {
                if (f instanceof dey d) { d.cfM(o, l); cleanup.add(() -> d.MRY(o, l)); return; }   // cfM(obj, listener): add; MRY: remove
                if (f instanceof dep d) { d.cfM(o, l); cleanup.add(() -> d.MRY(o, l)); return; }
                if (f instanceof deH d) { d.cfM(o, l); cleanup.add(() -> d.MRY(o, l)); return; }
            } catch (Throwable ignored) { }
        }
        rMe p = prop(name);
        if (p == null) return;
        try {
            if (!p.isObservable()) return;
            foz l = e -> dpN.TVZ().asyncExec(changed);
            p.addListener(l);
            cleanup.add(() -> { try { p.removeListener(l); } catch (Throwable ignored) { } });
        } catch (Throwable ignored) { }
    }

    /** Repaints when the name changes: the usual case. */
    public void watch(String... names) { for (String n : names) observe(n, this::repaint); }

    private String colorField;   // the name of the module's colour field once found (logged once)
    private boolean colorReported;

    /**
     * The module's colour (the one set in Bitwig's inspector) as 0xFFRRGGBB, or {@code fallback}. Only the nearest
     * module is asked: the device and the track above it have colours too.
     */
    public int moduleColor(int fallback) {
        if (off != null) return off.accent() != 0 ? off.accent() : fallback;
        for (eXY s : scopes) {
            if (!(s instanceof BVs b) || !(s instanceof oDc o)) continue;
            StringBuilder seen = new StringBuilder();
            int accent = accentColor(o);
            if (accent != 0) return accent;
            try {
                for (deN f : o.nh_().FzB) {   // nh_(): the class; FzB: its fields
                    if (!(f instanceof det d)) continue;
                    String n = ((dev) f).cfM;   // dev.cfM: the field's name (deN hides it with a field of its own)
                    seen.append(n).append(' ');
                    if (colorField != null && !colorField.equals(n)) continue;
                    iok c = d.TMF(o);
                    if (c == null) continue;
                    if (colorField == null) colorField = n;
                    return 0xFF000000 | (c.qoU() & 0xFFFFFF);
                }
            } catch (Throwable t) { seen.append(t); }
            // not on the module itself: its parents (the Grid node holding it), at most 3 levels, stopping at the first colour field
            oDc p = o;
            StringBuilder diag = new StringBuilder();
            for (int lvl = 1; lvl <= 4; lvl++) {
                try { p = p.K_(); } catch (Throwable t) { p = null; }   // K_(): the parent
                if (p == null) break;
                diag.append(" | ").append(lvl).append(' ').append(p.getClass().getSimpleName()).append(':');
                try {
                    for (deN f : p.nh_().FzB) {
                        String n = ((dev) f).cfM;
                        String ln = n.toLowerCase();
                        if (ln.contains("col") || ln.contains("tint") || ln.contains("hue")) diag.append(' ').append(n).append('=').append(f.getClass().getSimpleName());
                        if (f instanceof det d && !n.equals("color_tint") && lvl <= 2 && (colorField == null || colorField.equals(n))) {   // color_tint: the device's, not the module's
                            iok c = d.TMF(p);
                            if (c == null) continue;
                            if (colorField == null) colorField = n;
                            return 0xFF000000 | (c.qoU() & 0xFFFFFF);
                        }
                    }
                } catch (Throwable t) { diag.append(' ').append(t); }
            }
            if (!colorReported) {
                colorReported = true;
                log("custom widget: no colour on the module " + o.getClass().getSimpleName() + "; colour fields: " + seen + diag);
            }
            return fallback;
        }
        return fallback;
    }

    private boolean accentReported;

    /**
     * Colours for the names of Bitwig's accent enum (6.1: RED ... DARK_GREY, FREQUENCY_RAINBOW, INHERIT, DEFAULT, IMAGE),
     * close to what Bitwig draws. Names not here (DEFAULT, INHERIT, ...) give no colour: the widget's own then.
     */
    private java.util.function.ToIntFunction<Object> accentResolver;
    /** The host's way to turn the module's accent_color value into the colour Bitwig draws it in (its theme). */
    void accentResolver(java.util.function.ToIntFunction<Object> r) { accentResolver = r; }

    private java.util.function.ToIntFunction<String> themeColors;
    /** The host's way to turn a palette colour's name into the colour Bitwig's theme draws it in. */
    void themeColors(java.util.function.ToIntFunction<String> r) { themeColors = r; }

    /**
     * A colour of Bitwig's palette, the one modules are coloured with, as the current theme draws it: 0xFFRRGGBB, or
     * {@code fallback} for an unknown name. The names, in any case: red, orange, yellow, lime, green, mint, turquoise, blue,
     * purple, white, black, light_grey, grey, dark_grey. For the module's own colour, {@link #moduleColor}. Since 1.9.0.
     */
    public int themeColor(String name, int fallback) {
        if (name == null) return fallback;
        int c = 0;
        try {
            c = off != null ? off.themeColor(name) : themeColors != null ? themeColors.applyAsInt(name) : 0;
        } catch (Throwable t) {
            if (!themeReported) { themeReported = true; log("custom widget: theme colour " + name + " failed: " + t); }
        }
        return c != 0 ? c : fallback;
    }

    private boolean themeReported;

    private java.util.function.ToIntFunction<String> interfaceColors;
    /** The host's way to find a colour of Bitwig's interface theme by name. */
    void interfaceColors(java.util.function.ToIntFunction<String> r) { interfaceColors = r; }

    /**
     * A colour of Bitwig's interface theme by its name, as the theme sheet lists them ("Display Background", "Grey 5",
     * "Automation Color"...), as the current theme draws it now: 0xAARRGGBB (its alpha kept), or {@code fallback} for a name
     * the theme doesn't have; or a colour written out, #rrggbb or #rrggbbaa (alpha last, as Plug-in Panels layouts write it). Read
     * it at each paint, so a changed theme shows at once. Since 1.9.0.
     */
    public int interfaceColor(String name, int fallback) {
        if (name == null) return fallback;
        String s = name.trim();
        if (s.startsWith("#")) return hexColor(s, fallback); // a colour written out (since 1.9.0): #rrggbb or #rrggbbaa
        int c = 0;
        try {
            c = off != null ? off.interfaceColor(name) : interfaceColors != null ? interfaceColors.applyAsInt(name) : 0;
        } catch (Throwable t) {
            if (!themeReported) { themeReported = true; log("custom widget: interface colour " + name + " failed: " + t); }
        }
        return c != 0 ? c : fallback;
    }

    /** A class's no-argument methods that return a colour, looked up once: the colour itself is asked for each time (it can change). */
    private static final ClassValue<List<java.lang.reflect.Method>> COLOUR_METHODS = new ClassValue<>() {
        @Override protected List<java.lang.reflect.Method> computeValue(Class<?> type) {
            List<java.lang.reflect.Method> all = new ArrayList<>();
            for (java.lang.reflect.Method m : type.getMethods()) if (m.getParameterCount() == 0 && m.getReturnType() == iok.class) all.add(m);
            return all;
        }
    };

    /**
     * The module's "accent_color" (the colour chosen in the inspector; an enum field, {@code den}) as 0xFFRRGGBB, or 0.
     * The enum's own colour is found by reflection: a no-argument method returning a colour ({@code iok}). Grid
     * modules keep their colour there, not in a colour field.
     */
    private int accentColor(oDc o) {   // asked for on every paint
        try {
            deN f = o.nh_().cfM("accent_color");
            if (!(f instanceof bitwig.obf.den d)) return 0;
            Object v = d.MRY(o);   // MRY(obj): the value
            if (v == null) return 0;
            for (java.lang.reflect.Method m : COLOUR_METHODS.get(v.getClass())) {
                iok c = (iok) m.invoke(v);
                if (c != null) return 0xFF000000 | (c.qoU() & 0xFFFFFF);
            }
            // the enum has no colour of its own: Bitwig's theme gives it (the host asks it as Bitwig's own panels do), never a table of ours
            if (accentResolver != null) {
                int c = accentResolver.applyAsInt(v);
                if (c != 0) return c;
            }
            if (!accentReported) {
                accentReported = true;
                StringBuilder b = new StringBuilder();
                for (java.lang.reflect.Method m : v.getClass().getMethods()) if (m.getParameterCount() == 0) b.append(m.getName()).append(':').append(m.getReturnType().getSimpleName()).append(' ');
                Object[] all = v.getClass().getEnumConstants();
                log("custom widget: accent_color " + v + " (" + v.getClass().getName() + "), no colour method; values " + (all == null ? "?" : java.util.Arrays.toString(all)) + "; methods " + b);
            }
        } catch (Throwable t) {
            if (!accentReported) { accentReported = true; log("custom widget: accent_color failed: " + t); }
        }
        return 0;
    }

    // ---------- a view standing in for Bitwig's own item ----------

    private java.util.function.BooleanSupplier original;
    void original(java.util.function.BooleanSupplier action) { original = action; }

    /**
     * For a view standing in for an item of one of Bitwig's own modules: does what a click on Bitwig's item would. For the
     * wavetable display ({@code float_core.wavetable_panel_item}) that opens Bitwig's wavetable browser for the module. False
     * when the item has no action the framework knows, for a widget placed by a marker, and offline. Call on the UI thread.
     */
    public boolean originalAction() {
        try {
            return original != null && original.getAsBoolean();
        } catch (Throwable t) {
            log("custom widget: the original item's action failed: " + t);
            return false;
        }
    }

    // ---------- the module's wavetable ----------

    /**
     * The widget's wavetable component in the nearest module, or null. Outside a fused module: the one named WAVETABLE, as in
     * Bitwig's Wavetable module, else the first one. For a widget of a fused module's inner module ({@code scope}): the one
     * whose name starts with that module's prefix, else the one at its place among those still named WAVETABLE. Never
     * another inner module's.
     */
    private lJz wavetableComponent() {
        for (eXY sc : scopes) {
            if (!(sc instanceof BVs b)) continue;   // the nearest module only
            String prefix = scopePrefix();
            if (prefix != null) {
                java.util.List<lJz> plain = new ArrayList<>();
                boolean others = false;
                try {
                    for (Object c : b.SQN()) {   // SQN(): the named children
                        if (!(c instanceof lJz w)) continue;
                        String name = c instanceof NN n ? n.ay_() : null;
                        if (name != null && name.startsWith(prefix)) return w;
                        if ("WAVETABLE".equals(name)) plain.add(w); else others = true;
                    }
                } catch (Throwable ignored) { }
                int place = scopedPlace("WAVETABLE");
                if (place >= 0) return place < plain.size() ? plain.get(place) : null;
                return plain.size() == 1 && !others ? plain.get(0) : null;   // no place written: only where there is no choice
            }
            lJz named = wavetableNamed("WAVETABLE");
            if (named != null) return named;
            try { for (Object c : b.SQN()) if (c instanceof lJz w) return w; } catch (Throwable ignored) { }
            return null;
        }
        return null;
    }

    /** The nearest module's wavetable component of exactly that name, or null. */
    private lJz wavetableNamed(String component) {
        if (component == null) return null;
        for (eXY sc : scopes) {
            if (!(sc instanceof BVs b)) continue;
            try { return b.cfM(component) instanceof lJz w ? w : null; } catch (Throwable ignored) { return null; }   // cfM(name): a named child
        }
        return null;
    }

    /**
     * Whether the module holds Bitwig's wavetable component (its Wavetable module does; a view of it, see the README,
     * reaches it), so {@link #currentWavetable()} and {@link #loadWavetable} work.
     */
    public boolean hasWavetable() { return off != null ? off.hasWavetable() : wavetableComponent() != null; }

    private boolean reportedWavetable;

    /**
     * The file of the wavetable the module plays now, or null (none, or not a file Bitwig resolves locally). It follows the
     * browser, presets and undo: read it when you paint.
     */
    public java.io.File currentWavetable() {
        if (off != null) return off.currentWavetable();
        return file(wavetableComponent());
    }

    /**
     * The file of the wavetable a named component of the module plays now, or null (no such component, no table, or not a
     * file Bitwig resolves locally). For a widget that shows more than one of a module's wavetables: {@code component} is the
     * component's name in the module's file, read as it stands (the widget's scope isn't applied to it). As
     * {@link #currentWavetable()}, read it when you paint, on the UI thread. Since 1.9.0.
     */
    public java.io.File currentWavetable(String component) {
        if (off != null) return off.currentWavetable(component);
        return file(wavetableNamed(component));
    }

    /**
     * A switch of a named wavetable component, by its name in Bitwig's document: {@code "remove_dc"},
     * {@code "remove_f0"} (Remove Fundamental), {@code "disable_index_interpolation"}. {@code fallback} when there is no
     * such component or switch. Read it when you paint, on the UI thread. Since 1.9.0.
     */
    public boolean wavetableSwitch(String component, String name, boolean fallback) {
        if (off != null) { Boolean v = off.wavetableSwitch(component, name); return v == null ? fallback : v; }
        if (name == null || !(wavetableNamed(component) instanceof oDc o)) return fallback;
        try { return o.nh_().cfM(name) instanceof dep d ? d.lYc(o) : fallback; } catch (Throwable t) { return fallback; }   // nh_(): its class; cfM(name): a field; lYc(o): read
    }

    /** A wavetable component's file, or null. */
    private java.io.File file(lJz w) {
        if (w == null) return null;
        try {
            sSW ref = w.TgI();                           // TgI(): its current wavetable reference
            qUk item = ref == null ? null : ref.IwV();   // IwV(): its file item
            oxY file = item == null ? null : item.Hnt(); // Hnt(): the file reference
            return file == null ? null : file.LaE();     // LaE(): the local file
        } catch (Throwable t) {
            if (!reportedWavetable) { reportedWavetable = true; log("custom widget: reading the module's wavetable failed: " + t); }
            return null;
        }
    }

    /**
     * Loads a wavetable file ({@code .wt}, or any file Bitwig's wavetable browser takes) into the module, as choosing it in the
     * browser does: one undo step ("Load Wavetable Resource"). Call on the UI thread. Returns null, or what went wrong.
     *
     * <p>Bitwig keeps a loaded table by its path: an editor that changes a table writes it as a new file each time (in the
     * {@link #projectFolder()}, so the project keeps it) rather than rewriting the loaded one.
     */
    public String loadWavetable(java.io.File file) {
        if (file == null) return "no file";
        if (off != null) return off.loadWavetable(file);
        lJz w = wavetableComponent();
        if (w == null) return "this module has no wavetable";
        try {
            z2y path = z2y.cfM(file.getAbsolutePath());                // cfM(String): a path from an absolute one
            sSW ref = sSW.cfM(XuI.cfM(path));                          // a wavetable reference to the file's item
            w.cfM(ref, new zbI(file, new IbI(path, null, null)), false); // set it, as its own undoable action; false: no metadata
            return null;
        } catch (Throwable t) {
            log("custom widget: loading wavetable " + file + " failed: " + t);
            return String.valueOf(t);
        }
    }

    // ---------- Bitwig's browser for a widget ----------

    /** What a widget gets from {@link #browse}: a preview on each selection, the file when the user confirms, or a cancel. Called on the UI thread. Since 1.9.0. */
    public interface Browsing {
        default void preview(java.io.File file) { }
        void chosen(java.io.File file);
        default void cancelled() { }
    }

    private java.util.function.Predicate<BrowseTarget> browser;
    void browser(java.util.function.Predicate<BrowseTarget> b) { browser = b; }

    /**
     * Opens Bitwig's own browser, from the widget, for files of a kind, as a module's own browse button does: its search, folders,
     * favourites and preview. What the user selects goes to {@code to}: {@link Browsing#preview} on each selection (to hear it at once),
     * {@link Browsing#chosen} on confirm, {@link Browsing#cancelled} when the user leaves without choosing; the browser closes after
     * either. Kinds: {@code "wavetables"}. Call on the UI thread (from a press). False when the kind isn't known or the widget can't
     * open it (offline). A widget that writes previews into a data array opens one edit for the session ({@link DataArray#begin},
     * {@link DataArray#apply} on each preview) and commits or cancels it at the end: one undo step. Since 1.9.0.
     */
    public boolean browse(String kind, Browsing to) {
        if (off != null || to == null || browser == null) return false;
        bitwig.obf.cEv k = "wavetables".equals(kind) ? bitwig.obf.cBi.E3 : null; // cBi.E3: wavetables, as Bitwig's wavetable display asks for
        if (k == null) { log("browse: unknown kind " + kind); return false; }
        com.bitwig.ramona.core.OLR owner = null;
        for (eXY sc : scopes) if (sc instanceof com.bitwig.ramona.core.OLR o) { owner = o; break; }
        if (owner == null) { log("browse: the widget is in no module"); return false; }
        try {
            if (!dpN.TVZ().isEventDispatchThread()) { log("browse: called off the UI thread"); return false; }
            return browser.test(new BrowseTarget(k, "wavetable_resource", owner, to, this));
        } catch (Throwable t) {
            log("browse: opening the browser failed: " + t);
            return false;
        }
    }

    // ---------- a window for a widget ----------

    /** A window opened with {@link #openWindow}. */
    public interface Window {
        /** Closes it (the content widget is detached). Nothing when it is already closed. */
        void close();
        boolean isOpen();
    }

    interface WindowOpener { Window open(String title, CustomWidget content, double w, double h, Runnable closed); }

    private WindowOpener windows;
    void windows(WindowOpener w) { windows = w; }

    /**
     * Opens a floating window over Bitwig's window, centred on the widget, with a title bar (drag it to move the window, its
     * cross or Escape to close), edges and corners that resize it, and {@code content} below the bar: a widget of the same
     * module, with a context of its own that reads the same parameters, arrays and wavetable. For a big editor of a small
     * display, on any module the widget is on, Bitwig's own included, with no panel written in the module's file. {@code w}
     * and {@code h}: the content's size in panel cells, as a recipe's pop-out gives it (200 x 120 is about 800 x 480 pixels
     * at 100 %). It closes with the widget (the module removed, its panel closed); then, or when the user closes it,
     * {@code closed} runs if it isn't null. Call on the UI thread (from a press). Null when it can't open (offline).
     */
    public Window openWindow(String title, CustomWidget content, double w, double h, Runnable closed) {
        if (off != null || content == null || windows == null) return null;
        try {
            return windows.open(title == null ? "" : title, content, w, h, closed);
        } catch (Throwable t) {
            log("openWindow: failed: " + t);
            return null;
        }
    }

    // ---------- the project ----------

    /**
     * The folder of the project the module is in: a temporary folder while the project was never saved, its own folder after.
     * For files a widget writes that the project should keep (a table it made, a recording). A supplier, read when asked (on
     * the UI thread), because the folder changes when the project is saved, maybe after the widget is gone: it holds the
     * module only weakly. Gives null when the module is in no project (a preset being browsed).
     *
     * <p>Files of the mod's own that belong to no project go in the mod's data folder, which BML gives:
     * declare a {@code preserve} resource in the mod's {@code mod.json} and ask {@code Bml.mod(id).resource(name)}. Since 1.9.0.
     */
    public java.util.function.Supplier<java.io.File> projectFolder() {
        if (off != null) {
            Offline o = off;
            return o::projectFolder;
        }
        Object start = null;
        for (eXY sc : scopes) if (sc instanceof BVs) { start = sc; break; }   // the nearest module
        java.lang.ref.WeakReference<Object> module = new java.lang.ref.WeakReference<>(start);
        boolean[] reported = { false };
        return () -> {
            try {
                for (oDc o = module.get() instanceof oDc d ? d : null; o != null; o = o.K_()) { // K_(): the parent
                    if (o instanceof g2L doc) {
                        iYN files = doc.iHb(); // iHb(): the document's files
                        return files == null ? null : files.cfM(); // cfM(): their folder
                    }
                }
            } catch (Throwable t) {
                if (!reported[0]) { reported[0] = true; log("custom widget: the project's folder can't be read: " + t); }
            }
            return null;
        };
    }

    // ---------- data arrays ----------

    private final Map<String, DataArray> arrays = new java.util.HashMap<>();

    /**
     * One of the module's data arrays, by its ID (the ID a Nitro code input reads it by; in a recipe, {@code "array": {"name": ...}}),
     * or null when the module has none of that ID. Looked up in the nearest module only. Offline: {@link Offline#array}. Since 1.9.0.
     */
    public DataArray array(String name) {
        if (name == null) return null;
        DataArray a = arrays.get(name);
        if (a != null) return a;
        String sn = off == null ? scoped(name) : null;
        if (sn != null && (a = arrayNamed(sn)) != null) { arrays.put(name, a); return a; }
        return arrayNamed(name);
    }

    private DataArray arrayNamed(String name) {
        DataArray a = arrays.get(name);
        if (a != null) return a;
        if (off != null) {
            float[] v = off.array(name);
            if (v != null) arrays.put(name, a = new DataArray(v, this));
            return a;
        }
        for (eXY sc : scopes) {
            if (!(sc instanceof BVs b)) continue;   // the nearest module only: never search further up (the Grid holds other modules)
            try {
                for (Object c : b.SQN()) // SQN(): the named children
                    if (c instanceof w2G d && c instanceof NN n && name.equals(n.ay_())) { // ay_(): the name
                        arrays.put(name, a = new DataArray(d, this));
                        return a;
                    }
            } catch (Throwable t) {
                log("custom widget: looking up array " + name + " failed: " + t);
            }
            return null;
        }
        return null;
    }

    /** Runs {@code r} on Bitwig's UI thread (from any thread). */
    public static void ui(Runnable r) { dpN.TVZ().asyncExec(r); }

    // ---------- repaint ----------

    /** Asks for a repaint (any thread; coalesced). */
    public void repaint() {
        if (off != null || inert) return;
        if (queued) return;
        queued = true;
        dpN.TVZ().asyncExec(() -> { queued = false; repaint.run(); });
    }

    void addCleanup(Runnable r) { cleanup.add(r); }

    void dispose() {
        for (Runnable r : new ArrayList<>(cleanup)) try { r.run(); } catch (Throwable t) { log("custom widget: a cleanup failed: " + t); }   // each on its own: the rest still run
        cleanup.clear();
        if (src != null) try { src.close(); } catch (Throwable ignored) { }
    }
}
