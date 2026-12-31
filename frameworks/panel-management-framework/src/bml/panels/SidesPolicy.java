package bml.panels;


/**
 * The framework's own layout policy for the sides (it was Panel: Choose Sides'): nothing to build;
 * its arrange step (first, after every layout mod has built its layout and the views are placed) puts
 * the Inspector and the Browser panel on their sides. No view stack. Not part of the API.
 */
public final class SidesPolicy implements LayoutPolicy {

    @Override
    public void layout(Layout layout) {
        // nothing to build: the sides are arranged around whatever the other layout mods built
    }

    @Override
    public void arrange(Layout layout) {
        ChoosePanelSides.arrange((bitwig.obf.akC) layout.profile());
    }
}
