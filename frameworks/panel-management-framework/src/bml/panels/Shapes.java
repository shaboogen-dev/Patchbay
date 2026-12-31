package bml.panels;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import bitwig.obf.cGN; // a Settings widget that keeps a frame shape
import bitwig.obf.dEh; // a widget that keeps a frame shape
import bitwig.obf.dNv; // Bitwig's knob widget: its static cache of drawn knob images, per display
import bitwig.obf.dnC; // a widget drawn as a frame shape alone, which keeps it
import bitwig.obf.dnF; // a frame around a widget, which keeps its frame shape
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dsR; // a popup window (menus, lists, tooltips)
import bitwig.obf.duG; // a window's root widget
import bitwig.obf.dve; // a widget
import bitwig.obf.dyL; // a frame shape: what a frame style draws, made from its values
import bitwig.obf.eeE; // a frame style's border type: flat, solid, raised, sunken, ridge, groove, underline
import bitwig.obf.eeY; // a colour of Bitwig's widget theme (here: a frame style's highlight and shadow colours)
import bitwig.obf.eex; // a named frame style: its corner radius and which corners are round
import bitwig.obf.efM; // a named knob size: its body radius, value arc radius and arc width
import bitwig.obf.efU; // a named knob style: its colours and gradient amount
import bitwig.obf.enQ; // Bitwig's widget tree helpers
import bitwig.obf.iok; // a colour
import bml.preferences.Preferences;

/**
 * Frame shapes: the theme's per-style radius, corners, border type, outline width and gradient, set
 * on Bitwig's own frame styles (each drops its cached shape when set), and the paint-time radius rule
 * (the theme's radius.scale and pill keys, then the mods' rules). With nothing set, the paint hooks
 * return Bitwig's radius at once. Not part of the API.
 *
 * Bitwig's frame style (its border_style) holds a border type, a shape, an outline, highlight and
 * shadow colour, the four round corners, a corner radius and an outline width. Its shape is drawn by
 * border type: solid (and flat, sunken, ridge) an outline in the outline colour and width; groove a
 * fill from the highlight colour at the top to the shadow colour at the bottom, inside a one-pixel
 * outline; raised that fill alone; underline a line under the frame in the outline colour and width.
 * A gradient here is a highlight of white and a shadow of black, both at the amount's opacity (Bitwig's
 * own Button is about 0.24), the other way round for a negative amount.
 *
 * Knobs: Bitwig draws each knob's body (its shadow, a fill shaded by the knob style's gradient amount, the
 * emboss ring) and its value arc's mask once into images, kept per display and found again by knob style,
 * knob size and colours. The knob styles (colours, gradient amount) and knob sizes (body radius, arc radius
 * and width) are named objects like the frame styles: their values are set on them, and the images are
 * dropped once so Bitwig draws them again; nothing is worked out per paint.
 */
final class Shapes {
    /** A frame style as Bitwig made it, and whether the framework changed it. */
    private static final class Style {
        final WeakReference<eex> style;
        final String name;
        final double radius;
        final boolean[] corners;
        final eeE border;
        final double width;
        final eeY highlight;
        final eeY shadow;
        final eeY outline;
        boolean changed;

        Style(eex s) {
            style = new WeakReference<>(s);
            name = s.uva();
            radius = s.wGc;
            corners = new boolean[] {s.hUR, s.TMF, s.lYc, s.E3};
            border = s.wGc();
            width = s.BNq();
            highlight = s.ODA();
            shadow = s.vpw();
            outline = s.MIO();
        }
    }

    private static final List<Style> STYLES = new ArrayList<>(); // guarded by itself
    private static volatile boolean active;
    private static volatile ThemeKeys.Values keys = ThemeKeys.Values.NONE;
    private static volatile Interface.FrameRule[] rules = {};
    private static boolean redrawPending; // guarded by Shapes.class
    private static boolean failedOnce;

    private Shapes() {
    }

    /** Bitwig's frame styles for menus, whose radius and corners a theme's keys never change: menus keep Bitwig's shape. */
    private static final Set<String> MENU_STYLES = Set.of("Menu", "Selected menu item", "Unselected menu item");

    /** Whether the window being painted is a popup (set as Bitwig starts each window's frame; Bitwig paints on one thread). */
    private static boolean paintingPopup;
    /** The widget whose frame dyO or dyS is drawing (for the rows' outlines). */
    private static dve drawing;

    // ---------- The paint-time rule ----------

    /**
     * The radius a rounded frame is drawn with: Bitwig's, unless a theme key or a mod's rule changes it. In a popup
     * window (menus, lists, tooltips) always Bitwig's: Corner roundness, pills and mods' rules don't reach inside.
     */
    static double radius(double scale, double width, double height, double radius) {
        if (!active || radius <= 0 || paintingPopup) return radius;
        try {
            ThemeKeys.Values k = keys;
            double limit = height > 0 ? height / 2 : radius;
            if (width > 0) limit = Math.min(limit, width / 2);
            double r = scaled(radius, k.radiusScale(), scale, width, height);
            if (k.pillMaxHeight() > 0 && height > 0 && height <= k.pillMaxHeight() * scale + 0.5) {
                double side = width > 0 ? Math.min(width, height) : height; // a narrow frame: half its width
                r = Math.max(r, side / 2 * k.pillRoundness());
            }
            for (Interface.FrameRule rule : rules) {
                try {
                    r = rule.radius(width, height, r, scale);
                } catch (Throwable failure) {
                    ruleFailed(rule, failure);
                }
            }
            if (!(r >= 0)) return radius; // NaN
            return Math.min(r, limit);
        } catch (Throwable failure) {
            failed(failure);
            return radius;
        }
    }

    /** Above 100%, small radii take half the scale's increase and big ones (8 units or more) all of it. */
    static final double CURVE_FULL = 8, CURVE_LEAST = 0.5;
    /** Above 100%, a corner is at most this share of the frame's shorter side (but never squarer than Bitwig's). */
    static final double CAP_SHARE = 0.3;

    /**
     * Corner roundness on one radius (pixels; scale is pixels per unit). At or below 100% Bitwig's radius times the
     * scale. Above it a curve: the radius times 1 + (scale - 1) * clamp(radius in units / 8, 0.5, 1), so dialogs,
     * popups and large rounded areas take the whole preset and buttons, fields and panel bodies half the increase;
     * then capped at 30% of the frame's shorter side, but never below Bitwig's own radius.
     */
    static double scaled(double radius, double roundness, double scale, double width, double height) {
        if (roundness <= 1) return radius * roundness;
        double units = scale > 0 ? radius / scale : radius;
        double share = Math.min(1, Math.max(CURVE_LEAST, units / CURVE_FULL));
        double r = radius * (1 + (roundness - 1) * share);
        double side = width > 0 && height > 0 ? Math.min(width, height) : Math.max(width, height);
        if (side > 0) r = Math.max(radius, Math.min(r, side * CAP_SHARE));
        return r;
    }

    /**
     * Bitwig starts painting a window's frame (dts.cfM: before any widget paints, and before the widgets it redraws
     * on their own): note whether it is a popup.
     */
    static void windowPaint(dve window) {
        paintingPopup = window instanceof dsR;
    }

    // ---------- Outlines in a window's rows ----------

    /** dyO or dyS starts drawing a widget's frame. */
    static void drawing(dve widget) {
        drawing = widget;
    }

    /** Whether the outline about to be drawn is left out: the widget is in a row the theme draws without outlines. */
    static boolean skipOutline() {
        if (!active) return false;
        ThemeKeys.Values k = keys;
        if (k.plainRows().isEmpty()) return false;
        try {
            return Bars.inRows(drawing, k.plainRows());
        } catch (Throwable failure) {
            failed(failure);
            return false;
        }
    }

    static void keysChanged(ThemeKeys.Values next) {
        keys = next;
        update();
    }

    static void rulesChanged() {
        rules = Ui.rules();
        update();
    }

    private static void update() {
        active = keys.shapes() || rules.length > 0;
    }

    private static synchronized void ruleFailed(Interface.FrameRule rule, Throwable failure) {
        Registry.LOG.log("interface: mod " + Ui.ruleOwner(rule) + "'s frame rule failed; it is left out", failure);
        List<Interface.FrameRule> left = new ArrayList<>(List.of(rules));
        left.remove(rule);
        rules = left.toArray(new Interface.FrameRule[0]);
        update();
    }

    private static synchronized void failed(Throwable failure) {
        if (failedOnce) return;
        failedOnce = true;
        Registry.LOG.log("interface: the frame radius rule failed; Bitwig's radius is used where it fails", failure);
    }

    // ---------- Per-style values ----------

    /** Bitwig made a frame style (eex.H_): recorded, and given the theme's values if it has any. */
    static void created(eex style) {
        try {
            Style s = new Style(style);
            synchronized (STYLES) {
                STYLES.add(s);
            }
            ThemeKeys.Values k = keys;
            if (sets(k, s)) apply(s, k);
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    /** Every recorded style takes the theme's values, or Bitwig's back if the theme no longer sets it. */
    static void applyStyles() {
        List<Style> all;
        synchronized (STYLES) {
            STYLES.removeIf(s -> s.style.get() == null);
            all = new ArrayList<>(STYLES);
        }
        ThemeKeys.Values k = keys;
        int set = 0;
        for (Style s : all) {
            try {
                if (sets(k, s)) {
                    apply(s, k);
                    set++;
                } else if (s.changed) {
                    restore(s);
                }
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not set the frame style " + s.name, failure);
            }
        }
        if (set > 0 || !names(k).isEmpty()) {
            Registry.LOG.log("interface: " + set + " of " + all.size() + " frame styles take the theme's values");
            List<String> unknown = new ArrayList<>();
            for (String name : names(k)) {
                boolean found = false;
                for (Style s : all) if (s.name.equals(name)) found = true;
                if (!found) unknown.add(name);
            }
            if (!unknown.isEmpty()) Registry.LOG.log("interface: the theme names frame styles Bitwig doesn't have (yet): " + unknown);
        }
    }

    /** The radius a frame style takes, or null for Bitwig's (always for menus' styles). */
    private static Double styleRadius(ThemeKeys.Values k, String name) {
        return MENU_STYLES.contains(name) ? null : k.styleRadius().get(name);
    }

    /** The corners a frame style rounds, or null for Bitwig's (always for menus' styles). */
    private static boolean[] styleCorners(ThemeKeys.Values k, String name) {
        return MENU_STYLES.contains(name) ? null : k.styleCorners().get(name);
    }

    /** Whether the framework sets a frame style (else it is Bitwig's). */
    private static boolean sets(ThemeKeys.Values k, Style s) {
        String name = s.name;
        return styleRadius(k, name) != null || styleCorners(k, name) != null || k.styleBorder().containsKey(name)
                || styleWidth(k, s) != null || styleGradient(k, name) != null
                || styleOutline(k, s, k.styleBorder().containsKey(name) ? border(k.styleBorder().get(name), s.border) : s.border) != s.outline;
    }

    /** The border types that draw an outline of the style's outline width (flat, sunken and ridge draw as solid). */
    private static final Set<String> OUTLINED = Set.of("flat", "solid", "sunken", "ridge", "underline");
    /** Popups' styles keep Bitwig's outline: menus and tooltips. */
    private static final Set<String> POPUP_STYLES = Set.of("Menu", "Selected menu item", "Unselected menu item", "Tooltip");

    /** A frame style's gradient: its own key, else its family's look (Button shading, Panel shading), else null for Bitwig's. */
    private static Double styleGradient(ThemeKeys.Values k, String name) {
        Double own = k.styleGradient().get(name);
        if (own != null) return own;
        if (ThemeKeys.BUTTONS.contains(name)) return k.look(ThemeKeys.BUTTON_SHADING);
        if (ThemeKeys.PRESSED_BUTTONS.contains(name)) {
            Double buttons = k.look(ThemeKeys.BUTTON_SHADING);
            return buttons != null && buttons == 0 ? buttons : null; // pressed buttons stay Bitwig's, except Flat
        }
        if (ThemeKeys.PANELS.contains(name)) return k.look(ThemeKeys.PANEL_SHADING);
        return null;
    }

    /** The panels' frames. With KEEP_PANEL_EDGES they keep a 1-unit outline at Outline weight 0 (None), so the focused panel still shows. */
    /** The widest outline Outline weight gives, in units: 6, so 300% still shows on the panels' 2-unit outline. */
    static final double OUTLINE_CAP = 6;
    private static final Set<String> PANEL_EDGES = Set.of("Main panel", "Main panel (focused)");
    /** Off: None takes the panels' outline off too, so the focused panel doesn't show (the user's experiment, Dec 2026). */
    private static final boolean KEEP_PANEL_EDGES = false;

    /**
     * A frame style's outline width: its own key, else Bitwig's times Outline weight, at most OUTLINE_CAP units, where it draws an
     * outline, else null. Bitwig paints whole layout units (a solid frame truncates its width) and skips the
     * stroke at 0. At 0, with KEEP_PANEL_EDGES, the panels keep 1 unit: both the same, so nothing moves when focus moves.
     */
    private static Double styleWidth(ThemeKeys.Values k, Style s) {
        Double own = k.styleWidth().get(s.name);
        if (own != null) return own;
        Double scale = k.look(ThemeKeys.OUTLINE_WEIGHT);
        if (scale == null || POPUP_STYLES.contains(s.name)) return null;
        String border = k.styleBorder().getOrDefault(s.name, s.border.name());
        if (!OUTLINED.contains(border.toLowerCase(java.util.Locale.ROOT))) return null;
        if (KEEP_PANEL_EDGES && scale == 0 && PANEL_EDGES.contains(s.name)) return Math.min(1.0, s.width);
        return Math.max(0, Math.min(OUTLINE_CAP, s.width * scale));
    }

    /**
     * A frame style's outline colour: transparent for a groove frame (buttons, sliders, text fields) at Outline
     * weight 0 (None), else Bitwig's. A groove frame strokes a fixed one-unit outline, whatever the style's width,
     * so None reaches it through the colour; its fill keeps its place inside, so nothing moves.
     */
    private static eeY styleOutline(ThemeKeys.Values k, Style s, eeE border) {
        Double scale = k.look(ThemeKeys.OUTLINE_WEIGHT);
        if (scale != null && scale == 0 && "GROOVE".equals(border.name()) && !POPUP_STYLES.contains(s.name)
                && !k.styleWidth().containsKey(s.name)) return eeY.cfM; // Bitwig's Transparent
        return s.outline;
    }

    /** A frame style Bitwig made, by its name, or null if none of that name was made (for the previews). */
    static eex style(String name) {
        synchronized (STYLES) {
            for (Style s : STYLES) {
                eex style = s.style.get();
                if (style != null && s.name.equals(name)) return style;
            }
        }
        return null;
    }

    private static List<String> names(ThemeKeys.Values k) {
        List<String> names = new ArrayList<>(k.styleRadius().keySet());
        for (Map<String, ?> m : List.of(k.styleCorners(), k.styleBorder(), k.styleWidth(), k.styleGradient()))
            for (String n : m.keySet()) if (!names.contains(n)) names.add(n);
        return names;
    }

    private static void apply(Style s, ThemeKeys.Values k) {
        eex style = s.style.get();
        if (style == null) return;
        Double radius = styleRadius(k, s.name);
        boolean[] corners = styleCorners(k, s.name);
        double r = radius != null ? radius : s.radius;
        if (corners == null) corners = radius == null || s.radius > 0 ? s.corners : new boolean[] {true, true, true, true}; // a square style made round: every corner
        String b = k.styleBorder().get(s.name);
        Double w = styleWidth(k, s);
        Double g = styleGradient(k, s.name);
        eeY[] colours = g != null ? gradient(g) : new eeY[] {s.highlight, s.shadow};
        eeE border = b != null ? border(b, s.border) : s.border;
        set(style, r, corners, border, w != null ? w : s.width, colours[0], colours[1], styleOutline(k, s, border));
        s.changed = true;
    }

    private static void restore(Style s) {
        eex style = s.style.get();
        if (style == null) return;
        set(style, s.radius, s.corners, s.border, s.width, s.highlight, s.shadow, s.outline);
        s.changed = false;
    }

    private static void set(eex style, double radius, boolean[] corners, eeE border, double width, eeY highlight, eeY shadow, eeY outline) {
        remember(style);
        // Bitwig's own setters: each stores its value (if it differs) and drops the style's cached shape.
        style.UNj(corners[0]); // top left
        style.lYc(corners[1]); // top right
        style.eLY(corners[2]); // bottom left
        style.iHb(corners[3]); // bottom right
        style.Hnt(border);
        style.hUR(width); // outline width
        style.UNj(highlight); // highlight colour: the top of the fill
        style.TMF(shadow); // shadow colour: the bottom of the fill
        if (outline != null) style.FzB(outline); // outline colour
        style.FzB(radius);
    }

    // ---------- Frames that keep a shape ----------

    /**
     * Every frame shape a recorded style has made, and the style: a shape is made from the style's values once
     * (eex.IwV) and kept by the style until a setter drops it. Most widgets ask their style for it at each paint,
     * so they follow at once; but a frame (dnF), a shape-only widget (dnC) and two others (dEh, cGN) are handed
     * the shape when they are built and keep it. Those would draw the old outline, gradient and insets until
     * something gives them a style again (selecting a track, a restart). Weak keys: a shape no widget holds goes.
     */
    private static final Map<dyL, WeakReference<eex>> SHAPES = new WeakHashMap<>(); // guarded by itself
    private static boolean framesPending; // guarded by SHAPES

    /** The shape the style holds now, if it has made one, before a setter drops it. */
    private static void remember(eex style) {
        dyL shape = style.fJR; // the style's cached shape
        if (shape == null) return;
        synchronized (SHAPES) {
            SHAPES.put(shape, new WeakReference<>(style));
            framesPending = true;
        }
    }

    /** The shape a widget should draw now: its style's current one, or null if the shape isn't one of a recorded style's. */
    private static dyL current(dyL held) {
        if (held == null) return null;
        eex style;
        synchronized (SHAPES) {
            WeakReference<eex> owner = SHAPES.get(held);
            style = owner == null ? null : owner.get();
        }
        if (style == null) return null;
        dyL now = style.IwV(); // made again from the style's values, if they changed
        if (now == held) return null;
        synchronized (SHAPES) {
            SHAPES.put(now, new WeakReference<>(style));
        }
        return now;
    }

    /**
     * After the styles changed: every open window's frames that keep an old shape get their style's current
     * one. A frame takes it through its own setter, which lays it out again when its insets (the outline
     * width) changed and repaints it; the others take it and are laid out again and repainted. One walk of
     * each window's widgets per change; nothing at paint time.
     */
    static void refreshFrames() {
        synchronized (SHAPES) {
            if (!framesPending) return;
            framesPending = false;
        }
        int[] swapped = {0};
        for (Object window : dpN.TVZ().Ccl()) { // every open window
            try {
                duG root = (duG) window;
                enQ.cfM(root, dnF.class, (java.util.function.Consumer<dnF>) f -> {
                    dyL now = current(f.MRY);
                    if (now != null) {
                        f.cfM(now); // Bitwig's frame setter: insets, layout, repaint
                        swapped[0]++;
                    }
                });
                enQ.cfM(root, dnC.class, (java.util.function.Consumer<dnC>) w -> {
                    dyL now = current(w.Hnt);
                    if (now != null) {
                        w.Hnt = now;
                        w.oQi(); // its size is the shape's
                        w.jbi();
                        swapped[0]++;
                    }
                });
                enQ.cfM(root, dEh.class, (java.util.function.Consumer<dEh>) w -> {
                    dyL now = current(w.TMF);
                    if (now != null) {
                        w.TMF = now;
                        w.jbi();
                        swapped[0]++;
                    }
                });
                enQ.cfM(root, cGN.class, (java.util.function.Consumer<cGN>) w -> {
                    dyL now = current(w.lYc);
                    if (now != null) {
                        w.lYc = now;
                        w.jbi();
                        swapped[0]++;
                    }
                });
            } catch (Throwable failure) {
                Registry.LOG.log("interface: the frames of a window could not take the new looks; they show them once Bitwig styles them again", failure);
            }
        }
        if (swapped[0] > 0) Registry.LOG.log("interface: " + swapped[0] + " frames take their styles' new shapes");
    }

    /** Bitwig's border type by its name (ThemeKeys.BORDERS), or the style's own if this Bitwig has none of that name. */
    private static eeE border(String name, eeE fallback) {
        for (eeE b : eeE.values()) if (b.name().equalsIgnoreCase(name)) return b;
        return fallback;
    }

    /** The highlight and shadow colours for a gradient amount (made once per amount). */
    private static final Map<Double, eeY[]> GRADIENTS = new HashMap<>(); // guarded by itself

    private static eeY[] gradient(double amount) {
        synchronized (GRADIENTS) {
            return GRADIENTS.computeIfAbsent(amount, a -> {
                float alpha = (float) Math.min(1.0, Math.abs(a));
                eeY white = eeY.cfM("Patchbay gradient highlight " + a, new iok(1f, 1f, 1f, alpha));
                eeY black = eeY.cfM("Patchbay gradient shadow " + a, new iok(0f, 0f, 0f, alpha));
                return a >= 0 ? new eeY[] {white, black} : new eeY[] {black, white};
            });
        }
    }

    // ---------- Knob styles and sizes ----------

    /**
     * A knob style, its name (read again each time the values are set: Bitwig renames the styles it copies), Bitwig's
     * gradient amount (read when the framework first changes it: Bitwig gives some styles their values after making
     * them), and whether the framework changed it.
     */
    private static final class KnobStyle {
        final WeakReference<efU> style;
        String name;
        Float gradient;
        boolean changed;

        KnobStyle(efU s) {
            style = new WeakReference<>(s);
            name = s.uva();
        }
    }

    /**
     * A knob size, Bitwig's body radius, arc radius and arc width (read when the framework first changes it: Bitwig
     * gives every size but "normal" its values after making it), and whether the framework changed it.
     */
    private static final class KnobSize {
        final WeakReference<efM> size;
        final String name;
        double[] bitwigs;
        boolean changed;

        KnobSize(efM s) {
            size = new WeakReference<>(s);
            name = s.uva();
        }
    }

    private static final List<KnobStyle> KNOB_STYLES = new ArrayList<>(); // guarded by itself
    private static final List<KnobSize> KNOB_SIZES = new ArrayList<>(); // guarded by itself
    private static boolean knobsPending; // guarded by KNOB_STYLES

    /** Bitwig made a knob style (efU.H_): recorded; the theme's value is set once Bitwig has given it its own. */
    static void knobStyleCreated(efU style) {
        try {
            KnobStyle s = new KnobStyle(style);
            synchronized (KNOB_STYLES) {
                KNOB_STYLES.add(s);
            }
            knobsLater();
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    /**
     * Bitwig copied a knob style (efV.IwV; its theme makes the mixer send knob styles this way): recorded like a made
     * one. A copy of a style the framework has already changed carries the framework's amount, so it gets the
     * source's Bitwig amount to go back to.
     */
    static void knobStyleCopied(Object source, efU copy) {
        try {
            if (copy == null) return;
            KnobStyle s = new KnobStyle(copy);
            synchronized (KNOB_STYLES) {
                for (KnobStyle from : KNOB_STYLES) {
                    if (from.changed && from.style.get() == source) {
                        s.gradient = from.gradient;
                        s.changed = true;
                        break;
                    }
                }
                KNOB_STYLES.add(s);
            }
            knobsLater();
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    /** Bitwig made a knob size (efM.H_): recorded; the theme's values are set once Bitwig has given it its own. */
    static void knobSizeCreated(efM size) {
        try {
            KnobSize s = new KnobSize(size);
            synchronized (KNOB_SIZES) {
                KNOB_SIZES.add(s);
            }
            knobsLater();
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    /**
     * If any knob keys are in effect: the values are set on Bitwig's UI loop, after Bitwig has finished making its
     * knob styles and sizes (it sets a named size's values right after making it). Once for several calls. Before
     * Bitwig's UI loop runs, nothing: the values are set when the theme's keys are first read.
     */
    private static void knobsLater() {
        if (keys.knobs().isEmpty()) return;
        dpN loop = dpN.TVZ();
        if (loop == null) return;
        synchronized (KNOB_STYLES) {
            if (knobsPending) return;
            knobsPending = true;
        }
        loop.asyncExec(() -> {
            synchronized (KNOB_STYLES) {
                knobsPending = false;
            }
            applyKnobs();
        });
    }

    /** Every recorded knob style and size takes the theme's values, or Bitwig's back; then Bitwig draws its knobs again. */
    static void applyKnobs() {
        List<KnobStyle> styles;
        List<KnobSize> sizes;
        synchronized (KNOB_STYLES) {
            KNOB_STYLES.removeIf(s -> s.style.get() == null);
            styles = new ArrayList<>(KNOB_STYLES);
        }
        synchronized (KNOB_SIZES) {
            KNOB_SIZES.removeIf(s -> s.size.get() == null);
            sizes = new ArrayList<>(KNOB_SIZES);
        }
        ThemeKeys.Values k = keys;
        int set = 0;
        boolean touched = false;
        List<String> styleNames = new ArrayList<>(), sizeNames = new ArrayList<>();
        StringBuilder bitwigs = new StringBuilder();
        for (KnobStyle s : styles) {
            try {
                efU style = s.style.get();
                if (style == null) continue;
                s.name = style.uva(); // a copied style is renamed after it is copied
                styleNames.add(s.name);
                Double g = k.knob(s.name, ThemeKeys.KNOB_GRADIENT);
                if (g == null) g = k.look(ThemeKeys.KNOB_SHADING); // Knob shading, for every style without its own
                if (g != null) {
                    if (!s.changed) s.gradient = style.ERO(); // Bitwig's, before the first change
                    style.MRY(g.floatValue()); // Bitwig's own setter: stores the amount if it differs
                    s.changed = true;
                    set++;
                    touched = true;
                } else if (s.changed) {
                    style.MRY(s.gradient);
                    s.changed = false;
                    touched = true;
                }
                bitwigs.append(bitwigs.isEmpty() ? "" : "; ").append(s.name).append(" gradient ").append(s.changed ? s.gradient : style.ERO());
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not set the knob style " + s.name, failure);
            }
        }
        for (KnobSize s : sizes) {
            sizeNames.add(s.name);
            try {
                efM size = s.size.get();
                if (size == null) continue;
                if (setsSize(k, s.name)) {
                    if (!s.changed) s.bitwigs = new double[] {size.E3(), size.iHb(), size.MIO()}; // Bitwig's, before the first change
                    Double body = k.knob(s.name, ThemeKeys.KNOB_BODY), arc = k.knob(s.name, ThemeKeys.KNOB_ARC),
                            width = k.knob(s.name, ThemeKeys.KNOB_ARC_WIDTH), scale = k.look(ThemeKeys.RING_THICKNESS);
                    if (width == null && scale != null) width = s.bitwigs[2] * scale; // Ring thickness: Bitwig's arc width, scaled
                    double[] want = {body != null ? body : s.bitwigs[0], arc != null ? arc : s.bitwigs[1], width != null ? width : s.bitwigs[2]};
                    double[] fitted = fit(want, s.bitwigs);
                    if (!Arrays.equals(want, fitted)) Registry.LOG.log("interface: knob size " + s.name + " fitted inside the knob: body-radius "
                            + fitted[0] + " arc-radius " + fitted[1] + " arc-width " + fitted[2] + " (asked " + want[0] + ", " + want[1] + ", " + want[2] + ")");
                    set(size, fitted[0], fitted[1], fitted[2]);
                    s.changed = true;
                    set++;
                    touched = true;
                } else if (s.changed) {
                    set(size, s.bitwigs[0], s.bitwigs[1], s.bitwigs[2]);
                    s.changed = false;
                    touched = true;
                }
                double[] b = s.changed ? s.bitwigs : new double[] {size.E3(), size.iHb(), size.MIO()};
                bitwigs.append("; ").append(s.name).append(" body-radius ").append(b[0]).append(" arc-radius ").append(b[1]).append(" arc-width ").append(b[2]);
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not set the knob size " + s.name, failure);
            }
        }
        if (!k.knobs().isEmpty()) {
            Registry.LOG.log("interface: " + set + " of " + (styles.size() + sizes.size()) + " knob styles and sizes take the theme's values (Bitwig's: "
                    + bitwigs + ")");
            List<String> unknown = new ArrayList<>();
            for (String key : k.knobs().keySet()) {
                String name = key.substring(0, key.lastIndexOf('.'));
                boolean gradient = key.endsWith(ThemeKeys.KNOB_GRADIENT);
                if (!(gradient ? styleNames : sizeNames).contains(name) && !unknown.contains("knob." + key)) unknown.add("knob." + key);
            }
            if (!unknown.isEmpty()) Registry.LOG.log("interface: keys for knob styles or sizes Bitwig doesn't have (yet): " + unknown
                    + "; Bitwig's knob styles (.gradient) are " + styleNames + ", its knob sizes (.body-radius, .arc-radius, .arc-width) " + sizeNames);
        }
        if (touched) dropKnobImages();
    }

    /** Whether the framework sets a knob size (else it is Bitwig's). */
    private static boolean setsSize(ThemeKeys.Values k, String name) {
        return k.knob(name, ThemeKeys.KNOB_BODY) != null || k.knob(name, ThemeKeys.KNOB_ARC) != null || k.knob(name, ThemeKeys.KNOB_ARC_WIDTH) != null
                || k.look(ThemeKeys.RING_THICKNESS) != null;
    }

    /**
     * Fits asked-for knob size values {body, arc, width} inside the knob. Bitwig draws a knob into an image as wide
     * as the size's knob width, and its own value arc nearly fills it, so anything beyond the arc's outer edge is cut
     * off. A larger arc keeps Bitwig's outer edge and grows inward (its width is at most that edge); the body, with
     * its emboss ring (1 unit), stays inside the arc's inner edge. All of the fitting is here.
     */
    static double[] fit(double[] want, double[] bitwigs) {
        double outer = bitwigs[1] + bitwigs[2] / 2; // Bitwig's arc's outer edge
        double width = Math.min(want[2], outer);
        double arc = Math.min(want[1], outer - width / 2);
        double body = Math.min(want[0], Math.max(0, arc - width / 2 - 1));
        return new double[] {body, arc, width};
    }

    private static void set(efM size, double body, double arc, double arcWidth) {
        // Bitwig's own setters: each stores its value if it differs.
        size.MRY(body); // body radius
        size.UNj(arc); // value arc radius
        size.E3(arcWidth); // value arc width
    }

    /**
     * Bitwig's drawn knob images are dropped once, on its UI loop, so each knob is drawn again with the values
     * now set (Bitwig finds a knob's image by the identity of its style and size, so a changed value alone
     * wouldn't show).
     */
    private static void dropKnobImages() {
        dpN loop = dpN.TVZ();
        if (loop == null) return; // nothing drawn yet
        loop.asyncExec(() -> {
            try {
                dNv.Hnt.clear();
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not have Bitwig draw its knobs again; a knob change shows after a restart", failure);
            }
        });
    }

    // ---------- Redraw ----------

    /** Redraws every window (Framework: Settings' redraw, as after a Contrast change), once for several calls. */
    static void redrawSoon() {
        synchronized (Shapes.class) {
            if (redrawPending) return;
            redrawPending = true;
        }
        dpN.TVZ().asyncExec(() -> {
            synchronized (Shapes.class) {
                redrawPending = false;
            }
            try {
                refreshFrames(); // frames that keep an old shape take the new one
            } catch (Throwable failure) {
                Registry.LOG.log("interface: frames could not take the new looks", failure);
            }
            try {
                Preferences.refreshBitwig();
            } catch (Throwable failure) {
                Registry.LOG.log("interface: could not redraw Bitwig", failure);
            }
        });
    }
}
