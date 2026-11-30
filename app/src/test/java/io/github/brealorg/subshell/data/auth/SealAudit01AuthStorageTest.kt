package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEALAUDIT01 (code review of the sealed storage layer, 2026-11-26): the sign-in's own files and key.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SealAudit01AuthStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val authDirectory get() = File(context.noBackupFilesDir, EncryptedAuthSessionStore.AUTH_DIRECTORY_NAME)

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray) = plaintext
        override fun decrypt(envelope: ByteArray) = envelope
        override fun deleteKey() = Unit
    }

    @Before
    fun clean() {
        authDirectory.deleteRecursively()
    }

    // SEALAUDIT01_CLEAR_ALL_DELETES_UNDER_THE_WRITE_LOCK_V1: a rebind checks that a file is unchanged
    // and writes it again under the write lock; a logout that deletes without the lock can land
    // between the two, and the logged-out account's file comes back. Many account files make the
    // sweep long enough for the rewrite to run inside it; a few rounds, each with its own files.
    @Test
    fun aLogoutIsNeverUndoneByARewriteRunningBesideIt() {
        val store = EncryptedAuthSessionStore(context, IdentityCipher())
        repeat(ROUNDS) { round ->
            authDirectory.mkdirs()
            repeat(FILES) { index -> File(authDirectory, "session.v2.r${round}f$index").writeBytes(byteArrayOf(1, 2, 3)) }
            val running = AtomicBoolean(true)
            val started = CountDownLatch(1)
            val rewriter = Thread {
                started.countDown()
                while (running.get()) {
                    store.underWriteLock {
                        authDirectory.listFiles().orEmpty().forEach { file ->
                            // As rebind: read the file, then write it again unless it changed meanwhile.
                            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@forEach
                            file.writeBytes(bytes)
                        }
                    }
                }
            }.apply { start() }
            started.await()

            store.clearAll()
            running.set(false)
            rewriter.join(5_000)

            val left = authDirectory.listFiles().orEmpty().map(File::getName)
            assertEquals("round $round: logged-out files came back", emptyList<String>(), left)
        }
    }

    // SEALAUDIT01_THE_SIGN_IN_KEY_IS_MADE_ONCE_V1: two first writes at once look the key up, find
    // none, and must not both make one (the second would replace the first, whose file then fails).
    @Test
    fun twoFirstWritesAtOnceMakeOneKey() {
        val lock = Any()
        val stored = AtomicReference<String?>()
        val made = AtomicInteger()
        val go = CountDownLatch(1)
        val threads = List(4) {
            Thread {
                go.await()
                lookUpOrCreateKey<String>(lock, lookUp = { stored.get() }) {
                    made.incrementAndGet()
                    Thread.sleep(50)
                    "key".also { stored.set(it) }
                }
            }.apply { start() }
        }

        go.countDown()
        threads.forEach { it.join(5_000) }

        assertEquals(1, made.get())
    }

    private companion object {
        const val ROUNDS = 5
        const val FILES = 300
    }
}
