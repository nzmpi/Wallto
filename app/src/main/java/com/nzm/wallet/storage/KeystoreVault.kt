package com.nzm.wallet.storage

import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.StrongBoxUnavailableException
import com.nzm.wallet.utils.Constants.PROVIDER
import com.nzm.wallet.utils.Constants.TRANSFORM
import com.nzm.wallet.utils.Helpers.generateSecretKey
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeyLostException : Exception("Wallet key missing")

object KeystoreVault {
    private const val ALIAS = "wallet_master_key"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return try {
            generateSecretKey(ALIAS, strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            generateSecretKey(ALIAS, strongBox = false)
        }
    }

    private fun existingKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        val key = try {
            ks.getKey(ALIAS, null)
        } catch (e: UnrecoverableKeyException) {
            if (!isDeadKey(e)) throw e // "key lost" offers a reset, which would delete good wallets
            null
        }
        return key as? SecretKey ?: throw KeyLostException()
    }

    fun isKeyGone(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any { it is KeyLostException || it is KeyPermanentlyInvalidatedException }

    /** [first]: no wallet needs the key yet, so it may be created. A new key would lock out existing wallets. */
    fun encryptCipher(first: Boolean): Cipher {
        fun cipher(key: SecretKey) = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key) }
        if (!first) return cipher(existingKey())
        return try {
            cipher(getOrCreateKey())
        } catch (e: GeneralSecurityException) {
            if (!isDeadKey(e)) throw e
            deleteKey() // left from a canceled setup and dead since the screen lock changed: protects nothing
            cipher(getOrCreateKey())
        }
    }

    /** Android reports a dead key from init, or from getKey without a cause. With a cause it is a read error that may pass. */
    internal fun isDeadKey(e: GeneralSecurityException) =
        e is KeyPermanentlyInvalidatedException || (e is UnrecoverableKeyException && e.cause == null)

    fun decryptCipher(iv: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORM).apply {
            init(Cipher.DECRYPT_MODE, existingKey(), GCMParameterSpec(128, iv))
        }

    fun deleteKey() {
        KeyStore.getInstance(PROVIDER).apply { load(null) }.deleteEntry(ALIAS)
    }
}