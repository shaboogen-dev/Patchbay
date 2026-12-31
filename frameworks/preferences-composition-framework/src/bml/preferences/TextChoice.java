package bml.preferences;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A declared dropdown whose options the mod supplies each time it is shown; its value is the option's text. */
public interface TextChoice {
    /** Required. The section it appears in. */
    TextChoice in(Section section);

    /**
     * Required. Reads and writes the mod's value: the text of the selected option. A value the
     * options no longer hold is shown first, marked as missing, until the user chooses another.
     */
    TextChoice value(Supplier<String> get, Consumer<String> set);

    /**
     * Optional. Changing the value takes effect only after Bitwig restarts: when the user changes it,
     * Bitwig's transient notification says "Restart Bitwig to apply" and the label without its
     * "(needs restart)". End the label with "(needs restart)", as Bitwig's own such options do.
     */
    TextChoice needsRestart();

    /**
     * Optional. Whether the user can change it now. While this answers false the control is shown
     * greyed out, with Bitwig's own disabled state, and refuses changes. Read when Settings builds the
     * page and again at {@link Preferences#refreshSettings()}.
     */
    TextChoice enabled(BooleanSupplier enabled);

    /**
     * Optional. One line saying what the option does, shown as Bitwig's own hover tooltip anywhere on its row
     * (its label and its control). Sentence case, no full stop at the end.
     */
    TextChoice hint(String text);
}
