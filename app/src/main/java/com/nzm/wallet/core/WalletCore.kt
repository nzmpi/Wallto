package com.nzm.wallet.core

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import org.web3j.crypto.Bip32ECKeyPair
import org.web3j.crypto.Credentials
import org.web3j.crypto.Keys
import org.web3j.crypto.MnemonicUtils
import java.security.SecureRandom
import org.web3j.crypto.Sign
import java.math.BigInteger
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object WalletCore {
    private const val HARDENED = Bip32ECKeyPair.HARDENED_BIT

    /** 12 words = 128 bits of entropy, 24 words = 256 bits. */
    fun generateMnemonic(words: Int = 12): String {
        val entropyBytes = when (words) {
            12 -> 16
            24 -> 32
            else -> throw IllegalArgumentException("Use 12 or 24 words")
        }
        val entropy = ByteArray(entropyBytes)
        SecureRandom().nextBytes(entropy)
        try {
            return MnemonicUtils.generateMnemonic(entropy)
        } finally {
            entropy.fill(0)
        }
    }

    /**
     * One space between words, without the numbers of a numbered list ("1. test 2) test 3 junk").
     * Numbers that are not 1, 2, 3... with one word each stay in, so the phrase is invalid: its words
     * may be in the wrong order, and the checksum does not always notice.
     */
    fun normalize(mnemonic: String): String {
        val parts = mnemonic.lowercase().replace(LIST_NUMBER, " $1 ").trim().split(Regex("\\s+"))
        val numbered = parts.size % 2 == 0 && parts.chunked(2).withIndex().all { (i, p) -> p[0].toIntOrNull() == i + 1 }
        return (if (numbered) parts.filterIndexed { i, _ -> i % 2 == 1 } else parts).joinToString(" ")
    }

    private val LIST_NUMBER = Regex("(?<!\\S)(\\d+)[.):]*")

    /** Checks the word list and the checksum. Use this on import. */
    fun isValidMnemonic(mnemonic: String): Boolean =
        runCatching { MnemonicUtils.validateMnemonic(normalize(mnemonic)) }.getOrDefault(false)

    /** BIP-44 for Ethereum: m/44'/60'/0'/0/index */
    fun deriveCredentials(mnemonic: String, index: Int = 0, passphrase: String = ""): Credentials {
        require(isValidMnemonic(mnemonic)) { "Invalid mnemonic" }
        val seed = MnemonicUtils.generateSeed(normalize(mnemonic), passphrase)
        try {
            val master = Bip32ECKeyPair.generateKeyPair(seed)
            val path = intArrayOf(44 or HARDENED, 60 or HARDENED, 0 or HARDENED, 0, index)
            return Credentials.create(Bip32ECKeyPair.deriveKeyPair(master, path))
        } finally {
            seed.fill(0)
        }
    }

    /** EIP-55 checksum address, e.g. 0xf39F... */
    fun addressOf(credentials: Credentials): String =
        Keys.toChecksumAddress(credentials.address)

    /** Returns 64 lowercase hex chars, or null if the input is not a valid secp256k1 key. */
    fun normalizePrivateKey(input: String): String? {
        val s = input.trim().removePrefix("0x").removePrefix("0X")
        if (!Regex("^[0-9a-fA-F]{64}$").matches(s)) return null
        val k = BigInteger(s, 16)
        if (k.signum() == 0 || k >= Sign.CURVE_PARAMS.n) return null
        return s.lowercase()
    }

    fun credentialsFromPrivateKey(input: String): Credentials {
        val hex =
            normalizePrivateKey(input) ?: throw IllegalArgumentException("Invalid private key")
        return Credentials.create(hex)
    }

    suspend fun authenticate(activity: FragmentActivity, cipher: Cipher, title: String): Cipher =
        suspendCancellableCoroutine { cont ->
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        cont.resume(result.cryptoObject!!.cipher!!)
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        cont.resumeWithException(SecurityException(errString.toString()))
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
                .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
            cont.invokeOnCancellation { prompt.cancelAuthentication() }
        }
}