package bml.editor;

/**
 * A mod's editor routes. The mod names its provider class in the descriptor of its registration with
 * this framework ({@code provider.class}); the framework creates one instance (public no-argument
 * constructor) and calls {@link #declare} once, when the server first starts.
 */
public interface EditorProvider {
    void declare(Routes routes);
}
