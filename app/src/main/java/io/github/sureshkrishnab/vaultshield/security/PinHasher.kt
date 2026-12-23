package io.github.sureshkrishnab.vaultshield.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Pure Kotlin PIN/Pattern/Recovery-Key hashing and lockout policy engine.
 * Zero Android UI imports so it can be thoroughly tested on JVM.
 */
object PinHasher {
    const val ALGORITHM = "PBKDF2WithHmacSHA256"
    const val ITERATIONS = 210_000
    const val SALT_BYTES = 16
    const val KEY_LENGTH_BITS = 256
    const val MAX_ATTEMPTS_BEFORE_LOCKOUT = 5
    const val INTRUDER_CAPTURE_THRESHOLD = 3
    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val RECOVERY_KEY_LENGTH = 16

    data class PinHashRecord(
        val hashBase64: String,
        val saltBase64: String,
        val iterations: Int = ITERATIONS
    )

    fun generateSalt(random: SecureRandom = SecureRandom()): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        return salt
    }

    fun hashSecret(
        secret: String,
        salt: ByteArray = generateSalt(),
        iterations: Int = ITERATIONS
    ): PinHashRecord {
        val chars = secret.toCharArray()
        val hash = try {
            deriveKey(chars, salt, iterations)
        } finally {
            chars.fill('\u0000')
        }
        return PinHashRecord(
            hashBase64 = Base64.getEncoder().encodeToString(hash),
            saltBase64 = Base64.getEncoder().encodeToString(salt),
            iterations = iterations
        )
    }

    fun verifySecret(secret: String, record: PinHashRecord?): Boolean {
        if (record == null || record.hashBase64.isBlank() || record.saltBase64.isBlank()) {
            return false
        }
        val expected = runCatching { Base64.getDecoder().decode(record.hashBase64) }.getOrNull()
            ?: return false
        val salt = runCatching { Base64.getDecoder().decode(record.saltBase64) }.getOrNull()
            ?: return false
        val chars = secret.toCharArray()
        val actual = try {
            deriveKey(chars, salt, record.iterations.coerceAtLeast(1))
        } finally {
            chars.fill('\u0000')
        }
        return try {
            MessageDigest.isEqual(expected, actual)
        } finally {
            actual.fill(0)
            expected.fill(0)
        }
    }

    /**
     * Generates a 16-character offline recovery key formatted as XXXX-XXXX-XXXX-XXXX.
     */
    fun generateRecoveryKey(random: SecureRandom = SecureRandom()): String {
        val sb = StringBuilder(RECOVERY_KEY_LENGTH + 3)
        for (i in 0 until RECOVERY_KEY_LENGTH) {
            if (i > 0 && i % 4 == 0) sb.append('-')
            sb.append(RECOVERY_ALPHABET[random.nextInt(RECOVERY_ALPHABET.length)])
        }
        return sb.toString()
    }

    fun normalizeRecoveryKey(input: String): String {
        return input.uppercase().filter { it.isLetterOrDigit() }
    }

    /**
     * Computes lockout duration in milliseconds for cumulative failed attempts:
     * 0-4 failures: no lockout; 5: 30s; 6: 60s; 7: 120s; 8+: 300s (capped).
     */
    fun calculateLockoutDurationMillis(failedAttempts: Int): Long {
        if (failedAttempts < MAX_ATTEMPTS_BEFORE_LOCKOUT) return 0L
        return when (failedAttempts - MAX_ATTEMPTS_BEFORE_LOCKOUT) {
            0 -> 30_000L
            1 -> 60_000L
            2 -> 120_000L
            else -> 300_000L
        }
    }

    fun shouldCaptureIntruderSelfie(failedAttempts: Int): Boolean {
        return failedAttempts >= INTRUDER_CAPTURE_THRESHOLD &&
            failedAttempts % INTRUDER_CAPTURE_THRESHOLD == 0
    }

    fun isValidPin(pin: String): Boolean {
        return pin.length in 4..12 && pin.all { it.isDigit() }
    }

    fun deriveKey(chars: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
