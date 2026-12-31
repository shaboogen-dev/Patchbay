package bml.nitro.internal;

import bitwig.obf.deN; // a field of a document class
import bitwig.obf.dfg; // a text field of a document class
import com.bitwig.flt.document.core.iface.NN; // a named document object (ay_(): its ID)
import com.bitwig.ramona.core.oDc; // a document object (nh_(): its class)

/** What a module file calls a component of its contents. */
public final class ComponentNames {
    private ComponentNames() {
    }

    /**
     * The component's ID (a parameter's, a port's, a data array's), an observer's, which Bitwig's lookups by name don't
     * give, else its name (an oscilloscope atom has no ID); null when it has none.
     */
    public static String of(Object component) {
        String id = component instanceof NN n ? n.ay_() : null;
        if (id != null && !id.isEmpty()) return id;
        if (!(component instanceof oDc o)) return null;
        id = text(o, "preset_identifier");
        return id != null ? id : text(o, "name");
    }

    private static String text(oDc o, String field) {
        try {
            deN f = o.nh_().cfM(field); // cfM(name): a field of the class; TMF(object): its text
            return f instanceof dfg t && t.TMF(o) instanceof String s && !s.isEmpty() ? s : null;
        } catch (Throwable noSuchField) {
            return null;
        }
    }
}
