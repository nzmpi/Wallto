package com.nzm.wallet.abi

import org.junit.Assert.*
import org.junit.Test
import org.web3j.utils.Numeric
import java.math.BigInteger

class AbiCodecTest {
    private fun hex(b: ByteArray) = Numeric.toHexStringNoPrefix(b)
    private fun call(sigText: String, vararg args: String): String {
        val sig = AbiCodec.parseSignature(sigText)
        val values = sig.inputs.mapIndexed { i, t -> AbiCodec.parseValue(t, args[i]) }
        return hex(AbiCodec.encodeCall(sig, values))
    }

    @Test fun selectors() {
        assertEquals("a9059cbb", hex(AbiCodec.parseSignature("transfer(address,uint256)").selector))
        assertEquals("095ea7b3", hex(AbiCodec.parseSignature("approve(address,uint256)").selector))
        assertEquals("a5643bf2", hex(AbiCodec.parseSignature("sam(bytes,bool,uint256[])").selector))
        assertEquals(
            "70a08231",
            hex(AbiCodec.parseSignature("function balanceOf(address owner) view returns (uint256)").selector)
        )
    }

    @Test fun hexInputIsToldAboutSelectorsNotNames() {
        fun error(s: String) = assertThrows(IllegalArgumentException::class.java) { AbiCodec.parseSignature(s) }.message!!
        listOf("0x", "0x70a082", "0x70a0823100", "0xzzzzzzzz").forEach { assertTrue(it, "4 bytes" in error(it)) }
        assertTrue("name(type,type)" in error("balanceOf"))
    }

    @Test fun argumentsFromATextBox() {
        val sig = AbiCodec.parseSignature("f(uint256,string)")
        assertEquals(listOf(BigInteger.ONE, "a"), AbiCodec.parseArgs(sig, listOf("1", "a", "")))
        assertEquals(listOf(BigInteger.ONE, ""), AbiCodec.parseArgs(sig, listOf("1", ""))) // an empty string is a value
        listOf(listOf(""), listOf("1"), listOf("", ""), listOf("1", "a", "b")).forEach {
            assertThrows(it.toString(), IllegalArgumentException::class.java) { AbiCodec.parseArgs(sig, it) }
        }
        assertEquals(emptyList<Any>(), AbiCodec.parseArgs(AbiCodec.parseSignature("f()"), listOf("")))
    }

    @Test fun bazVector() {
        val expected = "cdcd77c0" + "0".repeat(62) + "45" + "0".repeat(63) + "1"
        assertEquals(expected, call("baz(uint32,bool)", "69", "true"))
    }

    @Test fun samVector() {
        val expected = "a5643bf2" +
                "0".repeat(62) + "60" +
                "0".repeat(63) + "1" +
                "0".repeat(62) + "a0" +
                "0".repeat(62) + "04" +
                "64617665" + "0".repeat(56) +
                "0".repeat(62) + "03" +
                "0".repeat(63) + "1" +
                "0".repeat(63) + "2" +
                "0".repeat(63) + "3"
        assertEquals(expected, call("sam(bytes,bool,uint256[])", "0x64617665", "true", "[1,2,3]"))
    }

    @Test fun roundTrip() {
        val types = listOf(AbiType.Uint(256), AbiType.Str, AbiType.Address, AbiType.Arr(AbiType.Uint(256)))
        val inputs = listOf("123456789", "hello", "0x70997970C51812dc3A010C7d01b50e0d17dc79C8", "1,2,3")
        val values = types.mapIndexed { i, t -> AbiCodec.parseValue(t, inputs[i]) }
        val decoded = AbiCodec.decodeOutputs(types, AbiCodec.encodeArgs(types, values))
        assertEquals(
            listOf("123456789", "hello", "0x70997970C51812dc3A010C7d01b50e0d17dc79C8", "[1, 2, 3]"),
            decoded
        )
    }

    @Test fun negativeInt() {
        val t = AbiType.IntN(256)
        val enc = AbiCodec.encodeArgs(listOf(t), listOf(AbiCodec.parseValue(t, "-1")))
        assertEquals("f".repeat(64), hex(enc))
        assertEquals(listOf("-1"), AbiCodec.decodeOutputs(listOf(t), enc))
    }

    @Test fun rejects() {
        assertThrows(IllegalArgumentException::class.java) { AbiCodec.parseValue(AbiType.Uint(8), "256") }
        assertThrows(IllegalArgumentException::class.java) { AbiCodec.parseValue(AbiType.Address, "0x123") }
        assertThrows(IllegalArgumentException::class.java) { AbiCodec.parseType("uint256[][]") }
        assertThrows(IllegalArgumentException::class.java) { AbiCodec.parseType("string[]") }
        assertThrows(IllegalArgumentException::class.java) { AbiCodec.parseSignature("f((uint256,address))") }
    }

    @Test fun revertReason() {
        val data = "0x08c379a0" + hex(AbiCodec.encodeArgs(listOf(AbiType.Str), listOf("nope")))
        assertEquals("Reverted: nope", AbiCodec.decodeRevert(data))
        assertEquals("Custom error 0xe450d38c", AbiCodec.decodeRevert("0xe450d38c"))
    }

    @Test fun unlimitedApprovalWarns() {
        val sig = AbiCodec.parseSignature("approve(address,uint256)")
        val max = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
        val notes = AbiCodec.riskNotes(sig, listOf("0x70997970C51812dc3A010C7d01b50e0d17dc79C8", max))
        assertTrue(notes.any { it.contains("UNLIMITED") })
    }

    @Test fun selectorWithTypes() {
        assertEquals(call("baz(uint32,bool)", "69", "true"), call("0xCDCD77C0 (uint32 x, bool)", "69", "true"))
        assertEquals("12345678", call("0x12345678()"))
        assertEquals("uint256", AbiCodec.parseSignature("0x70a08231(address) returns (uint256)").outputs[0].canonical)
        listOf("0x1234567(address)", "0x123456789(address)", "0x1234567g(address)", "0x(address)").forEach {
            val e = assertThrows(it, IllegalArgumentException::class.java) { AbiCodec.parseSignature(it) }
            assertTrue(it, "4 bytes" in e.message!!)
        }
    }

    @Test fun approvalWarnsWhateverTheTypedTypes() {
        fun notes(sigText: String, vararg args: String): String {
            val sig = AbiCodec.parseSignature(sigText)
            return AbiCodec.riskNotes(sig, AbiCodec.parseArgs(sig, args.toList())).joinToString("\n")
        }
        val who = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
        val padded = "0x" + "0".repeat(24) + who.drop(2)
        val max = "0x" + "f".repeat(64)
        listOf(
            notes("0x095ea7b3(address,uint256)", who, max),
            notes("0x095ea7b3(bytes32,bytes32)", padded, max),
            notes("0x095EA7B3(uint256,uint256)", padded, max)
        ).forEach { assertTrue(it, "Unknown function" in it && "UNLIMITED" in it && who in it) }
        assertTrue("control of ALL" in notes("0xa22cb465(address,bool)", who, "true"))
        assertTrue("do not fit" in notes("0x095ea7b3(address)", who))
        assertTrue("Unknown function" in notes("0x12345678(address)", who))
        assertEquals("", notes("transfer(address,uint256)", who, "1"))
    }
}
