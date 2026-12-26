package com.lihan.localvault.core.domain.security.backup

import com.lihan.localvault.core.domain.security.backup.BackupCryptoManager
import com.lihan.localvault.core.domain.util.DataError
import com.lihan.localvault.core.domain.util.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
class BackupCryptoManagerTest {

    private val cryptoManager = BackupCryptoManager()

    @Test
    fun encryptAndDecrypt_withCorrectPassphrase_returnsOriginalData() {
        val passphrase = "strong-passphrase-123"
        val payload = """{"version":1,"items":[{"title":"Google","fields":[]}]}"""

        val envelope = cryptoManager.encrypt(passphrase, payload)

        assertEquals(600_000, envelope.iterations)
        assertNotEquals(payload, envelope.ciphertext)
        assertTrue(envelope.salt.isNotBlank())
        assertTrue(envelope.iv.isNotBlank())

        val decryptResult = cryptoManager.decrypt(passphrase, envelope)

        assertTrue(decryptResult is Result.Success)
        assertEquals(payload, (decryptResult as Result.Success).data)
    }

    @Test
    fun decrypt_withIncorrectPassphrase_returnsInvalidPassphraseError() {
        val passphrase = "strong-passphrase-123"
        val wrongPassphrase = "wrong-passphrase-456"
        val payload = """{"secret":"my_password"}"""

        val envelope = cryptoManager.encrypt(passphrase, payload)
        val decryptResult = cryptoManager.decrypt(wrongPassphrase, envelope)

        assertTrue(decryptResult is Result.Error)
        assertEquals(DataError.Local.INVALID_PASSPHRASE, (decryptResult as Result.Error).error)
    }

    @Test
    fun decrypt_withTamperedCiphertext_returnsError() {
        val passphrase = "strong-passphrase-789"
        val payload = """{"secret":"sensitive"}"""

        val envelope = cryptoManager.encrypt(passphrase, payload)
        val tamperedEnvelope = envelope.copy(
            ciphertext = envelope.ciphertext.dropLast(4) + "AAAA"
        )

        val decryptResult = cryptoManager.decrypt(passphrase, tamperedEnvelope)
        assertTrue(decryptResult is Result.Error)
    }

    @Test
    fun decrypt_withLegacy100kIterations_succeeds() {
        val passphrase = "1234"
        val payload = """{"legacy":true}"""
        val salt = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val iv = ByteArray(12).apply { SecureRandom().nextBytes(this) }
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 100_000, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        val key = SecretKeySpec(keyBytes, "AES")
        keyBytes.fill(0)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        val ciphertext = cipher.doFinal(payload.toByteArray(Charsets.UTF_8))

        val legacyEnvelope = BackupEnvelope(
            version = 1,
            kdf = "PBKDF2WithHmacSHA256",
            iterations = 100_000,
            salt = Base64.encode(salt),
            iv = Base64.encode(iv),
            ciphertext = Base64.encode(ciphertext)
        )

        val result = cryptoManager.decrypt(passphrase, legacyEnvelope)
        assertTrue(result is Result.Success)
        assertEquals(payload, (result as Result.Success).data)
    }

    @Test
    fun decrypt_withInvalidIterations_returnsCorruptedData() {
        val envelope = cryptoManager.encrypt("passphrase-1", """{"ok":true}""")

        for (badIterations in listOf(0, -100, 9_999, 2_000_001)) {
            val result = cryptoManager.decrypt("passphrase-1", envelope.copy(iterations = badIterations))
            assertTrue("Expected CORRUPTED_DATA for iterations=$badIterations", result is Result.Error)
            assertEquals(DataError.Local.CORRUPTED_DATA, (result as Result.Error).error)
        }
    }

    @Test
    fun decrypt_withInvalidKdf_returnsCorruptedData() {
        val envelope = cryptoManager.encrypt("passphrase-1", """{"ok":true}""")
        val result = cryptoManager.decrypt("passphrase-1", envelope.copy(kdf = "PBKDF2WithHmacSHA1"))
        assertTrue(result is Result.Error)
        assertEquals(DataError.Local.CORRUPTED_DATA, (result as Result.Error).error)
    }
}
