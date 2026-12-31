package bml.browser;

/**
 * Builds a mod's accessory for one browser search field ({@link Browser#searchAccessory}): a widget
 * shown at the right end of the field, in the side browser of every window and in the pop-up
 * browser. Called on Bitwig's UI thread once per search field, while the browser is built.
 */
@FunctionalInterface
public interface SearchAccessory {
    /**
     * Returns the accessory for this field: one of Bitwig's widgets (a {@code dve}), new each time and
     * in no container, or null to add nothing to this field. {@link SearchField#iconButton} builds
     * Bitwig's icon button, as the field's own clear button.
     */
    Object create(SearchField field);
}
