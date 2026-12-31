// Offline test of the sections' backgrounds (arrange.js: backgrounds, setRowBackground, tidy, and the row changes that
// carry `row_backgrounds`): where each fills, the drawing order (bands, then columns, then rows), a band's only with two
// bands or more, and a row's background staying with its row when rows are added, removed, moved, taken and put.
//
//   node test/core/background_test.js
//
// Prints BACKGROUND_TEST_PASS / _FAIL and exits 0 / 1.
"use strict";
const fs = require("fs"), path = require("path"), vm = require("vm");

const core = path.join(__dirname, "..", "..", "package", "core");
const window = { EditorCore: {} };
vm.runInNewContext(fs.readFileSync(path.join(core, "base.js"), "utf8"), { window, document: {}, navigator: {}, setTimeout, clearTimeout, console });
vm.runInNewContext(fs.readFileSync(path.join(core, "arrange.js"), "utf8"), { window });
const A = window.EditorCore.arrange;

let failed = 0;
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
function check(name, got, want) {
  if (same(got, want)) return;
  failed++;
  console.log(`FAIL ${name}\n  got  ${JSON.stringify(got)}\n  want ${JSON.stringify(want)}`);
}
const copy = (x) => JSON.parse(JSON.stringify(x));
const room = { x: 0, y: 0, w: 100, h: 60 };
const short = (list) => list.map((b) => [b.kind, b.colour, b.x, b.y, b.w, b.h]);

// nothing set: nothing drawn
check("none", A.backgrounds({ columns: [{ rows: [1, 1] }, {}] }, room), []);
check("no spec", A.backgrounds(null, room), []);

// one band: a column's and a row's, the row's after (over) the column's; the rectangles as sections cuts them
{
  const spec = { columns: [{ rows: [1, 2], background: "#112233", row_backgrounds: [null, "Panel Background"] }, { background: "  " }] };
  check("one band", short(A.backgrounds(spec, room)), [["column", "#112233", 0, 0, 50, 60], ["row", "Panel Background", 0, 20, 50, 40]]);
}

// bands: band, then columns, then rows, whatever order they are written in
{
  const spec = { bands: [
    { background: "#000000", columns: [{ rows: [1, 1], row_backgrounds: ["#ff0000"] }, { background: "#00ff00" }] },
    { pin: 20, background: "#0000ff" },
  ] };
  check("bands", short(A.backgrounds(spec, room)), [
    ["band", "#000000", 0, 0, 100, 40], ["band", "#0000ff", 0, 40, 100, 20],
    ["column", "#00ff00", 50, 0, 50, 40], ["row", "#ff0000", 0, 0, 50, 20]]);
}

// a band's background counts only with two bands or more
check("one band object", A.backgrounds({ bands: [{ background: "#123456", columns: [{}] }] }, room), []);

// grain (Designer: Grid): rectangles in units, whole grains of 4
{
  const spec = { columns: [{ background: "#101010" }, {}] };
  check("grain", short(A.backgrounds(spec, { x: 0, y: 0, w: 40, h: 20 }, { grain: 4 })), [["column", "#101010", 0, 0, 20, 20]]);
}

// setRowBackground: one per row, trailing nulls dropped, left out when none is set
{
  const c = { rows: [1, 1, 1] };
  A.setRowBackground(c, 1, " #abcdef ");
  check("set row", c.row_backgrounds, [null, "#abcdef"]);
  A.setRowBackground(c, 1, "");
  check("clear row", c.row_backgrounds, undefined);
}

// adding a row before a row with a background: the background stays with its row
{
  const r = A.addRow(copy({ columns: [{ rows: [1, 1], row_backgrounds: [null, "#aa0000"] }] }), 0, -1, 0);
  check("add row", r.spec.columns[0].row_backgrounds, [null, null, "#aa0000"]);
}

// removing a row: the others keep theirs
{
  const r = A.removeSection(copy({ columns: [{ rows: [1, 1, 1], row_backgrounds: ["#a", "#b", "#c"] }] }), 0, 1, 0);
  check("remove row", r.spec.columns[0].row_backgrounds, ["#a", "#c"]);
}

// moving a row: its background goes with it (dividers stay where they are)
{
  const r = A.moveRow(copy({ columns: [{ rows: [1, 2, 3], row_backgrounds: ["#a"], row_dividers: [false, true] }] }), 0, 0, 2, 0);
  check("move row", r.spec.columns[0].row_backgrounds, [null, null, "#a"]);
  check("move row: dividers stay", r.spec.columns[0].row_dividers, [false, true]);
  check("move row: weights", r.spec.columns[0].rows, [2, 3, 1]);
}

// taking a row out and putting it into another column: its background goes with it
{
  const t = A.takeRow(copy({ columns: [{ rows: [1, 1], row_backgrounds: [null, "#b"] }, { rows: [1, 1] }] }), 0, 1, 0);
  check("take row: piece", t.piece.background, "#b");
  check("take row: left", t.spec.columns[0].row_backgrounds, undefined);
  const p = A.putRow(t.spec, 1, 0, 0, t.piece);
  check("put row", p.spec.columns[1].row_backgrounds, ["#b"]);
}

// a column carries its own background and rows' backgrounds when moved or taken
{
  const r = A.moveColumn(copy({ columns: [{ background: "#a", row_backgrounds: ["#r"] }, { divider: true }] }), 0, 1, 0);
  check("move column", [r.spec.columns[1].background, r.spec.columns[1].row_backgrounds], ["#a", ["#r"]]);
}

// tidy: a background keeps a one-column, one-row spec (it isn't written away); an empty one is dropped
{
  check("tidy keeps", A.tidy(copy({ columns: [{ rows: [1], background: "#a" }] })), { columns: [{ rows: [1], background: "#a" }] });
  check("tidy drops empty", A.tidy(copy({ columns: [{ rows: [1], background: "" }] })), null);
  check("tidy rows", A.tidy(copy({ columns: [{ rows: [1, 1], row_backgrounds: ["", null] }] })), { columns: [{ rows: [1, 1] }] });
}

// two bands folded back to one: the band's background goes to its columns without their own
{
  const r = A.removeBand(copy({ bands: [{ background: "#bb", columns: [{ rows: [1] }, { background: "#cc" }] }, { columns: [{}] }] }), 1);
  const t = A.tidy(r.spec);
  check("fold band", t.columns.map((c) => c.background), ["#bb", "#cc"]);
}

console.log(failed ? `BACKGROUND_TEST_FAIL ${failed}` : "BACKGROUND_TEST_PASS");
process.exit(failed ? 1 : 0);
