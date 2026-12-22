package com.nzm.wallet.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.InvalidKeyException
import java.security.UnrecoverableKeyException

/** When the one key of all wallets may be deleted. */
class KeyRulesTest {
    @Test
    fun onlyADeadKeyMayBeReplaced() {
        assertTrue(KeystoreVault.isDeadKey(UnrecoverableKeyException("invalidated")))
        // a read error that may pass
        assertFalse(KeystoreVault.isDeadKey(UnrecoverableKeyException("busy").apply { initCause(Exception()) }))
        assertFalse(KeystoreVault.isDeadKey(InvalidKeyException("other")))
    }

    @Test
    fun unreadableFolderCountsAsHoldingWallets() {
        val dir = Files.createTempDirectory("wallets").toFile()
        try {
            assertFalse(mayHoldWallets(dir))
            File(dir, "ab.tmp").createNewFile() // a save that did not finish
            assertFalse(mayHoldWallets(dir))
            val wallet = File(dir, "ab.bin").apply { createNewFile() }
            assertTrue(mayHoldWallets(dir))
            assertTrue(mayHoldWallets(wallet)) // not a folder: cannot be listed
        } finally {
            dir.deleteRecursively()
        }
    }
}
