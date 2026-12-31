package bml.nitro.internal;

import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import bitwig.obf.RlL; // a panel item
import bitwig.obf.dtS; // Bitwig's plain pane: an empty widget (gfw() makes one)
import bitwig.obf.dve; // a widget
import com.bitwig.flt.document.core.iface.NN; // a named document object (ay_(): its name)
import com.bitwig.flt.document.core.master.device.rSf; // a module in a Grid patch (Pgx().Hnt(): its type's UUID)
import com.bitwig.ramona.core.oDc; // a document object (K_(): its parent)

/**
 * The panel-item hook's guard against a panel item Bitwig's own builder can't build. The builder throws on a broken file,
 * such as a group in a box with no layout. The loader's answer to a hook that throws is to make Bitwig's original call
 * again, which throws the same way, this time on Bitwig's GUI thread, and Bitwig closes. So the hook never throws: the
 * item is skipped (an empty pane in its place, so the rest of the panel builds) and the failure logged once per file.
 */
final class PanelGuard {
    private static final Set<String> LOGGED = Collections.synchronizedSet(new HashSet<>());

    private PanelGuard() {
    }

    /** The empty pane that stands in for an item that failed, after logging the failure once for its file. */
    static dve skipped(RlL item, Throwable t) {
        String file = fileOf(item);
        if (LOGGED.add(file)) {
            try {
                RegistrarConfig.MOD.log("panel item skipped in " + file + ": Bitwig couldn't build it, so it shows empty"
                    + " (the file is probably broken, e.g. a group or box child with no layout; further items of this file"
                    + " not logged)", t);
            } catch (Throwable ignored) {
            }
        }
        return dtS.gfw(); // gfw(): a plain pane, as Bitwig makes for an empty item
    }

    /** The file the item's panel came from, as well as it can be told: a Grid module's file, else the owner's name. */
    static String fileOf(RlL item) {
        String named = null;
        try {
            Object o = item.iCS(); // iCS(): the item's panel
            for (int level = 0; o instanceof oDc d && level < 12; level++, o = d.K_()) { // K_(): the parent
                if (o instanceof rSf module) {
                    UUID type = module.Pgx().Hnt(); // Pgx(): its type; Hnt(): the UUID
                    File file = NitroRegistration.scannedFiles.get(type);
                    return file != null ? file.getName() : "module " + type;
                }
                if (named == null && o instanceof NN n) {
                    String name = n.ay_(); // ay_(): its name
                    if (name != null && !name.isBlank()) named = name;
                }
            }
        } catch (Throwable ignored) {
        }
        return named != null ? "'" + named + "'" : "a panel";
    }
}
