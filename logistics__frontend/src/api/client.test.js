import { describe, it, expect, vi, beforeEach } from 'vitest';
import {
  api,
  clearToken,
  getToken,
  hydrateSession,
  logoutSession,
  setToken,
} from './client';

function installMemoryWebStorage() {
  const createStorage = () => {
    const store = new Map();
    return {
      getItem: (k) => (store.has(k) ? store.get(k) : null),
      setItem: (k, v) => store.set(k, String(v)),
      removeItem: (k) => store.delete(k),
      clear: () => store.clear(),
      get length() {
        return store.size;
      },
    };
  };
  Object.defineProperty(window, 'localStorage', { configurable: true, value: createStorage() });
  Object.defineProperty(window, 'sessionStorage', { configurable: true, value: createStorage() });
}

describe('api client & split-token memory session', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    installMemoryWebStorage();
    clearToken();
    globalThis.fetch = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({ ok: true }),
    });
  });

  it('serializes params onto query string for GET requests without treating them as headers', async () => {
    await api.get('/api/routes', {
      params: { sourceLng: 80.27, sourceLat: 13.08, destLng: 72.87, destLat: 19.07 },
    });

    const [calledUrl, calledOpts] = globalThis.fetch.mock.calls[0];
    expect(calledUrl).toContain('/api/routes?');
    expect(calledUrl).toContain('sourceLng=80.27');
    expect(calledUrl).toContain('destLat=19.07');
    expect(calledOpts.headers.params).toBeUndefined();
  });

  it('serializes params onto query string for PATCH requests with null body', async () => {
    await api.patch('/api/shipments/5/status', null, {
      params: { status: 'IN_TRANSIT' },
    });

    const [calledUrl, calledOpts] = globalThis.fetch.mock.calls[0];
    expect(calledUrl).toContain('/api/shipments/5/status?status=IN_TRANSIT');
    expect(calledOpts.method).toBe('PATCH');
    expect(calledOpts.body).toBeUndefined();
    expect(calledOpts.headers.params).toBeUndefined();
  });

  it('stores access token strictly in memory and purges legacy localStorage keys', () => {
    window.localStorage.setItem('virex_token', 'stale-jwt');
    window.localStorage.setItem('virex_token_expiry', '9999999999999');
    window.localStorage.setItem('authToken', 'legacy-jwt');

    setToken('mem-access-jwt', 900000, { email: 'op@virex.com', role: 'OPERATOR' });

    expect(getToken()).toBe('mem-access-jwt');
    expect(window.localStorage.getItem('virex_token')).toBeNull();
    expect(window.localStorage.getItem('virex_token_expiry')).toBeNull();
    expect(window.localStorage.getItem('authToken')).toBeNull();
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('hydrates session via POST /api/auth/refresh with credentials include and CSRF header', async () => {
    globalThis.fetch = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({
        accessToken: 'hydrated-jwt',
        expiresInMs: 900000,
        email: 'admin@virex.com',
        role: 'ADMIN',
      }),
    });

    const restoredUser = await hydrateSession();

    expect(restoredUser).toEqual({ email: 'admin@virex.com', role: 'ADMIN' });
    expect(getToken()).toBe('hydrated-jwt');
    expect(window.localStorage.length).toBe(0);

    const [refreshUrl, refreshOpts] = globalThis.fetch.mock.calls[0];
    expect(refreshUrl).toContain('/api/auth/refresh');
    expect(refreshOpts.method).toBe('POST');
    expect(refreshOpts.credentials).toBe('include');
    expect(refreshOpts.headers['X-Requested-With']).toBe('XMLHttpRequest');
  });

  it('automatically refreshes and retries once on 401 with single-flight deduplication', async () => {
    setToken('stale-in-memory-jwt', 900000, { email: 'op@virex.com', role: 'OPERATOR' });

    let ordersAttempt = 0;
    globalThis.fetch = vi.fn().mockImplementation((url) => {
      if (String(url).includes('/api/auth/refresh')) {
        return Promise.resolve({
          ok: true,
          status: 200,
          json: async () => ({
            accessToken: 'fresh-jwt',
            expiresInMs: 900000,
            email: 'op@virex.com',
            role: 'OPERATOR',
          }),
        });
      }
      ordersAttempt += 1;
      if (ordersAttempt <= 2) {
        return Promise.resolve({ ok: false, status: 401, statusText: 'Unauthorized' });
      }
      return Promise.resolve({
        ok: true,
        status: 200,
        json: async () => ({ content: [] }),
      });
    });

    const [r1, r2] = await Promise.all([api.get('/api/orders'), api.get('/api/orders')]);
    expect(r1).toEqual({ content: [] });
    expect(r2).toEqual({ content: [] });

    const refreshCalls = globalThis.fetch.mock.calls.filter(([u]) =>
      String(u).includes('/api/auth/refresh')
    );
    expect(refreshCalls).toHaveLength(1);
    expect(getToken()).toBe('fresh-jwt');
  });

  it('calls POST /api/auth/logout with credentials include and clears memory store', async () => {
    setToken('active-jwt', 900000, { email: 'op@virex.com', role: 'OPERATOR' });
    await logoutSession();

    const [logoutUrl, logoutOpts] = globalThis.fetch.mock.calls[0];
    expect(logoutUrl).toContain('/api/auth/logout');
    expect(logoutOpts.method).toBe('POST');
    expect(logoutOpts.credentials).toBe('include');
    expect(logoutOpts.headers['X-Requested-With']).toBe('XMLHttpRequest');
    expect(getToken()).toBeNull();
  });

  it('attaches automatic Idempotency-Key header on order and shipment creation and surfaces 409/429 errors', async () => {
    setToken('op-jwt', 900000, { email: 'op@virex.com', role: 'OPERATOR' });

    await api.post('/api/orders', { orderReference: 'ORD-IDEMP-1' });
    await api.post('/api/shipments', { shipmentCode: 'SHP-IDEMP-1' });
    await api.post('/api/orders', { orderReference: 'ORD-CUSTOM' }, { 'Idempotency-Key': 'custom-key-42' });

    expect(globalThis.fetch.mock.calls[0][1].headers['Idempotency-Key']).toBeTruthy();
    expect(globalThis.fetch.mock.calls[1][1].headers['Idempotency-Key']).toBeTruthy();
    expect(globalThis.fetch.mock.calls[2][1].headers['Idempotency-Key']).toBe('custom-key-42');

    globalThis.fetch = vi.fn().mockResolvedValueOnce({
      ok: false,
      status: 409,
      statusText: 'Conflict',
      headers: { get: () => null },
      json: async () => ({ error: 'Concurrent modification detected' }),
    });
    await expect(api.patch('/api/inventory/1/stock', null, { params: { stock: 10 } }))
      .rejects.toMatchObject({ status: 409, message: 'Concurrent modification detected' });

    globalThis.fetch = vi.fn().mockResolvedValueOnce({
      ok: false,
      status: 429,
      statusText: 'Too Many Requests',
      headers: { get: (h) => (h === 'Retry-After' ? '45' : null) },
      json: async () => ({}),
    });
    await expect(api.get('/api/orders'))
      .rejects.toMatchObject({ status: 429, retryAfterSeconds: 45 });
  });
});
