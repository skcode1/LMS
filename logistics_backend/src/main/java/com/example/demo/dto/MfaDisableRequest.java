package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class MfaDisableRequest {

    @NotBlank
    private String password;

    @NotBlank
    private String code;

    public MfaDisableRequest() {
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
