package com.example.demo.dto;

import com.example.demo.entity.User;

/**
 * Server-verified authenticated user session profile returned by authentication
 * endpoints so the frontend never decodes JWT payloads client-side.
 */
public class UserSessionDto {

    private Long id;
    private String email;
    private String role;
    private boolean mfaEnabled;
    private boolean mustChangePassword;

    public UserSessionDto() {
    }

    public UserSessionDto(Long id, String email, String role, boolean mfaEnabled, boolean mustChangePassword) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.mfaEnabled = mfaEnabled;
        this.mustChangePassword = mustChangePassword;
    }

    public static UserSessionDto fromUser(User user, boolean passwordExpired) {
        return new UserSessionDto(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                user.isMfaEnabled(),
                passwordExpired || user.isMustChangePassword()
        );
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
}
