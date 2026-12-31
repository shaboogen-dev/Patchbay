package bml.panels;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tells other frameworks which way Settings > Appearance's From theme / Custom switch is set, so
 * their own appearance options can follow it. They reach it by reflection, so neither side depends on
 * the other:
 *
 * <pre>
 * Class&lt;?&gt; mode = Class.forName("bml.panels.OptionsMode");
 * mode.getMethod("onChange", Runnable.class).invoke(null, (Runnable) this::follow);
 * </pre>
 *
 * The system property {@code patchbay.interface.options} holds the mode: {@code theme} (From theme)
 * or {@code custom}; unset while Framework: Interface isn't running, when nothing follows a switch.
 * It is set once this class is loaded. A listener runs on Bitwig's GUI thread after each switch, with
 * the property already set. Listeners run in the order they were added and are held for as long as
 * Bitwig runs; one that throws is logged, and the others still run.
 */
public final class OptionsMode {
    /** The system property naming the mode. */
    public static final String PROPERTY = "patchbay.interface.options";
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    static {
        InterfaceOptions.publish(); // the property is set from here on
    }

    private OptionsMode() {
    }

    /** Calls {@code listener} after every switch, on Bitwig's GUI thread. */
    public static void onChange(Runnable listener) {
        if (listener != null) LISTENERS.add(listener);
    }

    /**
     * Switches to Custom, keeping every value in effect, for a framework whose user had already made
     * choices of their own before it followed the switch (once, at its first start with it), so
     * nothing moves. Call it on Bitwig's GUI thread. Does nothing in Custom.
     */
    public static void keepCustom(String why) {
        InterfaceOptions.keepCustom(why);
    }

    /** A switch has been applied: every listener, in order. */
    static void fire() {
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (Throwable t) {
                Registry.LOG.log("interface: a listener for the options switch failed: " + listener, t);
            }
        }
    }
}
