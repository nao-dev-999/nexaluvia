package com.nexaluvia.core.client;

/** Encrypt/decrypt a TOTP secret bound to its administrator ID. */
public interface MfaSecretCipher {
    String encrypt(long adminId, byte[] secret);
    byte[] decrypt(long adminId, String ciphertext);
}
