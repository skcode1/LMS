export const PORTAL_ROLES = {
  CUSTOMER: 'CUSTOMER',
  OPERATOR: 'OPERATOR',
  ADMIN: 'ADMIN',
};

export const PORTAL_OPTIONS = [
  {
    value: PORTAL_ROLES.CUSTOMER,
    label: 'Customer Portal',
    dashboardPath: '/customer/dashboard',
    badge: 'Customer Portal',
    title: 'Customer Shipment & Order Workspace',
    description: 'Monitor order fulfillment progress, active shipments, and live Monte Carlo ETA projections.',
  },
  {
    value: PORTAL_ROLES.OPERATOR,
    label: 'Operator Portal',
    dashboardPath: '/operator/dashboard',
    badge: 'Operator Portal',
    title: 'Operator Fleet & Dispatch Workspace',
    description: 'Coordinate active shipments, vehicle routing, live STOMP telemetry, and warehouse stock.',
  },
  {
    value: PORTAL_ROLES.ADMIN,
    label: 'Admin Portal',
    dashboardPath: '/admin/dashboard',
    badge: 'Admin Portal',
    title: 'Administrator Control & Governance Workspace',
    description: 'Oversee platform operations, security governance, fleet KPIs, and administrative controls.',
  },
];

export function getPortalMeta(role) {
  return (
    PORTAL_OPTIONS.find((option) => option.value === role) ||
    PORTAL_OPTIONS[0]
  );
}

export function getPortalDashboardPath(role) {
  return getPortalMeta(role).dashboardPath;
}
