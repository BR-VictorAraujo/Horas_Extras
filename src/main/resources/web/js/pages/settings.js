// Configurações: preferências, tipos de hora extra, feriados e backup/restauração.
import { api, download } from '../api.js';
import {
  $, $$, esc, icon, fmtDate, fmtDateTime, modal, toast, errorToast, formData, showFieldErrors, busy, confirmDialog,
  emptyState, on, plural, weekday,
} from '../ui.js';

const TABS = [
  ['prefs', 'Preferências', 'settings'],
  ['types', 'Tipos de hora extra', 'tag'],
  ['holidays', 'Feriados', 'calendar'],
  ['data', 'Backup e dados', 'database'],
];
let tab = 'prefs';
let year = new Date().getFullYear();

export async function render(root, ctx) {
  const p = ctx.params();
  if (TABS.some(([k]) => k === p.aba)) tab = p.aba;
  ctx.setHeader('Configurações');
  root.innerHTML = `
  <div class="page-head"><div class="lead"><h2>Configurações</h2><p>Preferências, tipos de hora extra, feriados e seus dados.</p></div></div>
  <div class="tabs" role="tablist">${TABS.map(([k, l, i]) => `<button role="tab" data-tab="${k}" aria-selected="${k === tab}">${icon(i, 'sm')}${l}</button>`).join('')}</div>
  <div id="tab"></div>`;
}

export function mounted(root, ctx) {
  on(root, 'click', '[data-tab]', (e, b) => { ctx.navigate('/configuracoes', { aba: b.dataset.tab }); });
  draw(root, ctx);
}

async function draw(root, ctx) {
  const box = $('#tab', root);
  const node = document.createElement('div');
  try {
    if (tab === 'prefs') prefs(node, ctx);
    else if (tab === 'types') await types(node, ctx);
    else if (tab === 'holidays') await holidays(node, ctx, root);
    else await data(node, ctx);
  } catch (e) {
    node.innerHTML = `<div class="alert error">${icon('xCircle')}<div>${esc(e.message)}</div></div>`;
  }
  box.replaceChildren(node);
}

// ─── Preferências ────────────────────────────────────────────────────────

function prefs(node, ctx) {
  const s = ctx.settings;
  node.innerHTML = `<section class="card" style="max-width:760px"><div class="card-body">
    <form novalidate>
      <div class="setting"><div class="txt"><b>Seu nome</b><span>Aparece na saudação e no título dos relatórios. Opcional.</span></div>
        <div class="field" style="width:260px"><input class="input" name="name" maxlength="80" value="${esc(s.name)}" placeholder="Ex.: Victor"><span class="err"></span></div></div>
      <div class="setting"><div class="txt"><b>Tema</b><span>Automático acompanha o tema do Windows.</span></div>
        <div class="seg" role="group" aria-label="Tema">
          ${[['auto', 'Automático', 'monitor'], ['light', 'Claro', 'sun'], ['dark', 'Escuro', 'moon']].map(([v, l, i]) =>
            `<button type="button" data-theme="${v}" aria-pressed="${s.theme === v}">${icon(i, 'sm')}${l}</button>`).join('')}</div></div>
      <div class="setting"><div class="txt"><b>Intervalo padrão</b><span>Sugerido ao lançar uma nova hora extra (em minutos).</span></div>
        <div class="field" style="width:120px"><input class="input" type="number" min="0" max="240" step="5" name="defaultBreak" value="${s.defaultBreak}"><span class="err"></span></div></div>
      <div class="setting"><div class="txt"><b>Alerta de limite diário</b><span>Avisa quando o total de horas extras do dia passa de 2h (art. 59 da CLT). Não impede o lançamento.</span></div>
        <label class="check"><input type="checkbox" name="dailyLimitWarning" ${s.dailyLimitWarning ? 'checked' : ''}> Ativado</label></div>
      <div class="row" style="justify-content:flex-end;margin-top:14px"><button class="btn primary" data-save>${icon('check', 'sm')}Salvar preferências</button></div>
    </form></div></section>`;
  const form = $('form', node);
  $$('[data-theme]', node).forEach((b) => b.addEventListener('click', async () => {
    try {
      ctx.meta.settings = await api.put('/api/settings', { theme: b.dataset.theme });
      await ctx.refreshMeta();
      $$('[data-theme]', node).forEach((x) => x.setAttribute('aria-pressed', String(x === b)));
    } catch (e) { errorToast(e); }
  }));
  form.addEventListener('submit', (e) => e.preventDefault());
  $('[data-save]', node).addEventListener('click', () => busy($('[data-save]', node), async () => {
    const d = formData(form);
    try {
      await api.put('/api/settings', { name: d.name, defaultBreak: +d.defaultBreak || 0, dailyLimitWarning: d.dailyLimitWarning });
      await ctx.refreshMeta();
      toast('Preferências salvas.');
    } catch (err) { if (!showFieldErrors(form, err.fields)) errorToast(err); }
  }));
}

// ─── Tipos de hora extra ─────────────────────────────────────────────────

const AUTO = { WEEKDAY: 'Sugerido em dias comuns', HOLIDAY: 'Sugerido em domingos e feriados' };

async function types(node, ctx) {
  const { items } = await api.get('/api/categories');
  node.innerHTML = `<section class="card">
    <div class="card-head"><div><h3>Tipos de hora extra</h3><div class="sub">Cada lançamento recebe um tipo. O percentual é usado no total "com adicional" dos relatórios.</div></div>
      <div class="actions"><button class="btn primary sm" data-add>${icon('plus', 'sm')}Novo tipo</button></div></div>
    <div class="table-wrap" style="margin-top:14px"><table class="data">
      <thead><tr><th>Tipo</th><th class="r">Adicional</th><th>Sugestão automática</th><th class="r">Lançamentos</th><th class="w-actions"></th></tr></thead>
      <tbody>${items.map((c) => `<tr>
        <td><span class="cat"><i style="background:${c.color}"></i>${esc(c.name)}</span>${c.active ? '' : ' <span class="tag">inativo</span>'}</td>
        <td class="r num">${c.rate}%</td>
        <td>${c.auto ? `<span class="tag info">${AUTO[c.auto]}</span>` : '<span class="faint">—</span>'}</td>
        <td class="r num">${c.usage}</td>
        <td class="w-actions"><button class="btn ghost sm" data-edit="${c.id}">${icon('edit', 'sm')}Editar</button>
          <button class="btn ghost icon sm danger" data-del="${c.id}" aria-label="Excluir" ${c.usage ? 'disabled title="Em uso: desative em vez de excluir"' : ''}>${icon('trash', 'sm')}</button></td>
      </tr>`).join('')}</tbody></table></div>
    <div class="card-foot"><span class="muted" style="font-size:12.5px">${icon('info', 'sm')} Ao escolher a data, o formulário já sugere o tipo certo: domingos e feriados usam o tipo marcado para eles.</span></div>
  </section>`;
  const reload = async () => { await ctx.refreshMeta(); await types(node, ctx); };
  $('[data-add]', node).addEventListener('click', async () => { if (await categoryForm()) reload(); });
  on(node, 'click', '[data-edit]', async (e, b) => { if (await categoryForm(items.find((c) => c.id === +b.dataset.edit))) reload(); });
  on(node, 'click', '[data-del]', async (e, b) => {
    const c = items.find((x) => x.id === +b.dataset.del);
    if (!await confirmDialog({ title: 'Excluir tipo?', message: `Excluir <b>${esc(c.name)}</b>?`, confirm: 'Excluir', danger: true })) return;
    try { await api.del(`/api/categories/${c.id}`); toast('Tipo excluído.'); reload(); } catch (err) { errorToast(err); }
  });
}

const COLORS = ['#129e43', '#2563c9', '#7c4dcc', '#d97706', '#db2777', '#0891b2', '#64748b', '#b45309'];

function categoryForm(c) {
  const v = c || { name: '', rate: 50, color: COLORS[2], auto: '', active: true };
  return modal({
    title: c ? 'Editar tipo de hora extra' : 'Novo tipo de hora extra',
    size: 'narrow',
    body: `<form class="stack" style="gap:14px" novalidate>
      <div class="field"><label for="cf-name">Nome<span class="req">*</span></label><input id="cf-name" class="input" name="name" maxlength="40" value="${esc(v.name)}" placeholder="Ex.: Sobreaviso" autofocus><span class="err"></span></div>
      <div class="form-grid">
        <div class="field"><label for="cf-rate">Adicional (%)</label><input id="cf-rate" class="input" type="number" min="0" max="500" name="rate" value="${v.rate}"><span class="err"></span></div>
        <div class="field"><label for="cf-color">Cor</label><div class="row"><input id="cf-color" class="input" type="color" name="color" value="${esc(v.color)}">
          <div class="row" style="gap:4px;flex-wrap:wrap">${COLORS.map((x) => `<button type="button" class="btn icon sm" data-color="${x}" style="width:22px;height:22px;border-radius:6px;background:${x};border-color:transparent" aria-label="Cor ${x}"></button>`).join('')}</div></div></div>
      </div>
      <div class="field"><label for="cf-auto">Sugerir automaticamente</label>
        <select id="cf-auto" class="input" name="auto">
          <option value="">Não sugerir</option>
          <option value="WEEKDAY" ${v.auto === 'WEEKDAY' ? 'selected' : ''}>Em dias comuns (segunda a sábado)</option>
          <option value="HOLIDAY" ${v.auto === 'HOLIDAY' ? 'selected' : ''}>Em domingos e feriados</option></select>
        <span class="hint">Só um tipo pode ser sugerido para cada tipo de dia.</span><span class="err"></span></div>
      <label class="check"><input type="checkbox" name="active" ${v.active ? 'checked' : ''}> Disponível para novos lançamentos</label>
      <div class="field"><span class="err" data-field="active"></span></div>
      <button hidden></button></form>`,
    footer: '<button class="btn" data-close>Cancelar</button><button class="btn primary" data-ok>Salvar</button>',
    onOpen: (dlg, close) => {
      const form = $('form', dlg);
      $$('[data-color]', dlg).forEach((b) => b.addEventListener('click', () => { $('#cf-color', dlg).value = b.dataset.color; }));
      const go = () => busy($('[data-ok]', dlg), async () => {
        const d = formData(form);
        d.rate = d.rate === '' ? 0 : +d.rate;
        try {
          if (c) await api.put(`/api/categories/${c.id}`, d); else await api.post('/api/categories', d);
          toast('Tipo salvo.');
          close(true);
        } catch (err) { if (!showFieldErrors(form, err.fields)) errorToast(err); }
      });
      $('[data-ok]', dlg).addEventListener('click', go);
      form.addEventListener('submit', (e) => { e.preventDefault(); go(); });
    },
  }).then((x) => x === true);
}

// ─── Feriados ────────────────────────────────────────────────────────────

async function holidays(node, ctx) {
  const h = await api.get('/api/holidays', { year });
  node.innerHTML = `<div class="grid halves">
    <section class="card">
      <div class="card-head"><div><h3>Feriados locais e pontos facultativos</h3><div class="sub">Estaduais, municipais ou dias em que sua empresa não trabalha.</div></div></div>
      <div class="card-body">
        <form class="form-grid" novalidate style="grid-template-columns:150px minmax(0,1fr) auto;align-items:end">
          <div class="field"><label for="hd-date">Data</label><input id="hd-date" class="input" type="date" name="date"><span class="err"></span></div>
          <div class="field"><label for="hd-name">Nome</label><input id="hd-name" class="input" name="name" maxlength="80" placeholder="Ex.: Aniversário da cidade"><span class="err"></span></div>
          <button class="btn primary" data-add>${icon('plus', 'sm')}Adicionar</button>
          <label class="check full"><input type="checkbox" name="recurring" checked> Repete todo ano</label>
        </form>
        <div style="margin-top:14px">${h.custom.length ? `<ul class="list">${h.custom.map((x) => `<li>
          <span class="grow"><b>${esc(x.name)}</b><div class="cell-sub">${x.recurring ? `Todo ano em ${esc(fmtDate(x.date).slice(0, 5))}` : esc(fmtDate(x.date))}</div></span>
          <button class="btn ghost icon sm danger" data-del="${x.id}" aria-label="Excluir">${icon('trash', 'sm')}</button></li>`).join('')}</ul>`
          : emptyState('Nenhum feriado cadastrado', 'Os feriados nacionais já são considerados automaticamente.', 'calendar')}</div>
      </div>
    </section>
    <section class="card">
      <div class="card-head"><h3>Feriados nacionais</h3><span class="sub">automáticos</span>
        <div class="actions"><div class="month-nav">
          <button class="btn ghost icon" data-year="-1" aria-label="Ano anterior">${icon('chevronLeft', 'sm')}</button>
          <span class="lbl" style="min-width:60px">${year}</span>
          <button class="btn ghost icon" data-year="1" aria-label="Próximo ano">${icon('chevronRight', 'sm')}</button></div></div></div>
      <div class="card-body"><ul class="list">${h.national.map((x) => `<li><span class="date-chip"><b>${x.date.slice(8)}</b><small>${esc(weekday(x.date))}</small></span>
        <span class="grow">${esc(x.name)}</span><span class="muted num">${esc(fmtDate(x.date))}</span></li>`).join('')}</ul>
        <p class="muted" style="font-size:12.5px;margin-top:10px">Carnaval e Corpus Christi são pontos facultativos: cadastre-os ao lado se não trabalhar nesses dias.</p></div>
    </section></div>`;
  const reload = () => holidays(node, ctx);
  const form = $('form', node);
  form.addEventListener('submit', (e) => { e.preventDefault(); add(); });
  const add = () => busy($('[data-add]', node), async () => {
    try {
      await api.post('/api/holidays', formData(form));
      toast('Feriado adicionado.');
      reload();
    } catch (err) { if (!showFieldErrors(form, err.fields) || err.status === 409) errorToast(err); }
  });
  on(node, 'click', '[data-year]', (e, b) => { year += +b.dataset.year; reload(); });
  on(node, 'click', '[data-del]', async (e, b) => {
    try { await api.del(`/api/holidays/${b.dataset.del}`); toast('Feriado removido.'); reload(); } catch (err) { errorToast(err); }
  });
}

// ─── Backup e dados ──────────────────────────────────────────────────────

async function data(node, ctx) {
  const { items, folder } = await api.get('/api/backups');
  const kb = (n) => `${Math.max(1, Math.round(n / 1024))} KB`;
  node.innerHTML = `<div class="grid halves">
    <section class="card">
      <div class="card-head"><h3>Seus dados</h3></div>
      <div class="card-body">
        <p class="muted" style="margin-bottom:10px">Tudo fica salvo apenas neste computador, no arquivo:</p>
        <div class="path">${esc(ctx.meta.dataFile)}</div>
        <p class="muted" style="margin-top:10px;font-size:12.5px">${plural(ctx.meta.entryCount, 'lançamento', 'lançamentos')}. Cada alteração é gravada na hora. Atualizar ou reinstalar o programa não apaga os dados.</p>
        <div class="row wrap" style="margin-top:14px">
          <button class="btn" data-open="data">${icon('folder', 'sm')}Abrir pasta</button>
        </div>
      </div>
      <div class="card-head" style="border-top:1px solid var(--line-2);padding-top:16px"><h3>Backup manual</h3></div>
      <div class="card-body">
        <p class="muted" style="margin-bottom:12px">Salve uma cópia (por exemplo, num pen drive ou na nuvem) ou restaure uma cópia salva antes.</p>
        <div class="row wrap">
          <button class="btn primary" data-backup>${icon('download', 'sm')}Baixar backup</button>
          <button class="btn" data-restore-file>${icon('upload', 'sm')}Restaurar de arquivo…</button>
          <input type="file" id="restore-file" accept=".json,application/json" hidden>
        </div>
      </div>
      <div class="card-head" style="border-top:1px solid var(--line-2);padding-top:16px"><h3>Importar da versão anterior</h3></div>
      <div class="card-body">
        <p class="muted" style="margin-bottom:12px">Traz os lançamentos do arquivo <b>horas_extras.dat</b> da versão 1. Lançamentos já existentes não são duplicados.</p>
        <button class="btn" data-import>${icon('upload', 'sm')}Importar horas_extras.dat…</button>
        <input type="file" id="import-file" accept=".dat" hidden>
      </div>
    </section>
    <section class="card">
      <div class="card-head"><div><h3>Backups automáticos</h3><div class="sub">Uma cópia por dia ao abrir o programa; os últimos 30 dias ficam guardados.</div></div>
        <div class="actions"><button class="btn ghost sm" data-open="backups">${icon('folder', 'sm')}Pasta</button></div></div>
      <div class="card-body">${items.length ? `<ul class="list">${items.map((b) => `<li>
        <span class="grow"><b>${esc(label(b.name))}</b><div class="cell-sub">${esc(fmtDateTime(b.modified))} · ${kb(b.size)}</div></span>
        <button class="btn sm" data-restore="${esc(b.name)}">${icon('refresh', 'sm')}Restaurar</button></li>`).join('')}</ul>`
        : emptyState('Nenhum backup automático ainda', 'O primeiro é criado na próxima vez que você abrir o programa.', 'database')}
        <p class="muted" style="font-size:12.5px;margin-top:10px">Pasta: <span class="path" style="display:inline;padding:2px 6px">${esc(folder)}</span></p></div>
    </section></div>`;

  const reload = async () => { await ctx.refreshMeta(); await data(node, ctx); };
  on(node, 'click', '[data-open]', async (e, b) => {
    try { await api.post(`/api/open-folder?which=${b.dataset.open}`); } catch (err) { errorToast(err); }
  });
  $('[data-backup]', node).addEventListener('click', () => download('/api/backup'));
  $('[data-restore-file]', node).addEventListener('click', () => $('#restore-file', node).click());
  $('#restore-file', node).addEventListener('change', async (e) => {
    const f = e.target.files[0];
    e.target.value = '';
    if (!f) return;
    if (!await confirmRestore(f.name)) return;
    try {
      const r = await api.upload('/api/restore', f);
      toast(`Backup restaurado: ${plural(r.entries, 'lançamento', 'lançamentos')}.`);
      await ctx.changed();
    } catch (err) { errorToast(err); }
  });
  on(node, 'click', '[data-restore]', async (e, b) => {
    if (!await confirmRestore(label(b.dataset.restore))) return;
    try {
      const r = await api.post(`/api/restore?name=${encodeURIComponent(b.dataset.restore)}`);
      toast(`Backup restaurado: ${plural(r.entries, 'lançamento', 'lançamentos')}.`);
      await ctx.changed();
    } catch (err) { errorToast(err); }
  });
  $('[data-import]', node).addEventListener('click', () => $('#import-file', node).click());
  $('#import-file', node).addEventListener('change', async (e) => {
    const f = e.target.files[0];
    e.target.value = '';
    if (!f) return;
    try {
      const r = await api.upload('/api/import-legacy', f);
      toast(r.imported ? `${plural(r.imported, 'lançamento importado', 'lançamentos importados')}${r.skipped ? ` (${r.skipped} já existiam)` : ''}.`
        : 'Nenhum lançamento novo: todos já existiam.', r.imported ? 'ok' : 'info');
      await reload();
    } catch (err) { errorToast(err); }
  });
}

function label(name) {
  let m = name.match(/^automatico_(\d{4}-\d{2}-\d{2})\.json$/);
  if (m) return `Automático de ${fmtDate(m[1])}`;
  m = name.match(/^antes-da-restauracao_(\d{4}-\d{2}-\d{2})_/);
  if (m) return `Antes da restauração de ${fmtDate(m[1])}`;
  return name;
}

function confirmRestore(what) {
  return confirmDialog({
    title: 'Restaurar backup?',
    message: `Os dados atuais serão substituídos por <b>${esc(what)}</b>.<br><br>Antes disso, uma cópia do estado atual é guardada nos backups, então dá para desfazer.`,
    confirm: 'Restaurar',
  });
}
