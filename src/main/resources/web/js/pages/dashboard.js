// Painel: indicadores do mês e do ano, evolução mensal, distribuição por tipo, calendário e últimos lançamentos.
import { api } from '../api.js';
import {
  $, $$, esc, icon, hours, signed, currentMonth, monthLabel, shiftMonth, MONTHS_SHORT, MONTHS, fmtDate,
  emptyState, on, plural, parseDate, today, weekday,
} from '../ui.js';
import { stackedBars, donut } from '../charts.js';

let month = currentMonth();
let scope = 'month';

export async function render(root, ctx) {
  const p = ctx.params();
  if (p.mes && /^\d{4}-\d{2}$/.test(p.mes)) month = p.mes;
  const data = await api.get('/api/dashboard', { month });
  ctx.setHeader('Painel', monthLabel(month));
  const k = data.kpi;
  const [y] = month.split('-').map(Number);
  const name = ctx.settings.name?.trim().split(' ')[0];

  if (!data.total) {
    root.innerHTML = `${head(name)}<div class="card">${emptyState('Nenhum lançamento ainda',
      'Registre sua primeira hora extra para ver os totais, gráficos e o saldo aqui.', 'clock',
      `<button class="btn primary" data-new>${icon('plus', 'sm')}Lançar primeira hora extra</button>`)}</div>`;
    root.querySelector('[data-new]').addEventListener('click', () => ctx.launch());
    return;
  }

  root.innerHTML = `
  ${head(name)}
  <div class="grid kpis">
    ${kpi('Horas extras no mês', hours(k.month), `${plural(k.monthCount, 'lançamento', 'lançamentos')} ${deltaChip(k.month, k.prevMonth)} <span>vs. ${esc(MONTHS_SHORT[(+month.slice(5) + 10) % 12])}</span>`, 'clock')}
    ${kpi(`Horas extras em ${y}`, hours(k.year), k.prevYearToDate || k.yearToDate
      ? `${deltaChip(k.yearToDate, k.prevYearToDate)} <span>vs. ${y - 1} no mesmo período</span>` : `${plural(k.yearDays, 'dia', 'dias')} com hora extra`, 'calendar')}
    ${kpi('Dias com hora extra', `${k.monthDays}`, k.monthDays
      ? `Média de ${hours(k.avgPerDay)} por dia · ${k.yearDays} no ano` : `${k.yearDays} no ano`, 'trendUp')}
    <div class="card kpi accent">
      <div class="label">Saldo acumulado</div>
      <div class="value ${k.balance < 0 ? 'neg' : ''}">${signed(k.balance)}</div>
      <div class="meta">${k.monthCompensated ? `Compensado no mês: ${hours(k.monthCompensated)}` : 'Horas extras − compensações'}</div>
      <div class="ico">${icon('wallet')}</div>
    </div>
  </div>

  <div class="grid two" style="margin-top:16px">
    <section class="card">
      <div class="card-head"><h3>Evolução mensal</h3><span class="sub">últimos 12 meses</span>
        <div class="actions legend" id="dash-legend"></div></div>
      <div class="card-body"><div id="chart-monthly"></div></div>
    </section>
    <section class="card">
      <div class="card-head"><h3>Por tipo de hora extra</h3>
        <div class="actions"><div class="seg" role="group" aria-label="Período">
          <button data-scope="month" aria-pressed="${scope === 'month'}">Mês</button>
          <button data-scope="year" aria-pressed="${scope === 'year'}">Ano</button></div></div></div>
      <div class="card-body" id="dist"></div>
    </section>
  </div>

  <div class="grid halves" style="margin-top:16px">
    <section class="card">
      <div class="card-head"><h3>${esc(monthLabel(month))}</h3><span class="sub">horas extras por dia</span></div>
      <div class="card-body">${calendar(data)}
        <div class="cal-legend"><span style="margin-right:4px">Menos</span>
          <i style="background:var(--heat-0)"></i><i style="background:rgba(18,158,67,.18)"></i><i style="background:rgba(18,158,67,.38)"></i><i style="background:rgba(18,158,67,.62)"></i><i style="background:#129e43"></i>
          <span style="margin-left:4px">Mais</span><span class="grow"></span><span style="box-shadow:inset 0 -2px 0 var(--info);padding:0 4px">feriado</span></div>
      </div>
    </section>
    <section class="card">
      <div class="card-head"><h3>Últimos lançamentos</h3>
        <div class="actions"><a class="btn ghost sm" href="#/lancamentos">Ver todos ${icon('arrowRight', 'sm')}</a></div></div>
      <div class="card-body" style="padding-top:8px">${recent(data.recent)}</div>
    </section>
  </div>`;

  root._recent = data.recent;
  // gráfico mensal empilhado por tipo
  const cats = data.categories;
  const used = new Set(data.monthly.flatMap((m) => Object.keys(m.byCategory)));
  const series = cats.filter((c) => used.has(String(c.id))).map((c) => ({ key: String(c.id), label: c.name, color: c.color }));
  if (used.has('null')) series.push({ key: 'null', label: 'Sem categoria', color: '#95a0ab' });
  $('#dash-legend', root).innerHTML = series.map((s) => `<span><i style="background:${s.color}"></i>${esc(s.label)}</span>`).join('');
  const rows = data.monthly.map((m) => {
    const [yy, mm] = m.month.split('-').map(Number);
    return {
      label: MONTHS_SHORT[mm - 1], title: `${MONTHS[mm - 1]} de ${yy}`, values: m.byCategory, month: m.month, strong: m.month === month,
      extra: [{ label: 'Total', value: hours(m.credit) }, ...(m.debit ? [{ label: 'Compensado', value: hours(m.debit) }] : [])],
    };
  });
  root._draw = () => {
    stackedBars($('#chart-monthly', root), rows, series, { height: 250, onClick: (d) => ctx.navigate('/', { mes: d.month }) });
    drawDist(root, data);
  };
}

export function mounted(root, ctx) {
  root._draw?.();
  bindMonthNav(root, ctx);
  if (!root._data && !root._draw) return;
  on(root, 'click', '[data-scope]', (e, b) => {
    scope = b.dataset.scope;
    $$('[data-scope]', root).forEach((x) => x.setAttribute('aria-pressed', String(x === b)));
    drawDist(root, root._data);
  });
  on(root, 'click', '[data-entry]', (e, el) => {
    const it = root._recent?.find((x) => x.id === +el.dataset.entry);
    if (it) ctx.launch(it);
  });
  on(root, 'click', '.cal .d[data-date]', (e, el) => {
    if (el.dataset.m) ctx.navigate('/lancamentos', { de: el.dataset.date, ate: el.dataset.date });
    else if (el.dataset.date <= today()) ctx.launch(undefined, { date: el.dataset.date });
  });
}

function bindMonthNav(root, ctx) {
  on(root, 'click', '[data-month]', (e, b) => ctx.navigate('/', { mes: shiftMonth(month, +b.dataset.month) }));
  on(root, 'click', '[data-today]', () => ctx.navigate('/', { mes: currentMonth() }));
}

function head(name) {
  const isCurrent = month === currentMonth();
  return `<div class="page-head">
    <div class="lead"><h2>${name ? `Olá, ${esc(name)}` : 'Suas horas extras'}</h2>
      <p>Resumo de ${esc(monthLabel(month).toLowerCase())}${isCurrent ? ' até hoje' : ''}.</p></div>
    ${isCurrent ? '' : `<button class="btn ghost sm" data-today>Mês atual</button>`}
    <div class="month-nav">
      <button class="btn ghost icon" data-month="-1" aria-label="Mês anterior">${icon('chevronLeft', 'sm')}</button>
      <span class="lbl">${esc(monthLabel(month))}</span>
      <button class="btn ghost icon" data-month="1" aria-label="Próximo mês" ${isCurrent ? 'disabled' : ''}>${icon('chevronRight', 'sm')}</button>
    </div>
  </div>`;
}

function kpi(label, value, meta, ico) {
  return `<div class="card kpi"><div class="label">${esc(label)}</div><div class="value">${value}</div>
    <div class="meta">${meta}</div><div class="ico">${icon(ico)}</div></div>`;
}

function deltaChip(cur, prev) {
  if (!prev) return cur ? '<span class="delta up">novo</span>' : '';
  const d = Math.round((cur / prev - 1) * 100);
  if (d === 0) return '<span class="delta flat">=</span>';
  return `<span class="delta ${d > 0 ? 'up' : 'down'}">${d > 0 ? '▲' : '▼'} ${Math.abs(d)}%</span>`;
}

function drawDist(root, data) {
  root._data = data;
  const list = scope === 'month' ? data.byCategoryMonth : data.byCategoryYear;
  const box = $('#dist', root);
  const total = list.reduce((s, x) => s + x.minutes, 0);
  if (!total) {
    box.innerHTML = emptyState('Sem horas extras', scope === 'month' ? 'Nenhuma hora extra neste mês.' : 'Nenhuma hora extra neste ano.', 'clock');
    return;
  }
  box.innerHTML = `<div class="donut-wrap"><div id="donut"></div><div class="donut-legend">
    ${list.map((c) => `<div class="it"><i style="background:${c.color}"></i><span>${esc(c.name)}</span><b>${hours(c.minutes)}</b>
      <small>${Math.round((c.minutes / total) * 100)}% · ${plural(c.count, 'lançamento', 'lançamentos')}</small></div>`).join('')}
  </div></div>`;
  donut($('#donut', box), list.map((c) => ({ label: c.name, value: c.minutes, color: c.color })),
    { center: hours(total), caption: scope === 'month' ? 'no mês' : 'no ano' });
}

function calendar(data) {
  const [y, m] = month.split('-').map(Number);
  const first = new Date(y, m - 1, 1);
  const days = new Date(y, m, 0).getDate();
  const offset = (first.getDay() + 6) % 7;   // semana começa na segunda
  const max = Math.max(60, ...Object.values(data.days));
  const t = today();
  let s = '<div class="cal">' + ['seg', 'ter', 'qua', 'qui', 'sex', 'sáb', 'dom'].map((d) => `<div class="wd">${d}</div>`).join('');
  for (let i = 0; i < offset; i++) s += '<div class="d off"></div>';
  for (let d = 1; d <= days; d++) {
    const iso = `${month}-${String(d).padStart(2, '0')}`;
    const min = data.days[iso] || 0;
    const lvl = min ? Math.min(4, Math.ceil((min / max) * 4)) : 0;
    const hol = data.holidays[iso];
    const dow = parseDate(iso).getDay();
    const title = `${weekday(iso)}, ${fmtDate(iso)}${hol ? ` — ${hol}` : ''}${min ? `: ${hours(min)}` : iso <= t ? ' — clique para lançar' : ''}`;
    s += `<div class="d ${lvl ? `l${lvl}` : ''} ${iso === t ? 'today' : ''} ${hol ? 'hol' : ''} ${dow === 0 || dow === 6 ? 'weekend' : ''}"
      data-date="${iso}" ${min ? `data-m="${min}"` : ''} title="${esc(title)}" ${iso <= t || min ? 'style="cursor:pointer"' : ''}>
      <span>${d}</span>${min ? `<b>${hours(min)}</b>` : ''}</div>`;
  }
  return `${s}</div>`;
}

function recent(list) {
  if (!list.length) return emptyState('Nenhum lançamento', '', 'clock');
  return `<ul class="list">${list.map((e) => {
    const [yy, mm, dd] = e.date.split('-');
    const credit = e.type === 'CREDITO';
    return `<li class="clickable" data-entry="${e.id}">
      <div class="date-chip"><b>${dd}</b><small>${MONTHS_SHORT[+mm - 1]}</small></div>
      <div class="grow">
        <div class="cell-main">${credit ? `<span class="cat"><i style="background:${e.categoryColor}"></i>${esc(e.categoryName)}</span>` : '<span class="cat"><i style="background:var(--comp)"></i>Compensação</span>'}</div>
        <div class="cell-sub clip">${credit ? `${esc(e.start)}–${esc(e.end)}${e.breakMinutes ? ` · intervalo ${hours(e.breakMinutes)}` : ''} · ` : ''}${esc(e.description || weekday(e.date))}</div>
      </div>
      <span class="hours ${credit ? 'pos' : 'neg'}">${signed(e.signedMinutes)}</span>
    </li>`;
  }).join('')}</ul>`;
}
