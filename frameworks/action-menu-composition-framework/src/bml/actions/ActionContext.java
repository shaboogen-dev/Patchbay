package bml.actions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What an action was invoked on, captured when the menu opened. Every getter except
 * {@link #widget()} returns {@code null} when it doesn't apply, including for shortcuts and the
 * Commander.
 */
public final class ActionContext {
    private final Menu menu;
    private Object widget;
    private Object device;
    private String selectionKind;
    private Object selection;
    private Object parameter;
    private Object slot;
    private Object item;
    private List<Object> items;
    private Object location;
    private List<Object> gridModules = List.of();
    private Object gridDevice;
    private Object modulator;

    private ActionContext(Menu menu) {
        this.menu = menu;
    }

    /** For the framework: the context of a shortcut or the Commander, run from the widget holding the binding. */
    public static ActionContext shortcut(Object widget) {
        ActionContext c = new ActionContext(null);
        c.widget = widget;
        return c;
    }

    /** For the framework: this context, run from {@code widget}. */
    public ActionContext withWidget(Object widget) {
        ActionContext c = new ActionContext(menu);
        c.widget = widget;
        c.device = device;
        c.selectionKind = selectionKind;
        c.selection = selection;
        c.parameter = parameter;
        c.slot = slot;
        c.item = item;
        c.items = items;
        c.location = location;
        c.gridModules = gridModules;
        c.gridDevice = gridDevice;
        c.modulator = modulator;
        return c;
    }

    /** For the framework: the context of a device right-click. */
    public static ActionContext device(Object device) {
        ActionContext c = new ActionContext(Menu.DEVICE);
        c.device = device;
        return c;
    }

    /** For the framework: the context of a selection right-click. */
    public static ActionContext selection(String kindId, Object selection) {
        ActionContext c = new ActionContext(Menu.selection(kindId));
        c.selectionKind = kindId;
        c.selection = selection;
        return c;
    }

    /** For the framework: the context of a {@code module} selection right-click, with the Grid modules in it and their device. */
    public static ActionContext gridSelection(String kindId, Object selection, List<?> modules, Object device) {
        ActionContext c = selection(kindId, selection);
        c.gridModules = modules == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(modules));
        c.gridDevice = device;
        return c;
    }

    /** For the framework: the context of a {@code modulator} right-click, with the clicked modulator ({@code null}: an empty slot). */
    public static ActionContext modulatorSelection(String kindId, Object selection, Object modulator) {
        ActionContext c = selection(kindId, selection);
        c.modulator = modulator;
        return c;
    }

    /** For the framework: the context of a selection toolbar dropdown. */
    public static ActionContext selectionToolbar(String kindId) {
        ActionContext c = new ActionContext(Menu.selectionToolbar(kindId));
        c.selectionKind = kindId;
        return c;
    }

    /** For the framework: the context of the transport's Play menu. */
    public static ActionContext play() {
        return new ActionContext(Menu.PLAY);
    }

    /** For the framework: the context of a parameter right-click. */
    public static ActionContext parameter(Object parameter) {
        ActionContext c = new ActionContext(Menu.PARAMETER);
        c.parameter = parameter;
        return c;
    }

    /** For the framework: the context of an empty clip slot's right-click. */
    public static ActionContext clipSlot(Object slot) {
        ActionContext c = new ActionContext(Menu.CLIP_SLOT);
        c.slot = slot;
        return c;
    }

    /** For the framework: the context of a browser item's right-click. */
    public static ActionContext browserItem(Object item, List<?> items) {
        ActionContext c = new ActionContext(Menu.BROWSER_ITEM);
        c.item = item;
        c.items = items == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(items));
        return c;
    }

    /** For the framework: the context of a right-click in the browser's Locations filter. */
    public static ActionContext browserLocation(Object location) {
        ActionContext c = new ActionContext(Menu.BROWSER_LOCATION);
        c.location = location;
        return c;
    }

    /**
     * The menu the item was chosen from, or {@code null}. For a selection menu this is
     * {@code Menu.selection(kind)}, also when the item was placed with {@link Menu#SELECTION}.
     */
    public Menu menu() {
        return menu;
    }

    /**
     * The widget the action was run from (Bitwig's widget object): the clicked widget for a
     * right-click menu, the panel that built a toolbar dropdown; for a shortcut or the Commander, the
     * project window, or the widget it is bound on with {@link Action#bindOn}. Use it as the parent of
     * a dialog the action opens. {@code null} only if Bitwig gave none.
     */
    public Object widget() {
        return widget;
    }

    /** The clicked device: Bitwig's device object. */
    public Object device() {
        return device;
    }

    /** The kind of selection the menu was opened on: Bitwig's ID for it (see the README). */
    public String selectionKind() {
        return selectionKind;
    }

    /**
     * The selection the menu was opened on: Bitwig's selection object for that view. Not provided
     * for toolbar dropdowns, which act on the current selection.
     */
    public Object selection() {
        return selection;
    }

    /** The clicked parameter: Bitwig's parameter object. */
    public Object parameter() {
        return parameter;
    }

    /** The clicked empty clip slot: Bitwig's slot object. */
    public Object slot() {
        return slot;
    }

    /** The clicked browser item: Bitwig's object for it. */
    public Object item() {
        return item;
    }

    /** The browser items selected when the menu opened (usually including the clicked one). */
    public List<Object> items() {
        return items;
    }

    /**
     * The Grid modules selected when a {@code module} selection menu opened, in the selection's order:
     * Bitwig's module objects. Empty, never null, for any other menu, a shortcut or the Commander.
     */
    public List<Object> gridModules() {
        return gridModules;
    }

    /** The Grid device holding {@link #gridModules()}: Bitwig's device object, or {@code null} when there are none. */
    public Object gridDevice() {
        return gridDevice;
    }

    /**
     * The modulator that was right-clicked, in its slot or in its expanded view: Bitwig's modulator
     * object. It is the clicked one, whatever is selected. {@code null} on an empty slot and in any
     * other menu. A modulator whose file is missing is given too; it has no contents.
     */
    public Object modulator() {
        return modulator;
    }

    /**
     * The clicked library location in the browser's Locations filter: Bitwig's object for it. Not
     * provided for other rows of that filter, such as plug-in locations.
     */
    public Object location() {
        return location;
    }
}
