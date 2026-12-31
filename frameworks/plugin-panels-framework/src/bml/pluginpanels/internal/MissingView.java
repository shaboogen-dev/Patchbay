package bml.pluginpanels.internal;

import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dve; // a widget
import bitwig.obf.iok; // a colour
import com.bitwig.base.geom.tfK; // a widget size (width, height)
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/** A custom view that can't be shown (its mod is off, or Nitro Devices is): a greyed box with "missing" and its name. */
final class MissingView extends dve {
    private final String label;

    private MissingView(String label) {
        this.label = label;
    }

    static MissingView create(String label, long width, long height) {
        MissingView m = new MissingView(label);
        m.H_(); // Bitwig's initialisation
        m.a_(new bitwig.obf.Sxr(width));  // fixed width
        m.MRY(new bitwig.obf.Sxr(height)); // fixed height
        return m;
    }

    @Override
    public tfK mL_() {
        return tfK.cfM(); // no minimum
    }

    @Override
    public tfK nj_() {
        return tfK.MRY(); // no maximum (else a fixed size is clamped to zero)
    }

    @Override
    public dve MJ() {
        return this;
    }

    @Override
    public dns UZr() {
        return this;
    }

    @Override
    public void cfM(SYo g) {
        try {
            double w = Sxo(), h = yiX(); // pixels
            if (w < 4 || h < 4) return;
            iok text = e3y().cfM(this); // the theme's text colour
            g.MRY(0.5, 0.5, w - 1, h - 1); // the box
            g.Hnt(text.cfM(0.08F));
            g.wGc(); // fill
            g.MRY(0.5, 0.5, w - 1, h - 1);
            g.Hnt(text.cfM(0.3F));
            g.IwV(1);
            g.hbP(); // stroke
            String s = "missing: " + label;
            double tw;
            try {
                tw = g.cfM(s).IwV; // the text's advance
            } catch (Throwable t) {
                tw = s.length() * 5;
            }
            g.cfM(Math.max(2, (w - tw) / 2), h / 2 + 4, s, text.cfM(0.5F));
        } catch (Throwable t) {
            Panels.report("missing-view-paint", "a missing custom view could not draw", t);
        }
    }
}
