package com.example.demo.dto;

import com.example.demo.entity.User;
import com.example.demo.security.TenantContext;

public class UserSessionDto {

    private Long id;
    private String email;
    private String role;
    private String organizationId;
    private boolean mfaEnabled;
    private boolean mustChangePassword;
    private boolean mfaEnrollmentRequired;

    public UserSessionDto() {
    }

    public UserSessionDto(Long id, String email, String role, boolean mfaEnabled, boolean mustChangePassword) {
        this(id, email, role, TenantContext.DEFAULT_ORGANIZATION_ID, mfaEnabled, mustChangePassword);
    }

    public UserSessionDto(Long id, String email, String role, String organizationId,
                          boolean mfaEnabled, boolean mustChangePassword) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.organizationId = TenantContext.normalizeOrganizationId(organizationId);
        this.mfaEnabled = mfaEnabled;
        this.mustChangePassword = mustChangePassword;
    }

    public static UserSessionDto fromUser(User user, boolean passwordExpired) {
        return fromUser(user, passwordExpired, false);
    }

    public static UserSessionDto fromUser(User user, boolean passwordExpired, boolean mfaEnrollmentRequired) {
        UserSessionDto dto = new UserSessionDto(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                TenantContext.normalizeOrganizationId(user.getOrganizationId()),
                user.isMfaEnabled(),
                passwordExpired || user.isMustChangePassword()
        );
        dto.setMfaEnrollmentRequired(mfaEnrollmentRequired);
        return dto;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
    }

    public boolean isMfaEnabled() {
        return mfaEnabled;
    }

    public void setMfaEnabled(boolean mfaEnabled) {
        this.mfaEnabled = mfaEnabled;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public boolean isMfaEnrollmentRequired() {
        return mfaEnrollmentRequired;
    }

    public void setMfaEnrollmentRequired(boolean mfaEnrollmentRequired) {
        this.mfaEnrollmentRequired = mfaEnrollmentRequired;
    }
}
