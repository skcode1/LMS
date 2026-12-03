import { describe, it, expect, vi, beforeEach } from 'vitest';
import { api } from './client';

describe('api client query parameter serialization', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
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
});
