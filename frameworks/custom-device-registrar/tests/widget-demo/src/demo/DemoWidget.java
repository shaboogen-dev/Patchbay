package demo;

import bml.nitro.widget.Canvas;
import bml.nitro.widget.CustomWidget;
import bml.nitro.widget.ModuleContext;

/**
 * The custom widget check's widget: an XY pad over the module's X and Y, and a bar following the module's phase.
 *
 * <ul>
 * <li>Drag the point: X and Y follow, as one undo step ({@code begin} / {@code end}).</li>
 * <li>The status bar names one parameter, X on hover and the drag's direction while dragging, with this widget's own value text.</li>
 * <li>With a modulator's arrow active the pad turns blue, as Bitwig's own controls do, and a drag sets the modulator's
 * amount on X (horizontal) or Y (vertical), shown while dragging; the ranges are drawn.</li>
 * <li>After a press, the arrow keys move the point, one undo step per key.</li>
 * <li>The bar at the bottom follows the observer PHASE, redrawn on every display frame.</li>
 * <li>Everything is drawn in the module's colour.</li>
 * </ul>
 */
public final class DemoWidget extends CustomWidget {
    static final String X = "X", Y = "Y", RATE = "RATE";
    static final int MAP_BLUE = 0xFF5AB4F2;   // the colour Bitwig tints mappable controls with
    private double w = 1, h = 1;    // the pad's size at the last paint
    private String mapped;          // the parameter of a mapping drag in progress, or null

    @Override public void attach(ModuleContext c) {
        super.attach(c);
        c.watch(X, Y, RATE);
    }

    @Override public void paint(Canvas g) {
        int accent = ctx.moduleColor(0xFFFF8800);
        double bar = Math.max(4, g.unit());
        w = g.width(); h = g.height() - bar - 2;
        g.fillRect(0, 0, w, h, 0xFF1B1C1F);

        double px = ctx.normalized(X, 0.5) * w, py = (1 - ctx.normalized(Y, 0.5)) * h;
        // modulation: each routing's range, as a line from the value, and the live modulated value
        for (double a : ctx.modulationAmounts(X)) g.line(px, py, px + a * w, py, 2, Canvas.alpha(accent, 0.5));
        for (double a : ctx.modulationAmounts(Y)) g.line(px, py, px, py - a * h, 2, Canvas.alpha(accent, 0.5));
        double mx = ctx.modulated(X, ctx.number(X, 0.5)) * w, my = (1 - ctx.modulated(Y, ctx.number(Y, 0.5))) * h;
        g.begin().circle(mx, my, 3).color(Canvas.alpha(0xFFFFFFFF, 0.5)).fill();

        g.line(px, 0, px, h, 1, 0x33FFFFFF);
        g.line(0, py, w, py, 1, 0x33FFFFFF);
        g.begin().circle(px, py, mapped != null ? 8 : 6).color(accent).fill();
        g.text(4, 4 + g.textAscent(), "X " + valueText(X) + "   Y " + valueText(Y), 0xFFC9CACF);

        // modulation mapping: the pad tinted while a modulator's arrow is active, the amount shown while dragging
        if (ctx.mappingActive(X) || ctx.mappingActive(Y)) g.fillRect(0, 0, w, h, Canvas.alpha(MAP_BLUE, 0.18));
        if (mapped != null) {
            double sum = 0;
            for (double a : ctx.modulationAmounts(mapped)) sum += a;
            String s = mapped + String.format(java.util.Locale.ROOT, " %+.2f", sum);
            g.text(w - 4 - g.textWidth(s), h - 4 - (g.textHeight() - g.textAscent()), s, MAP_BLUE);
        }

        // the observer: the phase, RATE times a second
        float phase = ctx.observerValue(0, 0, 0);
        g.fillRect(0, h + 2, w, bar, 0xFF2B2C31);
        if (phase == phase) g.fillRect(0, h + 2, w * Math.max(0, Math.min(1, phase)), bar, accent);
    }

    @Override public String target(double x, double y, int axis) {
        if (y > h) return null;                 // the phase bar sets nothing
        return axis == 2 ? Y : X;
    }

    @Override public String target(double x, double y) { return target(x, y, 0); }

    @Override public String valueText(String name) {
        return Math.round(ctx.number(name, 0) * 100) + " %";
    }

    @Override public double mappingScale(String name, int axis) {
        return axis == 2 ? -1.0 / Math.max(1, h) : 1.0 / Math.max(1, w);   // per pixel right / down, in the parameters' units
    }

    @Override public void mapping(String name) { mapped = name; ctx.repaint(); }

    @Override public boolean takes(Pointer p) { return p.main() && p.y() <= h; }

    @Override public Drag press(Pointer p) {
        ModuleContext c = ctx;
        c.begin(X, Y);
        moveTo(p.x(), p.y());
        return new Drag() {
            @Override public void move(double x, double y) { moveTo(x, y); }
            @Override public void release(double x, double y) { c.end(X, Y); }
            @Override public void cancel() { c.end(X, Y); }     // broken off (Escape, the focus lost)
        };
    }

    private void moveTo(double x, double y) {
        ctx.setNormalized(X, x / w);
        ctx.setNormalized(Y, 1 - y / h);
        ctx.repaint();
    }

    @Override public boolean key(Key k) {
        if (!k.down()) return false;
        double step = k.shift() ? 0.01 : 0.05;
        String name = k.is("left", "right") ? X : k.is("up", "down") ? Y : null;
        if (name == null) return false;
        double n = ctx.normalized(name, 0.5) + (k.is("left", "down") ? -step : step);
        ctx.begin(name);
        ctx.setNormalized(name, n);
        ctx.end(name);
        ctx.repaint();
        return true;
    }
}
