// Aplica o último tema usado antes de carregar a interface (evita "piscar" em branco no tema escuro).
try {
  const t = localStorage.getItem('he-theme');
  if (t === 'dark' || t === 'light') document.documentElement.dataset.theme = t;
} catch { /* sem armazenamento local */ }
