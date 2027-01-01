// visible_if and enabled_if as the kit reads them: node test/conditions.js
// Comparisons, all and any, what is left out (and said in Problems), a parameter's kind, values as the plug-in shows
// them, and a container's rules handed to its items. The framework's own reading: tools/dev/offline/ConditionsTest.java.
"use strict";
const path = require("path");
require(path.join(__dirname, "..", "..", "package", "builder", "layout.js"));
const PPB = globalThis.PPB;
let failed = 0;
const is = (what, got, want) => { const ok = JSON.stringify(got) === JSON.stringify(want); if (!ok) failed++; console.log(`${ok ? "OK  " : "FAIL"} ${what}${ok ? "" : `: ${JSON.stringify(got)}, not ${JSON.stringify(want)}`}`); };

const P = (index, name, value, text, more) => Object.assign({ index, id: "P" + index, name, value, text, steps: 0, step_names: [], min_text: "0 %", max_text: "100 %" }, more);
const params = [
  P(1, "Power", 0, "Off", { steps: 2, step_names: ["Off", "On"] }),
  P(2, "Mode", 0.5, "Band", { steps: 3, step_names: ["Low", "Band", "High"] }),
  P(3, "Cutoff", 0.5, "632 Hz", { min_text: "20 Hz", max_text: "20000 Hz" }),
  P(4, "Mix", 0.5, "50 %"),
  P(5, "Odd", 0.5, "x", { min_text: "a", max_text: "b" }),
  P(6, "Shape", 1, "Saw", { steps: 2, step_names: ["Sine", "Saw"] }),
  P(7, "Steps", 0.5, "", { steps: 5 }),
];
const sheet = { sheet: "plugin-panels-parameter-sheet", plugin: { name: "X", vendor: "", format: "VST3" }, parameters: params };
const layout = (...items) => ({ match: { name: "X" }, columns: [{ items }] });
const L = layout({ knob: "Odd", values: { min: -10, max: 10, unit: "dB", curve: { pow: 2 } } });
const all = (...c) => ({ all: c }), any = (...c) => ({ any: c }), c = (param, op, v) => ({ param, [op]: v });

for (const [cond, want] of [
  [c("Power", "on", true), false], [c("Power", "on", false), true], [c("Mode", "is", "band"), true], [c("Mode", "is", "High"), false], [c("Mode", "is_not", "High"), true],
  [c("Mix", "is", 0.5002), true], [c("Mix", "is", 0.51), false], [c("Mix", "is_not", 0.5), false], [c("Mix", "above", 0.5), false], [c("Mix", "above", 0.4), true],
  [c("Mix", "below", 0.5), false], [c("Mix", "below", 0.6), true], [c("Mix", "at_least", 0.5), true], [c("Mix", "at_most", 0.5), true], [c("Mix", "at_most", 0.4), false],
  [c("Mix", "between", [0.5, 0.7]), true], [c("Mix", "between", [0.7, 0.5]), true], [c("Mix", "between", [0.6, 0.7]), false], [c("Steps", "is", 0.6), true], [c("Steps", "is", 0.65), false],
  [c("Gone", "on", true), null], [c("Mode", "is", "Sideways"), null], [c("Mix", "above", 20), null], [c("Mix", "nearly", 1), null], [{ param: "Mix", above: 0, below: 1 }, null], [{ above: 0 }, null],
]) is("holds: " + JSON.stringify(cond), PPB.conditionHolds(L, params, cond), want);

const yes = c("Mix", "is", 0.5), no = c("Power", "on", true), gone = c("Gone", "on", true);
const state = (v, e) => PPB.conditionState(L, params, Object.assign({ text: "A" }, v && { visible_if: v }, e && { enabled_if: e }));
is("all hold", state(all(yes, yes)), null); is("all, one false", state(all(yes, no)), "hidden"); is("any, one true", state(any(yes, no)), null); is("any, none true", state(any(no, no)), "hidden");
is("enabled_if false", state(null, all(no)), "off"); is("both false: hidden", state(all(no), all(no)), "hidden");
is("one parameter missing: shown", state(all(no, gone)), null); is("missing, with any", state(any(no, gone)), null);
for (const bad of ["yes", {}, { all: true }, { all: [], any: [] }, { all: [] }]) is("unreadable is shown: " + JSON.stringify(bad), state(bad), null);

const said = (item) => PPB.validate(layout(item), sheet).map((p) => p.level + " " + p.path.slice(4).join("."));
is("a good rule has no problems", said({ knob: "Mix", visible_if: all(yes), enabled_if: any(no, c("Mode", "is", "Low")) }), []);
for (const [name, rule, at] of [["no such parameter", all(yes, gone), "visible_if.1"], ["no such option", all(c("Mode", "is", "Sideways")), "visible_if.0"], ["unreadable", "yes", "visible_if"], ["two comparisons", all({ param: "Mix", above: 0, below: 1 }), "visible_if.0"], ["empty", all(), "visible_if"]])
  is(name + ": a warning, never an error", said({ knob: "Mix", visible_if: rule }), ["warning " + at]);
const rules = { visible_if: all(yes), enabled_if: all(yes) };
for (const it of [{ row: [{ text: "A" }] }, { canvas: [Object.assign({ box: true, x: 0, y: 0, width: 5, height: 5, background: "Black" }, rules), Object.assign({ line: "horizontal", x: 0, y: 0, width: 5 }, rules)], width: 9, height: 9 }, { view: "a.b", width: 9 }, { envelope: { attack: "Mix" } }, { page: "next" }, { meter: "output" }, { text: "A" }, { dropdown: "Mode" }, { slider: "Mix" }])
  is("taken by " + PPB.kindOf(it), said(Object.assign(it, rules)), []);
is("a spacer takes none", said(Object.assign({ spacer: true }, rules)).every((x) => x.startsWith("error")), true);
is("a column's", PPB.validate({ match: { name: "X" }, columns: [Object.assign({ items: [{ text: "A" }] }, rules)] }, sheet), []);

is("kinds", ["Power", "Mode", "Cutoff", "Shape", "Steps", "Mix"].map((n) => PPB.conditionKind(L, params, n)), ["bool", "enum", "number", "enum", "number", "number"]);
is("a dropdown's choices name a number", PPB.conditionKind(layout({ dropdown: "Mix", choices: [["Dry", 0], ["Wet", 1]] }), params, "Mix"), "enum");
const hz = PPB.conditionScale(L, params, "Cutoff"), db = PPB.conditionScale(L, params, "Odd");
is("the sheet's range, borne out by its texts", [hz.unit, hz.show(0.5), hz.show(hz.read(1000))], ["Hz", 632.46, 1000]);
is("a control's values mapping", [db.unit, db.show(0.5), db.show(db.read(3))], ["dB", -5, 3]);
is("read past the ends", [hz.read(1), hz.read(1e6)], [0, 1]);
is("no mapping known", PPB.conditionScale(layout(), params, "Odd"), null);
is("in words", PPB.conditionWords(L, params, c("Cutoff", "between", [hz.read(100), hz.read(1000)])), "Cutoff is between 100 Hz and 1000 Hz");

const down = (a, b) => { const r = PPB.handDown({ visible_if: a }, [Object.assign({ text: "A" }, b && { visible_if: b })]); return r && r[0].visible_if; };
is("handed down", [down(all(yes)), down(all(yes), all(no)), down(all(yes), any(no)), down(any(yes, no)), down(any(yes, no), all(no)), down(undefined, all(no))],
  [all(yes), all(yes, no), all(yes, no), any(yes, no), null, all(no)]);
is("not to a spacer", PPB.handDown(rules, [{ spacer: true }]), [{ spacer: true }]);
const text = PPB.stringify(layout(Object.assign({ knob: "Mix" }, rules)));
is("written and read the same", JSON.parse(text).columns[0].items[0], Object.assign({ knob: "Mix" }, rules));
console.log(failed ? "CONDITIONS_TEST_FAIL" : "CONDITIONS_TEST_OK");
process.exit(failed ? 1 : 0);
