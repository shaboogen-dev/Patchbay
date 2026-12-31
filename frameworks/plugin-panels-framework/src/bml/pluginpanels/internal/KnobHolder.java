package bml.pluginpanels.internal;

import bitwig.obf.VR3; // a whole-number parameter (value atom)
import bitwig.obf.aoA; // Bitwig's knob for a decimal parameter, as its device panels build it
import bitwig.obf.apU; // Bitwig's knob for a whole-number parameter, as its device panels build it
import bitwig.obf.atr; // Bitwig's plug-in parameter knob
import bitwig.obf.dNv; // Bitwig's bare knob (the knob inside its knob widgets)
import bitwig.obf.dve; // a widget
import bitwig.obf.hSh; // a decimal parameter (value atom)
import bitwig.obf.uN3; // a parameter a knob binds to

/**
 * Bitwig's own knob for a parameter, as Bitwig builds it for that kind: its plug-in knob for a plug-in's parameter
 * (as in its parameter list), its decimal or whole-number knob for another device's (as its device panels build them,
 * Grid modules' included). {@link #widget} is the knob to place, {@link #bare} the bare knob inside it, which takes
 * sizes, styles, the double-click reset and typed values; {@link #bind} binds it, or rebinds it in place.
 */
final class KnobHolder {
    final dve widget;
    final dNv bare;
    private final Kind kind;
    private Snap snap; // the item's snap, put back after every bind

    private enum Kind { PLUGIN, DECIMAL, WHOLE }

    private KnobHolder(dve widget, dNv bare, Kind kind) {
        this.widget = widget;
        this.bare = bare;
        this.kind = kind;
    }

    /** The knob for {@code p}'s kind, not yet bound; a parameter no knob shows (a choice, an on/off) is an error. */
    static KnobHolder of(Param p) {
        if (p.plugin() != null) {
            atr holder = atr.Vr(); // Bitwig's plug-in parameter knob
            return new KnobHolder(holder, holder.SQN(), Kind.PLUGIN);
        }
        Object atom = p.raw();
        if (atom instanceof hSh) {
            aoA holder = aoA.tp2(); // Bitwig's decimal knob, as its device panels make it
            return new KnobHolder(holder, holder.E1b(), Kind.DECIMAL);
        }
        if (atom instanceof VR3) {
            apU holder = apU.wGc(); // Bitwig's whole-number knob, as its device panels make it
            return new KnobHolder(holder, holder.MIO(), Kind.WHOLE);
        }
        throw new Panels.LayoutError("'" + p.name() + "' isn't a number: show it with a dropdown or a toggle");
    }

    /** What the knob lands on when dragged (null: smooth); applied at each {@link #bind}. */
    KnobHolder snap(Snap s) {
        snap = s;
        return this;
    }

    /** Binds the knob to {@code p}, unbinding the parameter it showed (a parameter of another kind is logged and left). */
    void bind(Param p) {
        switch (kind) {
            case PLUGIN -> {
                if (p.plugin() != null) ((atr) widget).Hnt(p.plugin());
                else Panels.report("knob-kind", "a plug-in knob can't show " + p.name(), null);
            }
            case DECIMAL -> {
                if (p.raw() instanceof hSh) ((aoA) widget).Hnt((uN3) p.raw());
                else Panels.report("knob-kind", "a decimal knob can't show " + p.name(), null);
            }
            case WHOLE -> {
                if (p.raw() instanceof VR3) ((apU) widget).Hnt((uN3) p.raw());
                else Panels.report("knob-kind", "a whole-number knob can't show " + p.name(), null);
            }
        }
        if (snap != null) snap.apply(bare, p); // binding set Bitwig's own quantiser
    }
}
