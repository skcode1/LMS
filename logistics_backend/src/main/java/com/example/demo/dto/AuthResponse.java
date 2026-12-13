package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthResponse {

    private String token;
    private String accessToken;
    private String type;
    private Long expiresInMs;
    private String email;
    private String role;
    private boolean mfaRequired;
    private String mfaChallengeToken;
    private boolean passwordExpired;
    private boolean mfaEnrollmentRequired;
    private UserSessionDto user;

    public AuthResponse(String token, String type) {
        this(token, type, null, null, null);
    }

    public AuthResponse(String token, String type, String role) {
        this(token, type, null, null, role);
    }

    public AuthResponse(String token, String type, Long expiresInMs, String email, String role) {
        this.token = token;
        this.accessToken = token;
        this.type = type;
        this.expiresInMs = expiresInMs;
        this.email = email;
        this.role = role;
        this.mfaRequired = false;
    }

    public AuthResponse(String token, String type, Long expiresInMs, UserSessionDto user) {
        this(token, type, expiresInMs, user != null ? user.getEmail() : null, user != null ? user.getRole() : null);
        this.user = user;
    }

    public static AuthResponse mfaChallenge(String mfaChallengeToken, String email, String role) {
        AuthResponse resp = new AuthResponse(null, "Bearer", null, email, role);
        resp.setMfaRequired(true);
        resp.setMfaChallengeToken(mfaChallengeToken);
        return resp;
    }

    public static AuthResponse passwordExpired(String restrictedToken, UserSessionDto user) {
        AuthResponse resp = new AuthResponse(restrictedToken, "Bearer", null, user);
        resp.setPasswordExpired(true);
        return resp;
    }

    public static AuthResponse passwordExpired(String restrictedToken, String email, String role) {
        AuthResponse resp = new AuthResponse(restrictedToken, "Bearer", null, email, role);
        resp.setPasswordExpired(true);
        return resp;
    }

    public static AuthResponse mfaEnrollmentRequired(String restrictedToken, UserSessionDto user) {
        AuthResponse resp = new AuthResponse(restrictedToken, "Bearer", null, user);
        resp.setMfaEnrollmentRequired(true);
        return resp;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
        if (this.accessToken == null) {
            this.accessToken = token;
        }
    }

    public String getAccessToken() {
        return accessToken != null ? accessToken : token;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
        if (this.token == null) {
            this.token = accessToken;
        }
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Long getExpiresInMs() {
        return expiresInMs;
    }

    public void setExpiresInMs(Long expiresInMs) {
        this.expiresInMs = expiresInMs;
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

    public boolean isMfaRequired() {
        return mfaRequired;
    }

    public void setMfaRequired(boolean mfaRequired) {
        this.mfaRequired = mfaRequired;
    }

    public String getMfaChallengeToken() {
        return mfaChallengeToken;
    }

    public void setMfaChallengeToken(String mfaChallengeToken) {
        this.mfaChallengeToken = mfaChallengeToken;
    }

    public boolean isPasswordExpired() {
        return passwordExpired;
    }

    public void setPasswordExpired(boolean passwordExpired) {
        this.passwordExpired = passwordExpired;
    }

    public boolean isMfaEnrollmentRequired() {
        return mfaEnrollmentRequired;
    }

    public void setMfaEnrollmentRequired(boolean mfaEnrollmentRequired) {
        this.mfaEnrollmentRequired = mfaEnrollmentRequired;
    }

    public UserSessionDto getUser() {
        return user;
    }

    public void setUser(UserSessionDto user) {
        this.user = user;
    }
}
