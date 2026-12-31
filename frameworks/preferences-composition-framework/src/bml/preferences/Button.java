package bml.preferences;

import java.util.function.BooleanSupplier;

/**
 * A declared button: Bitwig's own text button, as on its Audio page ("Connect to JACK"), in the value
 * column of a Settings row. It runs the mod's action when the user clicks it; it keeps no value.
 */
public interface Button {
    /** Required. The section it appears in. */
    Button in(Section section);

    /**
     * Optional. The row's label, in the label column. Without one the label column stays empty and the
     * button sits under the row above's value control, as a button that belongs to that row.
     */
    Button label(String label);

    /**
     * Optional. Whether the user can click it now. While this answers false the button is shown greyed
     * out, with Bitwig's own disabled state, and a click does nothing. Read when Settings builds the
     * page and again at {@link Preferences#refreshSettings()}.
     */
    Button enabled(BooleanSupplier enabled);
}
