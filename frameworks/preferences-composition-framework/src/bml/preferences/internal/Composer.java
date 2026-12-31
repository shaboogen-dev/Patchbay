package bml.preferences.internal;

import java.util.List;

import bitwig.obf.aBl; // Bitwig's Settings styles, with the divider between sections
import bitwig.obf.cHq; // the Settings window's sidebar
import bitwig.obf.cIe; // the Settings page base
import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dve; // a widget
import bml.preferences.Page;
import bml.preferences.Section;
import bml.preferences.internal.Controls.Control;

/** Puts the mods' controls into Bitwig's Settings as it builds them. Every step contains its own failures. */
final class Composer {
    private Composer() {
    }

    /**
     * A Bitwig section's body with the mods' controls below Bitwig's own, or the body unchanged
     * when the section has none (or anything fails).
     */
    static dve existing(Section section, dve body) {
        if (section == null || body == null) return body;
        try {
            Registry.load();
            List<Control> controls = Registry.controls(section);
            if (controls.isEmpty()) return body;
            dWb column = dWb.UNj(3); // a new column
            column.HL(body); // Bitwig's own controls, as they are
            if (add(column, controls, false, new LabelColumn()) == 0) return body;
            return column;
        } catch (Throwable t) {
            Registry.LOG.log("section " + section + " left unchanged", t);
            return body;
        }
    }

    /** Adds the mods' new sections for a page to the bottom of its column, each after a divider. */
    static void appendSections(dWb column, Page page) {
        try {
            Registry.load();
            for (Registry.Declared s : Registry.sections(page)) {
                dve widget = sectionWidget(s);
                if (widget == null) continue;
                column.HL(aBl.Ucl()); // the divider Bitwig puts between its sections
                column.HL(widget);
            }
        } catch (Throwable t) {
            Registry.LOG.log("new sections on page " + page + " skipped", t);
        }
    }

    /** The label of the mod page being added to the sidebar right now (on Bitwig's UI thread), or null. */
    private static String addingPage;

    /** The literal label for the sidebar row Bitwig is creating, when it is a mod page's row; else null. */
    static String addingPage() {
        return addingPage;
    }

    /** Adds the mods' pages to the Settings sidebar, below Bitwig's. */
    static void appendPages(cHq sidebar) {
        try {
            Registry.load();
            for (Registry.Declared p : Registry.pages()) {
                try {
                    dWb column = dWb.UNj(p.full() ? 7 : 3); // a full page: Bitwig's Plug-ins page's gap
                    int added = 0;
                    if (p.full()) {
                        LabelColumn labels = new LabelColumn(); // one label column across the page
                        boolean divider = false;
                        for (Registry.Declared item : Registry.items(Page.of(p.id()))) {
                            if (item.divider()) {
                                divider = added > 0;
                                continue;
                            }
                            if (divider) column.HL(aBl.Ucl()); // the divider Bitwig puts between its Settings sections
                            if (addFullSection(column, item, added > 0 && !divider, labels)) added++;
                            divider = false;
                        }
                    }
                    for (Registry.Declared s : p.full() ? List.<Registry.Declared>of() : Registry.sections(Page.of(p.id()))) {
                        dve widget = sectionWidget(s);
                        if (widget == null) continue;
                        if (added++ > 0) column.HL(aBl.Ucl());
                        column.HL(widget);
                    }
                    dve page = column;
                    long width = p.full() ? tableWidth(Page.of(p.id())) : 0;
                    if (width > 0) {
                        // as wide as its fixed-width table, so every list and field ends on the table's right edge
                        column.a_(LiveControls.Column.fixed(width));
                        dWb row = dWb.ELS();
                        row.HL(column);
                        row.JJY(); // the rest of the page stays empty
                        page = row;
                    }
                    if (added > 0) {
                        addingPage = p.label(); // its sidebar row gets this label (FrameworkHooks.sidebarRow)
                        try {
                            sidebar.cfM(p.label(), page); // add the page
                        } finally {
                            addingPage = null;
                        }
                    }
                } catch (Throwable t) {
                    Registry.LOG.log("page " + p.id() + " skipped", t);
                }
            }
        } catch (Throwable t) {
            Registry.LOG.log("mod pages skipped", t);
        }
    }

    /**
     * The width of a full page's widest table with fixed column widths (its columns, the gaps between
     * them and its end gap), in Bitwig's layout units; 0 when it has none.
     */
    private static long tableWidth(Page page) {
        long widest = 0;
        for (Registry.Declared s : Registry.sections(page))
            for (Control c : Registry.controls(Section.of(s.id())))
                if (c instanceof LiveControls.SearchListControl list && !list.widths.isEmpty()) {
                    long w = LiveControls.Table.END + LiveControls.Table.GAP * (list.widths.size() - 1);
                    for (int x : list.widths) w += x;
                    widest = Math.max(widest, w);
                }
        return widest;
    }

    /**
     * A new section: Bitwig's section heading (with the mod's literal title) beside its controls, its
     * description first. A section without a heading is its body alone.
     */
    private static dve sectionWidget(Registry.Declared section) {
        dWb contents = dWb.UNj(3);
        if (!section.description().isBlank()) contents.HL(cIe.IwV(section.description())); // Bitwig's description text
        if (add(contents, Registry.controls(Section.of(section.id())), false, new LabelColumn()) == 0) return null;
        if (section.label().isBlank()) return contents;
        return cIe.cfM(cIe.MRY(section.label()), contents); // literal heading, then the section body
    }

    /**
     * A section of a full page, as the sections of Bitwig's Plug-ins page: Bitwig's 15 px gap after
     * the section before it, the heading in Bitwig's Settings label at the page's left margin, the
     * description under it in Bitwig's description text, then the controls. A section without a
     * heading follows the one before it with the rows' own gap, as more rows of it.
     */
    private static boolean addFullSection(dWb page, Registry.Declared section, boolean after, LabelColumn labels) {
        boolean heading = !section.label().isBlank();
        dWb contents = dWb.UNj(7);
        if (heading) contents.HL(cIe.MRY(section.label()));
        if (!section.description().isBlank()) contents.HL(cIe.IwV(section.description()));
        if (add(contents, Registry.controls(Section.of(section.id())), true, labels) == 0) return false;
        if (after && heading) page.Hnt(15L);
        page.HL(contents);
        return true;
    }

    /**
     * Adds each control's widget; a control whose widget fails is logged and left out. The labelled
     * rows share one label column, so their value controls start at one x ({@link LabelColumn}):
     * the section's, or a full page's. A section with a preview ({@link GroupPreview}) gets its rows in a
     * column of their own with the preview at their right.
     */
    private static int add(dWb column, List<Control> controls, boolean fullPage, LabelColumn labels) {
        int added = 0;
        GroupPreview preview = controls.isEmpty() ? null : GroupPreview.of(controls.get(0).section);
        dWb rows = preview == null ? column : dWb.UNj(fullPage ? 7 : 3); // the rows' own gap
        boolean dividerPending = false;
        for (Control c : controls) {
            if (!c.changes()) { // a divider: shown only between two shown rows
                dividerPending = added > 0;
                continue;
            }
            try {
                if (dividerPending) rows.HL(c.dividerWidget());
            } catch (Throwable t) {
                Registry.LOG.log("a divider in " + c.section + " left out", t);
            }
            dividerPending = false;
            try {
                c.fullPage = fullPage;
                dve widget = c.widget();
                if (c.hint != null) Hints.apply(widget, c.hint);
                try {
                    labels.join(widget);
                } catch (Throwable t) {
                    Registry.LOG.log("control " + c.who() + " keeps Bitwig's label width", t);
                }
                rows.HL(widget);
                added++;
            } catch (Throwable t) {
                Registry.LOG.log("control " + c.who() + " left out", t);
            }
        }
        if (preview != null && added > 0) {
            dve beside;
            try {
                beside = preview.beside(rows, controls);
            } catch (Throwable t) {
                Registry.LOG.log("a preview is left out", t);
                beside = rows;
            }
            column.HL(beside);
        }
        return added;
    }
}
