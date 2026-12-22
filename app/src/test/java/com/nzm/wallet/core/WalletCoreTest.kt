package com.nzm.wallet.core

import org.junit.Assert.*
import org.junit.Test

class WalletCoreTest {
    // Public Hardhat/Anvil test phrase. NEVER put real funds on it.
    private val testMnemonic = "test test test test test test test test test test test junk"

    @Test
    fun derivesKnownAddress() {
        val creds = WalletCore.deriveCredentials(testMnemonic, index = 0)
        assertEquals("0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", WalletCore.addressOf(creds))
    }

    @Test
    fun acceptsNumberedPhrases() {
        val words = testMnemonic.split(" ")
        fun numbered(sep: String, mark: String) = words.withIndex().joinToString(sep) { (i, w) -> "${i + 1}$mark$w" }
        listOf(
            numbered(" ", ". "), numbered("\n", ") "), numbered("   ", " "), numbered("\r\n", "."),
            "  " + testMnemonic.uppercase().replace(" ", " \n ")
        ).forEach {
            assertEquals(testMnemonic, WalletCore.normalize(it))
            assertTrue(WalletCore.isValidMnemonic(it))
        }
        // only numbers in front of a word are list numbers
        assertFalse(WalletCore.isValidMnemonic(testMnemonic.replace("junk", "junk1")))
    }

    // the words themselves are in a valid order here, so only the numbers can give the mistake away
    @Test
    fun rejectsPhrasesWithWrongNumbers() {
        val words = testMnemonic.split(" ")
        fun numbered(numbers: List<Int?>) = words.zip(numbers) { w, n -> if (n == null) w else "$n. $w" }.joinToString(" ")
        val right = (1..12).toList()
        assertTrue(WalletCore.isValidMnemonic(numbered(right)))
        mapOf(
            "swapped" to listOf(2, 1) + right.drop(2),
            "two columns" to (1..6).flatMap { listOf(it, it + 6) },
            "one word without a number" to right.map { if (it == 5) null else it },
            "skipped number" to right.map { if (it < 5) it else it + 1 },
            "only the first half" to right.map { if (it <= 6) it else null },
            "from zero" to right.map { it - 1 }
        ).forEach { (name, n) -> assertFalse(name, WalletCore.isValidMnemonic(numbered(n))) }
        assertFalse("number without a word", WalletCore.isValidMnemonic(numbered(right) + " 13."))
    }

    @Test
    fun secondAccountDiffers() {
        val a0 = WalletCore.addressOf(WalletCore.deriveCredentials(testMnemonic, 0))
        val a1 = WalletCore.addressOf(WalletCore.deriveCredentials(testMnemonic, 1))
        assertNotEquals(a0, a1)
        assertEquals("0x70997970C51812dc3A010C7d01b50e0d17dc79C8", a1)
    }

    @Test
    fun generatedMnemonicIsValid() {
        assertEquals(12, WalletCore.generateMnemonic(12).split(" ").size)
        assertEquals(24, WalletCore.generateMnemonic(24).split(" ").size)
        assertTrue(WalletCore.isValidMnemonic(WalletCore.generateMnemonic()))
    }

    @Test
    fun rejectsBadChecksum() {
        assertFalse(WalletCore.isValidMnemonic("test test test test test test test test test test test test"))
    }

    @Test
    fun importsPrivateKey() {
        val key = "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80"
        val creds = WalletCore.credentialsFromPrivateKey(key)
        assertEquals("0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", WalletCore.addressOf(creds))
    }

    @Test
    fun rejectsBadPrivateKeys() {
        assertNull(WalletCore.normalizePrivateKey("1234"))
        assertNull(WalletCore.normalizePrivateKey("0".repeat(64)))
        assertNull(WalletCore.normalizePrivateKey("f".repeat(64)))   // >= curve order
        assertNull(WalletCore.normalizePrivateKey("zz" + "0".repeat(62)))
    }
}