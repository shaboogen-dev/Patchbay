package bml.preferences.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

import bitwig.obf.doR; // a widget's cached offscreen image
import bitwig.obf.dpN; // the application
import bitwig.obf.duG; // a window's root widget
import bitwig.obf.enQ; // Bitwig's widget tree helpers

/**
 * The two refreshes {@code Preferences} offers: Bitwig's own "the look changed" redraw, and showing
 * the live controls of the open Settings page again. Both run on Bitwig's GUI thread and contain
 * their own failures.
 */
public final class Refresh {
    private Refresh() {
    }

    /** A shown widget of a live control, which can build its contents again from its getters. */
    interface Live {
        void rebuild();
    }

    private static final List<WeakReference<Live>> LIVE = new ArrayList<>();
    private static int writing;
    private static boolean pending;

    /** Each build of a live control's widget registers here; widgets of closed pages are dropped by the garbage collector. */
    static synchronized void register(Live live) {
        for (Iterator<WeakReference<Live>> i = LIVE.iterator(); i.hasNext();) if (i.next().get() == null) i.remove();
        LIVE.add(new WeakReference<>(live));
    }

    /**
     * What Bitwig runs after a change on its Contrast page: every window is invalidated as a whole
     * and its widgets' cached offscreen images are dropped, so everything is painted again.
     */
    public static void bitwig() {
        try {
            for (Object window : dpN.TVZ().Ccl()) { // every open window
                try {
                    duG root = (duG) window;
                    root.jbi(); // invalidate the whole window
                    enQ.cfM(root, doR.class, (Consumer<doR>) doR::MYI); // drop each cached image
                } catch (Throwable t) {
                    Registry.LOG.log("a window was not redrawn", t);
                }
            }
        } catch (Throwable t) {
            Registry.LOG.log("redrawing Bitwig failed", t);
        }
    }

    /** Shows the live controls again; inside a setter, once the setter has returned. */
    public static void settings() {
        synchronized (Refresh.class) {
            if (writing > 0) {
                pending = true;
                return;
            }
        }
        rebuildAll();
    }

    /** A setter is about to run. */
    static synchronized void beginWrite() {
        writing++;
    }

    /** A setter has returned: a refresh it asked for runs now. */
    static void endWrite() {
        boolean run;
        synchronized (Refresh.class) {
            writing = Math.max(0, writing - 1);
            run = writing == 0 && pending;
            if (run) pending = false;
        }
        if (run) rebuildAll();
    }

    private static void rebuildAll() {
        List<Live> live = new ArrayList<>();
        synchronized (Refresh.class) {
            for (Iterator<WeakReference<Live>> i = LIVE.iterator(); i.hasNext();) {
                Live l = i.next().get();
                if (l == null) i.remove();
                else live.add(l);
            }
        }
        for (Live l : live) {
            try {
                l.rebuild();
            } catch (Throwable t) {
                Registry.LOG.log("a Settings control was not shown again", t);
            }
        }
    }
}
