// Relatórios: resumo do período por tipo e por mês, com exportação para PDF, Excel e texto.
import { api, download } from '../api.js';
import { $, esc, icon, hours, signed, emptyState, plural, MONTHS } from '../ui.js';
import { periodFields, bindPeriod, periodLabel, presetRange } from './entries.js';

let state;

export async function render(root, ctx) {
  const def = presetRange('month');
  state = state || { from: def.from, to: def.to };
  ctx.setHeader('Relatórios', 'Resumo e exportação');
  root.innerHTML = `
  <div class="page-head">
    <div class="lead"><h2>Relatórios</h2><p>Resumo do período escolhido, pronto para imprimir ou enviar.</p></div>
    <div class="row wrap">
      <button class="btn" data-export="csv">${icon('download', 'sm')}Excel</button>
      <button class="btn" data-export="txt">${icon('file', 'sm')}Texto</button>
      <button class="btn primary" data-export="pdf">${icon('report', 'sm')}Gerar PDF</button>
    </div>
  </div>
  <section class="card"><div class="toolbar" style="border-bottom:0">${periodFields(state, 'r')}</div></section>
  <div id="rep" style="margin-top:16px"></div>`;
}

export function mounted(root) {
  bindPeriod(root, state, 'r', () => load(root));
  root.addEventListener('click', (e) => {
    const b = e.target.closest('[data-export]');
    if (b) download(`/api/report/export.${b.dataset.export}`, { from: state.from, to: state.to });
  });
  load(root);
}

async function load(root) {
  const box = $('#rep', root);
  let r;
  try {
    r = await api.get('/api/report', { from: state.from, to: state.to });
  } catch (e) {
    box.innerHTML = `<div class="alert error">${icon('xCircle')}<div>${esc(e.message)}</div></div>`;
    return;
  }
  const t = r.totals;
  if (!t.count) {
    box.innerHTML = `<div class="card">${emptyState('Nenhum lançamento no período', esc(periodLabel(state)), 'report')}</div>`;
    return;
  }
  const maxCat = Math.max(1, ...r.byCategory.map((c) => c.minutes));
  box.innerHTML = `
  <div class="grid kpis">
    ${card('Horas extras', hours(t.credit), `${plural(t.days, 'dia', 'dias')} · ${plural(t.count, 'lançamento', 'lançamentos')}`)}
    ${card('Compensações', hours(t.debit), 'Horas usadas do saldo')}
    ${card('Saldo do período', signed(t.net), `Com adicional aplicado: ${hours(t.weighted)}`)}
    <div class="card kpi accent"><div class="label">Saldo acumulado</div><div class="value ${t.balanceAfter < 0 ? 'neg' : ''}">${signed(t.balanceAfter)}</div>
      <div class="meta">Saldo anterior: ${signed(t.balanceBefore)}</div><div class="ico">${icon('wallet')}</div></div>
  </div>
  <div class="grid halves" style="margin-top:16px">
    <section class="card">
      <div class="card-head"><h3>Por tipo de hora extra</h3><span class="sub">${esc(periodLabel(state))}</span></div>
      <div class="card-body">${r.byCategory.length ? `<ul class="list">${r.byCategory.map((c) => `<li>
        <div class="grow"><div class="row"><span class="cat grow"><i style="background:${c.color}"></i>${esc(c.name)}</span>
          <span class="muted" style="font-size:12.5px">${c.rate}% · ${plural(c.count, 'lanç.', 'lanç.')}</span><span class="hours" style="min-width:64px;text-align:right">${hours(c.minutes)}</span></div>
          <div class="bar-track"><div class="bar-fill" style="width:${(c.minutes / maxCat) * 100}%;background:${c.color}"></div></div></div></li>`).join('')}</ul>
        <p class="muted" style="font-size:12.5px;margin-top:12px">Horas noturnas (22h–5h) no período: <b>${hours(t.night)}</b></p>`
        : emptyState('Sem horas extras', 'Apenas compensações no período.', 'clock')}</div>
    </section>
    <section class="card">
      <div class="card-head"><h3>Por mês</h3></div>
      <div class="table-wrap"><table class="data">
        <thead><tr><th>Mês</th><th class="r">Horas extras</th><th class="r">Compensações</th><th class="r">Saldo</th></tr></thead>
        <tbody>${r.byMonth.map((m) => {
          const [y, mo] = m.month.split('-').map(Number);
          return `<tr><td>${MONTHS[mo - 1]} ${y}</td><td class="r hours">${hours(m.credit)}</td>
            <td class="r hours ${m.debit ? 'neg' : ''}">${m.debit ? hours(m.debit) : '—'}</td><td class="r hours">${signed(m.credit - m.debit)}</td></tr>`;
        }).join('')}</tbody>
        ${r.byMonth.length > 1 ? `<tfoot><tr><td>Total</td><td class="r">${hours(t.credit)}</td><td class="r">${hours(t.debit)}</td><td class="r">${signed(t.net)}</td></tr></tfoot>` : ''}
      </table></div>
    </section>
  </div>
  ${r.byClient.length ? `<section class="card" style="margin-top:16px"><div class="card-head"><h3>Por cliente</h3></div>
    <div class="card-body"><ul class="list">${r.byClient.slice(0, 10).map((c) => `<li><span class="grow">${esc(c.name)}</span><span class="hours">${hours(c.minutes)}</span></li>`).join('')}</ul></div></section>` : ''}
  <p class="muted" style="margin-top:14px;font-size:12.5px">O PDF e o Excel incluem a lista completa dos ${plural(t.count, 'lançamento', 'lançamentos')} do período.</p>`;
}

function card(label, value, meta) {
  return `<div class="card kpi"><div class="label">${esc(label)}</div><div class="value">${value}</div><div class="meta">${meta}</div></div>`;
}
