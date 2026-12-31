/*
 * Framework: Shell's Shell-control kit: what its preview needs beside the shared editor core's theme. Sources are marked as
 * in the core's theme.js.
 */
window.EditorCore.theme.extend({
  sizes: {
    toolbar: 23,    // the plug-in toolbar row [measured: Bitwig's log, "toolbar and the layout 213, layout alone 190"]
    available: 213, // the device body's height in the user's chain [measured: "height available 213 units"]
  },
  // The framework's own constants [framework: Panels.java], also in a theme sheet's "framework".
  framework: {
    padding: 4, layout_gap: 4, row_gap: 4, column_gap: 2, page_gap: 3, title_gap: 8, line_gap: 1, tab_gap: 2,
    background_padding: 2, icon_size: 17, divider_width: 1, bar: [13, 56], level: [4, 56],
    envelope: [120, 50], min_zoom: 0.6,
  },
});
