export const TERMINAL_STATUSES = new Set(['DELIVERED', 'CANCELLED', 'RTO_COMPLETED']);

export const STATUS_LABELS = {
  PENDING: 'Pending',
  CONFIRMED: 'Confirmed',
  IN_TRANSIT: 'In Transit',
  OUT_FOR_DELIVERY: 'Out For Delivery',
  DELAYED: 'Delayed',
  RTO_REQUESTED: 'RTO Requested',
  RTO_COMPLETED: 'Return Complete',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
};

export const ORDER_STATUS_TRANSITIONS = {
  PENDING: ['PENDING', 'CONFIRMED', 'IN_TRANSIT', 'CANCELLED'],
  CONFIRMED: ['CONFIRMED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELAYED', 'CANCELLED'],
  IN_TRANSIT: ['IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELAYED', 'RTO_REQUESTED', 'DELIVERED'],
  OUT_FOR_DELIVERY: ['OUT_FOR_DELIVERY', 'DELAYED', 'IN_TRANSIT', 'RTO_REQUESTED', 'DELIVERED'],
  DELAYED: ['DELAYED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'RTO_REQUESTED', 'DELIVERED'],
  RTO_REQUESTED: ['RTO_REQUESTED', 'RTO_COMPLETED'],
  RTO_COMPLETED: ['RTO_COMPLETED'],
  DELIVERED: ['DELIVERED'],
  CANCELLED: ['CANCELLED'],
};

export const SHIPMENT_STATUS_TRANSITIONS = {
  PENDING: ['PENDING', 'IN_TRANSIT', 'CANCELLED'],
  IN_TRANSIT: ['IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELAYED', 'RTO_REQUESTED', 'DELIVERED'],
  OUT_FOR_DELIVERY: ['OUT_FOR_DELIVERY', 'DELAYED', 'IN_TRANSIT', 'RTO_REQUESTED', 'DELIVERED'],
  DELAYED: ['DELAYED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'RTO_REQUESTED', 'DELIVERED'],
  RTO_REQUESTED: ['RTO_REQUESTED', 'RTO_COMPLETED'],
  RTO_COMPLETED: ['RTO_COMPLETED'],
  DELIVERED: ['DELIVERED'],
  CANCELLED: ['CANCELLED'],
};

export function normalizeStatus(status) {
  return String(status || 'PENDING').trim().toUpperCase();
}

export function isTerminalStatus(status) {
  return TERMINAL_STATUSES.has(normalizeStatus(status));
}

export function getStatusLabel(status) {
  const key = normalizeStatus(status);
  return STATUS_LABELS[key] || status || 'Pending';
}

export function getAllowedOrderTransitions(currentStatus) {
  const key = normalizeStatus(currentStatus);
  return ORDER_STATUS_TRANSITIONS[key] || [key];
}

export function getAllowedShipmentTransitions(currentStatus) {
  const key = normalizeStatus(currentStatus);
  return SHIPMENT_STATUS_TRANSITIONS[key] || [key];
}
