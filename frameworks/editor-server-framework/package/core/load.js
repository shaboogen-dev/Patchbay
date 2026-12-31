/*
 * Shared editor core: loads its scripts, in order, from this file's own folder. A page includes core.css and
 * this file, with plain <script> and <link> tags (not modules: browsers block modules opened from disk), and
 * then its own scripts, which find everything in window.EditorCore.
 */
(function () {
  "use strict";
  const at = document.currentScript.src.replace(/[^/]*$/, "");
  for (const f of ["base.js", "history.js", "default-theme.js", "theme.js", "controls.js", "fields.js", "panes.js", "surface.js", "arrange.js", "canvas.js", "editor.js", "window.js"])
    document.write('<script src="' + at.replace(/"/g, "%22") + f + '"><\/script>');
})();
