package bml.preferences.internal;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import bitwig.obf.AQw; // a boolean value
import bitwig.obf.OpO; // Bitwig's standard icon button size
import bitwig.obf.aBl; // Bitwig's Settings styles, with the divider between sections
import bitwig.obf.cIe; // the Settings page base, with the row helper
import bitwig.obf.dAa; // a button
import bitwig.obf.dBX; // a dropdown
import bitwig.obf.dWY; // a row of widgets
import bitwig.obf.Sxr; // a fixed width
import bitwig.obf.dWa; // a widget's share of a row's spare width
import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dnF; // a frame around a widget
import bitwig.obf.dpN; // the application
import bitwig.obf.dut; // a text, in one of Bitwig's text styles
import bitwig.obf.duY; // a text label
import bitwig.obf.duw; // a text label's style
import bitwig.obf.dve; // a widget
import bitwig.obf.dzv; // a checkbox
import bitwig.obf.ecE; // a search field's filter factory
import bitwig.obf.ecz; // Bitwig's search field
import bitwig.obf.ejl; // what a search field filters
import bitwig.obf.ejt; // a colour
import bitwig.obf.pCi; // a search field's filter
import bitwig.obf.ruA; // a widget's content sizes
import bitwig.obf.svm; // a widget's size policy
import bitwig.obf.w3; // Bitwig's Settings widget styles
import bml.preferences.Button;
import bml.preferences.FolderList;
import bml.preferences.SearchList;
import bml.preferences.Section;
import bml.preferences.TextChoice;
import bml.preferences.internal.Controls.Control;
import bml.preferences.internal.Controls.ModValue;
import com.bitwig.base.geom.IBe; // an axis
import com.bitwig.windowing_system.RKg; // a file dialog's mode
import com.bitwig.windowing_system.WzZ; // a file dialog
import com.bitwig.windowing_system.z2y; // a file dialog's close listener

/**
 * The controls whose contents the mod supplies each time they are shown: a dropdown with live
 * options, a folder list, a button and a list with a search field. Each shown widget registers with {@link Refresh}, and the
 * value objects its Bitwig widgets hold keep that registration alive while the widget is.
 */
final class LiveControls {
    private LiveControls() {
    }

    /**
     * Bitwig's wide labelled row, as on its Locations page: the label in the label column, the
     * content across the whole value column (not the half of the row that a value control gets).
     */
    static dve wide(String label, dve content) {
        return cIe.cfM(cIe.MRY(label), content); // Bitwig's Settings label, then its row helper
    }

    /** A list in Bitwig's list frame and colours, as on its Locations page. */
    static dve listFrame(dve list) {
        dnF frame = dnF.cfM(list, 4, 0, 3, 1);
        frame.UNj(frame.PEn().Ai()); // the list's background
        frame.cfM(frame.q2u().Lcd().IwV()); // the list's frame
        return frame;
    }

    /** A one-line text, shortened only when the row is too narrow, as Bitwig's location paths. */
    static duY plain(String text) {
        duY t = duY.iCS(text);
        t.MRY(duw.FzB);
        return t;
    }

    /** Bitwig's remove icon at a row's end, as on its Locations page's rows. */
    private static dAa removeButton(Runnable remove) {
        dAa button = dAa.mtS();
        button.TMF("close.svg"); // Bitwig's remove icon, as on its location rows
        button.cfM(button.jl_().ZCF().cfM("Icon button")); // its icon button style
        button.a_(OpO.cfM());
        button.Hnt(remove::run);
        return button;
    }

    /** Bitwig's "Add Folder" button under a list, as on its Locations page. The chosen folder goes to {@code add}. */
    private static dAa addButton(Control c, Consumer<Path> add) {
        dAa button = dAa.hbP("Add Folder");
        button.TMF("add_device.svg"); // Bitwig's add icon, as on its Locations page
        button.MRY(w3.MRY); // Bitwig's Settings control height
        button.Hnt(() -> chooseFolder(c, button, add)); // the button keeps the list's registration alive, through add
        return button;
    }

    /** Bitwig's own folder chooser, titled with the control's label; the chosen folder goes to {@code add}. */
    private static void chooseFolder(Control c, dve anchor, Consumer<Path> add) {
        try {
            WzZ dialog = anchor.ACD(); // a file dialog for the anchor's window
            dialog.cfM(c.label); // its title
            dialog.cfM(RKg.Hnt); // choose a folder
            dialog.cfM((z2y) d -> {
                try {
                    if (d.fJR()) return; // cancelled (Bitwig answers true for a cancelled dialog, as its Locations page reads it)
                    File chosen = d.hUR();
                    if (chosen != null) add.accept(chosen.toPath().toAbsolutePath().normalize());
                } catch (Throwable t) {
                    Registry.LOG.log("adding a folder to " + c.who() + " failed", t);
                }
            });
            dialog.TtY(); // show it
        } catch (Throwable t) {
            Registry.LOG.log("the folder chooser for " + c.who() + " failed", t);
        }
    }

    /** Swaps a row's last widget (its value control) for a new one; the label stays. */
    private static dve swapLast(dWb row, dve current, dve next) {
        row.MJ(current); // remove the old widget
        row.HL(next); // add the new one where it was (last)
        return next;
    }

    // ---- A dropdown with live options ----

    static final class TextChoiceControl extends Control implements TextChoice {
        final Supplier<List<String>> options;
        Supplier<String> get;
        Consumer<String> set;

        TextChoiceControl(String modId, String id, String label, int order, Supplier<List<String>> options) {
            super(modId, id, label, order);
            if (options == null) throw new IllegalArgumentException(id + " has no options");
            this.options = options;
        }

        @Override
        public TextChoice in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public TextChoice value(Supplier<String> get, Consumer<String> set) {
            this.get = get;
            this.set = set;
            return this;
        }

        @Override
        public TextChoice needsRestart() {
            this.needsRestart = true;
            return this;
        }

        @Override
        public TextChoice enabled(BooleanSupplier enabled) {
            this.enabled = enabled;
            return this;
        }

        @Override
        public TextChoice hint(String text) {
            this.hint = text == null || text.isBlank() ? null : text.trim();
            return this;
        }

        @Override
        String incomplete() {
            return get == null || set == null ? "no value" : super.incomplete();
        }

        String read() {
            try {
                return get.get();
            } catch (Throwable t) {
                Registry.LOG.log("reading " + who() + " failed", t);
                return null;
            }
        }

        /** The options now: blank and repeated ones left out. */
        List<String> offered() {
            List<String> out = new ArrayList<>();
            try {
                List<String> list = options.get();
                if (list != null) for (String o : list) if (o != null && !o.isBlank() && !out.contains(o)) out.add(o);
            } catch (Throwable t) {
                Registry.LOG.log("reading the options of " + who() + " failed", t);
            }
            return out;
        }

        @Override
        dve widget() {
            Shown shown = new Shown(this);
            dve row = row(shown.dropdown());
            if (row instanceof dWb box) {
                shown.row = box;
                Refresh.register(shown);
            }
            return row;
        }

        /** One shown dropdown: rebuilt with the options of the moment. */
        static final class Shown implements Refresh.Live {
            final TextChoiceControl c;
            dWb row;
            dve current;

            Shown(TextChoiceControl c) {
                this.c = c;
            }

            dve dropdown() {
                List<String> options = c.offered();
                String value = c.read();
                List<String> labels = new ArrayList<>(options);
                String missing = null;
                if (value != null && !value.isBlank() && !options.contains(value)) {
                    missing = value + " (missing)";
                    labels.add(0, missing);
                }
                if (labels.isEmpty()) labels.add(" "); // a dropdown needs an option
                TextValue v = new TextValue(this, options, missing, labels.get(0));
                dBX list = dBX.cfM(v, labels.toArray()); // Bitwig shows a String option as it is
                list.MRY(w3.MRY); // the height of Bitwig's own Settings dropdowns
                if (!c.enabled()) list.nOs().setBoolValue(false); // greyed out, as Bitwig's own disabled rows
                current = list;
                return list;
            }

            @Override
            public void rebuild() {
                if (row != null && current != null) current = swapLast(row, current, dropdown());
            }
        }
    }

    /** The dropdown's value: the selected option's text as shown. */
    static final class TextValue extends ModValue {
        final TextChoiceControl.Shown shown;
        final List<String> options;
        final String missing, fallback;

        TextValue(TextChoiceControl.Shown shown, List<String> options, String missing, String fallback) {
            super(shown.c);
            this.shown = shown; // keeps the shown dropdown registered while Bitwig holds this value
            this.options = options;
            this.missing = missing;
            this.fallback = fallback;
        }

        @Override
        public Object getValue() {
            String v = shown.c.read();
            if (v != null && options.contains(v)) return v;
            return missing != null ? missing : fallback;
        }

        @Override
        public void setValue(Object next) {
            if (!(next instanceof String s) || !options.contains(s) || s.equals(shown.c.read())) return;
            write(() -> shown.c.set.accept(s));
        }
    }

    // ---- A folder list ----

    static final class FolderListControl extends Control implements FolderList {
        Supplier<List<Path>> get;
        Consumer<List<Path>> set;

        FolderListControl(String modId, String id, String label, int order) {
            super(modId, id, label, order);
        }

        @Override
        public FolderList in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public FolderList value(Supplier<List<Path>> get, Consumer<List<Path>> set) {
            this.get = get;
            this.set = set;
            return this;
        }

        @Override
        String incomplete() {
            return get == null || set == null ? "no value" : super.incomplete();
        }

        List<Path> read() {
            List<Path> out = new ArrayList<>();
            try {
                List<Path> list = get.get();
                if (list != null) for (Path p : list) if (p != null && !out.contains(p)) out.add(p);
            } catch (Throwable t) {
                Registry.LOG.log("reading " + who() + " failed", t);
            }
            return out;
        }

        void write(List<Path> next) {
            Refresh.beginWrite();
            try {
                set.accept(List.copyOf(next));
            } catch (Throwable t) {
                Registry.LOG.log("writing " + who() + " failed", t);
            } finally {
                Refresh.endWrite();
            }
        }

        @Override
        dve widget() {
            Shown shown = new Shown(this);
            dWb rows = dWb.qFI(); // a column, one row per folder
            shown.rows = rows;
            shown.fill();
            // Built as Bitwig's Locations lists: the framed list, the add button under it at its
            // width, the two across the value column, the label in the label column.
            dWY line = dWY.MYI();
            line.HL(listFrame(rows));
            line.HL(addButton(this, shown::add));
            dWb column = dWb.qFI();
            if (!fullPage) column.Hnt(2L); // Bitwig's gap above the list
            column.HL(line);
            Refresh.register(shown);
            if (!fullPage) return wide(label, column);
            dWb page = dWb.qFI(); // across the page under its section's heading; one widget, so the label column leaves it
            page.HL(column);
            return page;
        }

        /** One shown folder list. */
        static final class Shown implements Refresh.Live {
            final FolderListControl c;
            dWb rows;
            final List<dve> shownRows = new ArrayList<>();

            Shown(FolderListControl c) {
                this.c = c;
            }

            void fill() {
                for (dve r : shownRows) rows.MJ(r);
                shownRows.clear();
                List<Path> folders = c.read();
                if (folders.isEmpty()) {
                    dWb line = dWb.ELS();
                    line.HL(plain("No folders"));
                    line.JJY();
                    dWb wrap = dWb.qFI();
                    wrap.HL(line);
                    shownRows.add(wrap);
                }
                for (Path folder : folders) shownRows.add(folderRow(folder));
                for (dve r : shownRows) rows.HL(r);
            }

            /**
             * A folder's row, built as Bitwig's location rows: the path across the row, then
             * Bitwig's remove icon at its end. Bitwig's rows also have its automatic-rescan toggle,
             * for its library's background scan; a mod's folders have no such scan (Settings
             * builds its pages again each time it opens, and a mod reads its folders then), so
             * the toggle is left out.
             */
            private dve folderRow(Path folder) {
                dWb line = dWb.ELS();
                line.HL(plain(folder.toString()));
                line.JJY(); // the path takes the row's width
                line.HL(removeButton(() -> remove(folder)));
                line.Hnt(3L); // Bitwig's gap after the icon
                dWb wrap = dWb.qFI();
                wrap.HL(line);
                return wrap;
            }

            private void remove(Path folder) {
                List<Path> next = c.read();
                if (!next.remove(folder)) return;
                c.write(next);
                fill();
            }

            /** A chosen folder goes at the end of the list. */
            void add(Path folder) {
                List<Path> next = c.read();
                if (next.contains(folder)) return;
                next.add(folder);
                c.write(next);
                fill();
            }

            @Override
            public void rebuild() {
                fill();
            }
        }
    }

    // ---- A button ----

    static final class ButtonControl extends Control implements Button {
        final Runnable action;
        String rowLabel = "";

        ButtonControl(String modId, String id, String text, int order, Runnable action) {
            super(modId, id, text, order);
            if (action == null) throw new IllegalArgumentException(id + " has no action");
            this.action = action;
        }

        @Override
        public Button in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public Button label(String label) {
            this.rowLabel = label == null ? "" : label;
            return this;
        }

        @Override
        public Button enabled(BooleanSupplier enabled) {
            this.enabled = enabled;
            return this;
        }

        /**
         * Built as Bitwig's "Connect to JACK" button on its Audio page: its text button, with the
         * enabled state on the widget's own property; at Bitwig's Settings control height, in the
         * value column of Bitwig's labelled row (an empty label when none is declared, so it lines
         * up under the value controls above it).
         */
        @Override
        dve widget() {
            Shown shown = new Shown(this);
            dAa button = dAa.hbP(label); // Bitwig's text button
            button.MRY(w3.MRY); // Bitwig's Settings control height
            button.Hnt(shown::press); // the action keeps the registration alive
            shown.button = button;
            shown.rebuild();
            Refresh.register(shown);
            return cIe.IwV(rowLabel, button); // Bitwig's row helper, with a literal label
        }

        /** One shown button. */
        static final class Shown implements Refresh.Live {
            final ButtonControl c;
            dAa button;

            Shown(ButtonControl c) {
                this.c = c;
            }

            void press() {
                if (!c.enabled()) return;
                Refresh.beginWrite();
                try {
                    c.action.run();
                } catch (Throwable t) {
                    Registry.LOG.log("the action of " + c.who() + " failed", t);
                } finally {
                    Refresh.endWrite(); // a Settings refresh the action asked for runs now
                }
            }

            /** Sets the button's enabled state, as Bitwig's. */
            @Override
            public void rebuild() {
                boolean on = c.enabled();
                try {
                    if (button.jn_() != on) button.nOs().setBoolValue(on); // the widget's enabled property
                } catch (Throwable t) {
                    Registry.LOG.log("the enabled state of " + c.who() + " was not shown", t);
                }
            }
        }
    }

    // ---- A list with a search field ----

    static final class SearchListControl extends Control implements SearchList {
        Supplier<List<Row>> rows;
        String empty = "";
        boolean fullWidth;
        List<String> headings = List.of();
        List<Integer> widths = List.of();
        /** The dropdowns' width without columns; 0: Bitwig's half-and-half row. */
        int dropdownWidth;
        boolean noLabel, detailColumn, shortenStart;
        Consumer<Path> addFolder;

        SearchListControl(String modId, String id, String label, int order) {
            super(modId, id, label, order);
        }

        @Override
        public SearchList in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public SearchList rows(Supplier<List<Row>> rows) {
            this.rows = rows;
            return this;
        }

        @Override
        public SearchList empty(String text) {
            this.empty = text == null ? "" : text;
            return this;
        }

        @Override
        public SearchList fullWidth() {
            this.fullWidth = true;
            return this;
        }

        @Override
        public SearchList columns(String... headings) {
            List<String> out = new ArrayList<>();
            if (headings != null) for (String h : headings) out.add(h == null ? "" : h);
            if (out.size() == 1) throw new IllegalArgumentException(id + ": columns need a heading for the labels and one for the dropdowns");
            this.headings = List.copyOf(out);
            return this;
        }

        @Override
        public SearchList columnWidths(int... widths) {
            List<Integer> out = new ArrayList<>();
            if (widths != null) for (int w : widths) {
                if (w <= 0) throw new IllegalArgumentException(id + ": a column width must be more than 0");
                out.add(w);
            }
            this.widths = List.copyOf(out);
            return this;
        }

        @Override
        public SearchList dropdownWidth(int width) {
            if (width <= 0) throw new IllegalArgumentException(id + ": the dropdown width must be more than 0");
            this.dropdownWidth = width;
            return this;
        }

        @Override
        public SearchList noLabel() {
            this.noLabel = true;
            return this;
        }

        @Override
        public SearchList detailColumn() {
            this.detailColumn = true;
            return this;
        }

        @Override
        public SearchList shortenStart() {
            this.shortenStart = true;
            return this;
        }

        @Override
        public SearchList addFolder(Consumer<Path> add) {
            this.addFolder = add;
            return this;
        }

        @Override
        String incomplete() {
            if (dropdownWidth > 0 && !headings.isEmpty()) return "dropdownWidth is for a list without columns";
            if (detailColumn && !headings.isEmpty()) return "detailColumn is for a list without columns";
            if (!widths.isEmpty() && widths.size() != headings.size()) return "columnWidths needs one width per heading";
            return rows == null ? "no rows" : super.incomplete();
        }

        List<Row> read() {
            try {
                List<Row> list = rows.get();
                return list == null ? List.of() : list;
            } catch (Throwable t) {
                Registry.LOG.log("reading the rows of " + who() + " failed", t);
                return List.of();
            }
        }

        /**
         * Built as the list on Bitwig's Plug-ins page (Per Plug-in Overrides): Bitwig's search field
         * over a framed list. By default it sits across the value column with the label in the label
         * column, as the folder lists; full width, the label is a heading above the field. A table
         * isn't framed: it sits on the page's background.
         */
        @Override
        dve widget() {
            // a column, one widget per row; a table's rows 3 px apart, as the rows of Bitwig's Settings sections
            dWb list = headings.isEmpty() ? dWb.qFI() : dWb.UNj(3);
            Shown shown = new Shown(this, list);
            ecz field = ecz.LzO(); // Bitwig's search field
            field.cfM((ecE) Match::new); // each text it filters by becomes a Match
            field.fJR(new Filtered(shown)); // what it filters: the shown list (this keeps the registration alive)
            shown.fill();
            dWb column = dWb.UNj(3); // Bitwig's gap between the field and the list
            if (!fullPage) column.Hnt(2L); // and above the field, as the folder lists
            if (fullWidth && !noLabel && !fullPage) column.HL(cIe.MRY(label)); // the label as a heading, in Bitwig's Settings label
            column.HL(field);
            // a plain list in Bitwig's list frame, as on Locations; a table on the page's own
            // background, its header over Bitwig's section divider, as Settings' own rows
            dve body = headings.isEmpty() ? listFrame(list) : list;
            if (addFolder != null) {
                dWY under = dWY.MYI(); // the button under the list at its width, as the folder lists
                under.HL(body);
                under.HL(addButton(this, shown::add));
                body = under;
            }
            column.HL(body);
            Refresh.register(shown);
            if (!fullWidth && !noLabel && !fullPage) return wide(label, column);
            dWb page = dWb.qFI(); // one widget, so the section's label column leaves it as it is
            page.HL(column);
            return page;
        }

        /** A search text, as Bitwig's search field hands it over. */
        record Match(String text) implements pCi {
            @Override
            public boolean accepts(Object o) {
                return true; // the list filters its rows itself, by the text
            }
        }

        /** The search field's target: filters the shown list by the field's text. */
        static final class Filtered implements ejl {
            final Shown shown;

            Filtered(Shown shown) {
                this.shown = shown;
            }

            @Override
            public void cfM(pCi filter) { // the field's text changed
                String text = filter instanceof Match m && m.text() != null ? m.text() : "";
                if (text.equals(shown.filter)) return;
                shown.filter = text;
                try {
                    shown.fill();
                } catch (Throwable t) {
                    Registry.LOG.log("filtering " + shown.c.who() + " failed", t);
                }
            }
        }

        static final class Shown implements Refresh.Live {
            final SearchListControl c;
            final dWb list;
            final List<dve> shownRows = new ArrayList<>();
            String filter = "";

            Shown(SearchListControl c, dWb list) {
                this.c = c;
                this.list = list;
            }

            static boolean matches(Row r, String filter) {
                if (filter.isEmpty()) return true;
                if (r.label().toLowerCase(Locale.ROOT).contains(filter) || r.detail().toLowerCase(Locale.ROOT).contains(filter)) return true;
                for (String cell : r.cells()) if (cell.toLowerCase(Locale.ROOT).contains(filter)) return true;
                return false;
            }

            /** Runs what the mod does with a removed row or a chosen folder, then shows the rows again. */
            private void change(String what, Runnable action) {
                Refresh.beginWrite();
                try {
                    action.run();
                } catch (Throwable t) {
                    Registry.LOG.log(what + " " + c.who() + " failed", t);
                } finally {
                    Refresh.endWrite();
                }
                fill();
            }

            void add(Path folder) {
                change("adding a folder to", () -> c.addFolder.accept(folder));
            }

            void fill() {
                for (dve r : shownRows) list.MJ(r);
                shownRows.clear();
                String filter = this.filter.trim().toLowerCase(Locale.ROOT);
                List<Row> rows = c.read();
                boolean notes = false;
                for (Row r : rows) if (r != null && !r.note().isBlank()) notes = true;
                Table table = c.headings.isEmpty() ? null : new Table(c.headings.size() - 2, notes, c.widths);
                // as wide as the widest detail, up to a limit that leaves the labels room beside a section's title; none, and no gap, without one
                boolean detailed = false;
                if (c.detailColumn) for (Row r : rows) if (r != null && !r.detail().isBlank() && matches(r, filter)) detailed = true;
                Column details = detailed ? new Column(0, 240, false, false) : null;
                if (table != null) {
                    shownRows.add(table.header(c.headings));
                    shownRows.add(aBl.Ucl()); // the divider Bitwig puts between its Settings sections
                }
                if (rows.isEmpty() && !c.empty.isBlank()) shownRows.add(line(plain(c.empty), null));
                for (Row r : rows) {
                    if (r == null || !matches(r, filter)) continue;
                    try {
                        shownRows.add(table != null ? table.row(rowLabel(r), r.cells(), rowValue(r), r.note()) : rowWidget(r, details));
                    } catch (Throwable t) {
                        Registry.LOG.log("row " + r.label() + " of " + c.who() + " left out", t);
                    }
                }
                for (dve r : shownRows) list.HL(r);
            }

            /** A row's label: a checkbox with its label, or the label. */
            private dve rowLabel(Row r) {
                if (r instanceof Toggle t) return dzv.cfM(t.label(), new ToggleValue(this, t));
                duY label = plain(r.label());
                if (c.shortenStart) label.MRY(duw.MRY); // Bitwig's "left": the … takes the start's place
                return label;
            }

            /** A row's dropdown, at the given height, or null for a checkbox row. */
            private dve rowValue(Row r, svm height) {
                if (!(r instanceof Pick p)) return null;
                PickValue value = new PickValue(this, p);
                dBX dropdown = dBX.cfM(value, value.labels.toArray()); // Bitwig shows a String option as it is
                dropdown.MRY(height); // its height
                value.widget = dropdown;
                if (p.hint() != null) Hints.apply(dropdown, p.hint());
                return dropdown;
            }

            private dve rowValue(Row r) {
                return rowValue(r, w3.MRY); // Bitwig's Settings control height, as the dropdowns on its Recording page
            }

            /**
             * A row on one line: the label, its detail after it in Bitwig's subtle text, and the
             * dropdown in the row's right half, as Bitwig's Settings rows. With a dropdown width, a detail
             * column or a remove button, the label takes the width the rest of the row leaves.
             */
            private dve rowWidget(Row r, Column details) {
                dve left = details == null ? withDetail(rowLabel(r), r.detail()) : rowLabel(r);
                dve value = rowValue(r, w3.MRY); // Bitwig's Settings control height
                boolean fixed = value != null && c.dropdownWidth > 0;
                if (!fixed && details == null && r.remove() == null) return line(left, value);
                List<dve> rest = new ArrayList<>();
                if (details != null) rest.add(details.cell(subtle(r.detail())));
                if (value != null) {
                    if (fixed) value.a_(new Sxr(c.dropdownWidth));
                    rest.add(value);
                }
                if (r.remove() != null) rest.add(removeButton(() -> change("removing " + r.label() + " from", r.remove())));
                return spread(left, rest, r.remove() != null);
            }

            @Override
            public void rebuild() {
                fill();
            }
        }

        /** The label, then its detail on the same line in Bitwig's subtle text. */
        static dve withDetail(dve label, String detail) {
            if (detail == null || detail.isBlank()) return label;
            dWb pair = dWb.IwV(6); // a row, Bitwig's gap between a label and its description
            pair.HL(label);
            pair.HL(subtle(detail));
            return pair;
        }

        /** A list row whose left part takes the width the rest leaves, shortened when it doesn't fit. */
        static dve spread(dve left, List<dve> rest, boolean icon) {
            dWb row = dWb.IwV(3); // a row, the gap of Bitwig's labelled rows
            row.UNj(0.5F); // centred in its height
            left.lYc(0F);
            dnF frame = dnF.cfM(left, 0, 0, 0, 0);
            frame.Nnn(true);
            frame.a_(new Column(40, 0, true, false)); // all the width that is left
            dWa.cfM(frame, 1f);
            row.HL(frame);
            for (dve w : rest) row.HL(w);
            if (icon) row.Hnt(3L); // Bitwig's gap after a row's icon
            dWb wrap = dWb.qFI();
            wrap.HL(row);
            return wrap;
        }

        /** A list row: the left part, and the value control in the right half as Bitwig's Settings rows (or nothing). */
        static dve line(dve left, dve value) {
            dve inner;
            if (value != null) {
                inner = cIe.MRY(left, value); // Bitwig's half-and-half labelled row
            } else {
                dWb row = dWb.ELS();
                row.HL(left);
                row.JJY();
                inner = row;
            }
            dWb wrap = dWb.qFI();
            wrap.HL(inner);
            return wrap;
        }
    }

    /** A one-line text in Bitwig's subtle text colour (its theme's Subtle Light Text), shortened only at the row's limit. */
    static duY subtle(String text) {
        duY t = plain(text);
        t.Hnt((ejt) t.PEn().Dah()); // its text colour
        return t;
    }

    /**
     * The columns of one shown table. Every cell of a column, its heading included, sits in a frame
     * with the column's width policy, so the header and the rows line up by construction. The label
     * and cell columns are as wide as their widest content (measured as Bitwig lays it out), up to
     * their limit; the dropdown column takes all the width that is left, so its width never depends
     * on what is selected. As the page narrows the dropdown column gives up width first, down to
     * its minimum; only then does the label column, down to its own. A note column follows the dropdowns only when a row has a note.
     */
    static final class Table {
        /** The gap between columns and at a row's end, in Bitwig's layout units. */
        static final long GAP = 8, END = 3;

        final Column label;
        final List<Column> cells = new ArrayList<>();
        final Column value;
        final Column note; // null when no row has a note

        /** Whether the columns have fixed widths (then the row ends in a spacer, so nothing stretches). */
        final boolean fixed;

        Table(int cellCount, boolean notes, List<Integer> widths) {
            fixed = !widths.isEmpty();
            if (fixed) {
                label = Column.fixed(widths.get(0));
                for (int i = 0; i < cellCount; i++) cells.add(Column.fixed(widths.get(i + 1)));
                value = Column.fixed(widths.get(cellCount + 1));
            } else {
                // the dropdowns take the spare width; below their minimum, only the labels give up width
                label = new Column(100, 480, false, true);
                for (int i = 0; i < cellCount; i++) cells.add(new Column(40, 320, false, false));
                value = new Column(130, 0, true, false); // room for "None (original)" and the arrow
            }
            note = notes ? new Column(0, 200, false, false) : null;
        }

        /** The header row: each heading in Bitwig's table heading (as its Audio page's bus list). */
        dve header(List<String> headings) {
            List<dve> texts = new ArrayList<>();
            for (String h : headings) texts.add(dut.fJR(h));
            return line(texts.get(0), texts.subList(1, texts.size() - 1), texts.get(texts.size() - 1), plain(""));
        }

        dve row(dve labelWidget, List<String> cellTexts, dve valueWidget, String noteText) {
            List<dve> texts = new ArrayList<>();
            for (int i = 0; i < cells.size(); i++) texts.add(subtle(i < cellTexts.size() ? cellTexts.get(i) : ""));
            return line(labelWidget, texts, valueWidget == null ? plain("") : valueWidget,
                    noteText == null || noteText.isBlank() ? plain("") : subtle(noteText));
        }

        private dve line(dve first, List<dve> middle, dve last, dve after) {
            dWb row = dWb.IwV((int) GAP); // a row, the gap between its columns
            row.HL(label.cell(first));
            for (int i = 0; i < cells.size(); i++) row.HL(cells.get(i).cell(middle.get(i)));
            row.HL(value.cell(last));
            if (note != null) row.HL(note.cell(after));
            if (fixed) row.JJY(); // the rest of the row stays empty
            row.Hnt(END); // Bitwig's gap at a list row's end, as on its location rows
            row.MRY(w3.MRY); // one height for every row: Bitwig's Settings control height, as its Settings rows
            dWb wrap = dWb.qFI();
            wrap.HL(row);
            return wrap;
        }
    }

    /**
     * One table column's width policy, shared by its cells' frames: as wide as its widest content up
     * to {@code max} (or, for the column that takes the width that is left, {@code min} and then all
     * the spare width); one that shrinks gives up width down to {@code min}. Nothing in it depends on
     * one cell's content, so the header and every row get the same column widths at any page width.
     */
    static final class Column implements svm {
        final long min, max; // Bitwig's layout units; a max of 0 is none
        final boolean fill, shrink;
        final List<dve> contents = new ArrayList<>();
        long widest = -1;

        /** A fixed width, in Bitwig's layout units, whatever the content. */
        final long exact;

        Column(long min, long max, boolean fill, boolean shrink) {
            this(min, max, fill, shrink, 0);
        }

        private Column(long min, long max, boolean fill, boolean shrink, long exact) {
            this.min = min;
            this.max = max;
            this.fill = fill;
            this.shrink = shrink;
            this.exact = exact;
        }

        static Column fixed(long width) {
            return new Column(width, width, false, false, width);
        }

        /** The content in a frame of this column's width. */
        dve cell(dve content) {
            contents.add(content);
            dnF frame = dnF.Hnt(content, 0);
            frame.a_(this); // the frame's width policy
            dWa.cfM(frame, fill ? 1f : 0f); // only the filling column takes spare width
            return frame;
        }

        /** The widest content's own width, measured once Bitwig can (as the label column's). */
        private long widest() {
            if (widest > 0) return widest;
            long w = 0;
            for (dve c : contents) {
                try {
                    w = Math.max(w, c.lYc(IBe.cfM)); // its preferred width
                } catch (Throwable t) {
                    // a content that can't be measured doesn't widen the column
                }
            }
            if (w > 0) widest = w;
            return w;
        }

        @Override
        public long cfM(ruA content) { // the preferred size
            if (exact > 0) return content.cfM(exact);
            if (fill) return content.cfM(min); // not its content: the spare width makes it up
            long w = widest();
            if (max > 0) w = Math.min(w, content.cfM(max));
            return w;
        }

        @Override
        public long MRY(ruA content) { // the minimum
            return shrink ? Math.min(content.cfM(min), cfM(content)) : cfM(content);
        }

        /** The filling column's maximum, in Bitwig's layout units: far wider than any window. */
        static final long FILL_MAX = 100_000;

        @Override
        public long Hnt(ruA content) { // the maximum: never the content's own, so every row's columns are the same
            return fill ? content.cfM(FILL_MAX) : cfM(content);
        }
    }

    /** A checkbox row's value. */
    static final class ToggleValue extends ModValue implements AQw {
        final SearchListControl.Shown shown;
        final SearchList.Toggle row;

        ToggleValue(SearchListControl.Shown shown, SearchList.Toggle row) {
            super(shown.c);
            this.shown = shown; // keeps the shown list registered while Bitwig holds this value
            this.row = row;
        }

        boolean read() {
            try {
                return row.get().getAsBoolean();
            } catch (Throwable t) {
                Registry.LOG.log("reading " + shown.c.who() + " / " + row.label() + " failed", t);
                return false;
            }
        }

        @Override
        public boolean getBoolValue() {
            return read();
        }

        @Override
        public void setBoolValue(boolean next) {
            if (next != read()) write(() -> row.set().accept(next));
        }

        @Override
        public Object getValue() {
            return read();
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Boolean b) setBoolValue(b);
        }
    }

    /** A dropdown row's value: the selected option's text, as shown. */
    static final class PickValue extends ModValue {
        final SearchListControl.Shown shown;
        final SearchList.Pick row;
        final List<String> labels = new ArrayList<>();
        final String missing;
        dve widget;

        PickValue(SearchListControl.Shown shown, SearchList.Pick row) {
            super(shown.c);
            this.shown = shown; // keeps the shown list registered while Bitwig holds this value
            this.row = row;
            for (String o : row.options()) if (o != null && !o.isBlank() && !labels.contains(o)) labels.add(o);
            String v = read();
            missing = v != null && !v.isBlank() && !labels.contains(v) ? v + " (missing)" : null;
            if (missing != null) labels.add(0, missing);
            if (row.fileOption() != null && !labels.contains(row.fileOption())) labels.add(row.fileOption());
            if (labels.isEmpty()) labels.add(" "); // a dropdown needs an option
        }

        String read() {
            try {
                return row.get().get();
            } catch (Throwable t) {
                Registry.LOG.log("reading " + shown.c.who() + " / " + row.label() + " failed", t);
                return null;
            }
        }

        @Override
        public Object getValue() {
            String v = read();
            if (v != null && labels.contains(v) && !v.equals(row.fileOption())) return v;
            return missing != null ? missing : labels.get(0);
        }

        @Override
        public void setValue(Object next) {
            if (!(next instanceof String s)) return;
            if (s.equals(row.fileOption())) {
                // after the dropdown's own click: the row shows its value again, then the chooser opens
                dpN.TVZ().asyncExec(this::chooseFile);
                return;
            }
            if (s.equals(missing) || !row.options().contains(s) || s.equals(read())) return;
            write(() -> row.set().accept(s));
        }

        private void chooseFile() {
            try {
                shown.fill();
                if (widget == null) return;
                WzZ dialog = widget.ACD(); // a file dialog for the dropdown's window
                dialog.cfM(row.label()); // its title
                dialog.cfM(RKg.MRY); // choose a file to open
                dialog.cfM((z2y) d -> {
                    try {
                        if (d.fJR()) return; // cancelled (Bitwig answers true for a cancelled dialog, as its Locations page reads it)
                        File chosen = d.hUR();
                        if (chosen == null) return;
                        Path file = chosen.toPath().toAbsolutePath().normalize();
                        Refresh.beginWrite();
                        try {
                            row.file().accept(file);
                        } finally {
                            Refresh.endWrite();
                        }
                        shown.fill();
                    } catch (Throwable t) {
                        Registry.LOG.log("choosing a file for " + shown.c.who() + " / " + row.label() + " failed", t);
                    }
                });
                dialog.TtY(); // show it
            } catch (Throwable t) {
                Registry.LOG.log("the file chooser for " + shown.c.who() + " / " + row.label() + " failed", t);
            }
        }
    }
}
