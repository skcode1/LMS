package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class OAuthExchangeRequest {

    @NotBlank
    private String code;

    public OAuthExchangeRequest() {
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
