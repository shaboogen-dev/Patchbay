package demo;

import bml.nitro.PanelItem;
import bml.nitro.widget.CustomWidget;
import bml.nitro.widget.WidgetItem;

/** The panel item kind {@code widget-demo} (panel-items.json): a new {@link DemoWidget} for each place. */
public final class DemoItem extends WidgetItem {
    @Override protected CustomWidget widget(PanelItem.Place place) { return new DemoWidget(); }
}
