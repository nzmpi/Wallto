package com.nzm.wallet.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
