const DEFAULT_ACCESS_EXPIRY_MS = 900000;
const LEGACY_STORAGE_KEYS = [
  'virex_token',
  'virex_token_expiry',
  'virex_auth',
  'token',
  'authToken',
  'user',
];

// Strictly module-scoped memory storage: never persisted to localStorage or sessionStorage.
let accessToken = null;
let expiresAt = null;
let userEmail = null;
let userRole = null;

function decodeJwtClaims(token) {
  try {
    if (!token || typeof token !== 'string' || !token.includes('.')) {
      return null;
    }
    const base64 = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const json = typeof atob === 'function' ? atob(base64) : null;
    return json ? JSON.parse(json) : null;
  } catch {
    return null;
  }
}

export function purgeLegacyStorage() {
  try {
    if (typeof window !== 'undefined' && window.localStorage) {
      LEGACY_STORAGE_KEYS.forEach((key) => window.localStorage.removeItem(key));
    }
  } catch {
    // Ignore storage access errors in restricted environments
  }
  try {
    if (typeof window !== 'undefined' && window.sessionStorage) {
      LEGACY_STORAGE_KEYS.forEach((key) => window.sessionStorage.removeItem(key));
    }
  } catch {
    // Ignore storage access errors in restricted environments
  }
}

purgeLegacyStorage();

export function getTokenExpiry() {
  return expiresAt;
}

export function getToken() {
  if (!accessToken || !expiresAt) {
    return null;
  }
  if (Date.now() > expiresAt) {
    accessToken = null;
    expiresAt = null;
    return null;
  }
  return accessToken;
}

export function getSessionUser() {
  if (!userEmail) {
    const token = getToken();
    if (!token) {
      return null;
    }
    const claims = decodeJwtClaims(token);
    if (!claims?.sub) {
      return null;
    }
    return { email: claims.sub, role: claims.role || null };
  }
  return { email: userEmail, role: userRole };
}

export function setToken(token, expiresInMs = DEFAULT_ACCESS_EXPIRY_MS, userInfo = {}) {
  purgeLegacyStorage();
  if (!token) {
    clearToken();
    return;
  }
  const ttl = Number.isFinite(Number(expiresInMs)) && Number(expiresInMs) > 0
    ? Number(expiresInMs)
    : DEFAULT_ACCESS_EXPIRY_MS;
  const claims = decodeJwtClaims(token);

  accessToken = token;
  expiresAt = Date.now() + ttl;
  userEmail = userInfo.email || claims?.sub || userEmail;
  userRole = userInfo.role || claims?.role || userRole;
}

export function clearToken() {
  accessToken = null;
  expiresAt = null;
  userEmail = null;
  userRole = null;
  purgeLegacyStorage();
}

export function isTokenExpiringSoon(thresholdMs = 60000) {
  if (!accessToken || !expiresAt) {
    return true;
  }
  return expiresAt - Date.now() <= thresholdMs;
}
