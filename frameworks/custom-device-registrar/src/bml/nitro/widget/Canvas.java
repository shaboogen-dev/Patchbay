package bml.nitro.widget;

import bitwig.obf.iok; // a colour
import com.bitwig.graphics.SYo; // Bitwig's drawing surface (Cairo-like)
import com.bitwig.graphics.bev; // a gradient

/**
 * What a {@link CustomWidget} draws with: a thin layer over a drawing surface, in the widget's pixels.
 * Colours are {@code 0xAARRGGBB} ints. Paths: {@link #begin()}, then moveTo/lineTo/rect/circle, then fill or stroke.
 *
 * <p>Two surfaces: Bitwig's (in a panel) and any other (a test can paint a widget to an image
 * outside Bitwig). Widgets see only this class.
 */
public final class Canvas {
    /**
     * The drawing operations a surface provides, in surface pixels. Bitwig's is used in a panel; a test implements its own
     * (an image, a recorder) and paints a widget on it with {@link #on}.
     */
    public interface Surface {
        void save();
        void restore();
        void newPath();
        void moveTo(double x, double y);
        void lineTo(double x, double y);
        void rect(double x, double y, double w, double h);
        void circle(double x, double y, double r);
        void color(int argb);
        void gradient(double x0, double y0, double x1, double y1, double[] offsets, int[] colors);
        void lineWidth(double w);
        void fill();
        void stroke();
        void text(double x, double y, String s, int argb);
        double textWidth(String s);   // NaN: unknown
        default double[] textBox(String s) { return null; }   // {top above the baseline, height}; null: unknown
    }

    /** Bitwig's surface. */
    private static final class BitwigSurface implements Surface {
        private final SYo g;
        BitwigSurface(SYo g) { this.g = g; }
        public void save() { g.qoU(); }
        public void restore() { g.ucQ(); }
        public void newPath() { g.nVd(); }
        public void moveTo(double x, double y) { g.MRY(x, y); }
        public void lineTo(double x, double y) { g.cfM(x, y); }
        public void rect(double x, double y, double w, double h) { g.MRY(x, y, w, h); }
        public void circle(double x, double y, double r) { g.MRY(x, y, r); }
        public void color(int argb) { g.Hnt(colour(argb)); }
        public void gradient(double x0, double y0, double x1, double y1, double[] offsets, int[] colors) {
            bev b = g.Hnt(x0, y0, x1, y1);
            for (int i = 0; i < offsets.length; i++) b.cfM(offsets[i], colour(colors[i]));
            g.cfM(b);
        }
        public void lineWidth(double w) { g.IwV(w); }
        public void fill() { g.wGc(); }
        public void stroke() { g.hbP(); }
        public void text(double x, double y, String s, int argb) { g.cfM(x, y, s, colour(argb)); }
        public double textWidth(String s) { return g.cfM(s).IwV; }   // cfM(s): extents; IwV: x advance
        public double[] textBox(String s) {
            com.bitwig.graphics.TextExtents e = g.cfM(s);
            return new double[] { -e.MRY, e.FzB };   // MRY: y bearing (negative above the baseline); FzB: height
        }
        static iok colour(int argb) {
            return new iok(((argb >> 16) & 255) / 255f, ((argb >> 8) & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        }
    }

    private final Surface g;
    private final double width, height, unit;
    private boolean noText;
    private final double ox, oy;   // where this canvas's (0, 0) is on the surface (see sub)

    Canvas(SYo g, double width, double height, double unit) { this(new BitwigSurface(g), width, height, unit, 0, 0); }

    Canvas(Surface g, double width, double height, double unit) { this(g, width, height, unit, 0, 0); }

    /**
     * A canvas on a surface of one's own, for painting a widget outside Bitwig (a test): {@code width} x {@code height}
     * pixels, {@code unit} pixels per layout unit (a panel cell is 4 units). Since 1.9.0.
     */
    public static Canvas on(Surface surface, double width, double height, double unit) {
        return new Canvas(java.util.Objects.requireNonNull(surface, "surface"), width, height, unit);
    }

    private Canvas(Surface g, double width, double height, double unit, double ox, double oy) {
        this.g = g; this.width = width; this.height = height; this.unit = unit; this.ox = ox; this.oy = oy;
    }

    /** A canvas for a part of this one: (x, y) becomes its (0, 0), w x h its size (no clipping: the drawer stays inside). */
    public Canvas sub(double x, double y, double w, double h) { return new Canvas(g, w, h, unit, ox + x, oy + y); }

    public double width() { return width; }
    public double height() { return height; }
    /** Pixels per layout unit (one cell of a panel). */
    public double unit() { return unit; }

    public static int rgb(double r, double g, double b) { return argb(1, r, g, b); }
    public static int argb(double a, double r, double g, double b) {
        return (c(a) << 24) | (c(r) << 16) | (c(g) << 8) | c(b);
    }
    private static int c(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * 255); }
    /** A colour with another alpha. */
    public static int alpha(int color, double a) { return (color & 0xFFFFFF) | (c(a) << 24); }
    /** Between two colours, t from 0 to 1. */
    public static int mix(int x, int y, double t) {
        double k = Math.max(0, Math.min(1, t));
        int a = (int) ((x >>> 24) + ((y >>> 24) - (x >>> 24)) * k), r = (int) (((x >> 16) & 255) + (((y >> 16) & 255) - ((x >> 16) & 255)) * k);
        int gg = (int) (((x >> 8) & 255) + (((y >> 8) & 255) - ((x >> 8) & 255)) * k), b = (int) ((x & 255) + ((y & 255) - (x & 255)) * k);
        return (a << 24) | (r << 16) | (gg << 8) | b;
    }

    public Canvas save() { g.save(); return this; }
    public Canvas restore() { g.restore(); return this; }

    public Canvas begin() { g.newPath(); return this; }
    public Canvas moveTo(double x, double y) { g.moveTo(ox + x, oy + y); return this; }
    public Canvas lineTo(double x, double y) { g.lineTo(ox + x, oy + y); return this; }
    public Canvas rect(double x, double y, double w, double h) { g.rect(ox + x, oy + y, w, h); return this; }
    public Canvas circle(double x, double y, double r) { g.circle(ox + x, oy + y, r); return this; }

    public Canvas color(int argb) { g.color(argb); return this; }
    /** A linear gradient from (x0, y0) to (x1, y1); stops are offset, colour, offset, colour, ... */
    public Canvas gradient(double x0, double y0, double x1, double y1, Object... stops) {
        int n = stops.length / 2;
        double[] o = new double[n]; int[] cs = new int[n];
        for (int i = 0; i < n; i++) { o[i] = ((Number) stops[2 * i]).doubleValue(); cs[i] = ((Number) stops[2 * i + 1]).intValue(); }
        g.gradient(ox + x0, oy + y0, ox + x1, oy + y1, o, cs);
        return this;
    }
    public Canvas lineWidth(double w) { g.lineWidth(w); return this; }
    public Canvas fill() { g.fill(); return this; }
    public Canvas stroke() { g.stroke(); return this; }

    public Canvas fillRect(double x, double y, double w, double h, int argb) { return begin().rect(x, y, w, h).color(argb).fill(); }
    public Canvas line(double x0, double y0, double x1, double y1, double w, int argb) {
        return begin().moveTo(x0, y0).lineTo(x1, y1).color(argb).lineWidth(w).stroke();
    }

    /**
     * Text with its baseline at y, in the surface's current font. The font follows Bitwig's interface scale: to place a
     * text by its top edge, use {@code top + textAscent()}.
     */
    public Canvas text(double x, double y, String s, int argb) {
        if (noText || s == null) return this;
        try { g.text(ox + x, oy + y, s, argb); } catch (Throwable t) { noText = true; }
        return this;
    }

    /** How far the font's tall letters reach above the baseline, in pixels. */
    public double textAscent() { return textBox()[0]; }

    /** From the top of the tall letters to the bottom of those that hang below the baseline, in pixels. */
    public double textHeight() { return textBox()[1]; }

    private double[] textBox() {
        try {
            double[] b = g.textBox("Hbdgjpqy");
            if (b != null && b[0] > 0 && b[1] > 0) return b;
        } catch (Throwable ignored) { }
        return new double[] { 2.25 * unit, 2.75 * unit };
    }

    /** The advance width of a text, in pixels (an estimate when the font can't be measured). */
    public double textWidth(String s) {
        try { double w = g.textWidth(s); if (w == w) return w; } catch (Throwable ignored) { }
        return s.length() * 6 * unit / 4;
    }
}
