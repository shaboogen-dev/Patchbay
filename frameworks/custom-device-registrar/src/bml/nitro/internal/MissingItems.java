package bml.nitro.internal;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import bml.notifications.Notifications;
import bml.notifications.Severity;
import com.bitwig.flt.document.core.iface.NN; // a named document object (ay_(): its name)
import com.bitwig.flt.document.core.master.device.hgq; // a device, modulator or Grid module in a project

/**
 * A project item whose Nitro file is missing: a device, modulator or Grid module whose UUID nothing registered. Bitwig
 * loads it without contents and keeps the record the project saved, which it saves again unchanged. What a user can do
 * with such an item is in {@link NitroRegistration} ("What a user can do").
 *
 * <p>An item can also be left with neither contents nor record. Bitwig's licence check reads every item's type and, for such an
 * item, dereferences null on the GUI thread, and Bitwig closes. The check's hooks ask here instead: the item's type
 * comes back as {@link #NO_ROW}, a UUID with no entitlement row, so the check marks the item locked, as it does a
 * device the user has no licence for. Nothing else changes: the item stays in the project as it was saved.
 *
 * <p>Each item is reported once per session: logged, and one notification for the items found together.
 */
final class MissingItems {
    /** A type UUID that no catalogue has a row for, so the licence check answers "not entitled". */
    static final UUID NO_ROW = UUID.fromString("6e17a0de-0000-4000-8000-6d697373696e");
    /** How long after one missing item others count as found together, for one notification. */
    private static final long TOGETHER_MS = 3000;

    private static final java.util.regex.Pattern NO_NAME = java.util.regex.Pattern.compile("Missing( \\d+)?");

    private static final Map<Object, Boolean> SEEN = Collections.synchronizedMap(new WeakHashMap<>());
    private static long lastPost;

    private MissingItems() {
    }

    /** The item's type could not be read: note it, and answer with the type no catalogue has. */
    static UUID locked(String kind, Object item, Throwable cause) {
        try {
            if (SEEN.put(item, Boolean.TRUE) == null)
                found(kind, nameOf(item), cause.getClass().getSimpleName() + " reading its type");
        } catch (Throwable ignored) {
        }
        return NO_ROW;
    }

    /** Bitwig has read an item's saved record: report the item when that gave it no contents. Never throws. */
    static void loaded(String kind, Object item) {
        try {
            if (isMissing(item) && SEEN.put(item, Boolean.TRUE) == null)
                found(kind, nameOf(item), "no contents after loading; Bitwig's log has the reason");
        } catch (Throwable ignored) {
        }
    }

    /** Whether this is a device, modulator or Grid module without contents. */
    static boolean isMissing(Object item) {
        return item instanceof hgq h && h.jHi() == null; // jHi(): the contents
    }

    private static void found(String kind, String name, String detail) {
        String label = name == null ? kind : kind + " \"" + name + "\"";
        RegistrarConfig.MOD.log("missing Nitro " + label + ": its file couldn't be loaded (" + detail + ")");
        synchronized (MissingItems.class) {
            long now = System.currentTimeMillis();
            if (now - lastPost < TOGETHER_MS) return; // found with one already notified
            lastPost = now;
        }
        try {
            Notifications.post(Severity.WARNING, "Missing Nitro content", message(label));
        } catch (Throwable t) {
            RegistrarConfig.report("missing item notification", t);
        }
    }

    static String message(String first) {
        return "This project uses Nitro content whose file is missing (first: a " + first + "). What was saved with it"
            + " is kept: put the file back in a Device Folder and reopen the project, or delete the item and save.";
    }

    /** The item's name, or null; Bitwig answers "ERROR" for an item it couldn't load, which names nothing. */
    static String nameOf(Object item) {
        try {
            String name = item instanceof hgq h ? h.vpw() : item instanceof NN named ? named.ay_() : null; // vpw(): as saved
            // A modulator without contents that the user didn't rename answers "Missing" ("Missing 2" beside another):
            // bB() is the name in the record the project saved.
            if (item instanceof hgq h && name != null && NO_NAME.matcher(name).matches()) name = h.bB();
            if (name != null && NO_NAME.matcher(name).matches()) return null;
            return name == null || name.isBlank() || name.equals("ERROR") ? null : name;
        } catch (Throwable t) {
            return null;
        }
    }
}
