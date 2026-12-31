package bml.browser;

/**
 * The browsers' features. The value in effect is, first that wins: the claim of the view the user
 * has chosen, while it is active; off while any loaded mod hides the feature
 * ({@link Browser#hide}); the feature's default ({@link Feature#defaultOn()}: Bitwig as it ships).
 * Nothing is stored. {@code scope} matters only for {@link Feature#perBrowser()} features
 * ({@link Scope#BOTH}: both browsers); the others apply to the side browser. Call on Bitwig's UI
 * thread.
 */
public interface Features {
    /** The value in effect: the active view's claim, else off while a loaded mod hides it, else the default. */
    boolean get(Feature feature, Scope scope);

    /** The name of the view that claims the feature in that scope, or null. */
    String controlledBy(Feature feature, Scope scope);

    /** Calls {@code listener} after any value in effect may have changed. */
    void onChange(Runnable listener);
}
