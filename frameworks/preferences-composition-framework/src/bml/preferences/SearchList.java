package bml.preferences;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A declared list with a search field above it, as Bitwig's Plug-ins page lists plug-ins. Each row is
 * a checkbox ({@link Toggle}) or a labelled dropdown ({@link Pick}). The mod supplies the rows each
 * time the list is shown.
 */
public interface SearchList {
    /** Required. The section it appears in. */
    SearchList in(Section section);

    /** Required. The rows, in the order shown. */
    SearchList rows(Supplier<List<Row>> rows);

    /** Optional. The text shown when there are no rows (none by default). */
    SearchList empty(String text);

    /**
     * Optional. Shows the list across the page's whole width, with its label above the search field,
     * instead of in the value column beside the label.
     */
    SearchList fullWidth();

    /**
     * Optional. Shows no label: in a section beside its title, the list takes the section's whole width, from where the labels
     * of other controls start. The label is still the title of the list's folder chooser and its name in the log.
     */
    SearchList noLabel();

    /**
     * Optional. Shows the rows as a table under a header row with these headings: the first for the
     * rows' labels, one for each of their {@link Row#cells() cells}, then one for their dropdowns (a
     * checkbox row has none). Each column is as wide as its widest text; the first takes the width
     * that is left, and texts are shortened only when the page is too narrow. A row's
     * {@link Row#note() note} follows its dropdown. Without columns, a row shows its label and detail
     * on one line, and its cells aren't shown.
     */
    SearchList columns(String... headings);

    /**
     * Optional, with {@link #columns}. Gives every column a fixed width, in Bitwig's layout units, one
     * per heading: the same in the header and every row, whatever the content and the window. A text
     * longer than its column is shortened with "…". Without it, each column is as wide as its widest
     * text and the dropdowns take the width that is left.
     */
    SearchList columnWidths(int... widths);

    /**
     * Optional, without {@link #columns}. Gives the rows' dropdowns this width, in Bitwig's layout units; the label gives way
     * instead. Without it, beside a long detail in the value column a dropdown can be narrower than its text and arrow.
     */
    SearchList dropdownWidth(int width);

    /**
     * Optional, without {@link #columns}. Shows the rows' details in a column of their own, before the dropdowns, instead of
     * straight after each label. The label takes the width that is left and is shortened with "…" only when it doesn't fit.
     * While no row shown has a detail, there is no column and the label takes its room.
     */
    SearchList detailColumn();

    /**
     * Optional. A label too long for its place is shortened at its start instead of its end: for paths, whose end says
     * which folder it is.
     */
    SearchList shortenStart();

    /**
     * Optional. Adds Bitwig's "Add Folder" button under the list, as a {@link FolderList} has. It opens Bitwig's folder chooser
     * and hands the chosen folder to {@code add}, also when the list has it already; then the rows are read again.
     */
    SearchList addFolder(Consumer<Path> add);

    /**
     * One row: its label, an optional detail ({@code ""} for none), its cells (the texts of the table's
     * columns between the label and the dropdown) and an optional short note after the dropdown. The
     * search field matches the label, the detail and the cells, ignoring case.
     */
    sealed interface Row permits Toggle, Pick {
        String label();

        String detail();

        List<String> cells();

        String note();

        /** What the row's remove button does, or null for a row without one. */
        Runnable remove();
    }

    /** A checkbox with its label. */
    record Toggle(String label, String detail, List<String> cells, String note, BooleanSupplier get, Consumer<Boolean> set,
                  Runnable remove) implements Row {
        public Toggle {
            if (label == null || label.isBlank()) throw new IllegalArgumentException("a row has no label");
            if (detail == null) detail = "";
            cells = cells == null ? List.of() : List.copyOf(cells.stream().map(c -> c == null ? "" : c).toList());
            if (note == null) note = "";
            if (get == null || set == null) throw new IllegalArgumentException("row " + label + " has no value");
        }

        /** A checkbox row that can't be removed. */
        public Toggle(String label, String detail, List<String> cells, String note, BooleanSupplier get, Consumer<Boolean> set) {
            this(label, detail, cells, note, get, set, null);
        }

        /**
         * This row with Bitwig's remove button at its end, in a list without columns. {@code remove} runs when it is pressed;
         * then the rows are read again.
         */
        public Toggle removable(Runnable remove) {
            return new Toggle(label, detail, cells, note, get, set, remove);
        }

        /** A checkbox row with no cells and no note. */
        public Toggle(String label, String detail, BooleanSupplier get, Consumer<Boolean> set) {
            this(label, detail, List.of(), "", get, set);
        }
    }

    /**
     * A dropdown labelled {@code label}: {@code options}, and the value as the selected option's text
     * (a value the options don't hold is shown first, marked as missing). With a {@code fileOption},
     * that text ends the list: choosing it opens Bitwig's file chooser and hands the chosen file to
     * {@code file} (the value's setter isn't called). {@code fileOption} and {@code file} may be null, and
     * so may {@code hint}, the dropdown's tooltip.
     */
    record Pick(String label, String detail, List<String> cells, String note, List<String> options, Supplier<String> get,
                Consumer<String> set, String fileOption, Consumer<Path> file, String hint, Runnable remove) implements Row {
        public Pick {
            if (label == null || label.isBlank()) throw new IllegalArgumentException("a row has no label");
            if (detail == null) detail = "";
            cells = cells == null ? List.of() : List.copyOf(cells.stream().map(c -> c == null ? "" : c).toList());
            if (note == null) note = "";
            if (options == null || get == null || set == null) throw new IllegalArgumentException("row " + label + " has no options or value");
            options = List.copyOf(options);
            if (fileOption != null && (fileOption.isBlank() || file == null)) throw new IllegalArgumentException("row " + label + ": a file option needs its text and a file consumer");
            hint = hint == null || hint.isBlank() ? null : hint.trim();
        }

        /** A dropdown row without a hint that can't be removed. */
        public Pick(String label, String detail, List<String> cells, String note, List<String> options, Supplier<String> get,
                    Consumer<String> set, String fileOption, Consumer<Path> file) {
            this(label, detail, cells, note, options, get, set, fileOption, file, null, null);
        }

        /** This row with Bitwig's hover tooltip on its dropdown: what the dropdown sets, in a few words, no full stop at the end. */
        public Pick hint(String text) {
            return new Pick(label, detail, cells, note, options, get, set, fileOption, file, text, remove);
        }

        /**
         * This row with Bitwig's remove button at its end, in a list without columns. {@code remove} runs when it is pressed;
         * then the rows are read again.
         */
        public Pick removable(Runnable remove) {
            return new Pick(label, detail, cells, note, options, get, set, fileOption, file, hint, remove);
        }

        /** A dropdown row with no cells and no note. */
        public Pick(String label, String detail, List<String> options, Supplier<String> get, Consumer<String> set,
                    String fileOption, Consumer<Path> file) {
            this(label, detail, List.of(), "", options, get, set, fileOption, file);
        }
    }
}
