package bml.pluginpanels.internal;

import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dve; // a widget
import bitwig.obf.eoV; // a mouse event's modifiers
import com.bitwig.base.geom.tfK; // a widget size (width, height)

/**
 * An item, row, canvas or column with {@code visible_if} or {@code enabled_if}: its widget, in a widget of exactly
 * its sizes. Hidden, it isn't painted and the mouse goes through it, but it is laid out as before, so nothing around
 * it moves. Greyed out, Bitwig paints it as it paints every disabled widget (its own fade, once for everything
 * inside, however deep), and the mouse reaches neither what is inside nor what lies under it. Neither changes a
 * parameter: automation, Remote Controls and the plug-in's window work as before.
 */
final class Conditional extends dve {
    private final dve content;
    private boolean visible = true, enabled = true;

    private Conditional(dve content) {
        this.content = content;
    }

    static Conditional around(dve content) {
        Conditional c = new Conditional(content);
        c.H_(); // Bitwig's initialisation
        c.HL(content);
        return c;
    }

    /** The widget inside. */
    dve content() {
        return content;
    }

    /** Shows the state (UI thread); a state it already has costs nothing. */
    void show(boolean visible, boolean enabled) {
        if (visible == this.visible && enabled == this.enabled) return;
        this.visible = visible;
        this.enabled = enabled;
        Txc(visible ? 1 : 0); // opacity: at 0 Bitwig paints nothing of it (its disabled look would paint, so a hidden one isn't disabled)
        Ktv(enabled || !visible); // enabled: repaints
    }

    boolean usable() {
        return visible && enabled;
    }

    /** Whether the mouse goes on to what is inside. */
    @Override
    public boolean cfM(eoV modifiers) {
        return usable() && super.cfM(modifiers);
    }

    /** The child at a position (-1: none), from the {@code from}th down. */
    @Override
    public int a_(double x, double y, int from) {
        return usable() ? super.a_(x, y, from) : -1;
    }

    /** Whether it keeps the mouse from what lies under it on a canvas: greyed out it does, else as its content would. */
    @Override
    public boolean KuW() {
        return visible && (!enabled || content.KuW());
    }

    @Override
    public tfK mL_() {
        return content.tJi(); // minimum
    }

    @Override
    public tfK iH_() {
        return content.rAd(); // preferred
    }

    @Override
    public tfK nj_() {
        return content.tcz(); // maximum
    }

    /** Bitwig's layout of the child: all of it. */
    @Override
    public void iK_() {
        content.cfM(0, 0, Sxo(), yiX()); // position and size
    }

    @Override
    public dve MJ() {
        return this; // Bitwig's typed self
    }

    @Override
    public dns UZr() {
        return this; // Bitwig's typed self
    }
}
