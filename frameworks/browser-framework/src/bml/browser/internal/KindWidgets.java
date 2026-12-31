package bml.browser.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import bitwig.obf.Jp; // a browser session
import bitwig.obf.dve; // a widget
import bitwig.obf.qD; // a file kind

/** Widgets shown only while their browser shows one file kind ({@link bml.browser.SearchField#onlyFor}). On the UI thread. */
final class KindWidgets {
    private record Shown(qD kind, WeakReference<dve> widget) { }

    private static final Map<Jp, List<Shown>> ALL = new WeakHashMap<>();

    private KindWidgets() { }

    static void add(Jp session, String fileKind, dve widget) {
        qD kind = fileKind == null ? null : qD.cfM(fileKind);   // by its ID
        if (kind == null) State.LOG.log(fileKind + " isn't one of Bitwig's file kinds; the widget for it stays hidden");
        Shown s = new Shown(kind, new WeakReference<>(widget));
        ALL.computeIfAbsent(session, k -> new ArrayList<>()).add(s);
        widget.t_(shows(session, kind));   // t_: visible or not
    }

    /** The session's source or filters changed. */
    static void changed(Jp session) {
        List<Shown> widgets = ALL.get(session);
        if (widgets == null) return;
        widgets.removeIf(s -> s.widget.get() == null);
        for (Shown s : widgets) if (s.widget.get() instanceof dve w) w.t_(shows(session, s.kind));
    }

    /** Whether the session shows this kind and no other. */
    static boolean shows(Jp session, qD kind) {
        Set<?> kinds = session.LEd();   // the kinds it shows: its own, its filter's and its source's
        return kind != null && kinds.size() == 1 && kinds.contains(kind);
    }
}
