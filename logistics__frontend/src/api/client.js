const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';

const TOKEN_KEY = 'virex_token';
const TOKEN_EXPIRY_KEY = 'virex_token_expiry';

export function getToken() {
  try {
    const token = localStorage.getItem(TOKEN_KEY);
    const expiry = localStorage.getItem(TOKEN_EXPIRY_KEY);
    if (!token || !expiry) return null;
    if (Date.now() > parseInt(expiry, 10)) {
      localStorage.removeItem(TOKEN_KEY);
      localStorage.removeItem(TOKEN_EXPIRY_KEY);
      return null;
    }
    return token;
  } catch {
    return null;
  }
}

export function setToken(token, expiresInMs) {
  localStorage.setItem(TOKEN_KEY, token);
  if (expiresInMs) {
    localStorage.setItem(TOKEN_EXPIRY_KEY, String(Date.now() + expiresInMs));
  }
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(TOKEN_EXPIRY_KEY);
}

async function request(path, options = {}) {
  const url = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
  const headers = { ...options.headers };
  const token = getToken();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (options.body && !(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
  }
  const res = await fetch(url, { ...options, headers });
  if (res.status === 401) {
    clearToken();
    window.location.href = '/';
    throw new Error('Unauthorized');
  }
  if (!res.ok) {
    let detail = res.statusText;
    try {
      const body = await res.json();
      detail = body.error || body.validationErrors || JSON.stringify(body);
    } catch { /* ignore */ }
    const err = new Error(detail);
    err.status = res.status;
    throw err;
  }
  if (res.status === 204) return null;
  return res.json();
}

export const api = {
  get: (path, headers) => request(path, { method: 'GET', headers }),
  post: (path, body, headers) => request(path, { method: 'POST', body: JSON.stringify(body), headers }),
  put: (path, body, headers) => request(path, { method: 'PUT', body: JSON.stringify(body), headers }),
  patch: (path, body, headers) => request(path, { method: 'PATCH', body: JSON.stringify(body), headers }),
  del: (path, headers) => request(path, { method: 'DELETE', headers }),
};

export { getToken, setToken, clearToken };
