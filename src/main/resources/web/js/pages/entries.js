// Lançamentos: histórico completo com filtros por mês, ano e período, totais, edição e exportação.
import { api, download } from '../api.js';
import {
  $, $$, esc, icon, hours, signed, fmtDate, weekday, today, isoDate, currentMonth, monthRange, shiftMonth, monthLabel,
  emptyState, on, plural, popupMenu,
} from '../ui.js';
import { deleteEntry, duplicateEntry } from '../entry-form.js';

const PAGE = 50;

export function presetRange(preset, extra = {}) {
  const now = new Date();
  const y = now.getFullYear();
  switch (preset) {
    case 'month': return monthRange(currentMonth());
    case 'prev': return monthRange(shiftMonth(currentMonth(), -1));
    case 'pick': return monthRange(extra.month || currentMonth());
    case '30': return { from: isoDate(new Date(y, now.getMonth(), now.getDate() - 29)), to: today() };
    case 'year': return { from: `${y}-01-01`, to: `${y}-12-31` };
    case 'lastyear': return { from: `${y - 1}-01-01`, to: `${y - 1}-12-31` };
    case 'all': return { from: '', to: '' };
    default: return null;
  }
}

export function detectPreset(from, to) {
  for (const p of ['month', 'prev', 'year', 'lastyear', '30', 'all']) {
    const r = presetRange(p);
    if (r.from === (from || '') && r.to === (to || '')) return { preset: p };
  }
  if (from && to && from.slice(0, 7) === to.slice(0, 7)) {
    const r = monthRange(from.slice(0, 7));
    if (r.from === from && r.to === to) return { preset: 'pick', month: from.slice(0, 7) };
  }
  return { preset: 'custom' };
}

export const PERIOD_OPTIONS = [
  ['month', 'Este mês'], ['prev', 'Mês anterior'], ['pick', 'Escolher mês…'], ['30', 'Últimos 30 dias'],
  ['year', 'Este ano'], ['lastyear', 'Ano anterior'], ['all', 'Todo o período'], ['custom', 'Período personalizado…'],
];

/** Campos de período reutilizados em Lançamentos e Relatórios. */
export function periodFields(state, idp) {
  const det = detectPreset(state.from, state.to);
  state.preset = det.preset;
  state.month = det.month || state.from?.slice(0, 7) || currentMonth();
  return `<div class="field"><label for="${idp}-period">Período</label>
      <select id="${idp}-period" class="input sm" style="min-width:170px">${PERIOD_OPTIONS.map(([v, l]) => `<option value="${v}" ${v === state.preset ? 'selected' : ''}>${l}</option>`).join('')}</select></div>
    <div class="field pick-month"><label for="${idp}-month">Mês</label><input id="${idp}-month" type="month" class="input sm" value="${state.month}" max="${currentMonth()}"></div>
    <div class="field custom-range"><label for="${idp}-from">De</label><input id="${idp}-from" type="date" class="input sm" value="${state.from}"></div>
    <div class="field custom-range"><label for="${idp}-to">Até</label><input id="${idp}-to" type="date" class="input sm" value="${state.to}"></div>`;
}

export function bindPeriod(root, state, idp, onChange) {
  const sel = $(`#${idp}-period`, root);
  const sync = () => {
    $$('.custom-range', root).forEach((x) => x.classList.toggle('hidden', state.preset !== 'custom'));
    $$('.pick-month', root).forEach((x) => x.classList.toggle('hidden', state.preset !== 'pick'));
  };
  sel.addEventListener('change', () => {
    state.preset = sel.value;
    if (state.preset !== 'custom') {
      const r = presetRange(state.preset, { month: state.month });
      state.from = r.from; state.to = r.to;
      $(`#${idp}-from`, root).value = r.from; $(`#${idp}-to`, root).value = r.to;
    }
    sync();
    onChange();
  });
  $(`#${idp}-month`, root).addEventListener('change', (e) => {
    if (!e.target.value) return;
    state.month = e.target.value;
    const r = monthRange(state.month);
    state.from = r.from; state.to = r.to;
    onChange();
  });
  for (const k of ['from', 'to']) {
    $(`#${idp}-${k}`, root).addEventListener('change', (e) => { state[k] = e.target.value; onChange(); });
  }
  sync();
}

export function periodLabel(state) {
  if (state.preset === 'all' || (!state.from && !state.to)) return 'Todo o período';
  if (state.preset === 'pick' || state.preset === 'month' || state.preset === 'prev') return monthLabel(state.from.slice(0, 7));
  if (state.preset === 'year' || state.preset === 'lastyear') return `Ano de ${state.from.slice(0, 4)}`;
  return `${fmtDate(state.from) || '…'} a ${fmtDate(state.to) || '…'}`;
}

let state;

export async function render(root, ctx) {
  const p = ctx.params();
  const def = presetRange('month');
  state = {
    from: p.de ?? def.from, to: p.ate ?? def.to, type: p.tipo || '', categoryId: p.cat || '', q: p.q || '',
    page: 0, items: [],
  };
  ctx.setHeader('Lançamentos', 'Histórico de horas extras e compensações');
  const cats = ctx.categories;

  root.innerHTML = `
  <div class="page-head">
    <div class="lead"><h2>Lançamentos</h2><p>Todo o histórico, com filtros por mês, ano ou período.</p></div>
    <div class="row wrap">
      <button class="btn" id="btn-comp">${icon('coffee', 'sm')}Compensação</button>
      <button class="btn" id="btn-export">${icon('download', 'sm')}Exportar Excel</button>
    </div>
  </div>
  <section class="card">
    <div class="toolbar">
      ${periodFields(state, 'f')}
      <div class="field"><label for="f-type">Lançamento</label>
        <select id="f-type" class="input sm"><option value="">Todos</option>
          <option value="CREDITO" ${state.type === 'CREDITO' ? 'selected' : ''}>Horas extras</option>
          <option value="DEBITO" ${state.type === 'DEBITO' ? 'selected' : ''}>Compensações</option></select></div>
      <div class="field"><label for="f-cat">Tipo de hora extra</label>
        <select id="f-cat" class="input sm"><option value="">Todos</option>
          ${cats.map((c) => `<option value="${c.id}" ${String(c.id) === String(state.categoryId) ? 'selected' : ''}>${esc(c.name)}</option>`).join('')}</select></div>
      <div class="field grow" style="min-width:180px"><label for="f-q">Buscar</label>
        <div class="input-icon">${icon('search', 'sm')}<input id="f-q" class="input sm" placeholder="Descrição, cliente, chamado…" value="${esc(state.q)}"></div></div>
    </div>
    <div class="summary-strip" id="summary"></div>
    <div id="table"></div>
  </section>`;
}

export function mounted(root, ctx) {
  let timer;
  const reload = () => { state.page = 0; load(root, ctx); };
  bindPeriod(root, state, 'f', reload);
  $('#f-type', root).addEventListener('change', (e) => { state.type = e.target.value; reload(); });
  $('#f-cat', root).addEventListener('change', (e) => { state.categoryId = e.target.value; reload(); });
  $('#f-q', root).addEventListener('input', (e) => {
    clearTimeout(timer);
    timer = setTimeout(() => { state.q = e.target.value.trim(); reload(); }, 250);
  });
  $('#btn-export', root).addEventListener('click', () => download('/api/entries/export.csv', params()));
  $('#btn-comp', root).addEventListener('click', () => ctx.launch(undefined, { type: 'DEBITO' }));

  on(root, 'click', 'tr[data-id]', (e, tr) => {
    if (e.target.closest('[data-menu]')) return;
    const it = state.items.find((x) => x.id === +tr.dataset.id);
    if (it) ctx.launch(it);
  });
  on(root, 'click', '[data-menu]', (e, b) => {
    e.stopPropagation();
    const it = state.items.find((x) => x.id === +b.dataset.menu);
    popupMenu(b, [
      { label: 'Editar', icon: 'edit', onClick: () => ctx.launch(it) },
      { label: 'Duplicar para outra data', icon: 'copy', onClick: async () => { if (await duplicateEntry(it)) ctx.changed(); } },
      'sep',
      { label: 'Excluir', icon: 'trash', danger: true, onClick: async () => { if (await deleteEntry(it)) ctx.changed(); } },
    ]);
  });
  on(root, 'click', '[data-page]', (e, b) => { state.page += +b.dataset.page; drawTable(root, ctx); });
  on(root, 'click', '[data-new]', () => ctx.launch());
  load(root, ctx);
}

function params() {
  return { from: state.from, to: state.to, type: state.type, categoryId: state.categoryId, q: state.q };
}

async function load(root, ctx) {
  const box = $('#table', root);
  try {
    const r = await api.get('/api/entries', params());
    state.items = r.items;
  } catch (e) {
    box.innerHTML = `<div class="card-body"><div class="alert error">${icon('xCircle')}<div>${esc(e.message)}</div></div></div>`;
    return;
  }
  const credits = state.items.filter((x) => x.type === 'CREDITO');
  const credit = credits.reduce((s, x) => s + x.minutes, 0);
  const debit = state.items.filter((x) => x.type === 'DEBITO').reduce((s, x) => s + x.minutes, 0);
  const days = new Set(credits.map((x) => x.date)).size;
  $('#summary', root).innerHTML = `
    <div><span>Horas extras</span><b class="hours pos">${hours(credit)}</b></div>
    <div><span>Dias com hora extra</span><b>${days}</b></div>
    <div><span>Compensações</span><b class="hours ${debit ? 'neg' : ''}">${hours(debit)}</b></div>
    <div><span>Saldo do período</span><b class="hours ${credit - debit < 0 ? 'neg' : ''}">${signed(credit - debit)}</b></div>`;
  drawTable(root, ctx);
}

function drawTable(root, ctx) {
  const box = $('#table', root);
  const items = state.items;
  if (!items.length) {
    const filtered = state.q || state.type || state.categoryId;
    box.innerHTML = emptyState(filtered ? 'Nada encontrado' : 'Nenhum lançamento neste período',
      filtered ? 'Ajuste os filtros para ver outros lançamentos.' : `Período: ${esc(periodLabel(state))}`, filtered ? 'search' : 'clock',
      filtered ? '' : `<button class="btn primary sm" data-new>${icon('plus', 'sm')}Nova hora extra</button>`);
    return;
  }
  const pages = Math.ceil(items.length / PAGE);
  state.page = Math.max(0, Math.min(state.page, pages - 1));
  const slice = items.slice(state.page * PAGE, (state.page + 1) * PAGE);
  box.innerHTML = `<div class="table-wrap"><table class="data">
    <thead><tr><th>Data</th><th>Tipo</th><th>Horário</th><th class="r">Horas</th><th>Descrição</th><th class="w-actions"><span class="sr-only">Ações</span></th></tr></thead>
    <tbody>${slice.map(row).join('')}</tbody></table></div>
    ${pages > 1 ? `<div class="card-foot"><span class="muted">${plural(items.length, 'lançamento', 'lançamentos')} · página ${state.page + 1} de ${pages}</span><span class="grow"></span>
      <button class="btn sm" data-page="-1" ${state.page === 0 ? 'disabled' : ''}>${icon('chevronLeft', 'sm')}Anterior</button>
      <button class="btn sm" data-page="1" ${state.page >= pages - 1 ? 'disabled' : ''}>Próxima${icon('chevronRight', 'sm')}</button></div>`
      : `<div class="card-foot"><span class="muted">${plural(items.length, 'lançamento', 'lançamentos')}</span></div>`}`;
}

function row(e) {
  const credit = e.type === 'CREDITO';
  const extra = [e.client, e.ticket].filter(Boolean).join(' · ');
  return `<tr class="clickable" data-id="${e.id}">
    <td class="nowrap"><div class="cell-main">${esc(fmtDate(e.date))}</div>
      <div class="cell-sub">${esc(weekday(e.date))}${e.holiday ? ` · <span title="${esc(e.holiday)}">feriado</span>` : ''}</div></td>
    <td>${credit ? `<span class="cat"><i style="background:${e.categoryColor}"></i>${esc(e.categoryName)}</span>` : '<span class="tag comp">Compensação</span>'}</td>
    <td class="nowrap">${credit ? `${esc(e.start)}–${esc(e.end)}${e.overnight ? ' <span class="tag" title="Termina no dia seguinte">+1d</span>' : ''}
      <div class="cell-sub">${e.breakMinutes ? `Intervalo ${hours(e.breakMinutes)}` : 'Sem intervalo'}${e.night ? ` · <span style="color:var(--night)">${hours(e.night)} noturnas</span>` : ''}</div>` : '<span class="faint">—</span>'}</td>
    <td class="r"><span class="hours ${credit ? 'pos' : 'neg'}">${signed(e.signedMinutes)}</span></td>
    <td><div class="clip">${e.description ? esc(e.description) : '<span class="faint">Sem descrição</span>'}</div>${extra ? `<div class="cell-sub clip">${esc(extra)}</div>` : ''}</td>
    <td class="w-actions"><button class="btn ghost icon sm" data-menu="${e.id}" aria-label="Ações" aria-haspopup="menu">${icon('more')}</button></td>
  </tr>`;
}
