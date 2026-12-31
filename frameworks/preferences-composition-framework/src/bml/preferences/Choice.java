package bml.preferences;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** A declared choice (buttons or dropdown). */
public interface Choice {
    /** Required. The section it appears in. */
    Choice in(Section section);

    /**
     * Required. Reads and writes the mod's value: the position of the selected option, counting
     * from 0 in the order the options were declared.
     */
    Choice value(IntSupplier get, IntConsumer set);

    /**
     * Optional. Changing the value takes effect only after Bitwig restarts: when the user changes it,
     * Bitwig's transient notification says "Restart Bitwig to apply" and the label without its
     * "(needs restart)". End the label with "(needs restart)", as Bitwig's own such options do.
     */
    Choice needsRestart();

    /**
     * Optional. Whether the user can change it now. While this answers false the control is shown
     * greyed out, with Bitwig's own disabled state, and refuses changes. Read when Settings builds the
     * page and again at {@link Preferences#refreshSettings()}.
     */
    Choice enabled(BooleanSupplier enabled);

    /**
     * Optional. One line saying what the option does, shown as Bitwig's own hover tooltip anywhere on its row
     * (its label and its control). Sentence case, no full stop at the end.
     */
    Choice hint(String text);
}
