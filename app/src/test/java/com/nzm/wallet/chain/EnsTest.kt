package com.nzm.wallet.chain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.web3j.abi.FunctionEncoder
import org.web3j.abi.datatypes.Address
import org.web3j.abi.datatypes.Utf8String

class EnsTest {
    private val a = "0x1111111111111111111111111111111111111111"

    private fun reverse(name: String): String? {
        val out = FunctionEncoder.encodeConstructor(listOf(Utf8String(name), Address(a), Address(a)))
        return FakeRpc { _, _ -> FakeRpc.ok("\"0x$out\"") }.use { runBlocking { Ens.reverse(it.url, a) } }
    }

    @Test
    fun reverseShowsOnlyPlainNames() {
        assertEquals("uniswap.eth", reverse("uniswap.eth"))
        assertEquals("pay.bob_1.eth", reverse("pay.bob_1.eth"))
        assertNull(reverse("un\u0456swap.eth")) // Cyrillic i
        assertNull(reverse("Uniswap.eth"))
        assertNull(reverse("bob.eth "))
        assertNull(reverse(""))
    }
}
