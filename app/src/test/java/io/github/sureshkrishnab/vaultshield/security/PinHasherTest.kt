package io.github.sureshkrishnab.vaultshield.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun hashAndVerify_matchingPin_succeeds() {
        val record = PinHasher.hashSecret("258091", iterations = 1_000)
        assertTrue(PinHasher.verifySecret("258091", record))
        assertFalse(PinHasher.verifySecret("258092", record))
        assertFalse(PinHasher.verifySecret("", record))
    }

    @Test
    fun hashSecret_usesUniqueSaltPerCall() {
        val r1 = PinHasher.hashSecret("123456", iterations = 1_000)
        val r2 = PinHasher.hashSecret("123456", iterations = 1_000)
        assertNotEquals(r1.saltBase64, r2.saltBase64)
        assertNotEquals(r1.hashBase64, r2.hashBase64)
    }

    @Test
    fun verifySecret_nullOrCorruptRecord_returnsFalse() {
        assertFalse(PinHasher.verifySecret("123456", null))
        assertFalse(
            PinHasher.verifySecret(
                "123456",
                PinHasher.PinHashRecord("not_base64!!!", "bad", 1_000)
            )
        )
    }

    @Test
    fun recoveryKey_formatAndNormalization() {
        val key = PinHasher.generateRecoveryKey()
        assertEquals(19, key.length) // XXXX-XXXX-XXXX-XXXX
        val normalized = PinHasher.normalizeRecoveryKey(key.lowercase())
        assertEquals(16, normalized.length)
        assertTrue(normalized.all { it.isLetterOrDigit() })
    }

    @Test
    fun lockoutDuration_exponentialBackoff() {
        assertEquals(0L, PinHasher.calculateLockoutDurationMillis(0))
        assertEquals(0L, PinHasher.calculateLockoutDurationMillis(4))
        assertEquals(30_000L, PinHasher.calculateLockoutDurationMillis(5))
        assertEquals(60_000L, PinHasher.calculateLockoutDurationMillis(6))
        assertEquals(120_000L, PinHasher.calculateLockoutDurationMillis(7))
        assertEquals(300_000L, PinHasher.calculateLockoutDurationMillis(8))
        assertEquals(300_000L, PinHasher.calculateLockoutDurationMillis(15))
    }

    @Test
    fun intruderCaptureThreshold_triggersEveryThirdFailure() {
        assertFalse(PinHasher.shouldCaptureIntruderSelfie(1))
        assertFalse(PinHasher.shouldCaptureIntruderSelfie(2))
        assertTrue(PinHasher.shouldCaptureIntruderSelfie(3))
        assertFalse(PinHasher.shouldCaptureIntruderSelfie(4))
        assertTrue(PinHasher.shouldCaptureIntruderSelfie(6))
    }

    @Test
    fun isValidPin_enforces6To12Digits() {
        assertFalse(PinHasher.isValidPin("1234"))
        assertFalse(PinHasher.isValidPin("12345"))
        assertTrue(PinHasher.isValidPin("123456"))
        assertTrue(PinHasher.isValidPin("123456789012"))
        assertFalse(PinHasher.isValidPin("1234567890123"))
        assertFalse(PinHasher.isValidPin("12a456"))
    }

    @Test
    fun backupHardeningConstants_meetOwasp600kAnd12Chars() {
        assertEquals(600_000, PinHasher.ITERATIONS)
        assertEquals(600_000, PinHasher.BACKUP_ITERATIONS)
        assertEquals(600_000, PinHasher.MIN_BACKUP_ITERATIONS)
        assertEquals(12, PinHasher.MIN_BACKUP_PASSPHRASE_LENGTH)
        assertFalse(PinHasher.isValidBackupPassphrase("shortpass11"))
        assertTrue(PinHasher.isValidBackupPassphrase("StrongPass12"))
    }
}
