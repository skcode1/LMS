package com.example.demo.dto;

public class AuthResponse {

    private String token;
    private String accessToken;
    private String type;
    private Long expiresInMs;
    private String email;
    private String role;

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
}
