package bml.panels;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import bitwig.obf.aBW; // a window's project view
import bitwig.obf.ajF; // a tab group (several panels, one shown)
import bitwig.obf.akA; // one mode's layout in a main area (its content)
import bitwig.obf.akC; // a display profile: its windows and their layouts
import bitwig.obf.aka; // a panel or tab group: its bottom-bar button flags
import bitwig.obf.akq; // a main area: one layout per mode
import bitwig.obf.akw; // a part of a window's layout
import bitwig.obf.ala; // a splitter between two parts of a layout
import bitwig.obf.dUX; // a saved value (its key)
import bitwig.obf.dUZ; // a list of saved values
import bitwig.obf.dVx; // which side of a splitter keeps its size
import bitwig.obf.doH; // the dialog windows (plug-in windows, undocked views)
import bitwig.obf.dpN; // Bitwig's UI event loop
import com.bitwig.flt.app.CHR; // the application (its windows)
import com.bitwig.flt.document_view_settings.Jkg; // a project's view settings, one per display profile
import com.bitwig.flt.document_view_settings.gJi; // a project's view settings for one display profile

/**
 * Panels.refresh: every layout policy's arrange runs again on every display profile, then Bitwig
 * rebuilds its windows, as it does when a display profile is chosen in Settings. Runs after the
 * current event; every request made before it runs makes one rebuild. Not part of the API.
 *
 * The guard: an open project's view settings hold a value only for the parts that were in the layout
 * when they were made, and Bitwig can't build every part without its value (a splitter's position is
 * read unchecked). So after the arrange steps the framework asks Bitwig which values the arranged
 * layout needs (akC.tp2(), the list Bitwig makes a project's settings from) and compares it with
 * every open project's settings. If the arrange added a part whose value a project lacks, the layout
 * is put back exactly as it was before the refresh (every splitter's parts and sizing, every mode's
 * content, every panel's button flags) and the windows aren't rebuilt: a skipped refresh changes
 * nothing, and the change applies when Bitwig next starts.
 */
final class Refresh {
    private static boolean pending; // guarded by Refresh.class
    /** The windows whose splitters were built, recorded by the view-splitter hook (weakly). */
    private static final Map<aBW, Boolean> WINDOWS = Collections.synchronizedMap(new WeakHashMap<>());

    private Refresh() {
    }

    /** A window built a splitter (PanelHooks view-splitter). */
    static void saw(aBW window) {
        if (window != null) WINDOWS.put(window, Boolean.TRUE);
    }

    static void request() {
        synchronized (Refresh.class) {
            if (pending) return; // one rebuild for every request before it runs
            pending = true;
        }
        dpN.TVZ().asyncExec(Refresh::run); // after the current event, on Bitwig's UI loop
    }

    private static void run() {
        synchronized (Refresh.class) {
            pending = false;
        }
        long start = System.nanoTime();
        CHR app = CHR.Grk(); // the application
        app.puu(); // holds the documents' updates
        try {
            doH.JhA(); // hides the open dialog windows
            try {
                if (ThemeKeys.reload()) Shapes.redrawSoon(); // the theme's interface values, read again
                List<Jkg> projects = openProjects();
                Set<String> missingBefore = missing(projects); // what was already missing: not this refresh's doing
                Snapshot before = Snapshot.take();
                int profiles = Layouts.arrangeAll();
                Set<String> missing = missing(projects);
                missing.removeAll(missingBefore);
                if (!missing.isEmpty()) {
                    before.restore();
                    Registry.LOG.log("refresh: the open project has no saved value for " + missing
                            + " (parts added since it was opened); the layout is left as it was and the windows"
                            + " aren't rebuilt: the change applies when Bitwig restarts");
                    return;
                }
                app.kTh(); // rebuilds the windows from the display profile
                Registry.LOG.log("refresh: " + profiles + " display profiles arranged, windows rebuilt in "
                        + (System.nanoTime() - start) / 1_000_000 + " ms");
            } finally {
                doH.VpW(); // shows them again
            }
        } catch (Throwable failure) {
            Registry.LOG.log("refresh failed; restart Bitwig to apply the change", failure);
        } finally {
            app.sc(); // releases the documents' updates
        }
    }

    // ---------- The values check ----------

    /** The view settings of every project an open window shows (each once). */
    private static List<Jkg> openProjects() {
        List<aBW> windows;
        synchronized (WINDOWS) {
            windows = new ArrayList<>(WINDOWS.keySet());
        }
        List<Jkg> projects = new ArrayList<>();
        for (aBW window : windows) {
            try {
                Jkg settings = window.Mph().Nnn(); // the window's project, its view settings
                if (settings != null && !containsSame(projects, settings)) projects.add(settings);
            } catch (Throwable failure) { // a closed window, for example: nothing to check there
            }
        }
        return projects;
    }

    private static boolean containsSame(List<Jkg> list, Jkg item) {
        for (Jkg j : list) if (j == item) return true;
        return false;
    }

    /**
     * Every value a project's settings lack for the layout as it is now, as "profile: key": for each
     * display profile a project has settings for, the values Bitwig would make for its layout now
     * (akC.tp2()) that the settings don't hold.
     */
    private static Set<String> missing(List<Jkg> projects) {
        Set<String> missing = new HashSet<>();
        for (Jkg project : projects) {
            try {
                for (Object o : project.Ucl()) { // its settings for each display profile it has shown
                    if (!(o instanceof gJi settings)) continue;
                    akC profile = settings.IwV();
                    if (profile == null || Layouts.of(profile) == null) continue; // not a profile the framework built
                    dUZ needed = profile.tp2(); // what Bitwig makes a project's settings from, for the layout now
                    dUZ held = settings.OzW();  // what this project's settings hold
                    for (Object item : needed.iHb()) {
                        String key = ((dUX) item).LaE();
                        if (held.cfM(key) == null) missing.add(profile.MIO() + ": " + key);
                    }
                }
            } catch (Throwable failure) {
                Registry.LOG.log("refresh: could not check an open project's view settings", failure);
            }
        }
        return missing;
    }

    // ---------- Putting the layout back ----------

    /**
     * The layout of every display profile the framework built, as it is: each splitter's two parts
     * and which side keeps its size, each mode's content, each panel's and tab group's button flags.
     * Every arrange step today moves only these.
     */
    private static final class Snapshot {
        private final Map<ala, Object[]> splits = new IdentityHashMap<>(); // first, second, sizing
        private final Map<akA, akw> modes = new IdentityHashMap<>();       // content
        private final Map<aka, boolean[]> flags = new IdentityHashMap<>(); // left group, divider before
        private final Map<ajF, List<Object>> tabs = new IdentityHashMap<>();

        static Snapshot take() {
            Snapshot s = new Snapshot();
            for (Object o : Layouts.allProfiles()) {
                akC profile = (akC) o;
                for (int i = 0; i < profile.uWE(); i++) s.walk(profile.cfM(i).TMF()); // each window's layout
            }
            return s;
        }

        private void walk(Object part) {
            if (part == null) return;
            if (part instanceof aka node && !flags.containsKey(node)) flags.put(node, new boolean[] {node.Scv(), node.jFL()});
            if (part instanceof ala split) {
                if (splits.containsKey(split)) return;
                splits.put(split, new Object[] {split.E3(), split.wGc(), split.LaE()});
                walk(split.E3());
                walk(split.wGc());
            } else if (part instanceof ajF group) {
                if (tabs.containsKey(group)) return;
                tabs.put(group, new ArrayList<>(group.lYc()));
                for (Object tab : group.lYc()) walk(tab);
            } else if (part instanceof akq main) {
                for (int c = 0; c < main.wGc(); c++) { // every mode's layout
                    akA mode = main.cfM(c);
                    if (mode == null || modes.containsKey(mode)) continue;
                    modes.put(mode, mode.TMF());
                    walk(mode.TMF());
                }
            }
        }

        /** Every recorded part back in its place: first everything moved is taken out, then put back. */
        void restore() {
            List<ala> movedSplits = new ArrayList<>();
            for (Map.Entry<ala, Object[]> e : splits.entrySet()) {
                ala split = e.getKey();
                Object[] was = e.getValue();
                if (split.E3() != was[0] || split.wGc() != was[1]) movedSplits.add(split);
            }
            List<akA> movedModes = new ArrayList<>();
            for (Map.Entry<akA, akw> e : modes.entrySet()) if (e.getKey().TMF() != e.getValue()) movedModes.add(e.getKey());
            for (ala split : movedSplits) { // a part has one parent: take everything moved out first
                split.MRY(standIn());
                split.IwV(standIn());
            }
            for (akA mode : movedModes) mode.cfM(standIn());
            for (ala split : movedSplits) {
                Object[] was = splits.get(split);
                split.MRY((akw) was[0]);
                split.IwV((akw) was[1]);
            }
            for (akA mode : movedModes) mode.cfM(modes.get(mode));
            for (Map.Entry<ala, Object[]> e : splits.entrySet()) {
                dVx sizing = (dVx) e.getValue()[2];
                if (e.getKey().LaE() != sizing) e.getKey().cfM(sizing);
            }
            for (Map.Entry<aka, boolean[]> e : flags.entrySet()) {
                aka node = e.getKey();
                if (node.Scv() != e.getValue()[0]) node.ucQ(e.getValue()[0]);
                if (node.jFL() != e.getValue()[1]) node.Grk(e.getValue()[1]);
            }
            for (Map.Entry<ajF, List<Object>> e : tabs.entrySet()) {
                if (!e.getKey().lYc().equals(e.getValue())) {
                    Registry.LOG.log("refresh: an arrange step changed the tabs of " + e.getKey().tSS() + "; they stay changed");
                }
            }
            Layouts.settleAll();
        }

        private static akw standIn() {
            return akq.cfM("panel-management-framework-stand-in");
        }
    }
}
