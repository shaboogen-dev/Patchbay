/*
 * Shared editor core: undo and redo, as JSON texts of the document.
 *
 *   EC.history({ get: () => document, set: (document) => ..., limit })
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;

  EC.history = ({ get, set, limit }) => {
    const max = limit || 300;
    let undo = [], redo = [], editing = null, made = 0; // editing: the field being typed in (one undo step per field visit); made: steps there have been, less those undone
    let cleared = null; // {redo, made}: the redo steps the last change cleared, and which step that was: drop() of it gives them back
    const step = (from, to) => {
      if (!from.length) return false;
      to.push(JSON.stringify(get()));
      set(JSON.parse(from.pop()));
      made += from === undo ? -1 : 1;
      editing = cleared = null;
      return true;
    };
    const H = {
      get canUndo() { return undo.length > 0; },
      get canRedo() { return redo.length > 0; },
      /** Call before a change; after one, with the document's text before it. */
      snapshot(text) {
        undo.push(text || JSON.stringify(get()));
        if (undo.length > max) undo.shift();
        made++;
        if (redo.length) { cleared = { redo, made }; redo = []; }
      },
      /** Call before a change typed in a field: one step until endField (or another field). True when it made one. */
      field(id) {
        if (editing === id) return false;
        H.snapshot();
        editing = id;
        return true;
      },
      endField() { editing = null; },
      /** Forgets the last step (the change it was for didn't happen): what could be redone before it can be again, and a field's next change is a step of its own. */
      drop() {
        if (!undo.length) return;
        if (cleared && cleared.made === made) { redo = cleared.redo; cleared = null; }
        undo.pop();
        made--;
        editing = null;
      },
      /** For join(): where the steps are now. */
      mark: () => made,
      /** Makes the steps since `mark` one; none when the document is as it was before them. */
      join(mark) {
        while (made - mark > 1 && undo.length > 1) H.drop();
        if (made > mark && undo[undo.length - 1] === JSON.stringify(get())) H.drop();
        editing = null;
      },
      clear() { undo = []; redo = []; made = 0; cleared = null; },
      undo: () => step(undo, redo),
      redo: () => step(redo, undo),
    };
    return H;
  };
})(window);
