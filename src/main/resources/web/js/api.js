// Cliente da API local: JSON, cabeçalho de proteção e tratamento padronizado de erros.

export class ApiError extends Error {
  constructor(status, message, fields) {
    super(message);
    this.status = status;
    this.fields = fields || {};
  }
}

async function request(method, url, body, raw) {
  const opts = { method, headers: { 'X-Requested-With': 'fetch' }, credentials: 'same-origin' };
  if (body !== undefined) {
    if (raw) {
      opts.body = body;
      opts.headers['Content-Type'] = 'application/octet-stream';
    } else {
      opts.body = JSON.stringify(body);
      opts.headers['Content-Type'] = 'application/json';
    }
  }
  let res;
  try {
    res = await fetch(url, opts);
  } catch {
    throw new ApiError(0, 'O Horas Extras foi fechado. Abra o programa novamente.');
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new ApiError(res.status, data.error || 'Erro inesperado.', data.fields);
  }
  return data;
}

export const api = {
  get: (url, params) => request('GET', withQuery(url, params)),
  post: (url, body) => request('POST', url, body ?? {}),
  put: (url, body) => request('PUT', url, body ?? {}),
  del: (url) => request('DELETE', url),
  upload: (url, blob) => request('POST', url, blob, true),
};

export function withQuery(url, params) {
  if (!params) return url;
  const q = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && v !== '') q.set(k, Array.isArray(v) ? v.join(',') : v);
  }
  const s = q.toString();
  return s ? `${url}?${s}` : url;
}

/** Baixa um arquivo gerado pelo servidor sem sair da página. */
export function download(url, params) {
  const a = document.createElement('a');
  a.href = withQuery(url, params);
  a.download = '';
  document.body.append(a);
  a.click();
  a.remove();
}
