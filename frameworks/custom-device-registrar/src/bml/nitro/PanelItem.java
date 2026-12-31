package bml.nitro;

import java.util.Map;

/**
 * A kind of panel item, for mods that add items to Framework: Nitro Devices. A device, modulator or Grid module file
 * places an empty group whose help ID is {@code nitro.item:<kind> key=value ...}; when Bitwig builds that panel, the
 * framework calls the factory registered for the kind, and puts the widget it returns in the group's place.
 *
 * <p>A mod registers its kinds in a registration whose consumer is {@code custom-device-registrar}, with a JSON
 * descriptor naming each kind's factory class (a public class with a public no-argument constructor, in the mod's
 * helper jar):
 *
 * <pre>{"schema_version": 1, "panel_items": {"piano-roll": "com.example.PianoRollItem"}}</pre>
 *
 * Kinds are known before any panel is built. A kind that two enabled mods register is refused for both, logged and
 * shown to the user, so neither silently replaces the other.
 *
 * <p>A kind can also be a module view that can stand in for an item of one of Bitwig's own modules ({@code "replaces"} in
 * {@code "module_views"}), where the user picks it in Settings. See the README, "Standing in for Bitwig's own displays".
 */
public interface PanelItem {
    /**
     * The widget for one marker (one of Bitwig's widgets, {@code dve}; usually its plain pane {@code dtS}), or null to
     * leave Bitwig's own empty group there. Typed {@code Object} so that the interface names no Bitwig class: a mod
     * compiles against it whichever Bitwig version it is built for. Called on Bitwig's UI thread whenever
     * Bitwig builds a panel holding the marker (not in the help view or the panel editor). A throw is logged once and
     * gives the empty group.
     */
    Object create(Place place) throws Exception;

    /** Where an item is placed: the marker's kind and settings, and the panel it is in. */
    interface Place {
        /** The kind, as the marker names it. */
        String kind();

        /** The marker's settings, {@code key=value} after the kind, in order. */
        Map<String, String> settings();

        /** One setting, or {@code fallback} when the marker doesn't give it. */
        String setting(String key, String fallback);

        /**
         * The object the file names {@code id} (a parameter, port, data array or other component by its ID), of type
         * {@code type}, or null. Looked up in the panel's owner (where a device's or modulator's parameters sit under
         * {@code CONTENTS/<ID>}) and at most the owner above it, never past a Grid module's contents.
         *
         * <p>In a module fused from several (Grid Device Builder), {@code id} is still the name as the item's own module wrote it:
         * the marker says which inner module it came from ({@code scope}), and the object found is that module's, or null. It
         * is never another inner module's.
         */
        <T> T find(String id, Class<T> type);

        /**
         * The components of {@code type} among the panel owner's own, in the file's order, for those a marker can't name (an
         * oscilloscope atom) or doesn't. In a fused module only the item's own module's: use this rather than walking
         * {@link #owner()}, which holds every inner module's. Empty when there are none. Since 1.9.0.
         */
        default <T> java.util.List<T> components(Class<T> type) { return java.util.List.of(); }

        /**
         * The panel's owner: a Grid module's contents, or a device's or modulator's contents. May be null. For a fused module it
         * holds the components of all its inner modules.
         */
        Object owner();

        /** The panel being built (Bitwig's {@code dfh}). May be null. */
        Object panel();

        /** One line in the session's mod log, in Patchbay's Debug Mode only, attributed to the framework's items. */
        void trace(String what);

        /**
         * For a custom view built by another host ({@link NitroDevices#view}): what its roles and levels are read from;
         * null for a marker in a panel. A {@link bml.nitro.widget.WidgetItem}'s widget reads it through its context.
         * Since 1.9.0.
         */
        default bml.nitro.widget.ViewSource viewSource() { return null; }

        /**
         * For a module view standing in for an item of one of Bitwig's own modules ({@code "replaces"}): Bitwig's own widget
         * for that item (a {@code dve}), already built. The framework adds it as a hidden child of the widget the factory returns,
         * so it stays alive: the item's widget may use it (a widget made with {@code WidgetItem} gets its default action as
         * {@code ModuleContext.originalAction()}). Null otherwise. Since 1.9.0.
         */
        default Object original() { return null; }
    }
}
