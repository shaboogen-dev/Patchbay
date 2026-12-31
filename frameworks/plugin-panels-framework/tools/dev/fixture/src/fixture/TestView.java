package fixture;

import bml.nitro.PanelItem;
import bml.nitro.widget.Canvas;
import bml.nitro.widget.CustomWidget;
import bml.nitro.widget.WidgetItem;

/**
 * The test-only custom view (never shipped): the input and output levels as two bars (dB, -60 to +6), then a bar per role (Amount,
 * Switch) with its parameter's name and text, or "none". It only reads; looks don't matter.
 */
public final class TestView extends CustomWidget {
    static final String[] ROLES = { "Amount", "Switch" };

    /** The kind's factory: one view per place. */
    public static final class Factory extends WidgetItem {
        @Override
        protected CustomWidget widget(PanelItem.Place place) {
            return new TestView();
        }
    }

    @Override
    public void paint(Canvas g) {
        double w = g.width(), h = g.height();
        int text = Canvas.rgb(0.85, 0.85, 0.85), dim = Canvas.rgb(0.35, 0.35, 0.35), on = Canvas.rgb(0.95, 0.6, 0.2);
        g.fillRect(0, 0, w, h, Canvas.rgb(0.13, 0.13, 0.13));
        // the levels: In and Out, from the bottom
        double bw = Math.max(4, w * 0.08), top = 4, bh = h - 16;
        String[] names = { "In", "Out" };
        for (int i = 0; i < 2; i++) {
            double x = 4 + i * (bw + 4);
            double v = ctx.level(i == 0 ? "input" : "output");
            g.fillRect(x, top, bw, bh, dim);
            if (!Double.isNaN(v)) {
                double f = frac(v);
                g.fillRect(x, top + bh * (1 - f), bw, bh * f, on);
            }
            g.text(x, h - 3, Double.isNaN(v) ? "-" : names[i], text);
        }
        // the roles
        double x0 = 4 + 2 * (bw + 4) + 4, rw = w - x0 - 4, rh = (h - 8) / ROLES.length;
        for (int i = 0; i < ROLES.length; i++) {
            String role = ROLES[i];
            double y = 4 + i * rh;
            double v = ctx.normalized(role, Double.NaN);
            String param = ctx.parameterName(role), shown = ctx.text(role);
            g.fillRect(x0, y + rh - 7, rw, 4, dim);
            if (!Double.isNaN(v)) { g.fillRect(x0, y + rh - 7, rw * Math.max(0, Math.min(1, v)), 4, on); }
            g.text(x0, y + rh - 10, role + ": " + (param == null ? "none" : param + (shown == null || shown.isEmpty() ? "" : " " + shown)), text);
        }
    }

    /** A linear level as the bar's share: -60 dB to +6 dB. */
    private static double frac(double linear) {
        double db = linear <= 1e-6 ? -120 : 20 * Math.log10(linear);
        return Math.max(0, Math.min(1, (db + 60) / 66));
    }
}
