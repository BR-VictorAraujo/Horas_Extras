// Formulário de lançamento (hora extra ou compensação) com cálculo ao vivo.
import { api } from './api.js';
import {
  $, $$, esc, icon, hours, hm, parseDuration, today, fmtDate, weekday, modal, toast, errorToast,
  formData, showFieldErrors, clearErrors, busy, confirmDialog,
} from './ui.js';

const LAST_KEY = 'he-last-entry';
const readLast = () => { try { return JSON.parse(localStorage.getItem(LAST_KEY) || '{}'); } catch { return {}; } };
const saveLast = (d) => { try { localStorage.setItem(LAST_KEY, JSON.stringify(d)); } catch { /* ignore */ } };

/**
 * Abre o formulário. Resolve `true` se algo foi salvo ou excluído.
 * entry: lançamento existente (edição) ou undefined; defaults: { date, type }.
 */
export function openEntryForm(ctx, entry, defaults = {}) {
  const editing = !!entry;
  const last = readLast();
  const e = entry || {
    type: defaults.type || 'CREDITO',
    date: defaults.date || today(),
    start: last.start || '18:00',
    end: last.end || '20:00',
    breakMinutes: last.breakMinutes ?? ctx.settings.defaultBreak ?? 0,
    categoryId: null,
    description: '', client: '', ticket: '', minutes: 60,
  };
  let changedSomething = false;

  const cats = ctx.categories.filter((c) => c.active || c.id === e.categoryId);
  const catOptions = cats.map((c) => `<option value="${c.id}" ${c.id === e.categoryId ? 'selected' : ''}>${esc(c.name)}</option>`).join('');
  const hasExtra = !!(e.client || e.ticket);

  const body = `<form novalidate autocomplete="off">
    <div class="seg lg" role="group" aria-label="Tipo de lançamento" style="margin-bottom:16px">
      <button type="button" data-type="CREDITO">${icon('clock', 'sm')}Hora extra</button>
      <button type="button" data-type="DEBITO">${icon('coffee', 'sm')}Compensação</button>
    </div>
    <div class="form-grid">
      <div class="field"><label for="ef-date">Data<span class="req">*</span></label>
        <input id="ef-date" class="input" type="date" name="date" value="${esc(e.date)}" max="${today()}" required><span class="err"></span></div>
      <div class="field only-credit"><label for="ef-cat">Tipo de hora extra<span class="req">*</span></label>
        <select id="ef-cat" class="input" name="categoryId">${catOptions}</select><span class="err"></span></div>
      <div class="field only-debit"><label for="ef-min">Horas compensadas<span class="req">*</span></label>
        <input id="ef-min" class="input" name="minutesText" inputmode="numeric" placeholder="h:mm" value="${esc(hm(e.type === 'DEBITO' ? e.minutes : 60))}">
        <span class="err" data-field="minutes"></span></div>
    </div>
    <div class="form-grid three only-credit" style="margin-top:14px">
      <div class="field"><label for="ef-start">Início<span class="req">*</span></label>
        <input id="ef-start" class="input" type="time" name="start" value="${esc(e.start || '')}" required><span class="err"></span></div>
      <div class="field"><label for="ef-end">Término<span class="req">*</span></label>
        <input id="ef-end" class="input" type="time" name="end" value="${esc(e.end || '')}" required><span class="err"></span></div>
      <div class="field"><label for="ef-break">Intervalo (min)</label>
        <input id="ef-break" class="input" type="number" min="0" max="600" step="5" name="breakMinutes" value="${esc(e.breakMinutes || 0)}"><span class="err"></span></div>
    </div>
    <div class="quick only-credit" style="margin-top:8px" aria-label="Intervalo rápido">
      ${[0, 15, 30, 60].map((m) => `<button type="button" data-break="${m}">${m === 0 ? 'Sem intervalo' : m === 60 ? '1h de intervalo' : `${m} min`}</button>`).join('')}
    </div>
    <div class="quick only-debit" style="margin-top:8px">
      ${[60, 120, 240, 480].map((m) => `<button type="button" data-comp="${m}">${hours(m)}</button>`).join('')}
    </div>

    <div class="only-credit" style="margin-top:16px">
      <div class="calc-box" id="ef-calc">
        <div><span>Período</span><b data-k="gross">—</b></div>
        <div><span>Intervalo</span><b data-k="break">—</b></div>
        <div><span>Noturnas</span><b data-k="night">—</b></div>
        <div class="total"><span>Total</span><b data-k="total">—</b></div>
      </div>
      <div class="calc-note" id="ef-note"></div>
    </div>

    <div class="field" style="margin-top:14px"><label for="ef-desc">Descrição</label>
      <textarea id="ef-desc" class="input" name="description" maxlength="500" placeholder="O que foi feito? (opcional)">${esc(e.description || '')}</textarea>
      <span class="err"></span></div>
    <details class="more only-credit" style="margin-top:12px" ${hasExtra ? 'open' : ''}>
      <summary>${icon('chevronDown', 'sm')}Cliente e chamado</summary>
      <div class="form-grid">
        <div class="field"><label for="ef-client">Cliente</label><input id="ef-client" class="input" name="client" maxlength="120" value="${esc(e.client || '')}"><span class="err"></span></div>
        <div class="field"><label for="ef-ticket">Chamado</label><input id="ef-ticket" class="input" name="ticket" maxlength="40" value="${esc(e.ticket || '')}"><span class="err"></span></div>
      </div>
    </details>
    <button hidden></button>
  </form>`;

  const footer = `${editing ? `<button class="btn danger left" data-del>${icon('trash', 'sm')}Excluir</button>` : '<span class="left faint hide-sm" style="font-size:12px"><kbd>Ctrl</kbd> + <kbd>Enter</kbd> salva</span>'}
    <button class="btn" data-close>Cancelar</button>
    ${editing ? '' : '<button class="btn" data-save-new>Salvar e novo</button>'}
    <button class="btn primary" data-save>${icon('check', 'sm')}Salvar</button>`;

  return modal({
    title: editing ? 'Editar lançamento' : 'Novo lançamento',
    subtitle: editing && e.legacy ? 'Importado da versão anterior' : '',
    size: 'wide',
    body,
    footer,
    onOpen: (dlg, close) => {
      const form = $('form', dlg);
      let type = e.type;
      let categoryTouched = editing;
      let seq = 0;

      const setType = (t) => {
        type = t;
        $$('[data-type]', dlg).forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.type === t)));
        $$('.only-credit', dlg).forEach((x) => x.classList.toggle('hidden', t !== 'CREDITO'));
        $$('.only-debit', dlg).forEach((x) => x.classList.toggle('hidden', t !== 'DEBITO'));
        $('#mdl-title', dlg).textContent = editing ? 'Editar lançamento' : t === 'CREDITO' ? 'Nova hora extra' : 'Nova compensação';
        clearErrors(form);
        refresh();
      };

      const markQuick = () => {
        const b = +$('#ef-break', dlg).value || 0;
        $$('[data-break]', dlg).forEach((x) => x.setAttribute('aria-pressed', String(+x.dataset.break === b)));
        const c = parseDuration($('#ef-min', dlg).value);
        $$('[data-comp]', dlg).forEach((x) => x.setAttribute('aria-pressed', String(+x.dataset.comp === c)));
      };

      async function refresh() {
        markQuick();
        if (type !== 'CREDITO') return;
        const d = formData(form);
        const my = ++seq;
        let p;
        try {
          p = await api.post('/api/entries/preview', { date: d.date, start: d.start, end: d.end, breakMinutes: +d.breakMinutes || 0 });
        } catch { return; }
        if (my !== seq) return;
        const set = (k, v) => { $(`[data-k="${k}"]`, dlg).textContent = v; };
        if (p.gross === undefined) {
          ['gross', 'break', 'night', 'total'].forEach((k) => set(k, '—'));
        } else {
          set('gross', hours(p.gross));
          set('break', p.breakMinutes ? `-${hours(p.breakMinutes)}` : '—');
          set('night', p.night ? hours(p.night) : '—');
          set('total', p.minutes > 0 ? hours(p.minutes) : '—');
        }
        if (!categoryTouched && p.suggestedCategoryId) $('#ef-cat', dlg).value = String(p.suggestedCategoryId);
        const notes = [];
        if (d.date) notes.push(`<span>${icon('calendar', 'sm')} ${esc(weekday(d.date))}, ${esc(fmtDate(d.date))}</span>`);
        if (p.holiday) notes.push(`<span class="tag info">Feriado: ${esc(p.holiday)}</span>`);
        else if (p.sunday) notes.push('<span class="tag info">Domingo</span>');
        if (p.overnight) notes.push(`<span class="tag">Termina no dia seguinte${p.nextHoliday ? ` (${esc(p.nextHoliday)})` : ''}</span>`);
        if (p.night) notes.push('<span class="tag night">Inclui horário noturno (22h–5h)</span>');
        if (p.gross > 120 && p.minutes > 0 && ctx.settings.dailyLimitWarning) notes.push('<span class="tag warn">Acima de 2h no período</span>');
        $('#ef-note', dlg).innerHTML = notes.join('');
      }

      const payload = () => {
        const d = formData(form);
        const out = { type, date: d.date, description: d.description };
        if (type === 'CREDITO') {
          Object.assign(out, {
            start: d.start, end: d.end, breakMinutes: +d.breakMinutes || 0,
            categoryId: d.categoryId ? +d.categoryId : null, client: d.client, ticket: d.ticket,
          });
        } else {
          const m = parseDuration(d.minutesText);
          out.minutes = m === null ? -1 : m;
        }
        return out;
      };

      const save = (again) => busy($(again ? '[data-save-new]' : '[data-save]', dlg), async () => {
        const data = payload();
        if (data.type === 'DEBITO' && data.minutes < 0) {
          showFieldErrors(form, { minutes: 'Use o formato h:mm (ex.: 1:30).' });
          return;
        }
        try {
          const r = editing ? await api.put(`/api/entries/${e.id}`, data) : await api.post('/api/entries', data);
          changedSomething = true;
          if (data.type === 'CREDITO') saveLast({ start: data.start, end: data.end, breakMinutes: data.breakMinutes });
          if (r.warnings?.length) toast(editing ? 'Lançamento atualizado.' : 'Lançamento salvo.', 'warn', r.warnings);
          else toast(editing ? 'Lançamento atualizado.' : 'Lançamento salvo.');
          if (again) {
            // mantém tipo e horários; avança a data um dia (sem passar de hoje)
            const next = new Date(`${data.date}T12:00`);
            next.setDate(next.getDate() + 1);
            const iso = next.toISOString().slice(0, 10);
            $('#ef-date', dlg).value = iso > today() ? today() : iso;
            $('#ef-desc', dlg).value = '';
            categoryTouched = false;
            clearErrors(form);
            refresh();
            $('#ef-date', dlg).focus();
          } else {
            close(true);
          }
        } catch (err) {
          if (!showFieldErrors(form, err.fields) || err.status === 409) errorToast(err);
        }
      });

      $$('[data-type]', dlg).forEach((b) => b.addEventListener('click', () => setType(b.dataset.type)));
      $$('[data-break]', dlg).forEach((b) => b.addEventListener('click', () => { $('#ef-break', dlg).value = b.dataset.break; refresh(); }));
      $$('[data-comp]', dlg).forEach((b) => b.addEventListener('click', () => { $('#ef-min', dlg).value = hm(+b.dataset.comp); markQuick(); }));
      $('#ef-cat', dlg).addEventListener('change', () => { categoryTouched = true; });
      form.addEventListener('input', (ev) => { if (ev.target.name !== 'description') refresh(); });
      form.addEventListener('submit', (ev) => { ev.preventDefault(); save(false); });
      dlg.addEventListener('keydown', (ev) => { if (ev.key === 'Enter' && (ev.ctrlKey || ev.metaKey)) { ev.preventDefault(); save(false); } });
      $('[data-save]', dlg).addEventListener('click', () => save(false));
      $('[data-save-new]', dlg)?.addEventListener('click', () => save(true));
      $('[data-del]', dlg)?.addEventListener('click', async () => {
        if (await deleteEntry(e)) close(true);
      });
      setType(type);
      $('#ef-date', dlg).focus();
    },
  }).then((v) => v === true || changedSomething);
}

/** Pergunta e exclui. Resolve true se excluiu. */
export async function deleteEntry(e) {
  const what = e.type === 'CREDITO'
    ? `a hora extra de <b>${esc(fmtDate(e.date))}</b> (${esc(e.start)}–${esc(e.end)}, ${hours(e.minutes)})`
    : `a compensação de <b>${hours(e.minutes)}</b> em <b>${esc(fmtDate(e.date))}</b>`;
  const ok = await confirmDialog({ title: 'Excluir lançamento?', message: `Você vai excluir ${what}. Esta ação não pode ser desfeita.`, confirm: 'Excluir', danger: true });
  if (!ok) return false;
  try {
    await api.del(`/api/entries/${e.id}`);
    toast('Lançamento excluído.');
    return true;
  } catch (err) {
    errorToast(err);
    return false;
  }
}

/** Duplica um lançamento para outra data. Resolve true se criou. */
export function duplicateEntry(e) {
  return modal({
    title: 'Duplicar lançamento',
    subtitle: e.type === 'CREDITO' ? `${esc(e.start)}–${esc(e.end)} · ${hours(e.minutes)}` : `Compensação de ${hours(e.minutes)}`,
    size: 'narrow',
    body: `<form novalidate><div class="field"><label for="dup-date">Nova data</label>
      <input id="dup-date" class="input" type="date" name="date" value="${today()}" max="${today()}" autofocus><span class="err"></span></div><button hidden></button></form>`,
    footer: '<button class="btn" data-close>Cancelar</button><button class="btn primary" data-ok>Duplicar</button>',
    onOpen: (dlg, close) => {
      const form = $('form', dlg);
      const go = () => busy($('[data-ok]', dlg), async () => {
        try {
          const r = await api.post(`/api/entries/${e.id}/duplicate`, formData(form));
          toast('Lançamento duplicado.', r.warnings?.length ? 'warn' : 'ok', r.warnings);
          close(true);
        } catch (err) {
          if (!showFieldErrors(form, err.fields) || err.status === 409) errorToast(err);
        }
      });
      $('[data-ok]', dlg).addEventListener('click', go);
      form.addEventListener('submit', (ev) => { ev.preventDefault(); go(); });
    },
  }).then((v) => v === true);
}
