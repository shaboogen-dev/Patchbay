package bml.panels;

import bitwig.obf.dpN; // Bitwig's application
import bitwig.obf.dQF; // one display's appearance settings (its Contrast)
import bitwig.obf.dve; // a widget
import bitwig.obf.iok; // a colour
import com.bitwig.base.geom.DoubleRectangle; // a rectangle
import com.bitwig.graphics.FontExtents; // a font's line measurements
import com.bitwig.graphics.IOJ; // how a fill is mixed with what is under it
import com.bitwig.graphics.Ln2; // a source to fill with, such as a gradient
import com.bitwig.graphics.SYo; // a canvas
import com.bitwig.graphics.WzZ; // a canvas that draws through a colour filter (disabled widgets, deactivated clips)
import com.bitwig.graphics.qc1; // a bitmap
import com.bitwig.graphics.render_commands.JXO; // the canvas every widget ends up drawing on
import com.bitwig.graphics.render_commands.Uev; // a gradient
import com.bitwig.graphics.render_commands.pYi; // one colour of a gradient

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Readable text option: text and tinted icons that are hard to read on what is behind them get a readable colour
 * as Bitwig draws them. The idea, the contrast targets and the rules for what stays as it is come from cimmmusic's
 * Legible (Minimal Dark), with their permission.
 *
 * While a window paints, the fills of the widgets around the one being painted are kept in a list, newest last, in the
 * window's pixels and as they appear on screen (Contrast included). Text looks back through the list for what it is
 * drawn on. Where that isn't one plain colour (an image, an odd shape, an edge between two colours), its colour stays.
 *
 * On Bitwig's UI thread, apart from {@link #on}. Off, each hook reads that one field and returns.
 */
final class ReadableText {
    /** Whether the option is on: the one check in every hook. */
    static boolean on;

    /** The contrast text and icons need, as WCAG measures it: 4.5 for text, 3 for icons and coloured text. */
    static final double TEXT = 4.5, ICON = 3;
    private static final double COLOURED = 3;
    /** The contrast up to which a grey is raised a little, so that fainter ones stay fainter. */
    private static final double COMFORTABLE_TEXT = 7, COMFORTABLE_ICON = 4.5;
    /** An ordinary dark surface: no lighter than this, and grey or tinted by no more than this (most less least of red, green and blue). */
    private static final double DARK_SATURATION = 0.25, DARK_LUMINANCE = 0.18;
    private static final int DARK_TINT = 48;
    /** The least contrast dimmed text has on a tinted dark panel. */
    static final double SEEN = 1.7;
    /** Text at least this strong, of the strongest its side allows, is ordinary text rather than dimmed. */
    private static final double ORDINARY = 0.75;
    private static final int NEAR_BLACK = 0xFF111111, BLACK = 0xFF000000, WHITE = 0xFFFFFFFF;
    /** How much of the text a fill must cover to be what it is drawn on, and below which it doesn't matter. */
    private static final double COVERS = 0.9, MISSES = 0.12;
    /** Text fainter than this (0 to 255) is fading in or out, or hidden. */
    private static final int FAINT = 51;

    private static final int SOLID = 0, UNKNOWN = 1, PICTURE = 2; // a fill's kind; PICTURE counts only where it covers the text
    private static final int NO_PATH = 0, RECTANGLE = 1, SHAPE = 2;
    private static final int MOST_FILLS = 2048, LOOK_BACK = 512;

    private static Thread thread;
    /** The canvas the outermost widget draws on; another one (an image being prepared) isn't followed. */
    private static Object canvas;

    // The widgets being painted, outermost first: where the fill list and the canvas states stood when each began.
    private static int depth;
    private static dve[] widgets = new dve[64];
    private static int[] fillsAt = new int[64], stateAt = new int[64];
    private static boolean[] filtered = new boolean[64];

    // The canvas's saved states: its move and scale, the colour it fills with.
    private static int state;
    private static double[] moveX = new double[128], moveY = new double[128], scaleX = new double[128], scaleY = new double[128];
    private static int[] paint = new int[128];
    private static boolean[] plain = new boolean[128], mixed = new boolean[128], turned = new boolean[128];

    private static int path;
    private static double left, top, right, bottom;

    // The fills.
    private static int fills;
    private static final double[] x0 = new double[MOST_FILLS], y0 = new double[MOST_FILLS], x1 = new double[MOST_FILLS], y1 = new double[MOST_FILLS];
    private static final int[] fill = new int[MOST_FILLS];
    private static final byte[] kind = new byte[MOST_FILLS];

    /** What is behind each widget Bitwig can redraw on its own, without the widgets around it. 0: not known. */
    private static final Map<dve, Integer> behind = new WeakHashMap<>();

    // The colours worked out, by the colour drawn and the one behind it: a fixed size, the newest kept.
    private static final int CACHE = 4096;
    private static final long[] cacheKeys = new long[CACHE];
    private static final iok[] cacheColours = new iok[CACHE];

    /** Contrast for one colour channel, for the window being painted. */
    private static final int[] contrast = new int[256];
    private static int midtones = Integer.MIN_VALUE, blackLevel;

    static {
        contrast(50, 50);
    }

    private ReadableText() {
    }

    /** Turns it on or off. Safe while a window paints: what is already painted changes with the repaint that follows. */
    static void turn(boolean next) {
        if (next == on) return;
        if (next) {
            depth = 0;
            fills = 0;
        }
        on = next;
        dpN app = dpN.TVZ();
        if (!next && app != null) app.asyncExec(ReadableText::forget);
    }

    private static void forget() {
        if (on) return;
        depth = 0;
        canvas = null;
        Arrays.fill(widgets, null);
        behind.clear();
        Arrays.fill(cacheColours, null);
    }

    // ---------- Where Bitwig is in its painting ----------

    /** A window starts painting. */
    static void window(dve window) {
        depth = 0;
        fills = 0;
        dQF look = dpN.TVZ().MRY(window.kI_());
        contrast(look.OzW(), look.rGR());
    }

    /** Midtones and Black level (0 to 100, 50 unchanged), as Bitwig applies them to fills but not to text. */
    static void contrast(int middle, int black) {
        if (middle == midtones && black == blackLevel) return;
        midtones = middle;
        blackLevel = black;
        double m = (50 - middle) / 100.0, b = (black - 50) / 1000.0;
        for (int i = 0; i < 256; i++) {
            double x = i / 255.0, y = b + (1 - b) * (x + m * x * (x - 1));
            contrast[i] = (int) Math.round(255 * Math.max(0, Math.min(1, y)));
        }
    }

    /** A widget starts painting. */
    static void begin(dve widget, SYo surface) {
        Thread now = Thread.currentThread();
        boolean outermost = depth == 0;
        if (outermost) {
            thread = now;
            canvas = null;
            fills = 0;
            path = NO_PATH;
            start();
        } else if (now != thread) return;
        if (depth == widgets.length) {
            int more = depth * 2;
            widgets = Arrays.copyOf(widgets, more);
            fillsAt = Arrays.copyOf(fillsAt, more);
            stateAt = Arrays.copyOf(stateAt, more);
            filtered = Arrays.copyOf(filtered, more);
        }
        if (outermost) {
            if (widget.RbC() != null) { // redrawn on its own: the widgets around it aren't painted this time
                Integer known = behind.get(widget);
                boolean found = known != null && known != 0;
                add(-1e9, -1e9, 1e9, 1e9, found ? known : 0, found ? SOLID : UNKNOWN);
            }
        } else if (widget.IhF()) {
            int found = behind(widget, surface);
            Integer known = behind.get(widget);
            if (known == null || known != found) behind.put(widget, found);
        }
        widgets[depth] = widget;
        fillsAt[depth] = fills;
        stateAt[depth] = state;
        filtered[depth] = surface instanceof WzZ || depth > 0 && filtered[depth - 1];
        depth++;
    }

    /** A widget has painted, its children too: what it filled no longer matters. */
    static void end(dve widget) {
        if (depth == 0 || Thread.currentThread() != thread) return;
        int i = depth - 1;
        while (i >= 0 && widgets[i] != widget) i--; // past widgets whose painting failed
        if (i < 0) return;
        for (int j = i; j < depth; j++) widgets[j] = null;
        depth = i;
        fills = fillsAt[i];
        state = stateAt[i];
        if (i == 0) canvas = null;
    }

    // ---------- The canvas ----------

    /** Whether a call is on the canvas followed. */
    private static boolean here(Object surface) {
        if (depth == 0 || Thread.currentThread() != thread) return false;
        if (canvas == null) canvas = surface;
        return surface == canvas;
    }

    private static void start() {
        state = 0;
        moveX[0] = moveY[0] = 0;
        scaleX[0] = scaleY[0] = 1;
        plain[0] = mixed[0] = turned[0] = false;
    }

    static void save(Object surface) {
        if (!here(surface)) return;
        int s = state, n = s + 1;
        if (n == paint.length) {
            int more = n * 2;
            moveX = Arrays.copyOf(moveX, more);
            moveY = Arrays.copyOf(moveY, more);
            scaleX = Arrays.copyOf(scaleX, more);
            scaleY = Arrays.copyOf(scaleY, more);
            paint = Arrays.copyOf(paint, more);
            plain = Arrays.copyOf(plain, more);
            mixed = Arrays.copyOf(mixed, more);
            turned = Arrays.copyOf(turned, more);
        }
        moveX[n] = moveX[s];
        moveY[n] = moveY[s];
        scaleX[n] = scaleX[s];
        scaleY[n] = scaleY[s];
        paint[n] = paint[s];
        plain[n] = plain[s];
        mixed[n] = mixed[s];
        turned[n] = turned[s];
        state = n;
    }

    static void restore(Object surface) {
        if (here(surface) && state > 0) state--;
    }

    static void move(Object surface, double x, double y) {
        if (!here(surface)) return;
        moveX[state] += x * scaleX[state];
        moveY[state] += y * scaleY[state];
    }

    static void scale(Object surface, double x, double y) {
        if (!here(surface)) return;
        scaleX[state] *= x;
        scaleY[state] *= y;
    }

    static void rotate(Object surface, double angle) {
        if (here(surface) && angle != 0) turned[state] = true;
    }

    static void colour(Object surface, double r, double g, double b, double a) {
        if (!here(surface)) return;
        paint[state] = pack(r, g, b, a);
        plain[state] = true;
    }

    /** A colour Bitwig sets another way, for shapes this doesn't judge. */
    static void otherColour(Object surface) {
        if (here(surface)) unknownPaint();
    }

    private static void unknownPaint() {
        paint[state] = 0xFF000000; // solid, so that a fill with it isn't taken for nothing
        plain[state] = false;
    }

    /** A gradient counts as its average colour, unless its colours are far apart. */
    static void source(Object surface, Ln2 source) {
        if (!here(surface)) return;
        unknownPaint();
        if (!(source instanceof Uev gradient)) return;
        List<?> stops = gradient.IwV;
        if (stops == null || stops.isEmpty()) return;
        double r = 0, g = 0, b = 0, a = 0, darkest = 2, lightest = -1;
        for (Object stop : stops) {
            iok c = ((pYi) stop).MRY;
            double alpha = c.hUR();
            r += c.FzB() * alpha;
            g += c.IwV() * alpha;
            b += c.UNj() * alpha;
            a += alpha;
            double light = alpha * (c.FzB() + c.IwV() + c.UNj()) / 3 + (1 - alpha) * 0.5; // over a middle grey
            darkest = Math.min(darkest, light);
            lightest = Math.max(lightest, light);
        }
        if (lightest - darkest > 0.4) return;
        paint[state] = a <= 0 ? 0 : pack(r / a, g / a, b / a, a / stops.size());
        plain[state] = true;
    }

    static void mix(Object surface, IOJ mode) {
        if (here(surface)) mixed[state] = mode != IOJ.FzB; // FzB: over, the usual one
    }

    static void newPath(Object surface) {
        if (here(surface)) path = NO_PATH;
    }

    static void rectangle(Object surface, double x, double y, double w, double h) {
        if (!here(surface)) return;
        double ax = moveX[state] + x * scaleX[state], ay = moveY[state] + y * scaleY[state];
        double bx = ax + w * scaleX[state], by = ay + h * scaleY[state];
        if (path == SHAPE) {
            reach(ax, ay);
            reach(bx, by);
            return;
        }
        path = RECTANGLE;
        left = Math.min(ax, bx);
        top = Math.min(ay, by);
        right = Math.max(ax, bx);
        bottom = Math.max(ay, by);
    }

    /** A point of a path that isn't just a rectangle: only how far it reaches is kept. */
    static void point(Object surface, double x, double y) {
        if (here(surface)) reachLocal(x, y);
    }

    static void arc(Object surface, double x, double y, double radius) {
        if (!here(surface)) return;
        reachLocal(x - radius, y - radius);
        reachLocal(x + radius, y + radius);
    }

    private static void reachLocal(double x, double y) {
        reach(moveX[state] + x * scaleX[state], moveY[state] + y * scaleY[state]);
    }

    private static void reach(double x, double y) {
        if (path == NO_PATH) {
            left = right = x;
            top = bottom = y;
        } else {
            if (x < left) left = x;
            if (x > right) right = x;
            if (y < top) top = y;
            if (y > bottom) bottom = y;
        }
        path = SHAPE;
    }

    /** The path is filled; kept says whether it stays for another fill. */
    static void fill(Object surface, boolean kept) {
        if (!here(surface)) return;
        if (path != NO_PATH)
            note((JXO) surface, left, top, right, bottom, paint[state],
                    path == RECTANGLE && plain[state] && !mixed[state] ? SOLID : UNKNOWN);
        if (!kept) path = NO_PATH;
    }

    /** A rectangle filled in one go, its colour as Bitwig packs it (alpha, red, green, blue). */
    static void filledRectangle(Object surface, double x, double y, double w, double h, int argb) {
        if (!here(surface)) return;
        noteLocal((JXO) surface, x, y, w, h, argb, mixed[state] ? UNKNOWN : SOLID);
    }

    /** Something with colours of its own: a pattern of stripes, or an image. */
    static void pattern(Object surface, double x, double y, double w, double h, boolean image) {
        if (here(surface)) noteLocal((JXO) surface, x, y, w, h, 0xFF000000, image ? PICTURE : UNKNOWN);
    }

    static void image(Object surface, Object image, double x, double y) {
        if (image instanceof qc1 i) pattern(surface, x, y, i.UNj(), i.IwV(), true);
    }

    private static void noteLocal(JXO surface, double x, double y, double w, double h, int argb, int what) {
        int s = state;
        double ax = moveX[s] + x * scaleX[s], ay = moveY[s] + y * scaleY[s];
        note(surface, ax, ay, ax + w * scaleX[s], ay + h * scaleY[s], argb, what);
    }

    private static void note(JXO surface, double ax, double ay, double bx, double by, int argb, int what) {
        if (argb >>> 24 == 0) return; // nothing to see
        if (bx - ax < 6 || by - ay < 5) return; // no text fits on it
        int s = state;
        if (turned[s]) {
            what = UNKNOWN;
            ax = ay = -1e9;
            bx = by = 1e9;
        } else {
            DoubleRectangle clip = surface.TtY();
            double cx = moveX[s] + clip.eLY() * scaleX[s], cy = moveY[s] + clip.fJR() * scaleY[s];
            ax = Math.max(ax, cx);
            ay = Math.max(ay, cy);
            bx = Math.min(bx, cx + clip.wGc() * scaleX[s]);
            by = Math.min(by, cy + clip.E3() * scaleY[s]);
            if (bx <= ax || by <= ay) return;
        }
        if (what == SOLID)
            argb = argb & 0xFF000000 | contrast[argb >> 16 & 255] << 16 | contrast[argb >> 8 & 255] << 8 | contrast[argb & 255];
        add(ax, ay, bx, by, argb, what);
    }

    private static void add(double ax, double ay, double bx, double by, int argb, int what) {
        if (what == SOLID && argb >>> 24 == 255) { // it hides this widget's earlier fills inside it
            int from = depth == 0 ? 0 : fillsAt[depth - 1];
            while (fills > from && ax <= x0[fills - 1] && ay <= y0[fills - 1] && bx >= x1[fills - 1] && by >= y1[fills - 1]) fills--;
        }
        if (fills >= MOST_FILLS - 1) { // more than is kept: nothing in this widget is judged from here on
            fills = MOST_FILLS - 1;
            ax = ay = -1e9;
            bx = by = 1e9;
            what = UNKNOWN;
        }
        int i = fills;
        x0[i] = ax;
        y0[i] = ay;
        x1[i] = bx;
        y1[i] = by;
        fill[i] = argb;
        kind[i] = (byte) what;
        fills = i + 1;
    }

    /** The colour behind an area, as 0xFFRRGGBB, or 0 where it isn't known or isn't one colour. */
    private static int behind(double ax, double ay, double bx, double by) {
        double area = (bx - ax) * (by - ay);
        if (!(area > 0)) return 0;
        double r = 0, g = 0, b = 0, open = 1;
        int edge = 0; // the colour of a fill that ends within the area (0: none), and how much it covers
        double edged = 0;
        for (int i = fills - 1, last = Math.max(0, fills - LOOK_BACK); i >= last; i--) {
            double w = Math.min(bx, x1[i]) - Math.max(ax, x0[i]), h = Math.min(by, y1[i]) - Math.max(ay, y0[i]);
            if (w <= 0 || h <= 0) continue;
            double share = w * h / area;
            if (share < MISSES) continue;
            if (share < COVERS) {
                if (kind[i] == PICTURE) continue;
                if (kind[i] == UNKNOWN || edge != 0 && (edge != fill[i] || edge >>> 24 != 255)) return 0;
                edge = fill[i];
                edged += share;
                if (edged < COVERS) continue; // fine only where both sides look alike (below)
                edge = 0; // one background in pieces, as Bitwig fills a panel round its children
            }
            if (kind[i] != SOLID) return 0;
            int c = fill[i];
            double a = open * (c >>> 24) / 255;
            r += a * (c >> 16 & 255);
            g += a * (c >> 8 & 255);
            b += a * (c & 255);
            open -= a;
            if (open < 0.02) {
                double whole = 1 - open;
                int found = 0xFF000000 | round(r / whole) << 16 | round(g / whole) << 8 | round(b / whole);
                return edge != 0 && ratio(luminance(found), luminance(over(edge, found))) > 1.25 ? 0 : found;
            }
        }
        return 0;
    }

    /** The colour behind a widget's own area, or 0. The widget draws on the canvas followed, or through a wrapper round it. */
    private static int behind(dve widget, SYo surface) {
        int s = state;
        if (turned[s] || canvas == null || surface != canvas && JXO.cfM(surface) != canvas) return 0;
        double x = moveX[s], y = moveY[s];
        if (surface != canvas) { // widgets scrolled far away draw through one that moves them
            DoubleRectangle inner = surface.TtY(), outer = ((JXO) canvas).TtY();
            x += (outer.eLY() - inner.eLY()) * scaleX[s];
            y += (outer.fJR() - inner.fJR()) * scaleY[s];
        }
        return behind(x, y, x + widget.Sxo() * scaleX[s], y + widget.yiX() * scaleY[s]);
    }

    // ---------- Text and icons ----------

    /** The colour to draw a piece of text in. Its width is an estimate: what matters is what is behind it. */
    static iok text(JXO surface, double x, double y, String text, iok colour, boolean upwards) {
        if (!here(surface) || filtered[depth - 1] || turned[state] || text == null || text.isEmpty()) return colour;
        int drawn = colour.qoU();
        if (drawn >>> 24 < FAINT) return colour;
        FontExtents font = surface.iHb();
        double line = font.Hnt(), length = 0.4 * line * text.length();
        DoubleRectangle clip = surface.TtY();
        double ax = Math.max(upwards ? x - 0.55 * line : x, clip.eLY());
        double ay = Math.max(upwards ? y - length : y - 0.55 * line, clip.fJR());
        double bx = Math.min(upwards ? x : x + length, clip.eLY() + clip.wGc());
        double by = Math.min(y, clip.fJR() + clip.E3());
        if (bx <= ax || by <= ay) return colour;
        int s = state;
        int back = behind(moveX[s] + ax * scaleX[s], moveY[s] + ay * scaleY[s], moveX[s] + bx * scaleX[s], moveY[s] + by * scaleY[s]);
        return back == 0 ? colour : readable(colour, drawn, back, TEXT);
    }

    /** The colour to tint the icon of the widget being painted with. */
    static iok icon(SYo surface, iok colour) {
        if (depth == 0 || Thread.currentThread() != thread || filtered[depth - 1]) return colour;
        int drawn = colour.qoU();
        if (drawn >>> 24 < FAINT) return colour;
        int back = behind(widgets[depth - 1], surface);
        return back == 0 ? colour : readable(colour, drawn, back, ICON);
    }

    private static iok readable(iok colour, int drawn, int back, double needed) {
        long key = (long) drawn << 32 | back & 0x00FFFFFFL | (needed == ICON ? 0x01000000L : 0x02000000L);
        int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 52);
        iok kept = cacheColours[slot];
        if (kept != null && cacheKeys[slot] == key) return kept;
        int better = adjust(drawn, back, needed);
        iok result = better == drawn ? colour : new iok(better);
        cacheKeys[slot] = key;
        cacheColours[slot] = result;
        return result;
    }

    /**
     * A colour (0xAARRGGBB) made readable on an opaque one: the colour itself where it already is, or where it is grey
     * on an ordinary dark surface; another grey for a grey, see {@link #greyer}; and the nearest lighter or darker shade
     * of its hue for a colour, or black or white where no shade is readable.
     */
    static int adjust(int drawn, int back, double needed) {
        double behind = luminance(back), now = ratio(luminance(over(drawn, back)), behind);
        if (grey(drawn)) {
            double own = luminance(over(drawn, back));
            // dimmed on purpose; text darker than a tinted panel, or hardly seen on it, isn't: it was meant for a light one
            return dark(back, behind) && (neutral(back) || own >= behind && now >= SEEN) ? drawn : greyer(drawn, own, now, behind, needed);
        }
        if (now >= COLOURED) return drawn;
        double[] hsl = hsl(drawn);
        int lighter = shade(hsl, behind, true), darker = shade(hsl, behind, false);
        if (lighter == 0 && darker == 0) return blackOrWhite(behind, needed);
        if (lighter == 0) return darker;
        if (darker == 0) return lighter;
        return Math.abs(hsl(lighter)[2] - hsl[2]) <= Math.abs(hsl(darker)[2] - hsl[2]) ? lighter : darker;
    }

    /**
     * A grey that is readable, keeping the order of text levels: what stood out more before still does. On its own side of
     * the surface (lighter or darker than it) a grey goes only as far as it needs. Where no grey on that side is readable
     * it crosses over: ordinary text becomes black or white, dimmed text a grey as strong there as it was here.
     */
    private static int greyer(int drawn, double own, double now, double behind, double needed) {
        double strongest = own > behind ? ratio(1, behind) : ratio(0, behind), wanted = now;
        boolean lighter = own > behind;
        if (strongest < needed) {
            int best = blackOrWhite(behind, needed);
            double strength = Math.log(now) / Math.log(strongest) / ORDINARY;
            if (strength >= 1) return best;
            lighter = best == WHITE;
            strongest = ratio(luminance(best), behind);
            wanted = Math.pow(strongest, strength);
        }
        double raised = raised(wanted, needed, strongest);
        if (lighter == own > behind && raised <= now) return drawn;
        wanted = raised;
        return greyOf(lighter ? (behind + 0.05) * wanted - 0.05 : (behind + 0.05) / wanted - 0.05, lighter);
    }

    /**
     * The contrast a grey gets: never less than needed, and in order. What is drawn between no contrast and a comfortable
     * one is spread between needed and comfortable, so greys needing help don't all end up the same; above that it stays.
     */
    private static double raised(double contrast, double needed, double strongest) {
        double comfortable = Math.min(needed >= TEXT ? COMFORTABLE_TEXT : COMFORTABLE_ICON, strongest);
        return contrast >= comfortable ? contrast : Math.max(needed, needed + (contrast - 1) * (comfortable - needed) / (comfortable - 1));
    }

    /** The grey of a luminance, the next lighter (or darker) one where none is exact. */
    private static int greyOf(double luminance, boolean lighter) {
        int v = 0;
        while (v < 255 && LINEAR[v] < luminance) v++;
        if (!lighter && v > 0 && LINEAR[v] > luminance) v--;
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    /** Near black or white, whichever stands out more; plain black where near black isn't enough. */
    private static int blackOrWhite(double behind, double needed) {
        double white = ratio(1, behind), black = ratio(luminance(NEAR_BLACK), behind);
        if (white >= black && white >= needed) return WHITE;
        return black >= needed ? NEAR_BLACK : BLACK;
    }

    /** The nearest lighter (or darker) shade of a hue that is readable, or 0 for none. */
    private static int shade(double[] hsl, double behind, boolean lighter) {
        double from = hsl[2], to = lighter ? 0.95 : 0.05;
        if (shows(rgb(hsl[0], hsl[1], from), behind, lighter)) return rgb(hsl[0], hsl[1], from); // it was only too faint
        if (lighter ? from >= to : from <= to) return 0;
        if (!shows(rgb(hsl[0], hsl[1], to), behind, lighter)) return 0;
        for (int i = 0; i < 12; i++) {
            double middle = (from + to) / 2;
            if (shows(rgb(hsl[0], hsl[1], middle), behind, lighter)) to = middle;
            else from = middle;
        }
        return rgb(hsl[0], hsl[1], to);
    }

    private static boolean shows(int colour, double behind, boolean lighter) {
        double l = luminance(colour);
        return (lighter ? l > behind : l < behind) && ratio(l, behind) >= COLOURED;
    }

    // ---------- Colours ----------

    private static int round(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    private static int pack(double r, double g, double b, double a) {
        return round(a * 255) << 24 | round(r * 255) << 16 | round(g * 255) << 8 | round(b * 255);
    }

    private static final double[] LINEAR = new double[256];

    static {
        for (int i = 0; i < 256; i++) {
            double v = i / 255.0;
            LINEAR[i] = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        }
    }

    /** WCAG's relative luminance, 0 to 1. */
    static double luminance(int c) {
        return 0.2126 * LINEAR[c >> 16 & 255] + 0.7152 * LINEAR[c >> 8 & 255] + 0.0722 * LINEAR[c & 255];
    }

    /** WCAG's contrast ratio of two luminances, 1 to 21. */
    static double ratio(double a, double b) {
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    /** A colour drawn over an opaque one. */
    static int over(int top, int below) {
        double a = (top >>> 24) / 255.0;
        return 0xFF000000 | round(a * (top >> 16 & 255) + (1 - a) * (below >> 16 & 255)) << 16
                | round(a * (top >> 8 & 255) + (1 - a) * (below >> 8 & 255)) << 8 | round(a * (top & 255) + (1 - a) * (below & 255));
    }

    private static int most(int c) {
        return Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255));
    }

    private static int least(int c) {
        return Math.min(c >> 16 & 255, Math.min(c >> 8 & 255, c & 255));
    }

    static boolean grey(int c) {
        int most = most(c), range = most - least(c);
        return range < 10 || range < 0.15 * most;
    }

    static boolean dark(int c, double luminance) {
        int most = most(c), tint = most - least(c);
        return luminance <= DARK_LUMINANCE && (tint <= DARK_TINT || neutral(c));
    }

    /** A grey, or close to one, as Bitwig's own panels are. */
    static boolean neutral(int c) {
        return most(c) - least(c) <= DARK_SATURATION * most(c);
    }

    private static double[] hsl(int c) {
        double r = (c >> 16 & 255) / 255.0, g = (c >> 8 & 255) / 255.0, b = (c & 255) / 255.0;
        double most = Math.max(r, Math.max(g, b)), least = Math.min(r, Math.min(g, b)), range = most - least, l = (most + least) / 2;
        if (range == 0) return new double[] {0, 0, l};
        double h = most == r ? (g - b) / range + (g < b ? 6 : 0) : most == g ? (b - r) / range + 2 : (r - g) / range + 4;
        return new double[] {h / 6, l > 0.5 ? range / (2 - most - least) : range / (most + least), l};
    }

    private static int rgb(double h, double s, double l) {
        double q = l < 0.5 ? l * (1 + s) : l + s - l * s, p = 2 * l - q;
        return pack(channel(p, q, h + 1 / 3.0), channel(p, q, h), channel(p, q, h - 1 / 3.0), 1);
    }

    private static double channel(double p, double q, double t) {
        if (t < 0) t += 1;
        if (t > 1) t -= 1;
        if (t < 1 / 6.0) return p + (q - p) * 6 * t;
        if (t < 0.5) return q;
        return t < 2 / 3.0 ? p + (q - p) * (2 / 3.0 - t) * 6 : p;
    }
}
