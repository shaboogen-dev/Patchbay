package bml.actions;

import bml.actions.internal.Icons;

/**
 * Icon resources for Bitwig's own widgets, for any mod: no registration is needed. The framework
 * already serves mods' icons to Bitwig's icon loader for its actions; this gives the same icon name
 * for any of Bitwig's widgets that take one (a button's icon, say). Call on Bitwig's UI thread.
 */
public final class ModIcons {
    private ModIcons() {
    }

    /**
     * The name Bitwig loads the icon by, for an icon resource {@code resourceId} that mod
     * {@code modId} declares in its manifest (see Icons in the README): one of Bitwig's SVG icons by
     * reference ({@code "kind": "bitwig"}, under {@code icons/}), or an SVG file of the mod's own.
     *
     * @return the icon name, or null (logged) when the resource isn't declared or can't be an icon
     */
    public static String name(String modId, String resourceId) {
        return Icons.path(modId, resourceId);
    }
}
