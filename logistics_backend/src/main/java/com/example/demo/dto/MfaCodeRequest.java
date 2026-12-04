package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class MfaCodeRequest {

    @NotBlank
    private String code;

    public MfaCodeRequest() {
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
