package bml.pluginpanels.internal;

import bitwig.obf.atx; // a plug-in parameter's steps, as Bitwig's plug-in knob quantises a drag
import bitwig.obf.dNN; // Bitwig's number field (the bare field its device panels show in a value box)
import bitwig.obf.dNe; // a field's converter between values and texts (the text it shows, typed entry)
import bitwig.obf.eeY; // a theme colour
import bitwig.obf.efu; // a theme font
import bitwig.obf.uUk; // a plug-in parameter
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * Bitwig's number field on a plug-in parameter: dragged, typed into and drawn as Bitwig's own fields, with
 * Bitwig's own mouse handling. Bitwig has no number field for plug-in parameters, so this binds the
 * field as Bitwig binds the face of its plug-in knob: the field's value to the parameter's, its modulation to the
 * parameter's, the parameter's own steps, and a converter for its text. The one change from Bitwig's
 * field is the font: {@link #font(efu)} draws the text in another theme font or size; and
 * {@link #barAlong(boolean)} lays the value bar along the bottom or top edge instead of Bitwig's upright strip at the left.
 */
final class NumberField extends dNN {
    private efu font; // null: the field style's font
    private uUk bound;
    private boolean painted, top; // the value bar painted here along the bottom (or top) edge; Bitwig's own bar is off

    private NumberField() {
        super();
    }

    /** A field set up as Bitwig makes its own. */
    static NumberField create() {
        NumberField f = new NumberField();
        f.JqA(); // Bitwig's set-up for a new field
        f.H_();
        f.wGc(true); // shows its value, as Bitwig's own value fields set it: without it the field draws no value bar
        return f;
    }

    /** The font the text is drawn in; null for the field style's own. */
    void font(efu f) {
        font = f;
    }

    @Override
    public efu JhA() { // the text's font: ours, else the style's
        return font != null ? font : super.JhA();
    }

    /**
     * The value bar along the bottom edge ({@code top} false) or the top edge instead of Bitwig's: Bitwig's field draws
     * its bar only as an upright strip at the left, so with this its own bar stays off (and with it the room it makes for
     * itself left of the text) and this field paints the same bar lying down: the same inset, thickness, colours and values.
     */
    void barAlong(boolean top) {
        painted = true;
        this.top = top;
    }

    @Override
    public void cfM(SYo g) { // the field's painting (dNN.cfM(SYo)), then the bar lying down
        super.cfM(g);
        if (painted && Ai()) paintBar(g); // Ai(): the field shows its value (wGc(true))
    }

    /**
     * The value bar as dNN.TMF(SYo) draws it, turned to lie along the bottom or top: a strip 3 units thick, 3 in from the
     * edges, in Grey 4 (PEn().fFs()); the value from its origin in the text colour (FCz(), else the accent, jhH());
     * the modulated value in Modulation Mapping Color (eej()). Values run left to right (Bitwig's run bottom to top).
     */
    private void paintBar(SYo g) {
        long inset = (long) (3.0 * g.Hnt()); // Hnt(): pixels per unit
        double length = Sxo() - inset * 2L, y = top ? inset : yiX() - inset * 2L; // Sxo(), yiX(): width, height
        if (length <= 0 || y < 0) return;
        g.Hnt(PEn().fFs().cfM(this)); // the track
        g.MRY(inset, y, length, inset);
        g.wGc();
        double value = inset + length * hBU(), origin = inset + length * Yt(); // hBU(): the value; Yt(): where the bar starts
        if (value != origin) {
            eeY own = FCz(); // the text colour the layout gave, if any
            g.Hnt((own != null ? own : PEn().jhH()).cfM(this));
            g.MRY(Math.min(value, origin), y, Math.abs(value - origin), inset);
            g.wGc();
        }
        if (lDU()) { // modulated: bB() the modulated value
            double modulated = inset + length * bB();
            if (modulated != value) {
                g.Hnt(PEn().eej().cfM(this));
                g.MRY(Math.min(value, modulated), y, Math.abs(modulated - value), inset);
                g.wGc();
            }
        }
    }

    /** Binds the field to {@code p}, unbinding the parameter it showed; {@code text} gives its text and typed values. */
    void bind(uUk p, dNe text) {
        if (bound != null) unbind();
        bound = p;
        t_(true);
        cfM(new atx(p));      // the parameter's steps (a drag lands on them)
        fJR(true);            // shows the modulated value
        Hnt(som(), p.TMF());  // the field's value: the parameter's
        Hnt(abo(), p.iCS());  // its modulated value: the parameter's
        // Bitwig's plug-in knob also gives the face the parameter's default (dEI(p.Grk())), which a field only uses to
        // draw its value bar from; Grk is missing on 6.0 and 6.0.11, so the bar is drawn from the left on every version
        FzB(text);            // its text and typed values
    }

    /** Unbinds the parameter, as Bitwig unbinds its plug-in knob's face. */
    void unbind() {
        if (bound == null) return;
        UNj(som());
        UNj(abo());
        cfM((bitwig.obf.dOt) null);
        t_(false);
        FzB((dNe) null);
        bound = null;
    }
}
