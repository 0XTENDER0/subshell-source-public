package io.github.brealorg.subshell.data.cache

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * SEALAUDIT01 (code review of the sealed storage layer, 2026-11-26): the data key behind every
 * sealed value, with the Keystore cipher wrapped the way the app wraps it ([BoundedSealCipher]).
 */
class SealAudit01DataKeyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun vault(keystore: SealCipher, file: File) = DataKeyVault(BoundedSealCipher(keystore), file)

    // SEALAUDIT01_A_LOST_KEYSTORE_KEY_GIVES_A_NEW_DATA_KEY_V1: Android lost the Keystore key and made
    // a new one; the stored data key fails its tag inside the bounded call.
    @Test
    fun aDataKeyTheNewKeystoreKeyCannotUnwrapIsReplaced() {
        val file = File(folder.root, DataKeyVault.FILE_NAME)
        val before = vault(SoftwareAesCipher(keyByte = 1), file).key()

        val after = vault(SoftwareAesCipher(keyByte = 2), file).key()

        assertFalse(before.contentEquals(after))
        assertArrayEquals(after, vault(SoftwareAesCipher(keyByte = 2), file).key())
    }

    // The same rule's other side: a Keystore that fails for another reason keeps the stored key.
    @Test
    fun aKeystoreThatFailsForAnotherReasonKeepsTheStoredKey() {
        val file = File(folder.root, DataKeyVault.FILE_NAME)
        val before = vault(SoftwareAesCipher(keyByte = 1), file).key()
        val stored = file.readText()
        val failing = object : SealCipher {
            override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray = throw IOException("busy")
            override fun decrypt(envelope: ByteArray, associatedData: ByteArray): ByteArray = throw IOException("busy")
        }

        assertThrows(RuntimeException::class.java) { vault(failing, file).key() }

        assertTrue(stored == file.readText())
        assertArrayEquals(before, vault(SoftwareAesCipher(keyByte = 1), file).key())
    }
}
