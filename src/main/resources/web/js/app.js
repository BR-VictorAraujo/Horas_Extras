// Inicialização, estrutura (menu lateral + barra superior), tema e roteamento.
import { api } from './api.js';
import { $, esc, icon, signed, errorToast, on, toast } from './ui.js';
import { openEntryForm } from './entry-form.js';
import * as dashboard from './pages/dashboard.js';
import * as entries from './pages/entries.js';
import * as reports from './pages/reports.js';
import * as settings from './pages/settings.js';

const app = document.getElementById('app');

const ROUTES = [
  { path: '/', label: 'Painel', icon: 'dashboard', page: dashboard },
  { path: '/lancamentos', label: 'Lançamentos', icon: 'clock', page: entries },
  { path: '/relatorios', label: 'Relatórios', icon: 'report', page: reports },
  { path: '/configuracoes', label: 'Configurações', icon: 'settings', page: settings },
];

/** Contexto compartilhado com as páginas. */
const ctx = {
  meta: null,
  get settings() { return ctx.meta.settings; },
  get categories() { return ctx.meta.categories; },
  category(id) { return ctx.meta.categories.find((c) => c.id === id); },
  async refreshMeta() {
    ctx.meta = await api.get('/api/meta');
    applyTheme();
    renderSideBalance();
  },
  navigate(path, params) {
    const q = params ? `?${new URLSearchParams(params)}` : '';
    location.hash = `#${path}${q}`;
  },
  params() {
    const i = location.hash.indexOf('?');
    return Object.fromEntries(new URLSearchParams(i >= 0 ? location.hash.slice(i + 1) : ''));
  },
  setHeader(title, crumb = '') {
    $('#top-title').textContent = title;
    $('#top-crumb').textContent = crumb;
    document.title = title === 'Painel' ? 'Horas Extras' : `${title} · Horas Extras`;
  },
  /** Abre o formulário de lançamento e, se salvar, recarrega a página atual. */
  async launch(entry, defaults) {
    const saved = await openEntryForm(ctx, entry, defaults);
    if (saved) { await ctx.refreshMeta(); route(); }
    return saved;
  },
  async changed() { await ctx.refreshMeta(); route(); },
  reload: () => route(),
};

// ─── Tema ────────────────────────────────────────────────────────────────

const darkQuery = matchMedia('(prefers-color-scheme: dark)');
function resolvedTheme() {
  const t = ctx.meta?.settings?.theme || 'auto';
  return t === 'auto' ? (darkQuery.matches ? 'dark' : 'light') : t;
}
function applyTheme() {
  const t = resolvedTheme();
  document.documentElement.dataset.theme = t;
  try { localStorage.setItem('he-theme', t); } catch { /* sem armazenamento */ }
  const btn = $('#btn-theme');
  if (btn) {
    btn.innerHTML = icon(t === 'dark' ? 'sun' : 'moon');
    btn.title = t === 'dark' ? 'Usar tema claro' : 'Usar tema escuro';
  }
}
darkQuery.addEventListener('change', applyTheme);

async function toggleTheme() {
  const next = resolvedTheme() === 'dark' ? 'light' : 'dark';
  try {
    ctx.meta.settings = await api.put('/api/settings', { theme: next });
    applyTheme();
  } catch (e) { errorToast(e); }
}

// ─── Inicialização ───────────────────────────────────────────────────────

async function boot() {
  try {
    await ctx.refreshMeta();
  } catch (e) {
    app.innerHTML = `<div class="boot"><img src="/assets/logo.svg" alt="" width="48" height="48"><span>${esc(e.message)}</span>
      <button class="btn" id="retry">Tentar novamente</button></div>`;
    $('#retry').addEventListener('click', () => location.reload());
    return;
  }
  renderShell();
  route();
}

function renderShell() {
  app.innerHTML = `<div class="shell">
    <aside class="sidebar" aria-label="Menu principal">
      <a class="brand" href="#/"><img src="/assets/logo.svg" alt=""><span><b>Horas Extras</b><small>Apontamento pessoal</small></span></a>
      <nav class="nav" id="nav"></nav>
      <div class="side-foot"><div id="side-balance"></div><div class="side-version">Versão ${esc(ctx.meta.version)}</div></div>
    </aside>
    <div class="main">
      <header class="topbar">
        <button class="btn ghost icon menu-btn" id="menu-btn" aria-label="Abrir menu">${icon('menu')}</button>
        <div class="grow" style="min-width:0"><h1 id="top-title"></h1><div class="crumb" id="top-crumb"></div></div>
        <button class="btn ghost icon" id="btn-theme" aria-label="Alternar tema"></button>
        <button class="btn primary" id="btn-launch" title="Nova hora extra (N)">${icon('plus')}<span class="lbl">Nova hora extra</span></button>
      </header>
      <main class="page" id="page" tabindex="-1"></main>
    </div></div>`;
  renderNav();
  renderSideBalance();
  applyTheme();
  const shell = $('.shell', app);
  $('#menu-btn').addEventListener('click', () => shell.classList.toggle('nav-open'));
  shell.addEventListener('click', (e) => {
    if (shell.classList.contains('nav-open') && !e.target.closest('.sidebar') && !e.target.closest('#menu-btn')) shell.classList.remove('nav-open');
  });
  on(shell, 'click', '.nav a', () => shell.classList.remove('nav-open'));
  $('#btn-launch').addEventListener('click', () => ctx.launch());
  $('#btn-theme').addEventListener('click', toggleTheme);
  document.addEventListener('keydown', (e) => {
    if (e.key.toLowerCase() !== 'n' || e.ctrlKey || e.metaKey || e.altKey) return;
    if (document.querySelector('.overlay') || e.target.closest('input, textarea, select')) return;
    e.preventDefault();
    ctx.launch();
  });
}

function renderNav() {
  const nav = $('#nav');
  if (!nav) return;
  const current = currentPath();
  nav.innerHTML = ROUTES.map((r) =>
    `<a href="#${r.path}" class="${r.path === current ? 'active' : ''}" ${r.path === current ? 'aria-current="page"' : ''}>${icon(r.icon)}<span>${esc(r.label)}</span></a>`).join('');
}

function renderSideBalance() {
  const box = $('#side-balance');
  if (!box || !ctx.meta) return;
  const b = ctx.meta.balance;
  box.innerHTML = `<div class="side-balance"><span>Saldo acumulado</span><b class="${b < 0 ? 'neg' : ''}">${signed(b)}</b></div>`;
}

function currentPath() {
  const h = location.hash.replace(/^#/, '') || '/';
  return h.split('?')[0] || '/';
}

let renderSeq = 0;
async function route() {
  if (!$('#page')) return;
  const path = currentPath();
  const r = ROUTES.find((x) => x.path === path) || ROUTES[0];
  renderNav();
  const page = $('#page');
  const seq = ++renderSeq;
  if (!page.firstChild) page.innerHTML = '<div class="empty"><span class="spinner"></span></div>';
  try {
    const node = document.createElement('div');
    await r.page.render(node, ctx);
    if (seq !== renderSeq) return;   // já navegou para outra página
    // cada renderização usa um nó novo: os listeners da página anterior são descartados junto com ele
    page.replaceChildren(node);
    r.page.mounted?.(node, ctx);
  } catch (e) {
    if (seq !== renderSeq) return;
    page.innerHTML = `<div class="alert error">${icon('xCircle')}<div>${esc(e.message)}</div></div>`;
    if (e.status === 0) toast(e.message, 'err');
  }
}

addEventListener('hashchange', () => { $('#page')?.replaceChildren(); route(); });

boot();
