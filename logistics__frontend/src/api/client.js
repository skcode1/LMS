import {
  getToken,
  getTokenExpiry,
  getSessionUser,
  setToken,
  clearToken,
  isTokenExpiringSoon,
  purgeLegacyStorage,
} from './tokenStore';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';
const DEFAULT_EXPIRY_MS = 900000;
const REFRESH_THRESHOLD_MS = 60000;

export {
  getToken,
  getTokenExpiry,
  getSessionUser,
  setToken,
  clearToken,
  isTokenExpiringSoon,
  purgeLegacyStorage,
};

const authExpiredListeners = new Set();

export function onAuthExpired(listener) {
  authExpiredListeners.add(listener);
  return () => {
    authExpiredListeners.delete(listener);
  };
}

function notifyAuthExpired() {
  authExpiredListeners.forEach((listener) => {
    try {
      listener();
    } catch {
      // Ignore listener errors
    }
  });
}

function isAnyAuthPath(path) {
  return path.startsWith('/api/auth/');
}

function isUnauthenticatedAuthFlow(path) {
  return (
    path.startsWith('/api/auth/login') ||
    path.startsWith('/api/auth/register') ||
    path.startsWith('/api/auth/refresh') ||
    path.startsWith('/api/auth/logout') && !path.startsWith('/api/auth/logout-all') ||
    path.startsWith('/api/auth/mfa/verify')
  );
}

function shouldOmitBearer(path) {
  return (
    path.startsWith('/api/auth/login') ||
    path.startsWith('/api/auth/register') ||
    path.startsWith('/api/auth/refresh') ||
    path.startsWith('/api/auth/mfa/verify')
  );
}

function needsIdempotencyKey(path) {
  return (
    path === '/api/orders' ||
    path.startsWith('/api/orders?') ||
    path === '/api/shipments' ||
    path.startsWith('/api/shipments?')
  );
}

function generateIdempotencyKey() {
  if (typeof globalThis !== 'undefined' && typeof globalThis.crypto?.randomUUID === 'function') {
    return globalThis.crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

let pendingRefreshPromise = null;

/**
 * Single-flight silent refresh via HttpOnly refresh cookie.
 * Concurrent API/STOMP callers share one in-flight POST /api/auth/refresh request.
 */
export async function refreshAccessToken() {
  if (!pendingRefreshPromise) {
    pendingRefreshPromise = (async () => {
      try {
        const res = await fetch(`${API_BASE_URL}/api/auth/refresh`, {
          method: 'POST',
          credentials: 'include',
          headers: {
            'X-Requested-With': 'XMLHttpRequest',
            'Content-Type': 'application/json',
          },
        });
        if (!res.ok) {
          if (res.status === 401 || res.status === 403) {
            clearToken();
            notifyAuthExpired();
          }
          return null;
        }
        const data = await res.json();
        const nextToken = data?.accessToken || data?.token;
        if (!nextToken) {
          return null;
        }
        setToken(nextToken, data.expiresInMs || DEFAULT_EXPIRY_MS, {
          email: data.email,
          role: data.role,
        });
        return nextToken;
      } catch {
        return getToken();
      } finally {
        pendingRefreshPromise = null;
      }
    })();
  }

  return pendingRefreshPromise;
}

/**
 * Restores an authenticated browser session cleanly from the HttpOnly refresh cookie.
 */
export async function hydrateSession() {
  purgeLegacyStorage();
  const existingToken = getToken();
  if (existingToken && !isTokenExpiringSoon(REFRESH_THRESHOLD_MS)) {
    const existingUser = getSessionUser();
    if (existingUser) {
      return existingUser;
    }
  }
  const refreshedToken = await refreshAccessToken();
  if (!refreshedToken) {
    return null;
  }
  return getSessionUser();
}

/**
 * Ensures a valid, non-expired JWT is available in memory before API or WebSocket use.
 */
export async function ensureValidToken(thresholdMs = REFRESH_THRESHOLD_MS) {
  const token = getToken();
  if (token && !isTokenExpiringSoon(thresholdMs)) {
    return token;
  }
  return refreshAccessToken();
}

export async function logoutSession() {
  const token = getToken();
  const headers = {
    'X-Requested-With': 'XMLHttpRequest',
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  try {
    await fetch(`${API_BASE_URL}/api/auth/logout`, {
      method: 'POST',
      credentials: 'include',
      headers,
    });
  } catch {
    // Always clear local in-memory session even if network is unavailable
  } finally {
    clearToken();
    notifyAuthExpired();
  }
}

export async function logoutAllSessions() {
  const token = getToken();
  const headers = {
    'X-Requested-With': 'XMLHttpRequest',
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  try {
    await fetch(`${API_BASE_URL}/api/auth/logout-all`, {
      method: 'POST',
      credentials: 'include',
      headers,
    });
  } catch {
    // Always clear local in-memory session even if network is unavailable
  } finally {
    clearToken();
    notifyAuthExpired();
  }
}

function buildUrl(path, params) {
  const base = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
  if (!params || typeof params !== 'object') {
    return base;
  }
  const search = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      search.append(key, String(value));
    }
  });
  const query = search.toString();
  if (!query) {
    return base;
  }
  return `${base}${base.includes('?') ? '&' : '?'}${query}`;
}

function splitOptions(optionsOrHeaders) {
  if (!optionsOrHeaders || typeof optionsOrHeaders !== 'object') {
    return { headers: undefined, params: undefined };
  }
  if ('params' in optionsOrHeaders || 'headers' in optionsOrHeaders) {
    return {
      headers: optionsOrHeaders.headers,
      params: optionsOrHeaders.params,
    };
  }
  return { headers: optionsOrHeaders, params: undefined };
}

async function request(path, options = {}, retried = false) {
  const url = buildUrl(path, options.params);
  const authPath = isAnyAuthPath(path);
  const unauthenticatedAuth = isUnauthenticatedAuthFlow(path);
  const omitBearer = shouldOmitBearer(path);

  let token = getToken();
  if (!unauthenticatedAuth && !retried && getTokenExpiry() !== null && isTokenExpiringSoon(REFRESH_THRESHOLD_MS)) {
    token = await ensureValidToken(REFRESH_THRESHOLD_MS);
  }

  const headers = { ...options.headers };
  if (token && !omitBearer) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (authPath) {
    headers['X-Requested-With'] = 'XMLHttpRequest';
  }
  if (options.body && !(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
  }

  const { params: _params, ...fetchOptions } = options;
  if (authPath) {
    fetchOptions.credentials = 'include';
  }

  const res = await fetch(url, { ...fetchOptions, headers });

  if (res.status === 401 && !unauthenticatedAuth) {
    if (!retried) {
      const refreshed = await refreshAccessToken();
      if (refreshed) {
        return request(path, options, true);
      }
    }
    clearToken();
    notifyAuthExpired();
    throw new Error('Unauthorized');
  }

  if (!res.ok) {
    let detail = '';
    try {
      const body = await res.json();
      if (body.validationErrors && typeof body.validationErrors === 'object') {
        detail = Object.values(body.validationErrors).join(', ');
      } else if (body.error) {
        detail = body.error;
      } else {
        detail = JSON.stringify(body);
      }
    } catch {
      /* ignore */
    }
    const retryAfterHeader = res.headers?.get?.('Retry-After');
    const retryAfter = retryAfterHeader ? parseInt(retryAfterHeader, 10) : NaN;
    if (!detail) {
      if (res.status === 409) {
        detail = 'Conflict: resource was modified concurrently. Please refresh and retry.';
      } else if (res.status === 429) {
        detail = Number.isFinite(retryAfter)
          ? `Rate limit exceeded. Retry in ${retryAfter}s.`
          : 'Too many requests. Please wait before retrying.';
      } else {
        detail = res.statusText || `Request failed (${res.status})`;
      }
    }
    const err = new Error(detail);
    err.status = res.status;
    if (Number.isFinite(retryAfter)) {
      err.retryAfterSeconds = retryAfter;
    }
    throw err;
  }

  if (res.status === 204) return null;
  return res.json();
}

export const api = {
  get: (path, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, { method: 'GET', headers, params });
  },
  post: (path, body, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    const mergedHeaders = { ...headers };
    if (
      needsIdempotencyKey(path) &&
      !mergedHeaders['Idempotency-Key'] &&
      !mergedHeaders['idempotency-key']
    ) {
      mergedHeaders['Idempotency-Key'] = generateIdempotencyKey();
    }
    return request(path, {
      method: 'POST',
      body: body != null ? JSON.stringify(body) : undefined,
      headers: mergedHeaders,
      params,
    });
  },
  put: (path, body, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, {
      method: 'PUT',
      body: body != null ? JSON.stringify(body) : undefined,
      headers,
      params,
    });
  },
  patch: (path, body, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, {
      method: 'PATCH',
      body: body != null ? JSON.stringify(body) : undefined,
      headers,
      params,
    });
  },
  del: (path, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, { method: 'DELETE', headers, params });
  },
};
