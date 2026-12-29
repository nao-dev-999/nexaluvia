package com.nexaluvia.core.service;

import com.nexaluvia.core.client.MfaSecretCipher;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TotpServiceTest {
    private final MfaSecretCipher cipher = new MfaSecretCipher() {
        @Override public String encrypt(long id, byte[] secret) { return "encrypted"; }
        @Override public byte[] decrypt(long id, String value) {
            return "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        }
    };

    @Test void rfcVectorAndReplay() {
        var used = new HashSet<String>();
        var service = new TotpService(cipher, (id, fingerprint, ttl) -> {
            assertEquals(Duration.ofSeconds(90), ttl);
            assertEquals(64, fingerprint.length());
            return used.add(id + ":" + fingerprint);
        }, Clock.fixed(Instant.ofEpochSecond(59), ZoneOffset.UTC));
        assertFalse(service.verify(1, "encrypted", "12345"));
        assertTrue(service.verify(1, "encrypted", "287082"));
        assertFalse(service.verify(1, "encrypted", "287082"));
        assertTrue(service.verify(2, "encrypted", "287082"));
    }

    @Test void acceptsAdjacentStepOnly() {
        var service = new TotpService(cipher, (id, fingerprint, ttl) -> true,
                Clock.fixed(Instant.ofEpochSecond(89), ZoneOffset.UTC));
        assertTrue(service.verify(1, "encrypted", "287082"));
        var tooLate = new TotpService(cipher, (id, fingerprint, ttl) -> true,
                Clock.fixed(Instant.ofEpochSecond(120), ZoneOffset.UTC));
        assertFalse(tooLate.verify(1, "encrypted", "287082"));
    }

    @Test void enrollmentDoesNotExposeSecretInToString() {
        var service = new TotpService(cipher, (id, fingerprint, ttl) -> true, Clock.systemUTC());
        var enrollment = service.enroll(1, "Nexaluvia", "admin");
        assertEquals("encrypted", enrollment.ciphertext());
        assertTrue(enrollment.provisioningUri().matches("otpauth://totp/Nexaluvia:admin\\?secret=[A-Z2-7]{32}.*"));
        assertEquals("Enrollment[REDACTED]", enrollment.toString());
    }
}
