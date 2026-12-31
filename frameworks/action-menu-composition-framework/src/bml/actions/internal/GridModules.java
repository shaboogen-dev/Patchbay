package bml.actions.internal;

import java.util.ArrayList;
import java.util.List;

import bitwig.obf.ICh; // a selection of document objects
import bitwig.obf.big; // the view's selection object a selection menu opens on
import com.bitwig.flt.document.core.master.device.rSf; // a Grid module
import com.bitwig.flt.document.core.master.device.xlG; // a device in a device chain
import com.bitwig.ramona.core.oDc; // a document object

/** The Grid modules of a {@code module} selection, and the Grid device they are in: read when its menu opens. */
final class GridModules {
    private static final int DEPTH = 12;

    private GridModules() {
    }

    /** The selected Grid modules, in the selection's order; empty when the selection holds none. */
    static List<Object> of(Object selection) {
        List<Object> out = new ArrayList<>();
        if (!(selection instanceof big view)) return out;
        ICh sel = view.UNj(); // the selection behind the view
        if (sel == null) return out;
        for (Object o : sel.FzB()) if (o instanceof rSf) out.add(o); // the selected objects
        return out;
    }

    /** The Grid device holding {@code module}, or null. */
    static Object deviceOf(Object module) {
        oDc o = module instanceof oDc d ? d : null;
        for (int i = 0; i < DEPTH && o != null; i++) {
            if (o instanceof xlG device) return device;
            o = o.K_(); // its parent in the document
        }
        return null;
    }
}
