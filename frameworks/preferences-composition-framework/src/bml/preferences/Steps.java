package bml.preferences;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * A declared steps control: Bitwig's Contrast slider snapping to the declared steps, the step's name
 * under it, and optionally a toggle button on its left, as Bitwig's Block size row (Settings > Audio).
 */
public interface Steps {
    /** The value of an own-value button ({@link #button}) while it is on. */
    int OWN = -1;

    /** Required. The section it appears in. */
    Steps in(Section section);

    /**
     * Required. Reads and writes the mod's value: the position of the step, counting from 0 in the order
     * the steps were declared (left to right), or {@link #OWN} while an own-value button is on.
     */
    Steps value(IntSupplier get, IntConsumer set);

    /**
     * Optional. A toggle button reading {@code label} on the slider's left, as Bitwig's Auto button beside
     * Block size. With {@code position} a step, it is a shortcut to that step: lit while the slider is on
     * it, and clicking it moves there. With {@link #OWN}, it is a value of its own that isn't a step (for
     * example "Original" where Bitwig's own look isn't on the scale): while it is on the value is
     * {@code OWN}, the text under the slider reads {@code label} and the slider sits at
     * {@link #ownStep}; moving the slider to another step turns it off, and clicking it while it is on
     * returns to the step chosen last.
     */
    Steps button(String label, int position);

    /**
     * Optional, with an own-value button. The step the slider sits at while the button is on, and the
     * one clicking the button off returns to when no step was chosen yet. Without it, the first step.
     */
    Steps ownStep(int step);

    /**
     * Optional. Changing the value takes effect only after Bitwig restarts: when the user changes it,
     * Bitwig's transient notification says "Restart Bitwig to apply" and the label without its
     * "(needs restart)". End the label with "(needs restart)", as Bitwig's own such options do.
     */
    Steps needsRestart();

    /**
     * Optional. Whether the user can change it now. While this answers false the control is shown
     * greyed out, with Bitwig's own disabled state, and refuses changes. Read when Settings builds the
     * page and again at {@link Preferences#refreshSettings()}.
     */
    Steps enabled(BooleanSupplier enabled);

    /**
     * Optional. One line saying what the option does, shown as Bitwig's own hover tooltip anywhere on its row
     * (its label and its control). Sentence case, no full stop at the end.
     */
    Steps hint(String text);
}
