// Gráficos SVG leves (sem bibliotecas). Redesenham ao redimensionar o contêiner.
import { esc, hours, showTip, hideTip } from './ui.js';

function niceMax(v) {
  if (v <= 0) return 60;
  const h = v / 60;
  const steps = [1, 2, 4, 5, 8, 10, 12, 16, 20, 24, 30, 40, 50, 60, 80, 100, 120, 160, 200, 250, 300, 400, 500, 800, 1000];
  const top = steps.find((s) => s >= h) ?? Math.ceil(h / 100) * 100;
  return top * 60;
}

function responsive(el, draw) {
  let last = 0;
  const run = () => {
    const w = Math.round(el.clientWidth);
    if (w && w !== last) { last = w; draw(w); }
  };
  run();
  const ro = new ResizeObserver(run);
  ro.observe(el);
}

/**
 * Barras empilhadas.
 * data: [{ label, sub?, values: { key: minutos } }]; series: [{ key, label, color }]
 */
export function stackedBars(el, data, series, { height = 240, onClick } = {}) {
  responsive(el, (width) => {
    const pad = { l: 44, r: 8, t: 12, b: 28 };
    const iw = width - pad.l - pad.r, ih = height - pad.t - pad.b;
    const totals = data.map((d) => series.reduce((s, x) => s + (d.values[x.key] || 0), 0));
    const max = niceMax(Math.max(0, ...totals));
    const step = iw / data.length;
    const bw = Math.max(6, Math.min(34, step * 0.56));
    const y = (v) => pad.t + ih - (v / max) * ih;

    let s = `<svg class="chart" width="${width}" height="${height}" role="img" aria-label="Gráfico de barras">`;
    for (let i = 0; i <= 4; i++) {
      const v = (max / 4) * i, yy = y(v);
      s += `<line class="grid-line" x1="${pad.l}" x2="${width - pad.r}" y1="${yy}" y2="${yy}"/>`;
      s += `<text x="${pad.l - 8}" y="${yy + 4}" text-anchor="end">${Math.round(v / 60)}h</text>`;
    }
    data.forEach((d, i) => {
      const cx = pad.l + step * i + step / 2;
      let acc = 0;
      s += `<g class="col" data-i="${i}">`;
      series.forEach((sr, si) => {
        const v = d.values[sr.key] || 0;
        if (!v) return;
        const y1 = y(acc + v), y0 = y(acc);
        const top = series.slice(si + 1).every((n) => !(d.values[n.key] || 0));
        const h = Math.max(1, y0 - y1);
        const r = top ? Math.min(4, bw / 2, h) : 0;
        s += `<path class="bar" fill="${sr.color}" d="M${cx - bw / 2},${y0} V${y1 + r} Q${cx - bw / 2},${y1} ${cx - bw / 2 + r},${y1} H${cx + bw / 2 - r} Q${cx + bw / 2},${y1} ${cx + bw / 2},${y1 + r} V${y0} Z"/>`;
        acc += v;
      });
      s += `<rect class="hit" x="${cx - step / 2}" y="${pad.t}" width="${step}" height="${ih}" ${onClick ? 'style="cursor:pointer"' : ''}/>`;
      const showLabel = data.length <= 12 || i % 2 === 0;
      if (showLabel) s += `<text x="${cx}" y="${height - 8}" text-anchor="middle" ${d.strong ? 'style="fill:var(--ink);font-weight:600"' : ''}>${esc(d.label)}</text>`;
      s += '</g>';
    });
    s += `<line class="axis" x1="${pad.l}" x2="${width - pad.r}" y1="${y(0)}" y2="${y(0)}"/></svg>`;
    el.innerHTML = s;

    el.querySelectorAll('g.col').forEach((g) => {
      const d = data[+g.dataset.i];
      g.addEventListener('mousemove', (e) => showTip(e,
        `<b>${esc(d.title || d.label)}</b><br>` +
        (series.filter((sr) => d.values[sr.key]).map((sr) => `<i style="background:${sr.color}"></i>${esc(sr.label)}: <b>${hours(d.values[sr.key])}</b>`).join('<br>') || 'Sem horas extras') +
        (d.extra || []).map((x) => `<br><span style="opacity:.75">${esc(x.label)}: <b>${esc(x.value)}</b></span>`).join('')));
      g.addEventListener('mouseleave', hideTip);
      if (onClick) g.addEventListener('click', () => { hideTip(); onClick(d); });
    });
  });
}

/** Rosca. segments: [{ label, value, color }] */
export function donut(el, segments, { size = 150, center = '', caption = '' } = {}) {
  const total = segments.reduce((s, x) => s + x.value, 0);
  const r = size / 2 - 10, c = 2 * Math.PI * r, cx = size / 2;
  let off = 0;
  let s = `<svg width="${size}" height="${size}" viewBox="0 0 ${size} ${size}" role="img" aria-label="Gráfico de rosca">`;
  s += `<circle cx="${cx}" cy="${cx}" r="${r}" fill="none" stroke="var(--line-2)" stroke-width="16"/>`;
  if (total > 0) {
    segments.forEach((sg, i) => {
      if (!sg.value) return;
      const len = (sg.value / total) * c;
      const gap = segments.filter((x) => x.value).length > 1 ? 2 : 0;
      s += `<circle data-i="${i}" cx="${cx}" cy="${cx}" r="${r}" fill="none" stroke="${sg.color}" stroke-width="16"
        stroke-dasharray="${Math.max(0, len - gap)} ${c}" stroke-dashoffset="${-off}" transform="rotate(-90 ${cx} ${cx})"/>`;
      off += len;
    });
  }
  s += `<text class="donut-center" x="${cx}" y="${cx + 2}" text-anchor="middle">${esc(center)}</text>`;
  s += `<text x="${cx}" y="${cx + 20}" text-anchor="middle" style="font-size:11px;fill:var(--muted)">${esc(caption)}</text></svg>`;
  el.innerHTML = s;
  el.querySelectorAll('circle[data-i]').forEach((cEl) => {
    const sg = segments[+cEl.dataset.i];
    cEl.addEventListener('mousemove', (e) => showTip(e, `<i style="background:${sg.color}"></i>${esc(sg.label)}: <b>${hours(sg.value)}</b>`));
    cEl.addEventListener('mouseleave', hideTip);
  });
}

/** Barras horizontais simples (lista ranqueada). items: [{ label, sub?, value, extra? }] */
export function hbars(items, { color = 'var(--brand)', valueFmt = hours } = {}) {
  const max = Math.max(1, ...items.map((i) => i.value));
  return `<ul class="list">${items.map((it, idx) => `
    <li><span class="rank">${idx + 1}</span>
      <div class="grow"><div class="row"><span class="grow cell-main" style="font-weight:550">${esc(it.label)}</span>
        <span class="hours">${valueFmt(it.value)}</span></div>
        ${it.sub ? `<div class="cell-sub">${esc(it.sub)}</div>` : ''}
        <div class="bar-track"><div class="bar-fill" style="width:${(it.value / max) * 100}%;background:${color}"></div></div>
      </div></li>`).join('')}</ul>`;
}
