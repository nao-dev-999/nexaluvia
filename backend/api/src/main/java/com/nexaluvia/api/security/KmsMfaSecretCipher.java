package com.nexaluvia.api.security;

import com.nexaluvia.core.client.MfaSecretCipher;
import com.nexaluvia.core.exception.BusinessException;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.kms.KmsClient;
import software.amazon.awssdk.services.kms.model.EncryptRequest;
import software.amazon.awssdk.services.kms.model.DecryptRequest;

/** The deployment supplies the symmetric KMS key and client. No credentials live in source. */
public final class KmsMfaSecretCipher implements MfaSecretCipher {
    private final KmsClient client;
    private final String keyId;
    public KmsMfaSecretCipher(KmsClient client, String keyId) {
        this.client = Objects.requireNonNull(client);
        if (keyId == null || keyId.isBlank()) throw new IllegalArgumentException("Missing KMS key");
        this.keyId = keyId;
    }

    private static Map<String,String> context(long id) {
        return Map.of("purpose", "totp", "adminId", Long.toString(id));
    }

    @Override public String encrypt(long id, byte[] secret) {
        try {
            return Base64.getEncoder().encodeToString(client.encrypt(EncryptRequest.builder()
                    .keyId(keyId).plaintext(SdkBytes.fromByteArray(secret))
                    .encryptionContext(context(id)).build()).ciphertextBlob().asByteArray());
        } catch (SdkException | IllegalArgumentException failure) {
            throw new BusinessException("E0008");
        }
    }

    @Override public byte[] decrypt(long id, String ciphertext) {
        try {
            return client.decrypt(DecryptRequest.builder().keyId(keyId)
                    .ciphertextBlob(SdkBytes.fromByteArray(Base64.getDecoder().decode(ciphertext)))
                    .encryptionContext(context(id)).build()).plaintext().asByteArray();
        } catch (SdkException | IllegalArgumentException failure) {
            throw new BusinessException("E0008");
        }
    }
}
