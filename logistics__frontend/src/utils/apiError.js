const CONFLICT_TITLES = {
  CONCURRENT_MODIFICATION: 'Concurrent Modification Conflict (409)',
  INVALID_STATE_TRANSITION: 'Invalid State Transition (409)',
  INSUFFICIENT_STOCK: 'Insufficient Inventory Stock (409)',
  DUPLICATE_RESOURCE: 'Duplicate Record Conflict (409)',
  DATA_INTEGRITY_VIOLATION: 'Integrity Constraint Conflict (409)',
  IDEMPOTENCY_KEY_IN_FLIGHT: 'Duplicate Request In Progress (409)',
};

export function extractApiError(err, fallback = 'Operation failed.') {
  const data = err?.response?.data || err?.data;
  if (Array.isArray(data?.rowErrors) && data.rowErrors.length > 0) {
    return data.rowErrors.map((r) => `Row ${r.row} (${r.field}): ${r.message}`).join(' | ');
  }
  if (data?.validationErrors && typeof data.validationErrors === 'object') {
    const vals = Object.values(data.validationErrors).filter(Boolean);
    if (vals.length > 0) return vals.join(', ');
  }
  if (data?.errors && typeof data.errors === 'object') {
    const vals = Array.isArray(data.errors)
      ? data.errors.filter(Boolean)
      : Object.values(data.errors).filter(Boolean);
    if (vals.length > 0) return vals.join(', ');
  }
  if (err?.status === 429 && Number.isFinite(err?.retryAfterSeconds)) {
    return `Rate limit exceeded. Retry in ${err.retryAfterSeconds}s.`;
  }
  return data?.message || data?.error || err?.message || fallback;
}

export function buildMutationAlert(err, fallback = 'Operation failed.') {
  const status = err?.status ?? err?.response?.status;
  const data = err?.response?.data || err?.data;
  const code = err?.code || data?.code || null;
  const isConflict = status === 409;
  const isConcurrencyConflict =
    isConflict && (!code || code === 'CONCURRENT_MODIFICATION');
  const title = isConflict
    ? CONFLICT_TITLES[code] || 'Concurrent Modification Conflict (409)'
    : status === 400 || status === 422
      ? 'Validation Error'
      : status === 403
        ? 'Permission Denied (403)'
        : status === 404
          ? 'Resource Not Found (404)'
          : 'Operation Failed';

  return {
    isConflict,
    isConcurrencyConflict,
    code,
    title,
    message: extractApiError(err, fallback),
  };
}
