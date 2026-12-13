import {
  getToken,
  getTokenExpiry,
  getSessionUser,
  setToken as storeSetToken,
  clearToken,
  isTokenExpiringSoon,
  purgeLegacyStorage,
} from './tokenStore';

const resolveApiBaseUrl = () => {
  const configured = import.meta.env.VITE_API_BASE_URL;
  if (configured !== undefined && configured !== null && String(configured).trim() !== '') {
    return String(configured).trim().replace(/\/+$/, '');
  }
  return '';
};

const API_BASE_URL = resolveApiBaseUrl();
const DEFAULT_EXPIRY_MS = 900000;
const REFRESH_THRESHOLD_MS = 60000;

const authExpiredListeners = new Set();
const tokenUpdatedListeners = new Set();

export function onTokenUpdated(listener) {
  tokenUpdatedListeners.add(listener);
  return () => {
    tokenUpdatedListeners.delete(listener);
  };
}

function notifyTokenUpdated(nextToken) {
  tokenUpdatedListeners.forEach((listener) => {
    try {
      listener(nextToken);
    } catch {
      // Ignore listener errors
    }
  });
}

export function setToken(token, expiresInMs = DEFAULT_EXPIRY_MS, userInfo = {}) {
  storeSetToken(token, expiresInMs, userInfo);
  if (token) {
    notifyTokenUpdated(token);
  }
}

export {
  getToken,
  getTokenExpiry,
  getSessionUser,
  clearToken,
  isTokenExpiringSoon,
  purgeLegacyStorage,
};

export function onAuthExpired(listener) {
  authExpiredListeners.add(listener);
  return () => {
    authExpiredListeners.delete(listener);
  };
}

export function notifyAuthExpired() {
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

function stripQuery(path) {
  const idx = path.indexOf('?');
  return idx >= 0 ? path.slice(0, idx) : path;
}

function needsIdempotencyKey(path, method) {
  const upper = String(method || '').toUpperCase();
  if (!['POST', 'PUT', 'PATCH', 'DELETE'].includes(upper)) {
    return false;
  }
  const cleanPath = stripQuery(path);
  return (
    cleanPath === '/api/inventory' ||
    cleanPath.startsWith('/api/inventory/') ||
    cleanPath === '/api/orders' ||
    cleanPath.startsWith('/api/orders/') ||
    cleanPath === '/api/shipments' ||
    cleanPath.startsWith('/api/shipments/') ||
    cleanPath.startsWith('/api/admin/master-data/')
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
        const serverUser = data?.user && typeof data.user === 'object' ? data.user : {};
        const userPayload = {
          ...(serverUser.id !== undefined ? { id: serverUser.id } : data?.id !== undefined ? { id: data.id } : {}),
          email: serverUser.email || data.email,
          role: serverUser.role || data.role,
          ...(serverUser.mfaEnabled !== undefined ? { mfaEnabled: serverUser.mfaEnabled } : {}),
          ...(serverUser.mustChangePassword !== undefined
            ? { mustChangePassword: serverUser.mustChangePassword }
            : {}),
          ...((data?.passwordExpired || serverUser.mustChangePassword) ? { passwordExpired: true } : {}),
        };
        setToken(nextToken, data.expiresInMs || DEFAULT_EXPIRY_MS, userPayload);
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
 * Restores an authenticated browser session cleanly from the HttpOnly refresh cookie
 * and verifies profile/role from the server without decoding JWT claims client-side.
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
  const hydratedUser = getSessionUser();
  if (hydratedUser?.email && hydratedUser?.role) {
    return hydratedUser;
  }
  try {
    const me = await request('/api/auth/me', { method: 'GET' });
    if (me?.email) {
      setToken(refreshedToken, DEFAULT_EXPIRY_MS, {
        ...me,
        ...(me.mustChangePassword ? { passwordExpired: true } : {}),
      });
      return getSessionUser();
    }
  } catch {
    clearToken();
    notifyAuthExpired();
  }
  return getSessionUser();
}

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
    let errorCode;
    let currentVersion;
    let parsedBody = null;
    try {
      const body = await res.json();
      parsedBody = body;
      errorCode = body?.code;
      currentVersion = body?.currentVersion;
      if (Array.isArray(body.rowErrors) && body.rowErrors.length > 0) {
        detail = body.rowErrors
          .map((r) => `Row ${r.row} (${r.field}): ${r.message}`)
          .join(' | ');
      } else if (body.validationErrors && typeof body.validationErrors === 'object') {
        detail = Object.values(body.validationErrors).join(', ');
      } else if (body.errors && typeof body.errors === 'object') {
        detail = Array.isArray(body.errors)
          ? body.errors.join(', ')
          : Object.values(body.errors).join(', ');
      } else if (body.message) {
        detail = body.message;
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
        detail = 'Resource was modified by another concurrent operation. Reload the latest state and retry.';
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
    if (parsedBody) {
      err.data = parsedBody;
      err.response = { status: res.status, data: parsedBody };
      if (parsedBody.validationErrors || parsedBody.errors || parsedBody.rowErrors) {
        err.errors = parsedBody.errors || parsedBody.validationErrors || parsedBody.rowErrors;
      }
    }
    if (errorCode) {
      err.code = errorCode;
    }
    if (currentVersion !== undefined && currentVersion !== null) {
      err.currentVersion = currentVersion;
    }
    if (Number.isFinite(retryAfter)) {
      err.retryAfterSeconds = retryAfter;
    }
    throw err;
  }

  if (res.status === 204) return null;
  return res.json();
}

function withIdempotencyHeader(path, method, headers) {
  const mergedHeaders = { ...headers };
  if (
    needsIdempotencyKey(path, method) &&
    !mergedHeaders['Idempotency-Key'] &&
    !mergedHeaders['idempotency-key']
  ) {
    mergedHeaders['Idempotency-Key'] = generateIdempotencyKey();
  }
  return mergedHeaders;
}

export const api = {
  get: (path, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, { method: 'GET', headers, params });
  },
  post: (path, body, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    const serializedBody =
      body instanceof FormData ? body : body != null ? JSON.stringify(body) : undefined;
    return request(path, {
      method: 'POST',
      body: serializedBody,
      headers: withIdempotencyHeader(path, 'POST', headers),
      params,
    });
  },
  put: (path, body, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, {
      method: 'PUT',
      body: body != null ? JSON.stringify(body) : undefined,
      headers: withIdempotencyHeader(path, 'PUT', headers),
      params,
    });
  },
  patch: (path, body, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, {
      method: 'PATCH',
      body: body != null ? JSON.stringify(body) : undefined,
      headers: withIdempotencyHeader(path, 'PATCH', headers),
      params,
    });
  },
  del: (path, optionsOrHeaders) => {
    const { headers, params } = splitOptions(optionsOrHeaders);
    return request(path, {
      method: 'DELETE',
      headers: withIdempotencyHeader(path, 'DELETE', headers),
      params,
    });
  },
};
