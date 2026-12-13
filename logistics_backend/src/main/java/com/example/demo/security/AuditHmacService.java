package com.example.demo.security;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Computes HMAC-SHA256 integrity tags for immutable audit log entries and escapes LIKE wildcards.
 */
@Component
public class AuditHmacService {

    private final byte[] hmacKeyBytes;

    public AuditHmacService() {
        this.hmacKeyBytes = deriveKeyBytes("virex-default-ephemeral-audit-hmac-key");
    }

    @Autowired
    public AuditHmacService(AppSecurityProperties appSecurityProperties, JwtProperties jwtProperties) {
        String keyMaterial = (appSecurityProperties != null
                && appSecurityProperties.getJwt().getSecret() != null
                && !appSecurityProperties.getJwt().getSecret().isBlank())
                ? appSecurityProperties.getJwt().getSecret()
                : (jwtProperties != null && jwtProperties.getSecret() != null && !jwtProperties.getSecret().isBlank()
                        ? jwtProperties.getSecret()
                        : "virex-default-ephemeral-audit-hmac-key");
        this.hmacKeyBytes = deriveKeyBytes("audit-hmac:" + keyMaterial);
    }

    public String signFields(Object... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append('|');
            }
            sb.append(fields[i] != null ? String.valueOf(fields[i]) : "");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKeyBytes, "HmacSHA256"));
            byte[] sig = mac.doFinal(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(sig);
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Failed to compute audit HMAC", ex);
        }
    }

    public static String escapeLikeWildcards(String input) {
        if (input == null) {
            return null;
        }
        return input
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
    }

    private static byte[] deriveKeyBytes(String material) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(material.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
