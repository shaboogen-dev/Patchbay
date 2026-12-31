package bml.preferences;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/** A declared number field or slider. */
public interface NumberField {
    /** Required. The section it appears in. */
    NumberField in(Section section);

    /** Required. Reads and writes the mod's value, which stays between the declared min and max. */
    NumberField value(DoubleSupplier get, DoubleConsumer set);

    /**
     * Optional. Changing the value takes effect only after Bitwig restarts: when the user changes it,
     * Bitwig's transient notification says "Restart Bitwig to apply" and the label without its
     * "(needs restart)". End the label with "(needs restart)", as Bitwig's own such options do.
     */
    NumberField needsRestart();

    /** Optional. Only whole numbers: the value is rounded and shown without decimals. */
    NumberField wholeNumbers();

    /** Optional. The value is in decibels and shows as Bitwig's own decibel fields do, for example {@code -10.0 dB}. */
    NumberField decibels();

    /**
     * Optional. Whether the user can change it now. While this answers false the control is shown
     * greyed out, with Bitwig's own disabled state, and refuses changes. Read when Settings builds the
     * page and again at {@link Preferences#refreshSettings()}.
     */
    NumberField enabled(BooleanSupplier enabled);

    /**
     * Optional. One line saying what the option does, shown as Bitwig's own hover tooltip anywhere on its row
     * (its label and its control). Sentence case, no full stop at the end.
     */
    NumberField hint(String text);
}
