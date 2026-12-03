const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';

const TOKEN_KEY = 'virex_token';
const TOKEN_EXPIRY_KEY = 'virex_token_expiry';
const DEFAULT_EXPIRY_MS = 86400000;
const REFRESH_THRESHOLD_MS = 120000;

export function getTokenExpiry() {
  try {
    const raw = localStorage.getItem(TOKEN_EXPIRY_KEY);
    if (!raw) return null;
    const parsed = parseInt(raw, 10);
    return Number.isFinite(parsed) ? parsed : null;
  } catch {
    return null;
  }
}

export function getToken() {
  try {
    const token = localStorage.getItem(TOKEN_KEY);
    const expiry = getTokenExpiry();
    if (!token || !expiry) return null;
    if (Date.now() > expiry) {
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

export function isTokenExpiringSoon(thresholdMs = REFRESH_THRESHOLD_MS) {
  const expiry = getTokenExpiry();
  if (!expiry) return false;
  return expiry - Date.now() <= thresholdMs;
}

let pendingRefreshPromise = null;

/**
 * Ensures a valid, non-expired JWT is available before establishing or reconnecting
 * a WebSocket session. Proactively refreshes the token if it is near expiration.
 */
export async function ensureValidToken(thresholdMs = REFRESH_THRESHOLD_MS) {
  const token = getToken();
  if (!token) {
    return null;
  }
  if (!isTokenExpiringSoon(thresholdMs)) {
    return token;
  }

  if (!pendingRefreshPromise) {
    pendingRefreshPromise = (async () => {
      try {
        const res = await fetch(`${API_BASE_URL}/api/auth/refresh`, {
          method: 'POST',
          headers: {
            Authorization: `Bearer ${token}`,
            'Content-Type': 'application/json',
          },
        });
        if (!res.ok) {
          if (res.status === 401 || res.status === 403) {
            clearToken();
            return null;
          }
          return token;
        }
        const data = await res.json();
        if (data?.token) {
          setToken(data.token, data.expiresInMs || DEFAULT_EXPIRY_MS);
          return data.token;
        }
        return token;
      } catch {
        // Network still recovering; return current non-expired token if still valid
        return getToken();
      } finally {
        pendingRefreshPromise = null;
      }
    })();
  }

  return pendingRefreshPromise;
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
