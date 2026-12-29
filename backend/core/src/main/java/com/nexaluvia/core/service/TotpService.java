package com.nexaluvia.core.service;

import com.nexaluvia.core.client.MfaSecretCipher;
import com.nexaluvia.core.client.MfaReplayStore;
import com.nexaluvia.core.exception.BusinessException;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base32;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** RFC 6238: SHA-1, six digits, 30-second step, one adjacent step on either side. */
public final class TotpService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final MfaSecretCipher cipher;
    private final MfaReplayStore replay;
    private final Clock clock;

    public TotpService(MfaSecretCipher cipher, MfaReplayStore replay, Clock clock) {
        this.cipher = Objects.requireNonNull(cipher);
        this.replay = Objects.requireNonNull(replay);
        this.clock = Objects.requireNonNull(clock);
    }

    public record Enrollment(String ciphertext, String provisioningUri) {
        @Override public String toString() { return "Enrollment[REDACTED]"; }
    }

    public Enrollment enroll(long adminId, String issuer, String accountLabel) {
        requireOutsideTransaction(adminId);
        byte[] secret = new byte[20];
        RANDOM.nextBytes(secret);
        try {
            String encrypted = cipher.encrypt(adminId, secret);
            if (encrypted == null || encrypted.isBlank() || encrypted.length() > 255)
                throw new BusinessException("E0008");
            String uri = "otpauth://totp/" + encode(issuer) + ":" + encode(accountLabel)
                    + "?secret=" + new Base32().encodeToString(secret) + "&issuer=" + encode(issuer)
                    + "&algorithm=SHA1&digits=6&period=30";
            return new Enrollment(encrypted, uri);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    /** Return false for an incorrect or previously used OTP. Infrastructure failure is E0008. */
    public boolean verify(long adminId, String ciphertext, String code) {
        requireOutsideTransaction(adminId);
        if (code == null || !code.matches("[0-9]{6}") || ciphertext == null || ciphertext.isBlank()) return false;
        byte[] secret = cipher.decrypt(adminId, ciphertext);
        if (secret == null) throw new BusinessException("E0008");
        try {
            if (secret.length != 20) throw new BusinessException("E0008");
            long step = clock.instant().getEpochSecond() / 30;
            byte[] submitted = code.getBytes(StandardCharsets.US_ASCII);
            boolean matched = false;
            for (long offset = -1; offset <= 1; offset++) {
                matched |= MessageDigest.isEqual(submitted, otp(secret, step + offset).getBytes(StandardCharsets.US_ASCII));
            }
            if (!matched) return false;
            String fingerprint = HexFormat.of().formatHex(mac("HmacSHA256", secret, submitted));
            return replay.claim(adminId, fingerprint, Duration.ofSeconds(90));
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    private static String otp(byte[] secret, long counter) {
        byte[] hash = mac("HmacSHA1", secret, ByteBuffer.allocate(Long.BYTES).putLong(counter).array());
        int offset = hash[hash.length - 1] & 0xf;
        int value = ByteBuffer.wrap(hash, offset, 4).getInt() & 0x7fffffff;
        return String.format(Locale.ROOT, "%06d", value % 1_000_000);
    }

    private static byte[] mac(String algorithm, byte[] secret, byte[] input) {
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(secret, algorithm));
            return mac.doFinal(input);
        } catch (GeneralSecurityException failure) {
            throw new BusinessException("E0008");
        }
    }

    private static String encode(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Invalid label");
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static void requireOutsideTransaction(long adminId) {
        if (adminId <= 0) throw new IllegalArgumentException("Invalid admin ID");
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("MFA external calls require no active database transaction");
    }
}
