package com.example.demo.dto;

import java.time.Instant;

public class AdminUserResponse {

    private Long id;
    private String email;
    private String role;
    private boolean enabled;
    private boolean mustChangePassword;
    private Instant createdAt;

    public AdminUserResponse() {
    }

    public AdminUserResponse(Long id, String email, String role, boolean enabled,
                             boolean mustChangePassword, Instant createdAt) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.enabled = enabled;
        this.mustChangePassword = mustChangePassword;
        this.createdAt = createdAt;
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

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
