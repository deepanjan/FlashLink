/*
 * Turns the theme artwork SVGs into Android VectorDrawables, and renders a
 * PNG preview of each one.
 *
 * Android's VectorDrawable uses the same path syntax as SVG, so the geometry
 * carries over untouched. What has to change is the wrapper: circles and
 * rectangles become paths, fills that point at a gradient become an
 * aapt:attr gradient element, and the transparency of a group is carried down
 * into the colours of its children.
 *
 * Run with:  node tools/artwork/convert.mjs
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const svgDir = path.join(here, 'svg');
const outDir = path.join(here, '..', '..', 'app', 'src', 'main', 'res', 'drawable');
const previewDir = path.join(here, 'preview');

function hexToArgb(hex, opacity) {
  let h = hex.replace('#', '');
  if (h.length === 3) h = h.split('').map(c => c + c).join('');
  const r = h.slice(0, 2), g = h.slice(2, 4), b = h.slice(4, 6);
  const a = Math.round(Math.max(0, Math.min(1, opacity)) * 255);
  return `#${a.toString(16).padStart(2, '0').toUpperCase()}${r}${g}${b}`.toUpperCase();
}

function circlePath(cx, cy, r) {
  return `M${cx - r},${cy} a${r},${r} 0 1,0 ${2 * r},0 a${r},${r} 0 1,0 ${-2 * r},0 Z`;
}

function rectPath(x, y, w, h, rx) {
  if (!rx) return `M${x},${y} h${w} v${h} h${-w} Z`;
  return `M${x + rx},${y} h${w - 2 * rx} a${rx},${rx} 0 0,1 ${rx},${rx} v${h - 2 * rx} ` +
    `a${rx},${rx} 0 0,1 ${-rx},${rx} h${-(w - 2 * rx)} a${rx},${rx} 0 0,1 ${-rx},${-rx} ` +
    `v${-(h - 2 * rx)} a${rx},${rx} 0 0,1 ${rx},${-rx} Z`;
}

function parseGradients(svg) {
  const grads = {};
  const re = /<(linear|radial)Gradient([^>]*)>([\s\S]*?)<\/\1Gradient>/g;
  let m;
  while ((m = re.exec(svg))) {
    const attrs = m[2];
    const body = m[3];
    const attr = (n) => {
      const a = new RegExp(`${n}="([^"]+)"`).exec(attrs);
      return a ? a[1] : null;
    };
    const stops = [];
    const sre = /<stop([^>]*)\/>/g;
    let s;
    while ((s = sre.exec(body))) {
      const off = /offset="([^"]+)"/.exec(s[1]);
      const col = /stop-color="([^"]+)"/.exec(s[1]);
      const op = /stop-opacity="([^"]+)"/.exec(s[1]);
      const raw = off ? off[1] : '0';
      // SVG allows "55%" as well as "0.55"; Android wants a plain float.
      const offset = raw.endsWith('%') ? parseFloat(raw) / 100 : parseFloat(raw);
      stops.push({
        offset,
        color: col ? col[1] : '#000000',
        opacity: op ? parseFloat(op[1]) : 1,
      });
    }
    grads[attr('id')] = {
      kind: m[1],
      stops,
      x1: attr('x1'), y1: attr('y1'), x2: attr('x2'), y2: attr('y2'),
      cx: attr('cx'), cy: attr('cy'), r: attr('r'),
    };
  }
  return grads;
}

function itemsXml(stops, extraAlpha) {
  const a = extraAlpha === undefined ? 1 : extraAlpha;
  return stops
    .map(st => `                    <item android:offset="${st.offset.toFixed(3)}" android:color="${hexToArgb(st.color, st.opacity * a)}" />`)
    .join('\n');
}

function linearGradientXml(grad, vbW, vbH, extraAlpha) {
  return `                <gradient
                    android:type="linear"
                    android:startX="${(parseFloat(grad.x1 || '0') * vbW).toFixed(1)}"
                    android:startY="${(parseFloat(grad.y1 || '0') * vbH).toFixed(1)}"
                    android:endX="${(parseFloat(grad.x2 || '0') * vbW).toFixed(1)}"
                    android:endY="${(parseFloat(grad.y2 || '0') * vbH).toFixed(1)}">
${itemsXml(grad.stops, extraAlpha)}
                </gradient>`;
}

function radialGradientXml(grad, shape, extraAlpha) {
  // A radial gradient in SVG is placed on the shape it fills. Android wants
  // the centre and the radius in user units, so the shape's own box is used.
  const gx = grad.cx === null ? 0.5 : parseFloat(grad.cx);
  const gy = grad.cy === null ? 0.5 : parseFloat(grad.cy);
  const gr = grad.r === null ? 0.5 : parseFloat(grad.r);
  const cx = shape.minX + (shape.maxX - shape.minX) * gx;
  const cy = shape.minY + (shape.maxY - shape.minY) * gy;
  const rx = (shape.maxX - shape.minX) * gr;
  const ry = (shape.maxY - shape.minY) * gr;
  return `                <gradient
                    android:type="radial"
                    android:centerX="${cx.toFixed(1)}"
                    android:centerY="${cy.toFixed(1)}"
                    android:gradientRadius="${Math.max(rx, ry).toFixed(1)}">
${itemsXml(grad.stops, extraAlpha)}
                </gradient>`;
}

function attr(el, n) {
  // The attribute has to start at the beginning of the string or after a
  // space, so that "opacity" does not also match "stroke-opacity".
  const a = new RegExp(`(?:^|\\s)${n}="([^"]*)"`).exec(el);
  return a ? a[1] : null;
}

function convert(svgFile, outFile, widthDp, heightDp) {
  const svg = fs.readFileSync(svgFile, 'utf8');
  const grads = parseGradients(svg);
  const vb = /viewBox="0 0 (\d+) (\d+)"/.exec(svg);
  const vbW = vb ? parseFloat(vb[1]) : 1080;
  const vbH = vb ? parseFloat(vb[2]) : 1920;

  const body = svg.replace(/<defs>[\s\S]*?<\/defs>/, '');

  const out = [];
  // Each stack entry holds the attributes a group lends to its children.
  const stack = [{
    fill: undefined, stroke: undefined, strokeWidth: undefined,
    strokeOpacity: undefined, strokeLineCap: undefined, alpha: 1,
  }];
  const top = () => stack[stack.length - 1];

  const tagRe = /<(\/?)(g|rect|circle|path)\b([^>]*?)(\/?)>/g;
  let m;
  while ((m = tagRe.exec(body))) {
    const closing = m[1] === '/';
    const tag = m[2];
    const attrs = m[3];

    if (tag === 'g') {
      if (closing) {
        if (stack.length > 1) stack.pop();
        continue;
      }
      const parent = top();
      // The alpha of a group is carried down into the colours of its
      // children. Android's resource compiler is not reliable with the alpha
      // of a group, so the groups are flattened instead.
      const groupAlpha = parent.alpha *
        (attr(attrs, 'opacity') !== null ? parseFloat(attr(attrs, 'opacity')) : 1);
      stack.push({
        fill: attr(attrs, 'fill') ?? parent.fill,
        stroke: attr(attrs, 'stroke') ?? parent.stroke,
        strokeWidth: attr(attrs, 'stroke-width') ?? parent.strokeWidth,
        strokeOpacity: attr(attrs, 'stroke-opacity') ?? parent.strokeOpacity,
        strokeLineCap: attr(attrs, 'stroke-linecap') ?? parent.strokeLineCap,
        alpha: groupAlpha,
      });
      continue;
    }

    const inherited = top();
    const fill = attr(attrs, 'fill') ?? inherited.fill;
    // A shape may carry its own opacity, which multiplies into every colour.
    const shapeOpacity = attr(attrs, 'opacity') !== null ? parseFloat(attr(attrs, 'opacity')) : 1;
    const groupAlpha = inherited.alpha;
    const fillOpacity = (attr(attrs, 'fill-opacity') !== null ? parseFloat(attr(attrs, 'fill-opacity')) : 1) * shapeOpacity * groupAlpha;
    const stroke = attr(attrs, 'stroke') ?? inherited.stroke;
    const strokeOpacity = (attr(attrs, 'stroke-opacity') ?? inherited.strokeOpacity ?? 1) * shapeOpacity * groupAlpha;
    const strokeWidth = attr(attrs, 'stroke-width') ?? inherited.strokeWidth;
    const strokeLineCap = attr(attrs, 'stroke-linecap') ?? inherited.strokeLineCap;

    let d;
    let shape;
    if (tag === 'rect') {
      const x = parseFloat(attr(attrs, 'x') || '0');
      const y = parseFloat(attr(attrs, 'y') || '0');
      const w = parseFloat(attr(attrs, 'width') || '0');
      const h = parseFloat(attr(attrs, 'height') || '0');
      d = rectPath(x, y, w, h, parseFloat(attr(attrs, 'rx') || '0'));
      shape = { minX: x, minY: y, maxX: x + w, maxY: y + h };
    } else if (tag === 'circle') {
      const cx = parseFloat(attr(attrs, 'cx') || '0');
      const cy = parseFloat(attr(attrs, 'cy') || '0');
      const r = parseFloat(attr(attrs, 'r') || '0');
      d = circlePath(cx, cy, r);
      shape = { minX: cx - r, minY: cy - r, maxX: cx + r, maxY: cy + r };
    } else {
      d = attr(attrs, 'd');
      if (!d) continue;
      shape = { minX: 0, minY: 0, maxX: vbW, maxY: vbH };
    }

    const gradRef = fill && fill.startsWith('url(#') ? fill.slice(5, -1) : null;
    const solidFill = fill && fill !== 'none' && !gradRef ? fill : null;

    const lines = [];
    lines.push('            <path');
    lines.push(`                android:pathData="${d}"`);
    if (gradRef && grads[gradRef]) {
      lines.push(`                android:fillAlpha="${fillOpacity}">`);
      lines.push('                <aapt:attr name="android:fillColor">');
      lines.push(grads[gradRef].kind === 'radial'
        ? radialGradientXml(grads[gradRef], shape, fillOpacity)
        : linearGradientXml(grads[gradRef], vbW, vbH, fillOpacity));
      lines.push('                </aapt:attr>');
      lines.push('            </path>');
    } else {
      lines.push(`                android:fillColor="${solidFill ? hexToArgb(solidFill, parseFloat(fillOpacity)) : '#00000000'}"`);
      if (stroke && stroke !== 'none') {
        lines.push(`                android:strokeColor="${hexToArgb(stroke, parseFloat(strokeOpacity))}"`);
        lines.push(`                android:strokeWidth="${strokeWidth || '1'}"`);
        if (strokeLineCap) lines.push(`                android:strokeLineCap="${strokeLineCap}"`);
      }
      lines.push('            />');
    }
    out.push(lines.join('\n'));
  }

  const xml = `<?xml version="1.0" encoding="utf-8"?>
<!--
    The artwork of the ninja theme.

    It is a VectorDrawable rather than a picture, so it stays sharp on every
    screen and costs almost nothing in memory.

    Generated from tools/artwork/svg by tools/artwork/convert.mjs.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="${widthDp}dp"
    android:height="${heightDp}dp"
    android:viewportWidth="${vbW}"
    android:viewportHeight="${vbH}">
${out.join('\n')}
</vector>
`;
  fs.writeFileSync(outFile, xml);
  console.log(`${path.basename(svgFile)} -> ${path.basename(outFile)}  ${(xml.length / 1024).toFixed(1)} KB`);
}

const pairs = [
  ['a-konoha-scroll.svg', 'art_backdrop_light.xml', 360, 640],
  ['c-night-village.svg', 'art_backdrop_dark.xml', 360, 640],
  ['widget-pattern.svg', 'art_widget_pattern.xml', 360, 72],
];

fs.mkdirSync(outDir, { recursive: true });
for (const [s, d, w, h] of pairs) {
  convert(path.join(svgDir, s), path.join(outDir, d), w, h);
}

// A preview of every drawing, so the result can be looked at without a build.
try {
  const { Resvg } = await import('@resvg/resvg-js');
  fs.mkdirSync(previewDir, { recursive: true });
  for (const file of fs.readdirSync(svgDir).filter(f => f.endsWith('.svg'))) {
    const svg = fs.readFileSync(path.join(svgDir, file), 'utf8');
    const png = new Resvg(svg, { fitTo: { mode: 'width', value: 720 } })
      .render().asPng();
    fs.writeFileSync(path.join(previewDir, file.replace(/\.svg$/, '.png')), png);
    console.log(`preview: ${file.replace(/\.svg$/, '.png')}`);
  }
} catch {
  console.log('no preview written: run "npm install @resvg/resvg-js" to enable it');
}
console.log('done');
