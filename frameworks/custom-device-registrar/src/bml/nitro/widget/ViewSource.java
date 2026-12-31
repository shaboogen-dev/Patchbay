package bml.nitro.widget;

/**
 * What a custom view reads when a tool other than a Grid module hosts it (Plug-in Panels): the view's declared
 * parameter roles, each assigned to one of the host's parameters or to none, and the audio levels it declared. The
 * same {@link CustomWidget} reads them through its {@link ModuleContext} by the role's name, as it reads a module's
 * parameters by theirs, so one view's code runs in either host.
 *
 * <p>Values are normalised (0..1). A role assigned to nothing reads as missing: {@link #has} false, NaN values. Called on
 * Bitwig's UI thread. Since 1.9.0.
 */
public interface ViewSource {
    /** Whether the role is assigned to a parameter. */
    boolean has(String role);

    /** The role's value, 0..1, or NaN when it is assigned to nothing. */
    double normalized(String role);

    /** The same with its modulation applied, 0..1, or NaN. Default: {@link #normalized}. */
    default double modulated(String role) { return normalized(role); }

    /** The parameter's own text for its value ("300 ms"), or null. */
    default String text(String role) { return null; }

    /** The name of the parameter the role is assigned to, or null. */
    default String parameterName(String role) { return null; }

    /** Sets the role's parameter from 0..1, as a controller would; false when it can't. Default: false. */
    default boolean setNormalized(String role, double value) { return false; }

    /**
     * Calls {@code changed} when the role's value changes; returns what stops it (run when the view is taken off screen).
     * Default: nothing (the view is repainted on every display frame anyway).
     */
    default Runnable observe(String role, Runnable changed) { return () -> { }; }

    /**
     * An audio level the view declared, linear (1 = 0 dBFS): {@code which} is {@code "input"} or {@code "output"};
     * {@code peak} the peak, else the RMS. NaN when the host doesn't supply it (a plug-in that takes no audio has no input).
     */
    double level(String which, boolean peak);

    /** The view was taken off screen for good: release what the source listens to. Default: nothing. */
    default void close() { }

    /**
     * A gesture on the role's parameter starts ({@code begin}) or ends ({@code end}): one undo step and one automation
     * touch for the values {@link #setNormalized} sets in between, as a knob drag. Every begin gets its end. Default:
     * nothing (each set is then its own step). Since 1.9.0.
     */
    default void begin(String role) { }

    /** Ends a gesture started with {@link #begin}. Since 1.9.0. */
    default void end(String role) { }

    /**
     * Sets the role's parameter to its default, as a double-click on its knob does in the host: one undo step and one
     * automation touch. False when the role has no parameter or the host can't (the default: it can't). Since 1.9.0.
     */
    default boolean reset(String role) { return false; }

    /**
     * The role's real units as the host sets them (a panel's own map for its plug-in's parameter), or null: the view's
     * declared map then. A field left unset (NaN, null) keeps the declared one. Since 1.9.0.
     */
    default Units units(String role) { return null; }

    /**
     * How a role's 0..1 maps to real units: {@code min} at 0, {@code max} at 1, {@code scale} {@code "linear"} or
     * {@code "log"} (min and max above 0), {@code unit} its name ("Hz", "dB"; display only). NaN or null: not set. Since 1.9.0.
     */
    record Units(double min, double max, String scale, String unit) {
        /** Whether min and max are set and usable for the scale. */
        public boolean usable() {
            return Double.isFinite(min) && Double.isFinite(max) && min != max && (!log() || (min > 0 && max > 0));
        }

        public boolean log() { return "log".equals(scale); }

        /** This map with its unset fields taken from {@code under} (null: as it is). */
        public Units over(Units under) {
            if (under == null) return this;
            return new Units(Double.isNaN(min) ? under.min : min, Double.isNaN(max) ? under.max : max,
                    scale == null || scale.isEmpty() ? under.scale : scale, unit == null || unit.isEmpty() ? under.unit : unit);
        }

        /** 0..1 to real units (clamped to 0..1 first); NaN when not {@link #usable()}. */
        public double real(double normalized) {
            if (!usable() || Double.isNaN(normalized)) return Double.NaN;
            double n = Math.max(0, Math.min(1, normalized));
            return log() ? min * Math.pow(max / min, n) : min + n * (max - min);
        }

        /** Real units to 0..1 (clamped); NaN when not {@link #usable()}. */
        public double normalized(double real) {
            if (!usable() || Double.isNaN(real)) return Double.NaN;
            double n = log() ? (real <= 0 ? 0 : Math.log(real / min) / Math.log(max / min)) : (real - min) / (max - min);
            return Math.max(0, Math.min(1, n));
        }
    }
}
