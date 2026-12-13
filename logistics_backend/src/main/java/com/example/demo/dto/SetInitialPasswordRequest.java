package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class SetInitialPasswordRequest {

    @NotBlank(message = "New password is required")
    private String newPassword;

    public SetInitialPasswordRequest() {
    }

    public SetInitialPasswordRequest(String newPassword) {
        this.newPassword = newPassword;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }
}
