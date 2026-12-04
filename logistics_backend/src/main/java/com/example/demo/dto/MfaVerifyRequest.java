package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class MfaVerifyRequest {

    @NotBlank
    private String mfaChallengeToken;

    @NotBlank
    private String code;

    public MfaVerifyRequest() {
    }

    public String getMfaChallengeToken() {
        return mfaChallengeToken;
    }

    public void setMfaChallengeToken(String mfaChallengeToken) {
        this.mfaChallengeToken = mfaChallengeToken;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
