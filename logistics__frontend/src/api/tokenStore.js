const DEFAULT_ACCESS_EXPIRY_MS = 900000;
const LEGACY_STORAGE_KEYS = [
  'virex_token',
  'virex_token_expiry',
  'virex_auth',
  'token',
  'authToken',
  'user',
];

// Strictly module-scoped memory storage: never persisted to localStorage, sessionStorage, or window.
let accessToken = null;
let expiresAt = null;
let sessionUser = null;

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
  if (!sessionUser || !sessionUser.email) {
    return null;
  }
  return { ...sessionUser };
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

  accessToken = token;
  expiresAt = Date.now() + ttl;

  const source = userInfo && typeof userInfo === 'object' ? userInfo : {};
  const nextUser = {};
  if (source.id !== undefined && source.id !== null) {
    nextUser.id = source.id;
  } else if (sessionUser?.id !== undefined && sessionUser?.id !== null) {
    nextUser.id = sessionUser.id;
  }
  if (source.email) {
    nextUser.email = source.email;
  } else if (sessionUser?.email) {
    nextUser.email = sessionUser.email;
  }
  if (source.role !== undefined && source.role !== null) {
    nextUser.role = source.role;
  } else if (sessionUser?.role) {
    nextUser.role = sessionUser.role;
  }
  if (source.mfaEnabled !== undefined) {
    nextUser.mfaEnabled = Boolean(source.mfaEnabled);
  }
  if (source.mustChangePassword !== undefined) {
    nextUser.mustChangePassword = Boolean(source.mustChangePassword);
  }
  if (source.passwordExpired || source.mustChangePassword) {
    nextUser.passwordExpired = true;
  }
  sessionUser = Object.keys(nextUser).length > 0 ? nextUser : null;
}

export function clearToken() {
  accessToken = null;
  expiresAt = null;
  sessionUser = null;
  purgeLegacyStorage();
}

export function isTokenExpiringSoon(thresholdMs = 60000) {
  if (!accessToken || !expiresAt) {
    return true;
  }
  return expiresAt - Date.now() <= thresholdMs;
}
