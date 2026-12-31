package bml.actions.internal;

import bitwig.obf.big; // a view's selection
import bitwig.obf.dve; // a widget
import bitwig.obf.enQ; // finds widgets by place
import com.bitwig.flt.widget.core.device.WzZ; // one modulator's place in the list: its slot, or its expanded view
import com.bitwig.flt.widget.core.device.iBL; // a device's list of modulators
import com.bitwig.flt.widget.core.device.wQh; // a modulator in its slot

/** The modulator a right-click was on. */
final class Modulators {
    private Modulators() {
    }

    /**
     * The modulator under a right-click on the list: on an expanded view, which has no menu of its own, or beside a
     * modulator in its slot. Null on an empty slot and for any other widget.
     */
    static Object at(dve clicked, double x, double y) {
        if (!(clicked instanceof iBL)) return null;
        return enQ.cfM(clicked, x, y, WzZ.class) instanceof WzZ place ? place.BDm() : null; // BDm(): its modulator
    }

    /** The selection of the list a slot is in, or null. */
    static big selection(wQh slot) {
        return slot.TMF(iBL.class) instanceof iBL list ? list.PD3() : null; // TMF: the nearest widget of a kind around it
    }
}
