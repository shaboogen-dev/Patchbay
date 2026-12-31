package bml.pluginpanels.internal;

import java.util.List;

import bitwig.obf.dAa; // a push button
import bitwig.obf.dAd; // a toggle button
import bitwig.obf.dBX; // Bitwig's dropdown
import bitwig.obf.dWb; // a vertical or horizontal group of widgets
import bitwig.obf.dve; // a widget
import bitwig.obf.kn; // a widget's natural size
import bitwig.obf.sO3; // a fixed text, as a button takes it
import bitwig.obf.w3; // Bitwig's standard sizes

/**
 * The widgets that turn a layout's pages, all on its {@link PageValue}: Bitwig's push buttons for the previous and
 * next page, its toggle buttons for one page (lit while that page shows), and its dropdown of page names. Used by the
 * shell's page buttons ({@code {"page": ...}}), the title line's chooser and the toolbar's page pieces.
 */
final class PageButtons {
    static final String PREVIOUS_ICON = "stepper_arrow_left.svg"; // Bitwig's stepper arrows
    static final String NEXT_ICON = "stepper_arrow_right.svg";

    private PageButtons() {
    }

    /**
     * Bitwig's push button that shows the page {@code by} pages on (-1: the previous, 1: the next). On the first or
     * last page it does nothing, or with {@code wrap} goes round to the last or first. With no {@code label}, an
     * icon alone: {@code icon}, else Bitwig's stepper arrow.
     */
    static dAa step(PageValue pages, int by, String label, String icon, boolean wrap) {
        dAa button = label.isEmpty() ? dAa.mtS() : dAa.nVd(new sO3(label)); // an icon button, or one with a text
        if (label.isEmpty() || !icon.isEmpty()) button.TMF(icon.isEmpty() ? (by < 0 ? PREVIOUS_ICON : NEXT_ICON) : icon);
        button.z3I(by < 0 ? "Previous page" : "Next page"); // its tooltip
        button.Hnt(() -> {
            try {
                int to = pages.page() + by, count = pages.names().size();
                pages.page(wrap && count > 0 ? Math.floorMod(to, count) : to); // out of range without wrap: no change
            } catch (Throwable t) {
                Panels.report("page-step", "turning the layout's page failed", t);
            }
        });
        return button;
    }

    /** Bitwig's toggle button for page {@code index} (from 0): lit while it shows, a click shows it. */
    static dAd page(PageValue pages, int index, String text, String icon, String tooltip) {
        dAd button = dAd.MRY(pages.tab(index)); // Bitwig's toggle button on an on/off value
        if (!text.isEmpty()) button.IwV(text);
        if (!icon.isEmpty()) button.TMF(icon);
        if (!tooltip.isEmpty()) button.z3I(tooltip);
        return button;
    }

    /** A row of page toggle buttons, one per page: the page's name, or its number when {@code numbers}. */
    static dWb tabs(PageValue pages, List<String> names, boolean numbers, boolean vertical, long gap) {
        dWb tabs = vertical ? dWb.qFI() : dWb.ELS();
        tabs.TMF((int) gap);
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i).isEmpty() ? String.valueOf(i + 1) : names.get(i);
            dAd tab = page(pages, i, numbers ? String.valueOf(i + 1) : name, "", numbers ? name : "");
            tab.MRY(w3.MRY); // Bitwig's row height
            tabs.HL(tab);
        }
        return tabs;
    }

    /** Bitwig's dropdown of the page names: the shown page's, picking one shows it. */
    static dBX menu(PageValue pages) {
        PageValue.Name[] names = pages.namesForDropdown();
        dBX menu = dBX.cfM(pages.dropdown(names), names); // Bitwig's dropdown
        menu.MRY(kn.cfM());
        return menu;
    }

    /** One toolbar page piece ({@code previous}, {@code next}, {@code tabs}, {@code menu}). */
    static dve piece(PageValue pages, List<String> names, String piece, boolean vertical, long gap, boolean wrap) {
        return switch (piece) {
            case "previous" -> step(pages, -1, "", "", wrap);
            case "next" -> step(pages, 1, "", "", wrap);
            case "tabs" -> tabs(pages, names, vertical, vertical, gap);
            default -> menu(pages);
        };
    }
}
