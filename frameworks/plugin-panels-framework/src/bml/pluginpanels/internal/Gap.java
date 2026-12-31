package bml.pluginpanels.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

import bitwig.obf.dWb; // a vertical or horizontal group of widgets
import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dve; // a widget
import com.bitwig.base.geom.tfK; // a widget size (width, height)

/**
 * Empty space of a size the layout declares, in layout units: it follows Bitwig's UI scale and the panel's
 * zoom as every other size does ({@link Spacer} is the one for measured pixels). Draws nothing.
 */
final class Gap extends dve {
    private final LongSupplier width, height; // pixels, at the scale being laid out; null: 1 pixel

    private Gap(LongSupplier width, LongSupplier height) {
        this.width = width;
        this.height = height;
    }

    private static Gap create(LongSupplier width, LongSupplier height) {
        Gap g = new Gap(width, height);
        g.H_(); // Bitwig's initialisation
        return g;
    }

    /** {@code units} layout units down, between the items of a column. */
    static Gap down(dve scaled, long units) {
        return create(null, () -> scaled.eLY(units));
    }

    private tfK size() {
        return new tfK(width == null ? 1 : Math.max(0, width.getAsLong()), height == null ? 1 : Math.max(0, height.getAsLong()));
    }

    @Override
    public tfK mL_() {
        return size(); // minimum
    }

    @Override
    public tfK iH_() {
        return size(); // preferred
    }

    @Override
    public tfK nj_() {
        return size(); // maximum
    }

    @Override
    public dve MJ() {
        return this; // Bitwig's typed self
    }

    @Override
    public dns UZr() {
        return this; // Bitwig's typed self
    }

    /**
     * A row of columns and the gaps between them. Where a layout unit isn't a whole number of pixels, Bitwig
     * rounds each column down; the gap after columns of a fixed width takes up what they lost, so that each
     * column and each divider starts where its distance in layout units says, however many come before it, and
     * the row is as wide as its columns and gaps add up to. After a column of its content's width a gap is just
     * its own size.
     */
    static final class Columns {
        private final dWb row;
        /** Since the last column of its content's width: what stands in the row, and the distance in layout units to its end. */
        private final List<dve> before = new ArrayList<>();
        private long units;

        Columns(dWb row) {
            this.row = row;
        }

        /** Adds a column, {@code width} layout units wide (0: its content's width). */
        void column(dve column, long width) {
            row.HL(column);
            if (width > 0) {
                before.add(column);
                units += width;
            } else {
                before.clear();
                units = 0;
            }
        }

        /** Adds a gap of {@code gap} layout units, with {@code line} ({@code thick} layout units) in the middle of it, or null. */
        void gap(long gap, dve line, long thick) {
            List<dve> done = List.copyOf(before);
            long start = units, end = units + gap;
            LongSupplier all = () -> { // in pixels: the gap itself, and what rounding took from the columns before it (a pixel each at most)
                long own = row.eLY(gap), lost = row.eLY(end) - pixels(done) - own;
                return own + Math.max(0, Math.min(lost, done.size() + 1));
            };
            if (line == null) {
                add(create(all, null));
            } else {
                long half = Math.max(0, (gap - thick) / 2);
                LongSupplier first = () -> {
                    long lost = row.eLY(start) - pixels(done);
                    return row.eLY(start + half) - row.eLY(start) + Math.max(0, Math.min(lost, done.size()));
                };
                add(create(first, null));
                add(line);
                add(create(() -> all.getAsLong() - first.getAsLong() - line.tJi().FzB(), null)); // tJi(): its minimum size
            }
            units = end;
        }

        private void add(dve widget) {
            row.HL(widget);
            before.add(widget);
        }

        private static long pixels(List<dve> widgets) {
            long n = 0;
            for (dve w : widgets) n += w.tJi().FzB(); // its width: fixed, so its minimum
            return n;
        }
    }
}
