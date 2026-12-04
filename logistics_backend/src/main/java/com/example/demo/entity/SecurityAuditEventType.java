package com.example.demo.entity;

/**
 * Canonical security audit event taxonomy for authentication, session, MFA,
 * password governance, and privilege management operations.
 */
public enum SecurityAuditEventType {
    LOGIN_SUCCESS,
    LOGIN_FAILED,
    PORTAL_ROLE_MISMATCH,
    ACCOUNT_LOCKED,
    RATE_LIMIT_EXCEEDED,
    MFA_ENABLED,
    MFA_DISABLED,
    MFA_VERIFY_SUCCESS,
    MFA_VERIFY_FAILED,
    REFRESH_TOKEN_ROTATED,
    REFRESH_TOKEN_REUSE_DETECTED,
    LOGOUT,
    ALL_SESSIONS_REVOKED,
    PASSWORD_CHANGED,
    PASSWORD_REJECTED,
    PASSWORD_EXPIRED,
    CUSTOMER_REGISTERED,
    ADMIN_USER_PROVISIONED,
    ADMIN_ACCOUNT_UNLOCKED,
    ADMIN_SESSIONS_REVOKED
}
