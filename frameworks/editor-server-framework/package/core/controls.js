/*
 * Shared editor core: Bitwig's controls, drawn for a preview with HTML and SVG (none of Bitwig's files). Sizes
 * are in CSS pixels; a preview that draws in another unit scales the whole. A `font` is {css, height}: the CSS
 * of the text and its line's height (EC.theme.font). What a drawing isn't given, it takes from the theme
 * (EC.theme).
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const { isNum, el } = EC;

  const NS = "http://www.w3.org/2000/svg";
  let gradientId = 0;

  const draw = EC.draw = {
    /** A div with a class and an inline style. */
    box(cls, style) {
      const e = el("div", cls);
      if (style) e.setAttribute("style", style);
      return e;
    },

    svg(w, h, inner) {
      const s = document.createElementNS(NS, "svg");
      s.setAttribute("width", w);
      s.setAttribute("height", h);
      s.setAttribute("viewBox", `0 0 ${w} ${h}`);
      s.innerHTML = inner;
      return s;
    },

    /** A colour lighter (amount > 0) or darker by up to `amount`, as #rrggbb. */
    shade(hex, amount) {
      const n = parseInt(hex.slice(1, 7), 16);
      const f = (c) => Math.round(amount >= 0 ? c + (255 - c) * amount * 0.5 : c * (1 + amount * 0.5));
      const r = f((n >> 16) & 255), g = f((n >> 8) & 255), b = f(n & 255);
      return "#" + [r, g, b].map((c) => Math.max(0, Math.min(255, c)).toString(16).padStart(2, "0")).join("");
    },

    /** `b` mixed into `a` by t, as #rrggbb. */
    mix(a, b, t) {
      const rgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
      const x = rgb(a), y = rgb(b);
      return "#" + x.map((v, i) => Math.round(v + (y[i] - v) * t).toString(16).padStart(2, "0")).join("");
    },

    /** One line of text, its whole length, as high as its font's line. */
    text(text, font, colour) {
      const e = draw.box("pv-text", font.css + `height:${font.height}px;line-height:${font.height}px;color:${colour};`);
      e.textContent = text;
      return e;
    },

    /** `node` centred in a line of a fixed width and/or height; the node itself when neither is given. */
    fixed(node, width, height) {
      if (!(width > 0) && !(height > 0)) return node;
      const line = el("div", "pv-fix");
      if (width > 0) line.style.width = width + "px";
      if (height > 0) line.style.height = height + "px";
      line.append(node);
      return line;
    },

    /** A placeholder for one of Bitwig's icons. */
    icon(size, title) {
      const i = draw.box("pv-icon", `width:${size}px;height:${size}px`);
      if (title) i.title = title;
      return i;
    },

    /**
     * A knob in a w x h box: track ring, value arc from the minimum, body and pointer. `geo`, when the theme's
     * geometry is known: {inner, arc, arcWidth, h} (radii, the arc's width, the box's height); else the
     * theme's fractions. `style`: {arc, track, body, edge, pointer, gradient}. The svg's data-ring-top and
     * data-centre are the ring's outer edge and the centre in the box, for guides.
     */
    knob(w, h, value, geo, style) {
      const D = EC.theme.defaults, K = EC.theme.knob, S = style || {};
      const size = Math.min(w, h), cx = w / 2, cy = geo ? geo.h / 2 : h / 2;
      const ro = geo ? geo.arc : size * K.outer, ri = geo ? geo.inner : size * K.inner;
      const ring = Math.max(1, geo ? geo.arcWidth : size * K.ring), pw = Math.max(1, size * K.pointer);
      const top = S.body ? draw.shade(S.body, S.gradient || 0) : D.knobTop, bottom = S.body ? draw.shade(S.body, -(S.gradient || 0)) : D.knobBottom;
      const a0 = 135, sweep = 270;
      const pt = (deg, rad) => [cx + rad * Math.cos((deg * Math.PI) / 180), cy + rad * Math.sin((deg * Math.PI) / 180)];
      const arc = (from, to, rad) => {
        const [x1, y1] = pt(from, rad), [x2, y2] = pt(to, rad);
        return `M${x1.toFixed(2)} ${y1.toFixed(2)} A${rad} ${rad} 0 ${to - from > 180 ? 1 : 0} 1 ${x2.toFixed(2)} ${y2.toFixed(2)}`;
      };
      const v = isNum(value) ? Math.max(0, Math.min(1, value)) : 0;
      const end = a0 + sweep * v;
      const [px, py] = pt(end, ri * 0.92);
      const [qx, qy] = pt(end, ri * 0.35);
      const g = "kg" + gradientId++;
      const s = draw.svg(w, h,
        `<defs><linearGradient id="${g}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${top}"/><stop offset="1" stop-color="${bottom}"/></linearGradient></defs>` +
        `<path d="${arc(a0, a0 + sweep, ro)}" stroke="${S.track || D.knobTrack}" stroke-width="${ring}" fill="none"/>` +
        (v > 0.002 ? `<path d="${arc(a0, end, ro)}" stroke="${S.arc || D.knobArc}" stroke-width="${ring}" fill="none"/>` : "") +
        `<circle cx="${cx}" cy="${cy}" r="${ri.toFixed(2)}" fill="url(#${g})" stroke="${S.edge || D.knobEdge}" stroke-width="0.7"/>` +
        `<line x1="${qx.toFixed(2)}" y1="${qy.toFixed(2)}" x2="${px.toFixed(2)}" y2="${py.toFixed(2)}" stroke="${S.pointer || D.pointer}" stroke-width="${pw.toFixed(2)}" stroke-linecap="round"/>`);
      s.dataset.ringTop = String(cy - ro - ring / 2); // the arc's radius taken as its stroke's centre line
      s.dataset.centre = String(cy);
      return s;
    },

    /** A dropdown's closed face, at least `minWidth` wide or exactly `width`. */
    dropdown(text, { width, minWidth, height, font, cls }) {
      const D = EC.theme.defaults;
      const d = draw.box("pv-dropdown" + (cls || ""), `height:${height}px;` + (width ? `width:${width}px;` : `min-width:${minWidth}px;`) +
        `background:linear-gradient(${D.dropTop},${D.dropBottom});border-color:${D.dropBorder};color:${D.dropText};` + font.css);
      d.append(el("div", "pv-ddtext", text), el("div", "pv-caret", "▾"));
      return d;
    },

    /** A toggle button: a text, or a node (an icon) in place of it. */
    toggle(content, { on, width, height, font, cls }) {
      const D = EC.theme.defaults;
      const b = draw.box("pv-button" + (on ? " on" : "") + (cls || ""), `height:${height}px;` + (isNum(width) ? `width:${width}px;` : "") +
        font.css + `--on:${D.buttonOn};--off:${D.buttonOff};`);
      b.append(content);
      return b;
    },

    /**
     * Bitwig's button group chooser (dBE): one toggle button per name in `names`, the `current` one lit, stacked
     * (`vertical`) or side by side. Each button is `cellWidth` x `cellHeight`; `spacing` apart along the list (Bitwig's
     * default style: -1, neighbours sharing a border). `width` / `height`: the whole list's, when given (what is left
     * past the last button stays empty, as in Bitwig). `cls`: the buttons' look (as a toggle's).
     */
    options({ names, current, vertical, cellWidth, cellHeight, spacing, width, height, font, cls }) {
      const list = draw.box("pv-options" + (vertical ? " stacked" : ""), (isNum(width) ? `width:${width}px;` : "") + (isNum(height) ? `height:${height}px;` : ""));
      names.forEach((name, i) => {
        const b = draw.toggle(String(name), { on: i === current, width: cellWidth, height: cellHeight, font, cls });
        if (i > 0) b.style[vertical ? "marginTop" : "marginLeft"] = spacing + "px";
        b.style.position = "relative";
        list.append(b);
      });
      return list;
    },

    /** A parameter row: name, bar, value text. `amount` 0 to 1. */
    slider({ name, amount, text, style, font }) {
      const row = draw.box("pv-slider", style + font.css);
      const bar = el("div", "pv-sliderbar");
      bar.append(draw.box("pv-sliderfill", `width:${(amount * 100).toFixed(1)}%`));
      row.append(el("div", "pv-slidername", name), bar, el("div", "pv-slidervalue", text));
      return row;
    },

    /**
     * A number field (Bitwig's value field): a box with the value as text, dragged or typed. `look`: "white" (Bitwig's
     * light panel field, the default), "normal" or "display" (inside a display); `bar`: the value bar (`amount` 0 to 1),
     * `barEdge` "left" (the default: Bitwig's field's own bar, an upright strip at the left), "bottom" or "top" (the
     * same strip lying along that edge); `align`: "left", "center" or "right" (the default). `colour`: the
     * text's, when given. The looks' colours are the theme colours Bitwig's field styles use; the text stands 5 units in
     * from each side, 4 more on the left beside an upright bar. The bar (dNN.TMF) is 3 units thick and 3 in from the
     * edges: Grey 4, with the value from its start in the text colour given, else the accent.
     */
    number({ text, amount, look, bar, barEdge, align, width, height, font, colour }) {
      const T = EC.theme, L = NUMBER_LOOKS[look] || NUMBER_LOOKS.white;
      const named = (n) => n === ACCENT ? T.colour("Accent") || T.colour("Accent (default)") : T.colour(n);
      const bg = named(L.bgName) || L.bg, fg = colour || named(L.textName) || L.text, barred = bar !== false && isNum(amount);
      const upright = barEdge !== "bottom" && barEdge !== "top";
      const f = draw.box("pv-number fa-" + (align === "left" || align === "center" ? align : "right"),
        `width:${width}px;height:${height}px;background:${bg};color:${fg};` + (barred && upright ? "padding-left:9px;" : "") + font.css);
      f.append(el("div", "pv-numbertext", text));
      if (barred) {
        const v = (Math.max(0, Math.min(1, amount)) * 100).toFixed(1) + "%";
        const track = draw.box("pv-numberbar " + (upright ? "upright" : "lying at-" + barEdge), `background:${T.colour("Grey 4") || "#3d3d3d"}`);
        track.append(draw.box("pv-numberfill", (upright ? `height:${v};` : `width:${v};`) + `background:${colour || named(ACCENT) || "#ff8713"}`));
        f.append(track);
      }
      return f;
    },

    /**
     * A fader (Bitwig's slider): a track with the value filled from its start (left, or the bottom when `vertical`)
     * and a handle at the value, in a w x h box. [approx: track and handle widths]
     */
    fader({ amount, vertical, width, height, colour }) {
      const D = EC.theme.defaults, v = isNum(amount) ? Math.max(0, Math.min(1, amount)) : 0.5;
      const s = draw.box("pv-fader" + (vertical ? " vertical" : ""), `width:${width}px;height:${height}px`);
      const track = draw.box("pv-fadertrack");
      track.append(draw.box("pv-faderfill", (vertical ? `height:${(v * 100).toFixed(1)}%;` : `width:${(v * 100).toFixed(1)}%;`) + `background:${colour || D.knobArc}`));
      s.append(track, draw.box("pv-faderhandle", vertical ? `bottom:calc(${(v * 100).toFixed(1)}% - 2px)` : `left:calc(${(v * 100).toFixed(1)}% - 2px)`));
      return s;
    },

    /**
     * A level meter as Bitwig draws it (its meter widget, one per channel): "bar", its VU meter (two channels side by
     * side, each with its peak line), at sample levels. Any other style is drawn as the bar.
     */
    meter(style, w, h) {
      const m = draw.box("pv-meterbars", `width:${w}px;height:${h}px`), half = w / 2;
      m.append(draw.svg(w, h, meterChannel(0, half, h, meterPos(dB(-10)), meterPos(dB(-6))) + meterChannel(half, w - half, h, meterPos(dB(-12)), meterPos(dB(-8)))));
      return m;
    },

    /** One channel of Bitwig's plain meter widget (the "level" style): its value as it is, 0 to 1, no peak line; `value` a sample level. */
    level(w, h, value) {
      const m = draw.box("pv-meterbar pv-level", `width:${w}px;height:${h}px`);
      m.append(draw.svg(w, h, meterChannel(0, w, h, isFinite(value) ? value : 0.3, null)));
      return m;
    },

    /**
     * An envelope display: `points` [[x, y]] in the box, `bottom` the y of the zero line. The shape is filled
     * (`fill`, else the line colour at 20%) and outlined, with a dot on each point after the first. No points:
     * the display only.
     */
    envelope(w, h, { points, bottom, line, fill, background, dots, width, dot }) {
      const node = draw.box("pv-envelope", `width:${w}px;height:${h}px`);
      let inner = background ? `<rect x="0" y="0" width="${w}" height="${h}" fill="${background}"/>` : "";
      if (points) {
        const d = points.map(([x, y], i) => `${i ? "L" : "M"}${x.toFixed(2)} ${y.toFixed(2)}`).join(" ");
        const area = `${d} L${points[points.length - 1][0].toFixed(2)} ${bottom} L${points[0][0].toFixed(2)} ${bottom} Z`;
        inner += `<path d="${area}" fill="${fill || line}" fill-opacity="${fill ? 1 : 0.2}"/>`;
        inner += `<path d="${d}" fill="none" stroke="${line}" stroke-width="${width}" stroke-linejoin="round"/>`;
        if (dots) for (const [x, y] of points.slice(1)) inner += `<circle cx="${x.toFixed(2)}" cy="${y.toFixed(2)}" r="${dot}" fill="${line}"/>`;
      }
      node.append(draw.svg(w, h, inner));
      return node;
    },

    /** A device's frame and left strip (power button, name); the body goes after them. */
    device(name, stripWidth) {
      const D = EC.theme.defaults;
      const device = el("div", "pv-device"), strip = draw.box("pv-strip", `width:${stripWidth}px;background:${D.strip}`);
      strip.append(el("div", "pv-power"), el("div", "pv-vname", name));
      device.append(strip, draw.box("pv-stripsep", `background:${D.frame}`));
      return device;
    },
  };

  // a number field's looks: background and text, the theme's colour names first [approx]
  // Bitwig's number-field styles (egs): white is its Default style (a field's Field background and Dark Text), normal
  // its Display style (Display Background, the accent), display its Inside Display style (no background, the accent)
  const ACCENT = "@accent"; // the theme's accent: its Accent, else Accent (default)
  const NUMBER_LOOKS = {
    white: { bgName: "Field background", bg: "#d1d1d1", textName: "Dark Text", text: "#000000" },
    normal: { bgName: "Display Background", bg: "#1c1c1c", textName: ACCENT, text: "#ff8713" },
    display: { bgName: "", bg: "transparent", textName: ACCENT, text: "#ff8713" },
  };

  // ---------- Bitwig's meter widget (aEJ) [exact: its scale, colours and stops; the levels shown are samples] ----------
  const dB = (d) => Math.pow(10, d / 20);
  /** A gain's place on the meter, 0 to 1: Bitwig's curve, full scale at +6 dB (0 dB at 0.877). */
  function meterPos(gain) {
    const s = Math.abs(gain) * 0.5;
    return Math.max(0, Math.min(1, Math.pow(s, 1 / (2.6 + 3.4 * Math.pow(s, 0.3333)))));
  }
  const METER_EDGE = 0.07, METER_0 = meterPos(1), METER_16 = meterPos(dB(-16)), METER_20 = meterPos(dB(-20));
  let meterIds = 0;
  /** A theme colour by name, as #rrggbb, else `fallback`. */
  function themeColour(name, fallback) {
    const v = EC.theme.colours && EC.theme.colours[name.toLowerCase()];
    return typeof v === "string" && /^#[0-9a-f]{6}/i.test(v) ? v.slice(0, 7) : fallback;
  }
  /** `hex` with its hue turned by `dh` degrees and its saturation and brightness moved by `ds` and `db` (0 to 1), as Bitwig's colour does. */
  function shift(hex, dh, ds, db) {
    const n = parseInt(hex.slice(1, 7), 16), r = (n >> 16 & 255) / 255, g = (n >> 8 & 255) / 255, b = (n & 255) / 255;
    const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
    let h = d === 0 ? 0 : max === r ? ((g - b) / d) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
    h = ((h * 60 + dh) % 360 + 360) % 360;
    const s = Math.max(0, Math.min(1, (max ? d / max : 0) + ds)), v = Math.max(0, Math.min(1, max + db));
    const f = (k) => { const x = (k + h / 60) % 6; return v - v * s * Math.max(0, Math.min(x, 4 - x, 1)); };
    return "#" + [f(5), f(3), f(1)].map((c) => Math.round(c * 255).toString(16).padStart(2, "0")).join("");
  }
  /**
   * One channel: Grey 3 behind, the level filled from the bottom with Bitwig's gradient over the whole height (Meter
   * Clipping above 0 dB, Meter Red down to -16 dB, Meter Yellow to -20 dB, Meter Normal below, darker at the bottom; each
   * change blended over 0.07 of the height), and the peak as a line in the same gradient.
   */
  function meterChannel(x, w, h, value, peak) {
    const id = `pv-meter-${++meterIds}`;
    const normal = themeColour("Meter Normal", "#8ccb2a"), yellow = themeColour("Meter Yellow", "#ffde42");
    const red = themeColour("Meter Red", "#ff8b00"), clip = themeColour("Meter Clipping", "#ff0000");
    const stops = [[0, clip], [1 - METER_0 - METER_EDGE, clip], [1 - METER_0 + METER_EDGE, red], [1 - METER_16 - METER_EDGE, red],
      [1 - METER_20 - METER_EDGE, yellow], [1 - METER_16 + METER_EDGE, yellow], [1 - METER_20 + METER_EDGE, normal], [0.8, normal], [1, shift(normal, 40, -0.1, -0.3)]]
      .map(([t, c]) => `<stop offset="${Math.max(0, Math.min(1, t)).toFixed(4)}" stop-color="${c}"/>`).join("");
    const top = (1 - value) * h, line = Math.max(1, 2 / 1.5); // the peak line: 2 px at Bitwig's 150%
    let out = `<defs><linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="0" y2="${h}">${stops}</linearGradient></defs>` +
      `<rect x="${x.toFixed(2)}" y="0" width="${w.toFixed(2)}" height="${h}" fill="${themeColour("Grey 3", "#323232")}"/>` +
      `<rect x="${x.toFixed(2)}" y="${top.toFixed(2)}" width="${w.toFixed(2)}" height="${(h - top).toFixed(2)}" fill="url(#${id})"/>`;
    if (peak !== null && peak > value) out += `<rect x="${x.toFixed(2)}" y="${((1 - peak) * h).toFixed(2)}" width="${w.toFixed(2)}" height="${line.toFixed(2)}" fill="url(#${id})"/>`;
    return out;
  }
})(window);
