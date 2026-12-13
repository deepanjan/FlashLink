# The artwork of the ninja theme

The drawings that sit behind the screens and inside the widget live here as SVG.
They are the source of truth; the Android VectorDrawables in
`app/src/main/res/drawable/` are generated from them.

## Why SVG

An Android `VectorDrawable` uses the same path syntax as SVG, so a drawing can be
written once as SVG and converted without redrawing anything. A VectorDrawable is
also the right shape for the job: it stays sharp on every screen and costs almost
nothing in memory, which matters because the drawing is behind every screen of the
app.

## The files

| File | Becomes | What it shows |
|---|---|---|
| `a-konoha-scroll.svg` | `art_backdrop_light.xml` | The village in daylight: scroll paper, rooftops, a low sun, wind strokes, leaves. |
| `c-night-village.svg` | `art_backdrop_dark.xml` | The same village at night: a deep sky, a faint moon, embers, lit windows. |
| `widget-pattern.svg` | `art_widget_pattern.xml` | A narrow strip of the same drawing for the bottom of the widget. |

`b-wind-sun.svg` and `d-seal-smoke.svg` are alternates that were drawn and looked
over; they are kept here so the choice can be revisited.

## Changing a drawing

1. Edit the SVG.
2. Run the converter:

   ```powershell
   node tools/artwork/convert.mjs
   ```

3. Build the app.

The converter needs one package:

```powershell
npm install @resvg/resvg-js
```

`@resvg/resvg-js` is used to render a PNG preview of each drawing, so the result can
be looked at without building the app.

## What the converter does

- Circles and rectangles become paths, because a VectorDrawable only has paths.
- A gradient becomes an `aapt:attr` gradient, with the stops converted to Android's
  `0` to `1` offsets.
- The transparency of a group is carried down into the colours of its children.
  Android's resource compiler is not reliable with the alpha of a group, so the
  groups are flattened and the alpha is baked into each colour instead.
- `stroke-opacity` is kept apart from `opacity`, which would otherwise be matched by
  a careless search for the word "opacity" inside "stroke-opacity".
