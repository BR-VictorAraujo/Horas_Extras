// Utilitários de interface: formatação, ícones, modais, menus, avisos e formulários.

// ─── Formatação ──────────────────────────────────────────────────────────

export const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

/** 150 → "2h30" */
export function hours(min) {
  const m = Math.abs(Math.round(min || 0));
  return `${min < 0 ? '-' : ''}${Math.floor(m / 60)}h${String(m % 60).padStart(2, '0')}`;
}
export const signed = (min) => (min > 0 ? '+' : '') + hours(min);
/** 90 → "1:30" (para campos de duração) */
export const hm = (min) => `${Math.floor((min || 0) / 60)}:${String((min || 0) % 60).padStart(2, '0')}`;
/** "1:30", "1h30", "90" (minutos se sem separador e > 12), "1,5" → minutos; null se inválido */
export function parseDuration(v) {
  const t = String(v ?? '').trim().toLowerCase().replace('h', ':').replace(/:$/, ':0');
  if (!t) return 0;
  let m = t.match(/^(\d{1,2}):(\d{1,2})$/);
  if (m) return +m[2] < 60 ? +m[1] * 60 + +m[2] : null;
  m = t.match(/^(\d+)[.,](\d+)$/);
  if (m) return Math.round(parseFloat(`${m[1]}.${m[2]}`) * 60);
  m = t.match(/^\d+$/);
  if (m) return +t <= 12 ? +t * 60 : +t;
  return null;
}

export const MONTHS = ['Janeiro', 'Fevereiro', 'Março', 'Abril', 'Maio', 'Junho', 'Julho', 'Agosto', 'Setembro', 'Outubro', 'Novembro', 'Dezembro'];
export const MONTHS_SHORT = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
const WEEKDAYS = ['dom', 'seg', 'ter', 'qua', 'qui', 'sex', 'sáb'];

export function parseDate(iso) {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
}
export function fmtDate(iso) {
  if (!iso) return '';
  const [y, m, d] = iso.slice(0, 10).split('-');
  return `${d}/${m}/${y}`;
}
export function fmtDateTime(iso) {
  if (!iso) return '';
  return `${fmtDate(iso)} ${iso.slice(11, 16)}`;
}
export const weekday = (iso) => WEEKDAYS[parseDate(iso).getDay()];
export function isoDate(d) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
export const today = () => isoDate(new Date());
export const currentMonth = () => today().slice(0, 7);
export function monthLabel(ym) {
  const [y, m] = ym.split('-').map(Number);
  return `${MONTHS[m - 1]} de ${y}`;
}
export function shiftMonth(ym, delta) {
  const [y, m] = ym.split('-').map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}
export function monthRange(ym) {
  const [y, m] = ym.split('-').map(Number);
  return { from: `${ym}-01`, to: isoDate(new Date(y, m, 0)) };
}
export const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;

// ─── Ícones (traço 24x24) ────────────────────────────────────────────────

const PATHS = {
  dashboard: '<rect x="3" y="3" width="7" height="9" rx="1.5"/><rect x="14" y="3" width="7" height="5" rx="1.5"/><rect x="14" y="12" width="7" height="9" rx="1.5"/><rect x="3" y="16" width="7" height="5" rx="1.5"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  check: '<path d="m5 12 5 5L20 7"/>',
  checkCircle: '<circle cx="12" cy="12" r="9"/><path d="m8.5 12 2.5 2.5 4.5-5"/>',
  x: '<path d="M18 6 6 18M6 6l12 12"/>',
  xCircle: '<circle cx="12" cy="12" r="9"/><path d="m15 9-6 6M9 9l6 6"/>',
  users: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4 21v-1a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v1"/>',
  report: '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"/><path d="M14 3v5h5M9 13h6M9 17h4"/>',
  settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  edit: '<path d="M12 20h9"/><path d="M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4z"/>',
  trash: '<path d="M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/>',
  more: '<circle cx="12" cy="5" r="1.2"/><circle cx="12" cy="12" r="1.2"/><circle cx="12" cy="19" r="1.2"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
  download: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3"/>',
  upload: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M17 8l-5-5-5 5M12 3v12"/>',
  chevronLeft: '<path d="m15 18-6-6 6-6"/>',
  chevronRight: '<path d="m9 18 6-6-6-6"/>',
  chevronDown: '<path d="m6 9 6 6 6-6"/>',
  alert: '<path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"/><path d="M12 9v4M12 17h.01"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 16v-4M12 8h.01"/>',
  menu: '<path d="M3 6h18M3 12h18M3 18h18"/>',
  logout: '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9"/>',
  key: '<circle cx="7.5" cy="15.5" r="4.5"/><path d="m10.7 12.3 9.8-9.8M17 6l3 3M14.5 8.5l2 2"/>',
  building: '<rect x="4" y="2" width="16" height="20" rx="2"/><path d="M9 22v-4h6v4M8 6h.01M16 6h.01M12 6h.01M12 10h.01M12 14h.01M16 10h.01M16 14h.01M8 10h.01M8 14h.01"/>',
  calendar: '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/>',
  moon: '<path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/>',
  trendUp: '<path d="m22 7-8.5 8.5-5-5L2 17"/><path d="M16 7h6v6"/>',
  trendDown: '<path d="m22 17-8.5-8.5-5 5L2 7"/><path d="M16 17h6v-6"/>',
  wallet: '<path d="M20 12V8H6a2 2 0 0 1 0-4h12v4"/><path d="M4 6v12a2 2 0 0 0 2 2h14v-4"/><path d="M18 12a2 2 0 0 0 0 4h4v-4z"/>',
  hourglass: '<path d="M5 22h14M5 2h14M17 22v-4.17a2 2 0 0 0-.59-1.42L12 12l-4.41 4.41A2 2 0 0 0 7 17.83V22M7 2v4.17a2 2 0 0 0 .59 1.42L12 12l4.41-4.41A2 2 0 0 0 17 6.17V2"/>',
  database: '<ellipse cx="12" cy="5" rx="9" ry="3"/><path d="M3 5v14c0 1.66 4 3 9 3s9-1.34 9-3V5"/><path d="M3 12c0 1.66 4 3 9 3s9-1.34 9-3"/>',
  filter: '<path d="M22 3H2l8 9.46V19l4 2v-8.54z"/>',
  minus: '<path d="M5 12h14"/>',
  arrowRight: '<path d="M5 12h14M13 5l7 7-7 7"/>',
  file: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/>',
  shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
  monitor: '<rect x="2" y="4" width="20" height="13" rx="2"/><path d="M8 21h8M12 17v4"/>',
  copy: '<rect x="9" y="9" width="12" height="12" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>',
  folder: '<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
  tag: '<path d="M20.6 13.4 13.4 20.6a2 2 0 0 1-2.8 0L3 13V3h10l7.6 7.6a2 2 0 0 1 0 2.8z"/><circle cx="7.5" cy="7.5" r="1.5"/>',
  refresh: '<path d="M21 12a9 9 0 1 1-2.64-6.36L21 8"/><path d="M21 3v5h-5"/>',
  coffee: '<path d="M17 8h1a4 4 0 0 1 0 8h-1"/><path d="M3 8h14v9a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4z"/><path d="M6 2v2M10 2v2M14 2v2"/>',
  history: '<path d="M3 3v5h5"/><path d="M3.05 13A9 9 0 1 0 6 5.3L3 8"/><path d="M12 7v5l4 2"/>',
};
export const icon = (name, cls = '') => `<svg class="i ${cls}" viewBox="0 0 24 24" aria-hidden="true">${PATHS[name] || ''}</svg>`;

// ─── DOM ─────────────────────────────────────────────────────────────────

export const $ = (sel, root = document) => root.querySelector(sel);
export const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
export function html(str) {
  const t = document.createElement('template');
  t.innerHTML = str.trim();
  return t.content.firstElementChild;
}
export function on(root, event, selector, handler) {
  root.addEventListener(event, (e) => {
    const el = e.target.closest(selector);
    if (el && root.contains(el)) handler(e, el);
  });
}

// ─── Avisos ──────────────────────────────────────────────────────────────

export function toast(message, kind = 'ok', details) {
  const box = document.getElementById('toasts');
  const ico = kind === 'ok' ? 'checkCircle' : kind === 'err' ? 'xCircle' : kind === 'warn' ? 'alert' : 'info';
  const list = details?.length ? `<ul>${details.map((d) => `<li>${esc(d)}</li>`).join('')}</ul>` : '';
  const el = html(`<div class="toast ${kind}">${icon(ico)}<div>${esc(message)}${list}</div></div>`);
  box.append(el);
  setTimeout(() => el.remove(), kind === 'ok' ? 3800 : 7000 + (details?.length || 0) * 1500);
}

export function errorToast(err) {
  toast(err?.message || 'Erro inesperado.', 'err');
}

// ─── Modal ───────────────────────────────────────────────────────────────

/**
 * Abre um modal. `render(body, close)` monta o conteúdo; retorna uma Promise resolvida no fechamento.
 * Fecha com Esc, clique fora ou botões [data-close].
 */
export function modal({ title, subtitle = '', size = '', body = '', footer = '', onOpen }) {
  return new Promise((resolve) => {
    const prevFocus = document.activeElement;
    const ov = html(`<div class="overlay" role="presentation">
      <div class="modal ${size}" role="dialog" aria-modal="true" aria-labelledby="mdl-title">
        <div class="modal-head"><div><h3 id="mdl-title">${esc(title)}</h3>${subtitle ? `<p>${subtitle}</p>` : ''}</div>
          <button class="btn ghost icon sm" data-close aria-label="Fechar">${icon('x')}</button></div>
        <div class="modal-body">${body}</div>
        ${footer ? `<div class="modal-foot">${footer}</div>` : ''}
      </div></div>`);
    const dlg = $('.modal', ov);
    let result;
    const close = (value) => {
      result = value;
      ov.remove();
      document.removeEventListener('keydown', onKey);
      prevFocus?.focus?.();
      resolve(result);
    };
    const onKey = (e) => {
      if (e.key === 'Escape') close();
      if (e.key === 'Tab') trapFocus(e, dlg);
    };
    ov.addEventListener('mousedown', (e) => { if (e.target === ov) close(); });
    on(ov, 'click', '[data-close]', () => close());
    document.addEventListener('keydown', onKey);
    document.body.append(ov);
    onOpen?.(dlg, close);
    const first = $('[autofocus]', dlg) || $('input:not([type=hidden]):not([disabled]), select, textarea, .modal-foot .btn.primary', dlg);
    first?.focus();
  });
}

function trapFocus(e, root) {
  const els = $$('a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled])', root)
    .filter((x) => x.offsetParent !== null);
  if (!els.length) return;
  const first = els[0], last = els[els.length - 1];
  if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
  else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
}

export function confirmDialog({ title, message, confirm = 'Confirmar', danger = false }) {
  return modal({
    title,
    size: 'narrow',
    body: `<p style="color:var(--ink-2)">${message}</p>`,
    footer: `<button class="btn" data-close>Cancelar</button><button class="btn ${danger ? 'danger solid' : 'primary'}" data-ok>${esc(confirm)}</button>`,
    onOpen: (dlg, close) => {
      $('[data-ok]', dlg).addEventListener('click', () => close(true));
      $('[data-ok]', dlg).focus();
    },
  }).then((v) => v === true);
}

// ─── Menu suspenso ───────────────────────────────────────────────────────

let openMenu = null;
export function closeMenu() {
  if (openMenu) { openMenu.el.remove(); openMenu.anchor.setAttribute('aria-expanded', 'false'); openMenu = null; }
}
/** items: [{label, icon, onClick, danger}] | 'sep' | {html} */
export function popupMenu(anchor, items, align = 'right') {
  if (openMenu?.anchor === anchor) { closeMenu(); return; }
  closeMenu();
  const el = html('<div class="menu" role="menu"></div>');
  for (const it of items) {
    if (it === 'sep') { el.append(html('<hr>')); continue; }
    if (it.html) { el.append(html(it.html)); continue; }
    const b = html(`<button role="menuitem" class="${it.danger ? 'danger' : ''}">${it.icon ? icon(it.icon, 'sm') : ''}<span>${esc(it.label)}</span></button>`);
    b.addEventListener('click', () => { closeMenu(); it.onClick(); });
    el.append(b);
  }
  document.body.append(el);
  const r = anchor.getBoundingClientRect();
  const w = el.offsetWidth, h = el.offsetHeight;
  let left = align === 'right' ? r.right - w : r.left;
  left = Math.max(8, Math.min(left, innerWidth - w - 8));
  const top = r.bottom + 6 + h > innerHeight ? r.top - h - 6 : r.bottom + 6;
  Object.assign(el.style, { left: `${left}px`, top: `${Math.max(8, top)}px` });
  anchor.setAttribute('aria-expanded', 'true');
  openMenu = { el, anchor };
  el.querySelector('button')?.focus();
}
document.addEventListener('mousedown', (e) => {
  if (openMenu && !openMenu.el.contains(e.target) && !openMenu.anchor.contains(e.target)) closeMenu();
});
document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeMenu(); });
addEventListener('resize', closeMenu);
addEventListener('scroll', closeMenu, true);

// ─── Formulários ─────────────────────────────────────────────────────────

/** Lê os campos [name] do formulário como objeto. */
export function formData(form) {
  const out = {};
  for (const el of $$('[name]', form)) {
    if (el.type === 'checkbox') out[el.name] = el.checked;
    else if (el.multiple) out[el.name] = [...el.selectedOptions].map((o) => o.value);
    else out[el.name] = el.value.trim();
  }
  return out;
}

export function clearErrors(form) {
  $$('.field.invalid', form).forEach((f) => f.classList.remove('invalid'));
}

/** Mostra erros por campo vindos da API; retorna true se algum campo foi marcado. */
export function showFieldErrors(form, fields) {
  clearErrors(form);
  let firstEl = null;
  for (const [name, msg] of Object.entries(fields || {})) {
    const input = form.querySelector(`[name="${name}"]`) || form.querySelector(`[data-field="${name}"]`);
    const field = input?.closest('.field');
    if (!field) continue;
    field.classList.add('invalid');
    let err = $('.err', field);
    if (!err) { err = html('<span class="err"></span>'); field.append(err); }
    err.textContent = msg;
    firstEl ||= input;
  }
  firstEl?.focus?.();
  return !!firstEl;
}

/** Executa uma ação assíncrona mostrando carregamento no botão. */
export async function busy(button, fn) {
  if (button.disabled) return;
  const old = button.innerHTML;
  button.disabled = true;
  button.innerHTML = `<span class="spin"></span>${button.textContent.trim()}`;
  try { return await fn(); }
  finally { button.disabled = false; button.innerHTML = old; }
}

export const options = (list, selected, { value = 'id', label = 'name', empty } = {}) =>
  (empty !== undefined ? `<option value="">${esc(empty)}</option>` : '') +
  list.map((o) => `<option value="${esc(o[value])}" ${String(o[value]) === String(selected ?? '') ? 'selected' : ''}>${esc(o[label])}</option>`).join('');

export function emptyState(title, text = '', ico = 'search', action = '') {
  return `<div class="empty"><div class="ill">${icon(ico, 'lg')}</div><b>${esc(title)}</b>${text ? `<span>${text}</span>` : ''}${action}</div>`;
}

// ─── Tooltip ─────────────────────────────────────────────────────────────

let tip = null;
export function showTip(e, content) {
  if (!tip) { tip = html('<div class="tooltip" role="tooltip"></div>'); document.body.append(tip); }
  tip.innerHTML = content;
  tip.style.display = 'block';
  const w = tip.offsetWidth, h = tip.offsetHeight;
  tip.style.left = `${Math.min(e.clientX + 14, innerWidth - w - 8)}px`;
  tip.style.top = `${Math.max(8, e.clientY - h - 12)}px`;
}
export function hideTip() { if (tip) tip.style.display = 'none'; }
