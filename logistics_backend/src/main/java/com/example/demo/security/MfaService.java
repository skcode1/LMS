package com.example.demo.security;

import com.example.demo.entity.User;
import com.example.demo.entity.UserMfaRecoveryCode;
import com.example.demo.repository.UserMfaRecoveryCodeRepository;
import com.example.demo.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pure Java RFC 6238 HMAC-SHA1 TOTP authenticator with AES-256-GCM encrypted TOTP
 * secrets and BCrypt-hashed single-use recovery codes persisted in `user_mfa_recovery_codes`.
 */
@Service
public class MfaService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String RECOVERY_CHARSET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String ISSUER = "VIREX-LOGI";
    private static final String ENCRYPTED_PREFIX = "enc:v1:";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int SECRET_BYTES = 20;
    private static final int TOTP_DIGITS = 6;
    private static final long TIME_STEP_SECONDS = 30L;
    private static final int ALLOWED_WINDOW_STEPS = 1;
    private static final int RECOVERY_CODE_COUNT = 8;

    private final SecureRandom secureRandom = new SecureRandom();
    private final PasswordEncoder passwordEncoder;
    private final UserRepository userRepository;
    private final UserMfaRecoveryCodeRepository recoveryCodeRepository;
    private final ObjectMapper objectMapper;
    private final SecretKey aesGcmKey;

    @Autowired
    public MfaService(PasswordEncoder passwordEncoder,
                      UserRepository userRepository,
                      UserMfaRecoveryCodeRepository recoveryCodeRepository,
                      ObjectMapper objectMapper,
                      AppSecurityProperties appSecurityProperties,
                      JwtProperties jwtProperties) {
        this.passwordEncoder = passwordEncoder;
        this.userRepository = userRepository;
        this.recoveryCodeRepository = recoveryCodeRepository;
        this.objectMapper = objectMapper;
        String keyMaterial = (appSecurityProperties != null
                && appSecurityProperties.getMfaEncryptionKey() != null
                && !appSecurityProperties.getMfaEncryptionKey().isBlank())
                ? appSecurityProperties.getMfaEncryptionKey()
                : (jwtProperties != null ? jwtProperties.getSecret() : null);
        if (keyMaterial == null || keyMaterial.isBlank()) {
            throw new IllegalStateException(
                    "MFA encryption key material must be configured via MFA_ENCRYPTION_KEY or JWT_SECRET");
        }
        this.aesGcmKey = deriveAesKey(keyMaterial);
    }

    public String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return encodeBase32(bytes);
    }

    public String encryptSecret(String rawBase32Secret) {
        if (rawBase32Secret == null || rawBase32Secret.isBlank()) {
            return null;
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesGcmKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(rawBase32Secret.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return ENCRYPTED_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt MFA secret", ex);
        }
    }

    public String decryptSecret(String storedSecret) {
        if (storedSecret == null || storedSecret.isBlank()) {
            return null;
        }
        if (!storedSecret.startsWith(ENCRYPTED_PREFIX)) {
            return storedSecret;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(storedSecret.substring(ENCRYPTED_PREFIX.length()));
            if (combined.length <= GCM_IV_LENGTH) {
                throw new IllegalArgumentException("Corrupt encrypted MFA secret");
            }
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] ciphertext = new byte[combined.length - GCM_IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(combined, GCM_IV_LENGTH, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aesGcmKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to decrypt MFA secret", ex);
        }
    }

    public String buildOtpAuthUri(String email, String base32Secret) {
        String label = urlEncode(ISSUER) + ":" + urlEncode(email);
        return "otpauth://totp/" + label
                + "?secret=" + urlEncode(base32Secret)
                + "&issuer=" + urlEncode(ISSUER)
                + "&algorithm=SHA1&digits=" + TOTP_DIGITS
                + "&period=" + TIME_STEP_SECONDS;
    }

    public boolean verifyTotpCode(String storedOrPlainSecret, String code) {
        String plainSecret = decryptSecret(storedOrPlainSecret);
        return verifyTotpCodeAtTime(plainSecret, code, Instant.now());
    }

    public boolean verifyTotpCodeAtTime(String base32Secret, String code, Instant instant) {
        if (base32Secret == null || base32Secret.isBlank() || code == null) {
            return false;
        }
        String normalizedCode = code.trim();
        if (!normalizedCode.matches("\\d{" + TOTP_DIGITS + "}")) {
            return false;
        }

        byte[] secretBytes;
        try {
            secretBytes = decodeBase32(base32Secret);
        } catch (IllegalArgumentException ex) {
            return false;
        }

        long currentBucket = instant.getEpochSecond() / TIME_STEP_SECONDS;
        for (int offset = -ALLOWED_WINDOW_STEPS; offset <= ALLOWED_WINDOW_STEPS; offset++) {
            String candidate = generateTotpForCounter(secretBytes, currentBucket + offset);
            if (MessageDigest.isEqual(
                    candidate.getBytes(StandardCharsets.US_ASCII),
                    normalizedCode.getBytes(StandardCharsets.US_ASCII))) {
                return true;
            }
        }
        return false;
    }

    @Transactional
    public List<String> generateAndStoreRecoveryCodes(User user) {
        if (user.getId() != null) {
            recoveryCodeRepository.deleteByUserId(user.getId());
        }
        List<String> plaintextCodes = new ArrayList<>(RECOVERY_CODE_COUNT);
        List<UserMfaRecoveryCode> entities = new ArrayList<>(RECOVERY_CODE_COUNT);
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String rawCode = generateSingleRecoveryCode();
            plaintextCodes.add(rawCode);

            UserMfaRecoveryCode entity = new UserMfaRecoveryCode();
            entity.setUserId(user.getId());
            entity.setCodeHash(passwordEncoder.encode(normalizeRecoveryCode(rawCode)));
            entity.setUsed(false);
            entities.add(entity);
        }
        recoveryCodeRepository.saveAll(entities);
        user.setMfaRecoveryCodes(null);
        return plaintextCodes;
    }

    public int countRemainingRecoveryCodes(Long userId) {
        if (userId == null) {
            return 0;
        }
        return (int) recoveryCodeRepository.countByUserIdAndUsedFalse(userId);
    }

    @Transactional
    public boolean verifyTotpOrConsumeRecoveryCode(User user, String submittedCode) {
        if (user == null || submittedCode == null || submittedCode.isBlank()) {
            return false;
        }
        if (verifyTotpCode(user.getMfaSecret(), submittedCode)) {
            return true;
        }
        return consumeRecoveryCode(user, submittedCode);
    }

    @Transactional
    public void clearMfa(User user) {
        if (user == null) {
            return;
        }
        if (user.getId() != null) {
            recoveryCodeRepository.deleteByUserId(user.getId());
        }
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        user.setMfaRecoveryCodes(null);
        user.incrementTokenVersion();
        userRepository.save(user);
    }

    private boolean consumeRecoveryCode(User user, String rawCode) {
        String normalized = normalizeRecoveryCode(rawCode);
        if (user.getId() != null) {
            List<UserMfaRecoveryCode> activeCodes = recoveryCodeRepository.findByUserIdAndUsedFalse(user.getId());
            for (UserMfaRecoveryCode code : activeCodes) {
                if (passwordEncoder.matches(normalized, code.getCodeHash())) {
                    code.setUsed(true);
                    code.setUsedAt(Instant.now());
                    recoveryCodeRepository.save(code);
                    return true;
                }
            }
        }

        // Legacy JSON column fallback for pre-V4 records
        String storedJson = user.getMfaRecoveryCodes();
        if (storedJson == null || storedJson.isBlank()) {
            return false;
        }
        try {
            List<String> hashes = objectMapper.readValue(storedJson, new TypeReference<>() {});
            for (int i = 0; i < hashes.size(); i++) {
                if (passwordEncoder.matches(normalized, hashes.get(i))) {
                    hashes.remove(i);
                    user.setMfaRecoveryCodes(objectMapper.writeValueAsString(hashes));
                    userRepository.save(user);
                    return true;
                }
            }
            return false;
        } catch (Exception ex) {
            return false;
        }
    }

    public String generateCurrentTotpForSecret(String storedOrPlainSecret) {
        String plainSecret = decryptSecret(storedOrPlainSecret);
        return generateTotpForCounter(decodeBase32(plainSecret), Instant.now().getEpochSecond() / TIME_STEP_SECONDS);
    }

    private static SecretKey deriveAesKey(String material) {
        String trimmed = material.trim();
        if (trimmed.startsWith("base64:")) {
            byte[] decoded = Base64.getDecoder().decode(trimmed.substring("base64:".length()).trim());
            if (decoded.length == 32) {
                return new SecretKeySpec(decoded, "AES");
            }
        }
        if (trimmed.matches("[0-9a-fA-F]{64}")) {
            byte[] hexBytes = java.util.HexFormat.of().parseHex(trimmed);
            return new SecretKeySpec(hexBytes, "AES");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(trimmed);
            if (decoded.length == 32) {
                return new SecretKeySpec(decoded, "AES");
            }
        } catch (IllegalArgumentException ignored) {
            // Non-Base64 secret material falls through to SHA-256 256-bit key derivation
        }
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha256.digest(trimmed.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String generateTotpForCounter(byte[] secretBytes, long counter) {
        byte[] counterBytes = ByteBuffer.allocate(8).putLong(counter).array();
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA1"));
            byte[] hmac = mac.doFinal(counterBytes);
            int offset = hmac[hmac.length - 1] & 0x0F;
            int binary = ((hmac[offset] & 0x7F) << 24)
                    | ((hmac[offset + 1] & 0xFF) << 16)
                    | ((hmac[offset + 2] & 0xFF) << 8)
                    | (hmac[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format(Locale.ROOT, "%0" + TOTP_DIGITS + "d", otp);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA1 TOTP", ex);
        }
    }

    private String generateSingleRecoveryCode() {
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(RECOVERY_CHARSET.charAt(secureRandom.nextInt(RECOVERY_CHARSET.length())));
        }
        return sb.toString();
    }

    private String normalizeRecoveryCode(String rawCode) {
        return rawCode.trim().toUpperCase(Locale.ROOT).replace("-", "");
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static String encodeBase32(byte[] data) {
        StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                out.append(BASE32_ALPHABET.charAt(index));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            out.append(BASE32_ALPHABET.charAt(index));
        }
        return out.toString();
    }

    static byte[] decodeBase32(String base32) {
        String normalized = base32.trim().replace("=", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Empty Base32 secret");
        }
        byte[] result = new byte[(normalized.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int outIdx = 0;
        for (int i = 0; i < normalized.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(normalized.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("Invalid Base32 character: " + normalized.charAt(i));
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                result[outIdx++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return result;
    }
}
