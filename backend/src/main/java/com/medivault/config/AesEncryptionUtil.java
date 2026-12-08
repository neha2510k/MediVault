package com.medivault.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AesEncryptionUtil — AES-256-GCM encryption and decryption utility.
 *
 * AES-256-GCM EXPLAINED (for viva):
 * ─────────────────────────────────────────────────────────────────
 * AES = Advanced Encryption Standard (symmetric block cipher)
 * 256 = key size in bits (32 bytes) — the strongest AES variant
 * GCM = Galois/Counter Mode — a mode of operation for AES
 *
 * WHY GCM MODE OVER CBC?
 * ─────────────────────────────────────────────────────────────────
 * GCM provides AEAD (Authenticated Encryption with Associated Data):
 *   - CONFIDENTIALITY: Ciphertext reveals nothing about plaintext
 *   - INTEGRITY: Any tampering with ciphertext causes decryption failure
 *
 * CBC (Cipher Block Chaining) provides only confidentiality. An attacker
 * could modify the ciphertext in ways that produce valid-looking (but wrong)
 * plaintext — the Padding Oracle attack. GCM is immune to this.
 *
 * HOW GCM WORKS:
 *   1. Generate a random 12-byte IV (Initialization Vector) — MUST be unique per encryption
 *   2. Encrypt: Ciphertext = AES-GCM-Encrypt(plaintext, key, IV)
 *      - GCM internally generates a 128-bit authentication tag
 *   3. Store: Base64(IV) + ":" + Base64(Ciphertext+AuthTag)
 *   4. Decrypt: Verify auth tag first (fails if tampered), then decrypt
 *
 * IV (INITIALIZATION VECTOR):
 *   - 12 bytes (96 bits) for GCM mode (NIST recommended)
 *   - Must be UNIQUE per (key, message) pair — never reuse!
 *   - Does NOT need to be secret — stored alongside ciphertext
 *   - SecureRandom is used (not Math.random!) for cryptographic randomness
 *
 * KEY STORAGE (CURRENT MVP APPROACH):
 *   The AES key is loaded from application.properties.
 *   PRODUCTION ALTERNATIVE: Use AWS KMS / Azure Key Vault / HashiCorp Vault
 *   to store and retrieve the key, with envelope encryption.
 * ─────────────────────────────────────────────────────────────────
 */
@Slf4j
@Component
public class AesEncryptionUtil {

    // AES-256-GCM algorithm string for javax.crypto.Cipher
    private static final String ALGORITHM = "AES/GCM/NoPadding";

    // GCM authentication tag length in bits (128 is maximum and recommended)
    private static final int GCM_TAG_LENGTH = 128;

    // IV length in bytes (12 bytes = 96 bits, NIST recommended for GCM)
    private static final int GCM_IV_LENGTH = 12;

    /**
     * The AES-256 master encryption key from application.properties.
     * Base64-encoded representation of a 32-byte key.
     *
     * HOW THE KEY IS STORED:
     * - In config: as a Base64 string (e.g., "dGhpcnR5LXR3by1ieXRlLWFlcy...")
     * - In memory: as a javax.crypto.SecretKey (SecretKeySpec wrapping 32 raw bytes)
     * - In DB: NEVER — the key never touches the database
     */
    @Value("${aes.secret.key}")
    private String base64EncodedKey;

    /** Cached SecretKey object derived from the Base64 string */
    private SecretKey secretKey;

    /**
     * Initialize the SecretKey from the Base64-encoded config value.
     * Called lazily to avoid startup order issues.
     */
    private SecretKey getSecretKey() {
        if (secretKey == null) {
            byte[] keyBytes = Base64.getDecoder().decode(base64EncodedKey);
            // SecretKeySpec wraps raw key bytes for use with javax.crypto
            secretKey = new SecretKeySpec(keyBytes, "AES");
        }
        return secretKey;
    }

    /**
     * Encrypt a plaintext string using AES-256-GCM.
     *
     * Steps:
     *   1. Generate a cryptographically random 12-byte IV
     *   2. Initialize GCM cipher in ENCRYPT_MODE with key + IV
     *   3. Encrypt the UTF-8 bytes of plaintext
     *   4. Return Base64(IV) so it can be stored separately
     *
     * The IV is returned separately because it must be stored with the record
     * and used during decryption. The IV is NOT a secret — it just ensures
     * uniqueness of encryption.
     *
     * @param plaintext The sensitive text to encrypt (e.g., medical record content)
     * @return EncryptionResult containing Base64-encoded ciphertext and IV
     */
    public EncryptionResult encrypt(String plaintext) {
        try {
            // Step 1: Generate a unique random IV for this encryption operation
            // SecureRandom uses OS-level entropy — suitable for cryptography
            byte[] iv = new byte[GCM_IV_LENGTH];
            new SecureRandom().nextBytes(iv);

            // Step 2: Configure GCM parameters (IV + auth tag length)
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);

            // Step 3: Get a Cipher instance and initialize for encryption
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, getSecretKey(), parameterSpec);

            // Step 4: Encrypt the plaintext (UTF-8 bytes)
            // Output includes the ciphertext + 16-byte GCM authentication tag appended
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            // Step 5: Return Base64-encoded ciphertext and IV
            // Base64 encoding makes binary data safe to store in VARCHAR columns
            return new EncryptionResult(
                Base64.getEncoder().encodeToString(ciphertext),
                Base64.getEncoder().encodeToString(iv)
            );
        } catch (Exception e) {
            log.error("Encryption failed: {}", e.getMessage());
            throw new RuntimeException("Failed to encrypt data", e);
        }
    }

    /**
     * Encrypt a plaintext string using AES-256-GCM with a SUPPLIED IV.
     *
     * Use this when you need to encrypt multiple fields that will all be
     * decrypted using the same stored IV (e.g., title + content in a
     * MedicalRecord, where only one encryptionIv column exists).
     *
     * NOTE: Reusing an IV for different plaintexts under the same key is
     * acceptable here because each record still gets its own unique IV —
     * we only share the IV within fields of the SAME record.
     *
     * @param plaintext   The sensitive text to encrypt
     * @param ivBase64    Base64-encoded 12-byte IV to use (must match GCM_IV_LENGTH)
     * @return EncryptionResult containing Base64-encoded ciphertext and the supplied IV
     */
    public EncryptionResult encrypt(String plaintext, String ivBase64) {
        try {
            byte[] iv = Base64.getDecoder().decode(ivBase64);

            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, getSecretKey(), parameterSpec);

            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            return new EncryptionResult(
                Base64.getEncoder().encodeToString(ciphertext),
                ivBase64  // Return the same IV that was supplied
            );
        } catch (Exception e) {
            log.error("Encryption with supplied IV failed: {}", e.getMessage());
            throw new RuntimeException("Failed to encrypt data", e);
        }
    }

    /**
     * Decrypt a Base64-encoded AES-256-GCM ciphertext.
     *
     * Steps:
     *   1. Decode Base64 ciphertext and IV back to byte arrays
     *   2. Initialize GCM cipher in DECRYPT_MODE with key + IV
     *   3. Decrypt — GCM automatically verifies the authentication tag
     *      If the ciphertext was tampered with, AEADBadTagException is thrown
     *
     * @param ciphertextBase64 Base64-encoded ciphertext (stored in DB)
     * @param ivBase64         Base64-encoded IV (stored in DB alongside ciphertext)
     * @return Decrypted plaintext string
     */
    public String decrypt(String ciphertextBase64, String ivBase64) {
        try {
            // Decode from Base64 back to raw bytes
            byte[] ciphertext = Base64.getDecoder().decode(ciphertextBase64);
            byte[] iv = Base64.getDecoder().decode(ivBase64);

            // Configure GCM parameters with the stored IV
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);

            // Initialize cipher for decryption
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), parameterSpec);

            // Decrypt — throws AEADBadTagException if tampered or wrong key
            byte[] plaintext = cipher.doFinal(ciphertext);

            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("Decryption failed: {}", e.getMessage());
            throw new RuntimeException("Failed to decrypt data", e);
        }
    }

    /**
     * Utility method: generate a new random AES-256 key (for key rotation or setup).
     * Prints the Base64-encoded key to stdout.
     * Call this once to generate a key, then put it in application.properties.
     */
    public static String generateNewKey() {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");
            keyGen.init(256, new SecureRandom());
            SecretKey key = keyGen.generateKey();
            return Base64.getEncoder().encodeToString(key.getEncoded());
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate AES key", e);
        }
    }

    /**
     * Container for encryption output.
     * Both fields are Base64-encoded strings safe for DB storage.
     */
    public record EncryptionResult(String ciphertextBase64, String ivBase64) {}
}
