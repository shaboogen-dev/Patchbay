package bml.themes.internal;

import bitwig.obf.buO;
import bitwig.obf.cNP;
import bitwig.obf.cNQ;
import bitwig.obf.cNR;
import bitwig.obf.dCQ;
import bitwig.obf.iok;

/**
 * Colours of areas Bitwig 6 paints with values of its own instead of named colours, under the keys
 * of Bitwig Theme Editor 2.4.0 and 2.5.0 (MIT, Berikai), so its themes work unchanged: the
 * arranger timeline's backgrounds and grid lines, the colour of scenes without one, the bar above
 * the arranger's track headers, the Dynamics display and its lines, the piano roll's keys, the Sampler's keyboard and the
 * tint of deactivated and bypassed devices, deactivated tracks and their clips. Each key's value is held in a field, set when a theme
 * is chosen, so a painter's hook costs one field read; a key the theme doesn't name is null there,
 * and the painter keeps Bitwig's own colour exactly. Where Bitwig Theme Editor writes a key with a
 * default value that means "Bitwig's own" (it saves every key), that value counts as not named, as
 * in Bitwig Theme Editor. No value here is ours: these keys exist only for a theme to set.
 */
final class AreaColours {
    private AreaColours() {
    }

    static final String PIANO_WHITE = "Piano Roll White Key", PIANO_BLACK = "Piano Roll Black Key";
    static final String SAMPLER_WHITE = "Sampler White Key (Active)", SAMPLER_WHITE_OFF = "Sampler White Key (Inactive)",
            SAMPLER_WHITE_DOWN = "Sampler White Key (Pressed)", SAMPLER_BLACK = "Sampler Black Key (Active)",
            SAMPLER_BLACK_OFF = "Sampler Black Key (Inactive)", SAMPLER_BLACK_DOWN = "Sampler Black Key (Pressed)",
            SAMPLER_OCTAVE = "Sampler Octave Text";
    static final String DEACTIVATED = "Deactivated Overlay";
    static final String TIMELINE_DARK = "Dark Timeline Background", TIMELINE_LIGHT = "Light Timeline Background";
    /** A scene without a colour of its own: BTE 2.4.0 routes it to this palette key. */
    static final String SCENE = "Grey 4";
    /** The bar above the arranger's track headers: a fixed colour in Bitwig, the same as this key's own. */
    static final String PROJECT = "Accent (hitech)";
    static final String DYNAMICS = "Dynamics Background";
    /** Bitwig Theme Editor 2.5.0: the Dynamics display's lines. */
    static final String DYNAMICS_GRID = "Dynamics Grid Line", DYNAMICS_CENTRE = "Dynamics Center Line",
            DYNAMICS_INPUT = "Dynamics Input Line", DYNAMICS_METER = "Dynamics Meter Line";
    /** Bitwig Theme Editor 2.5.0: the Tuner (Bitwig 6.1 and later), whose colours are constants in its shaders. */
    static final String TUNER_BACKGROUND = "Tuner Background", TUNER_TICK_DIM = "Tuner Tick (Dim)",
            TUNER_TICK_BRIGHT = "Tuner Tick (Bright)", TUNER_IN_TUNE = "Tuner In Tune", TUNER_CLOSE = "Tuner Close",
            TUNER_FAR = "Tuner Far";
    /** Bitwig Theme Editor 2.5.0: the timelines' grid lines, as their painters draw them. */
    static final String GRID_PRIMARY = "Timeline Primary Grid", GRID_SECONDARY = "Timeline Secondary Grid";

    /** The arranger timeline's background: Dark, else Light (as BTE: either replaces Bitwig's blend), or null. */
    static volatile iok timeline;
    static volatile iok scene, project, dynamics;
    static volatile iok dynamicsGrid, dynamicsCentre, dynamicsInput, dynamicsMeter;
    /** A timeline's grid lines: strong lines, weaker lines, and the weakest (the weaker colour at half its alpha). */
    static volatile iok gridPrimary, gridSecondary, gridSecondaryFaint;

    static volatile iok pianoWhite, pianoBlack;
    static volatile iok samplerWhite, samplerWhiteOff, samplerWhiteDown, samplerBlack, samplerBlackOff, samplerBlackDown, samplerOctave;
    /** The deactivated tint as r, g, b and strength (its alpha), or null for Bitwig's own. */
    static volatile double[] deactivated;
    /**
     * A deactivated track header's filter with the theme's tint: Bitwig's own (a quarter of the way
     * to grey, then a blend towards the tint) with the tint's colour and the key's alpha as the
     * blend's strength in place of Bitwig's half, as Bitwig Theme Editor. Null for Bitwig's own.
     * Bitwig's filters keep no state, so one serves every header until the theme changes.
     */
    static volatile cNP headerFilter;
    /** A filter's input colour (r, g, b, and 1 while it is waiting to be used), noted at entry; one holder per thread. */
    private static final ThreadLocal<double[]> DEVICE_INPUT = ThreadLocal.withInitial(() -> new double[4]),
            CLIP_INPUT = ThreadLocal.withInitial(() -> new double[4]);

    /** Bitwig's own Sampler key colours, to tell which one a fill is for. */
    private static final iok WHITE = new iok(0.7f, 0.7f, 0.7f), WHITE_OFF = new iok(0.5f, 0.5f, 0.5f),
            WHITE_DOWN = new iok(0.8f, 1f, 0.8f), BLACK = new iok(0.1f, 0.1f, 0.1f),
            BLACK_OFF = new iok(0.3f, 0.3f, 0.3f), BLACK_DOWN = new iok(0.55f, 0.7f, 0.55f);

    /** BTE's default for the tint, which it reads as "Bitwig's own". */
    private static final int DEACTIVATED_DEFAULT = 0x80262626;
    /** BTE's defaults for the timeline background and grid keys, which it reads as "Bitwig's own" there. */
    private static final int TIMELINE_DEFAULT = 0xFF262626, GRID_PRIMARY_DEFAULT = 0xFF000000, GRID_SECONDARY_DEFAULT = 0x50000000;
    /** The strengths at which BTE tells a strong grid line from a weaker one, and a weaker from the weakest. */
    private static final float GRID_STRONG = 0.75f, GRID_FAINT = 0.35f;

    private static boolean logged, loggedTint;

    static {
        refresh();
    }

    /** The theme in use changed: each key's value follows it. */
    static void refresh() {
        pianoWhite = ThemeRuntime.themedColor(PIANO_WHITE);
        pianoBlack = ThemeRuntime.themedColor(PIANO_BLACK);
        samplerWhite = ThemeRuntime.themedColor(SAMPLER_WHITE);
        samplerWhiteOff = ThemeRuntime.themedColor(SAMPLER_WHITE_OFF);
        samplerBlack = ThemeRuntime.themedColor(SAMPLER_BLACK);
        samplerBlackOff = ThemeRuntime.themedColor(SAMPLER_BLACK_OFF);
        iok down = ThemeRuntime.themedColor(SAMPLER_WHITE_DOWN);
        samplerWhiteDown = down != null ? down : samplerWhite; // as BTE: Pressed, else Active, else Bitwig's
        down = ThemeRuntime.themedColor(SAMPLER_BLACK_DOWN);
        samplerBlackDown = down != null ? down : samplerBlack;
        samplerOctave = ThemeRuntime.themedColor(SAMPLER_OCTAVE);
        iok dark = unlessDefault(TIMELINE_DARK, TIMELINE_DEFAULT);
        timeline = dark != null ? dark : unlessDefault(TIMELINE_LIGHT, TIMELINE_DEFAULT);
        scene = ThemeRuntime.themedColor(SCENE);
        project = ThemeRuntime.themedColor(PROJECT);
        dynamics = ThemeRuntime.themedColor(DYNAMICS);
        dynamicsGrid = ThemeRuntime.themedColor(DYNAMICS_GRID);
        dynamicsCentre = ThemeRuntime.themedColor(DYNAMICS_CENTRE);
        dynamicsInput = ThemeRuntime.themedColor(DYNAMICS_INPUT);
        dynamicsMeter = ThemeRuntime.themedColor(DYNAMICS_METER);
        gridPrimary = unlessDefault(GRID_PRIMARY, GRID_PRIMARY_DEFAULT);
        iok weaker = unlessDefault(GRID_SECONDARY, GRID_SECONDARY_DEFAULT);
        gridSecondary = weaker;
        gridSecondaryFaint = weaker == null ? null : weaker.cfM(0.5f); // its alpha halved, as BTE
        Integer tint = ThemeRuntime.themedArgb(DEACTIVATED);
        deactivated = tint == null || tint == DEACTIVATED_DEFAULT ? null : new double[] {
                ((tint >> 16) & 0xFF) / 255d, ((tint >> 8) & 0xFF) / 255d, (tint & 0xFF) / 255d, ((tint >>> 24) & 0xFF) / 255d};
        double[] t = deactivated;
        headerFilter = t == null ? null
                : new cNQ(new cNR(0.25d), new dCQ(new iok((float) t[0], (float) t[1], (float) t[2]), t[3]));
        logged = false;
        loggedTint = false;
    }

    /**
     * A shader's source as Bitwig loads it (Bitwig 6.1 and later), with the Tuner's colours from the
     * theme: the display shader's six {@code const half3} colours and the history shader's three, as
     * Bitwig Theme Editor 2.5.0 sets them. Bitwig reads a shader's source when it compiles it, not
     * when it paints, so this runs once per shader; any other shader is returned as it is. A key the
     * theme doesn't name keeps Bitwig's colour.
     */
    static String tunerShader(String name, String source) {
        if (name == null || source == null || !name.contains("Tuner")) return source;
        if (name.contains("TunerDisplayShader")) {
            source = half3(source, "COL_BG_DARK", TUNER_BACKGROUND);
            source = half3(source, "COL_TICK_DIM", TUNER_TICK_DIM);
            source = half3(source, "COL_TICK_BRIGHT", TUNER_TICK_BRIGHT);
        } else if (!name.contains("TunerHistoryShader")) {
            return source;
        }
        source = half3(source, "COL_IN_TUNE", TUNER_IN_TUNE);
        source = half3(source, "COL_CLOSE", TUNER_CLOSE);
        return half3(source, "COL_FAR", TUNER_FAR);
    }

    /** {@code const half3 <constant> = half3(r, g, b);} with the theme's colour for {@code key}, if it names one. */
    private static String half3(String source, String constant, String key) {
        Integer argb = ThemeRuntime.themedArgb(key);
        if (argb == null) return source;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(const\\s+half3\\s+" + constant + "\\s*=\\s*)half3\\([^)\\n]*\\)").matcher(source);
        if (!m.find()) return source;
        String value = String.format(java.util.Locale.ROOT, "half3(%.4f, %.4f, %.4f)",
                ((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f);
        return source.substring(0, m.end(1)) + value + source.substring(m.end());
    }

    /** The theme's colour for the key, or null when the theme doesn't name it or names Bitwig Theme Editor's default for it. */
    private static iok unlessDefault(String key, int bteDefault) {
        Integer argb = ThemeRuntime.themedArgb(key);
        return argb == null || argb == bteDefault ? null : ThemeRuntime.themedColor(key);
    }

    /**
     * A timeline's grid line, which Bitwig draws in its grid colour (black or white by the grid
     * preferences) at a strength: Bitwig Theme Editor 2.5.0's rule, a strength of 0.75 or more is a
     * strong line (Timeline Primary Grid), a weaker one takes Timeline Secondary Grid, and below 0.35
     * at half its alpha. A key the theme doesn't name keeps Bitwig's line exactly.
     */
    static iok gridLine(iok grid, float strength) {
        iok themed = strength >= GRID_STRONG ? gridPrimary : strength >= GRID_FAINT ? gridSecondary : gridSecondaryFaint;
        return themed != null ? or(themed, null) : grid.cfM(strength);
    }

    /** A timeline colour slot of ours and the colour Bitwig fills that slot from. */
    private record Slot(bitwig.obf.eeY colour, bitwig.obf.eeY source) {
    }

    /** The timeline's colour slots that BTE 2.4.0 gives keys of their own, by key. */
    private static final java.util.Map<String, Slot> SLOTS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * A colour slot of the arranger's timeline theme, which Bitwig fills from {@code stockName}: a
     * colour of ours for {@code key}, made once. It has the theme's value for the key, or else the
     * value of Bitwig's own colour for the slot ({@link #followSlots}), so the slot follows a theme
     * change at once and, with no key named, is exactly what Bitwig would show.
     */
    static bitwig.obf.eeY timelineSlot(bitwig.obf.eff palette, String stockName, String key) {
        bitwig.obf.eeY source = palette.cfM(stockName);
        if (source == null) return null;
        try {
            Slot slot = SLOTS.computeIfAbsent(key, k -> {
                iok themed = ThemeRuntime.themedColor(k);
                return new Slot(bitwig.obf.eeY.cfM(k, themed != null ? themed : source.iHb()), source);
            });
            return slot.colour();
        } catch (Throwable t) {
            ThemeRuntime.MOD.log("The timeline colour " + key + " keeps Bitwig's", t);
            return source;
        }
    }

    /** After a theme change: each timeline slot takes the theme's key, or the value of Bitwig's own colour for it. */
    static void followSlots() {
        for (var e : SLOTS.entrySet()) {
            try {
                iok themed = ThemeRuntime.themedColor(e.getKey());
                iok next = themed != null ? themed : e.getValue().source().iHb();
                bitwig.obf.eeY colour = e.getValue().colour();
                if (next != null && !next.equals(colour.iHb())) colour.MRY(next); // Bitwig's colour-changed signal
            } catch (Throwable t) {
                ThemeRuntime.MOD.log("The timeline colour " + e.getKey() + " didn't follow the theme", t);
            }
        }
    }

    /**
     * The colours an uncoloured scene was given: Bitwig works the colour out once, in the project
     * model, and keeps the value, so the scene's painter swaps any of them for the theme's Grey 4
     * of the moment ({@link #sceneAtPaint}). Bitwig's own grey for it is one of them. Few entries.
     */
    private static final java.util.List<iok> UNCOLOURED = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** A scene without a colour of its own is given its colour: Bitwig's {@code stock}, or the theme's Grey 4. */
    static iok sceneWithoutColour(iok stock) {
        iok given = or(scene, stock);
        remember(stock);
        remember(given);
        return given;
    }

    private static void remember(iok colour) {
        if (colour == null || UNCOLOURED.size() > 64) return;
        for (iok c : UNCOLOURED) if (c.equals(colour)) return;
        UNCOLOURED.add(colour);
    }

    /** A scene's colour as its header paints: an uncoloured scene's gets the theme's Grey 4 now, or Bitwig's grey. */
    static iok sceneAtPaint(iok colour) {
        if (colour == null || UNCOLOURED.isEmpty()) return colour;
        for (iok c : UNCOLOURED) {
            if (!c.equals(colour)) continue;
            iok now = scene;
            return now != null ? now : UNCOLOURED.get(0); // the first is Bitwig's own grey
        }
        return colour;
    }

    static iok or(iok themed, iok stock) {
        if (themed == null) return stock;
        if (!logged) {
            logged = true;
            ThemeRuntime.MOD.log("Applied first area colour (a Bitwig Theme Editor key)");
        }
        return themed;
    }

    /** A Sampler key fill: the key for Bitwig's colour, or Bitwig's colour when the theme doesn't name it. */
    static iok sampler(iok stock) {
        if (stock == null) return null;
        iok themed = null;
        if (stock.equals(WHITE)) themed = samplerWhite;
        else if (stock.equals(WHITE_OFF)) themed = samplerWhiteOff;
        else if (stock.equals(WHITE_DOWN)) themed = samplerWhiteDown;
        else if (stock.equals(BLACK)) themed = samplerBlack;
        else if (stock.equals(BLACK_OFF)) themed = samplerBlackOff;
        else if (stock.equals(BLACK_DOWN)) themed = samplerBlackDown;
        return or(themed, stock);
    }

    /** A deactivated or bypassed device's filter is about to turn this colour grey: noted, when the theme sets the tint. */
    static void deviceInput(double r, double g, double b) {
        if (deactivated != null) note(DEVICE_INPUT, r, g, b);
    }

    /**
     * What a deactivated or bypassed device's filter made of the colour noted at its entry: with the
     * theme's tint, its grey level blended towards the tint's colour by the tint's alpha (Bitwig
     * blends towards its own dark grey, by half for a deactivated device and by 0.6 for a bypassed
     * one), as Bitwig Theme Editor. Bitwig's array is fresh for each call and is filled in place.
     */
    static double[] device(double[] out) {
        return tint(out, DEVICE_INPUT);
    }

    /** Bitwig's filter for deactivated tracks' clips and items is about to change this colour: noted, when the theme sets the tint. */
    static void clipInput(cNQ filter, double r, double g, double b) {
        if (deactivated != null && filter == buO.hUR) note(CLIP_INPUT, r, g, b);
    }

    /** What that filter made of the colour: with the theme's tint, the same as a deactivated device's (Bitwig Theme Editor). Any other filter is left alone. */
    static double[] clip(cNQ filter, double[] out) {
        return filter == buO.hUR ? tint(out, CLIP_INPUT) : out;
    }

    private static void note(ThreadLocal<double[]> holder, double r, double g, double b) {
        double[] in = holder.get();
        in[0] = r;
        in[1] = g;
        in[2] = b;
        in[3] = 1d;
    }

    private static double[] tint(double[] out, ThreadLocal<double[]> holder) {
        double[] t = deactivated;
        if (t == null || out == null || out.length < 3) return out;
        double[] in = holder.get();
        if (in[3] == 0d) return out; // nothing noted for this call: Bitwig's own
        in[3] = 0d;
        double grey = Math.max(0d, Math.min(1d, 0.3f * in[0] + 0.59f * in[1] + 0.11f * in[2])); // Bitwig's weights
        double a = t[3];
        for (int i = 0; i < 3; i++) out[i] = grey * (1d - a) + t[i] * a;
        if (!loggedTint) {
            loggedTint = true;
            ThemeRuntime.MOD.log("Applied first deactivated tint (Deactivated Overlay)");
        }
        return out;
    }
}
