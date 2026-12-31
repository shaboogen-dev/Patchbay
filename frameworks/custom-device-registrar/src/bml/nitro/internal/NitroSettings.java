package bml.nitro.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.SearchList;
import bml.preferences.Section;
import bml.nitro.internal.items.PanelItems;
import bml.nitro.internal.items.StandIns;

/**
 * The framework's options. In its section on the Settings > Patchbay page: hot reload, off by default. On a page of its own,
 * Settings > Grid Views, laid out as Bitwig's Plug-ins page: the displays of Bitwig's own modules that an enabled mod offers a view
 * for, as a table with a search field (module, display, and the view it shows: Original, Bitwig's own, by default).
 */
public final class NitroSettings implements PreferenceProvider {
    @Override
    public void declare(Preferences preferences) {
        Page mods = preferences.page("mods", "Mods"); // the page every mod shares: this exact ID
        Section section = preferences.section(mods, "custom-device-registrar", "Nitro Devices",
            "Hot reload applies device and module files, and panel item classes, as you save them, with no restart");
        preferences.checkbox("hot_reload", "Hot reload (for module developers)")
                   .in(section)
                   .value(HotReload::setting, HotReload::setSetting);

        Page modules = preferences.fullPage("custom-device-registrar", "Grid Views");
        Section displays = preferences.section(modules, "module_displays", "Module displays",
            "Choose the view a module's display shows. Original is Bitwig's own display.");
        preferences.searchList("module_displays", "Module displays").in(displays)
                   .columns("Module", "Display", "View")
                   // fixed widths, in Bitwig's layout units, as on the Panels page
                   .columnWidths(180, 180, 220)
                   .rows(NitroSettings::rows)
                   .empty("No enabled mod offers a view for a module's display.");
    }

    /** One row per display a view can stand in for: those with a view chosen first, then the others, each by module and display. */
    private static List<SearchList.Row> rows() {
        List<StandIns.Target> targets = new ArrayList<>(PanelItems.replaceable());
        targets.sort(Comparator.comparing((StandIns.Target t) -> PanelItems.choice(t) == 0)
                               .thenComparing(StandIns.Target::moduleName, String.CASE_INSENSITIVE_ORDER)
                               .thenComparing(StandIns.Target::name, String.CASE_INSENSITIVE_ORDER));
        List<SearchList.Row> out = new ArrayList<>();
        for (StandIns.Target target : targets) {
            List<String> options = target.options();
            out.add(new SearchList.Pick(target.moduleName(), "", List.of(target.name()), "", options,
                () -> options.get(Math.max(0, Math.min(options.size() - 1, PanelItems.choice(target)))),
                option -> {
                    int position = options.indexOf(option);
                    if (position < 0) return;
                    PanelItems.choose(target, position);
                    Preferences.refreshSettings(); // the chosen rows come first
                },
                null, null));
        }
        return out;
    }
}
