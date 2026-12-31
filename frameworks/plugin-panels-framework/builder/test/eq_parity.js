// The designer's port of Nitro: Panel Items' 3-band EQ curve (PPB.EQ3 in layout.js) against the view's own (EqCurve.java):
// the same dB at every frequency of every case Nitro: Panel Items' EqCurveTest writes with --vectors.
//
//   node builder/test/eq_parity.js <vectors.json>
//
// Prints EQ_PARITY_OK (largest difference under 1e-9 dB), or EQ_PARITY_FAIL and exits 1.
"use strict";
const fs = require("fs"), path = require("path"), vm = require("vm");

const layout = path.join(__dirname, "..", "..", "package", "builder", "layout.js");
const ctx = { console };
ctx.globalThis = ctx;
vm.runInNewContext(fs.readFileSync(layout, "utf8"), ctx);
const E = ctx.PPB.EQ3;
const cases = JSON.parse(fs.readFileSync(process.argv[2], "utf8"));
let worst = 0, n = 0;
for (const c of cases) for (const [f, db] of c.db) {
  worst = Math.max(worst, Math.abs(E.db(f, c.low, c.mid, c.high, c.s1, c.s2) - db));
  n++;
}
const ok = n > 0 && worst < 1e-9;
console.log(`${ok ? "EQ_PARITY_OK" : "EQ_PARITY_FAIL"} points: ${n} largest difference: ${worst.toExponential(2)} dB`);
process.exit(ok ? 0 : 1);
