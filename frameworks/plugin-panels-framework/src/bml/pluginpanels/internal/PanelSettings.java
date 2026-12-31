package bml.pluginpanels.internal;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import bml.browser.BitwigLibrary;
import bml.browser.IndexHit;
import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.SearchList;
import bml.preferences.Section;

/**
 * The Shells page of Bitwig's Settings: the shell folders, and every plug-in Bitwig's plug-in scan
 * found (from Bitwig's library, as its browser lists them), as a table across the page with a search
 * field: name, vendor and format, then its shell. Each plug-in's shell is a dropdown: None (Bitwig's
 * own), the shells that match it (best match first), and Choose file… for any shell file. Until the user chooses, a plug-in uses its best match. Plug-ins with a shell or a
 * choice come first, then the others, each by name.
 */
public final class PanelSettings implements PreferenceProvider {
    static final String NONE_LABEL = "None (original)";
    static final String FILE_LABEL = "Choose file…";

    @Override
    public void declare(Preferences preferences) {
        // laid out as Bitwig's Plug-ins page: the page holds only the shells, so it takes the window's width
        Page page = preferences.fullPage(Components.MOD_ID, "Shells");
        Section folderSection = preferences.section(page, "panel_folders", "Shell folders");
        Section plugins = preferences.section(page, "plugins", "Plug-ins",
                "Choose a shell for each plug-in. Best matches are applied until you choose.");
        preferences.folders("panel_folders", "Shell folders").in(folderSection)
                .value(Components::folders, folders -> {
                    Components.setFolders(folders);
                    panelsChanged(); // the plug-ins' dropdowns list the folders' shells
                });
        preferences.searchList("plugins", "Plug-ins").in(plugins)
                .columns("Plug-in", "Vendor", "Format", "Shell")
                // fixed widths, in Bitwig's layout units: "Airwindows Consolidated", "TAL-Togu Audio Line",
                // "VST3" and "None (original)" or a typical shell name fit in full
                .columnWidths(180, 120, 40, 180)
                .rows(PanelSettings::rows)
                .empty("Listing plug-ins…");
    }

    /**
     * The shells changed (a choice, the folders, a saved shell): this page lists them again, and every open
     * plug-in device whose shell is now another shows it at once ({@link Panels#refreshOpen()}).
     */
    static void panelsChanged() {
        Preferences.refreshSettings();
        bitwig.obf.dpN.TVZ().asyncExec(Panels::refreshOpen); // Bitwig's UI thread, after this change
    }

    // ---- The plug-ins, from Bitwig's library ----

    private static volatile List<Layouts.Target> plugins = List.of();
    private static volatile boolean listing;
    private static volatile long listed;

    /** Asks Bitwig's library for its plug-ins again when the list is older than a few seconds; the page is shown again when they arrive. */
    private static void refreshPlugins() {
        if (listing || System.currentTimeMillis() - listed < 5_000) return;
        listing = true;
        try {
            BitwigLibrary.list(Set.of("plugins"), 20_000, null, hits -> {
                List<Layouts.Target> out = new ArrayList<>();
                Set<String> seen = new HashSet<>();
                for (IndexHit h : hits) {
                    if (h.pluginId() == null || h.pluginId().isBlank() || h.format().isBlank()) continue;
                    Layouts.Target t = new Layouts.Target(h.name(), h.vendor(), h.format(), h.pluginId());
                    if (seen.add(t.format() + ":" + t.id().toLowerCase(java.util.Locale.ROOT))) out.add(t);
                }
                plugins = List.copyOf(out);
                listed = System.currentTimeMillis();
                listing = false;
                Preferences.refreshSettings();
            });
        } catch (Throwable t) {
            listing = false;
            Panels.report("plugin-list", "the Shells page can't list Bitwig's plug-ins", t);
        }
    }

    private static List<SearchList.Row> rows() {
        refreshPlugins();
        List<SearchList.Row> first = new ArrayList<>(), rest = new ArrayList<>();
        List<Layouts.Target> sorted = new ArrayList<>(plugins);
        sorted.sort(Comparator.comparing(Layouts.Target::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Layouts.Target::format));
        for (Layouts.Target plugin : sorted) {
            try {
                List<Layouts.Candidate> matches = Layouts.candidates(plugin, false);
                String choice = Components.choice(plugin);
                SearchList.Row row = row(plugin, matches, choice);
                (matches.isEmpty() && choice == null ? rest : first).add(row);
            } catch (Throwable t) {
                Panels.report("plugin-row:" + plugin.name(), "the Shells page left out " + plugin.name(), t);
            }
        }
        first.addAll(rest);
        return first;
    }

    /** A plug-in's row: its dropdown of None, its matching shells and the chosen file, then Choose file…. */
    private static SearchList.Row row(Layouts.Target plugin, List<Layouts.Candidate> matches, String choice) {
        Map<String, Path> files = new LinkedHashMap<>(); // option -> shell file, in order
        for (Layouts.Candidate c : matches) {
            if (files.containsValue(c.file())) continue;
            String label = c.panel();
            if (files.containsKey(label)) label = label + " (" + c.file().getFileName() + ")";
            files.put(label, c.file());
        }
        Layouts.Used used = Layouts.used(plugin, false);
        if (used.candidate() != null && !files.containsValue(used.candidate().file())) {
            String label = used.candidate().panel() + " (" + used.candidate().file().getFileName() + ")";
            files.put(label, used.candidate().file());
        }
        List<String> options = new ArrayList<>();
        options.add(NONE_LABEL);
        options.addAll(files.keySet());
        String shown = NONE_LABEL;
        if (used.candidate() != null)
            for (var e : files.entrySet()) if (e.getValue().equals(used.candidate().file())) shown = e.getKey();
        // a chosen file that can't be used: the dropdown says so on what it falls back to (the
        // reason is the row's search detail, and the log)
        if (!used.note().isBlank()) {
            String marked = shown + " (chosen shell unavailable)";
            options.set(options.indexOf(shown), marked);
            shown = marked;
        }
        final String current = shown;
        return new SearchList.Pick(plugin.name(), used.note(), Arrays.asList(plugin.vendor(), plugin.format()), "",
                options, () -> current, option -> {
            if (option.equals(current)) return; // what it shows already
            if (NONE_LABEL.equals(option)) Components.setChoice(plugin, Components.NONE);
            else if (files.containsKey(option)) Components.setChoice(plugin, files.get(option).toString());
            panelsChanged();
        }, FILE_LABEL, file -> {
            Components.setChoice(plugin, file.toString());
            panelsChanged();
        });
    }
}
