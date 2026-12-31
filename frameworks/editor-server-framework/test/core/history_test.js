// Offline test of the editor core's undo and redo (history.js): one step per change and per visit to a field, a step
// taken back when its change didn't happen (what could be redone still can be), and several steps made one.
//
//   node test/core/history_test.js
//
// Prints HISTORY_TEST_PASS / _FAIL and exits 0 / 1.
"use strict";
const fs = require("fs"), path = require("path"), vm = require("vm");

const window = { EditorCore: {} };
vm.runInNewContext(fs.readFileSync(path.join(__dirname, "..", "..", "package", "core", "history.js"), "utf8"), { window });

let failed = 0;
function check(name, got, want) {
  if (JSON.stringify(got) === JSON.stringify(want)) return;
  failed++;
  console.log(`FAIL ${name}\n  got  ${JSON.stringify(got)}\n  want ${JSON.stringify(want)}`);
}
/** A history of a document {v}: to(v) changes it in a step, all() the values Undo then Redo go through from here. */
function make(limit) {
  let doc = { v: 0 };
  const H = window.EditorCore.history({ get: () => doc, set: (d) => { doc = d; }, limit });
  const to = (v) => { H.snapshot(); doc.v = v; }, typed = (id, v) => { const fresh = H.field(id); doc.v = v; return fresh; };
  const all = () => { const out = [[], []]; while (H.undo()) out[0].push(doc.v); while (H.redo()) out[1].push(doc.v); return out; };
  return { H, to, typed, all, v: () => doc.v, set: (v) => { doc.v = v; } };
}

{ const h = make(); h.to(1); h.to(2); h.to(3); check("a step per change", h.all(), [[2, 1, 0], [1, 2, 3]]); }
{ const h = make(); h.to(1); h.to(2); h.H.undo(); h.to(5); check("a change after Undo clears Redo", [h.H.canRedo, h.all()], [false, [[1, 0], [1, 5]]]); }

// a step taken back
{ const h = make(); h.to(1); h.to(2); h.to(3); h.H.undo(); h.H.undo(); h.H.snapshot(); h.H.drop();
  check("a step taken back: Redo is there again", [h.v(), h.H.canRedo, h.all()], [1, true, [[0], [1, 2, 3]]]); }
{ const h = make(); h.to(1); h.to(2); h.H.undo(); h.H.snapshot(); h.H.snapshot(); h.H.drop(); check("the second of two taken back: no Redo yet", h.H.canRedo, false); h.H.drop(); check("then the first: Redo", h.H.canRedo, true); }
{ const h = make(); h.to(1); h.to(2); h.H.undo(); h.to(3); h.to(4); h.H.drop(); h.set(3); check("one that had nothing to redo gives nothing back", [h.H.canRedo, h.all()], [false, [[1, 0], [1, 3]]]); }
{ const h = make(); h.to(1); h.to(2); h.H.undo(); h.to(3); h.H.undo(); h.H.redo(); h.H.drop(); check("undone and redone since: the old Redo is gone for good", h.H.canRedo, false); }
{ const h = make(); h.H.drop(); check("nothing to take back", [h.H.canUndo, h.H.mark()], [false, 0]); }
{ const h = make(); h.to(1); h.to(2); h.H.undo(); h.H.snapshot(); h.H.clear(); h.H.snapshot(); h.H.drop(); check("cleared: no Redo comes back", [h.H.canUndo, h.H.canRedo], [false, false]); }

// typing in a field
{ const h = make(); check("one step per visit", [h.typed("x", 1), h.typed("x", 2), h.typed("y", 3), h.typed("x", 4)], [true, false, true, true]); check("and Undo by visits", h.all()[0], [3, 2, 0]); }
{ const h = make(); h.typed("x", 1); h.H.endField(); check("left and entered again: a step of its own", h.typed("x", 2), true); }
{ const h = make(); h.typed("x", 7); h.H.drop(); h.set(0); check("the first value taken back: the next in the same visit is a step", [h.typed("x", 4), h.all()[0]], [true, [0]]); }

// several made one
{ const h = make(); h.to(1); const m = h.H.mark(); h.to(2); h.to(3); h.to(4); h.H.join(m); check("steps made one", h.all(), [[1, 0], [1, 4]]); }
{ const h = make(); h.to(1); h.to(2); h.H.undo(); const m = h.H.mark(); h.to(5); h.to(1); h.H.join(m); check("steps that end where they began: none, and Redo stays", [h.H.canRedo, h.all()], [true, [[0], [1, 2]]]); }
{ const h = make(2); for (let i = 1; i < 5; i++) h.to(i); check("only the last ones are kept", h.all(), [[3, 2], [3, 4]]); }

console.log("HISTORY_TEST_" + (failed ? "FAIL" : "PASS"));
process.exit(failed ? 1 : 0);
