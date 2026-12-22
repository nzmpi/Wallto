package com.nzm.wallet.chain

import com.nzm.wallet.dbs.Chain
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.web3j.crypto.Hash
import org.web3j.utils.Numeric
import java.io.IOException
import java.math.BigInteger

class SendTxTest {
    private val me = "0x1111111111111111111111111111111111111111"
    private val signed = byteArrayOf(2, 1, 2, 3)
    private val hash = Numeric.toHexString(Hash.sha3(signed))
    private val recorded = mutableListOf<String>()

    @After
    fun reset() {
        SendTx.onBroadcast = null
    }

    /** Sends to a node that gives [answer]. Returns the hash, or throws what the user would see. */
    private fun send(answer: Pair<Int, String>): String =
        FakeRpc { method, _ -> if (method == "eth_chainId") FakeRpc.ok("\"0x1\"") else answer }.use { rpc ->
            recorded.clear()
            SendTx.onBroadcast = { _, h -> recorded += h }
            val plan = TxPlan(
                Chain(1, "Ethereum", rpc.url, "ETH"), me, me, BigInteger.ONE, BigInteger.ZERO,
                BigInteger.valueOf(21_000), Fee.Legacy(BigInteger.ONE)
            )
            runBlocking { SendTx.broadcast(plan, signed) }
        }

    @Test
    fun unclearAnswerIsRecordedWithAWarning() {
        listOf(
            502 to "<html>Bad gateway</html>",
            504 to "",
            200 to "<html>",
            200 to "null",
            200 to """{"jsonrpc":"2.0","id":1}""",
            FakeRpc.error("Bad gateway", http = 502),
            FakeRpc.error("request timed out"),
            FakeRpc.error("context deadline exceeded"),
            FakeRpc.error("502 Bad Gateway: upstream"),
            FakeRpc.error("503 Service Unavailable"),
            FakeRpc.error("read tcp: connection reset by peer"),
            FakeRpc.error("Post http://node: EOF")
        ).forEach { a ->
            val e = assertThrows(a.toString(), UnclearSendException::class.java) { send(a) }
            assertTrue(e.message, "check Activity" in e.message!!)
            assertEquals(hash, e.hash)
            assertEquals(a.toString(), listOf(hash), recorded)
        }
    }

    @Test
    fun alreadyKnownIsSuccess() {
        listOf(
            "already known", "AlreadyKnown", "Known transaction", "known transaction: abcd",
            "transaction already imported"
        ).forEach { m ->
            assertEquals(m, hash, send(FakeRpc.error(m)))
            assertEquals(m, listOf(hash), recorded)
        }
        assertEquals(hash, send(FakeRpc.ok("\"$hash\"")))
    }

    @Test
    fun clearRejectionIsNotRecorded() {
        listOf(
            FakeRpc.error("insufficient funds for gas * price + value"),
            FakeRpc.error("nonce too low"),
            FakeRpc.error("replacement transaction underpriced"),
            FakeRpc.error("unknown transaction type"),
            FakeRpc.error("execution reverted"),
            FakeRpc.error("execution reverted: deadline exceeded"),
            FakeRpc.error("nonce too low", http = 400)
        ).forEach { a ->
            val e = assertThrows(a.toString(), IOException::class.java) { send(a) }
            assertTrue(e.message, "check Activity" !in e.message!!)
            assertTrue(a.toString(), recorded.isEmpty())
        }
    }

    private val receipt = """{"transactionHash":"$hash","status":"0x1"}"""

    @Test
    fun waitGoesOnAfterAFailedCheck() = FakeRpc { _, n ->
        if (n == 0) 502 to "" else FakeRpc.ok(receipt)
    }.use { assertEquals(true, runBlocking { SendTx.waitForReceipt(it.url, hash) }) }

    @Test
    fun waitEndsInTimeAndReportsAFailedLastCheck() {
        FakeRpc { _, _ -> 502 to "" }.use {
            assertThrows(Exception::class.java) { runBlocking { SendTx.waitForReceipt(it.url, hash, 100) } }
        }
        FakeRpc { _, _ -> FakeRpc.ok("null") }.use {
            assertNull(runBlocking { SendTx.waitForReceipt(it.url, hash, 100) })
        }
    }

    @Test
    fun nonceIsGoneOnlyWhenPassedAndTheHashIsUnknown() {
        fun gone(next: String, tx: String) = FakeRpc { method, _ ->
            FakeRpc.ok(if (method == "eth_getTransactionCount") "\"$next\"" else tx)
        }.use { runBlocking { SendTx.nonceGone(it.url, me, BigInteger.valueOf(5), hash) } }
        assertTrue(gone("0x6", "null"))
        assertFalse(gone("0x5", "null"))                       // still waiting for its turn
        assertFalse(gone("0x6", """{"hash":"$hash"}"""))       // mined, or still known to a lagging node
        // an error is no answer
        FakeRpc { m, _ -> if (m == "eth_getTransactionCount") FakeRpc.ok("\"0x6\"") else FakeRpc.error("busy") }.use {
            assertThrows(IOException::class.java) {
                runBlocking { SendTx.nonceGone(it.url, me, BigInteger.valueOf(5), hash) }
            }
        }
    }

    @Test
    fun replacedNeedsTheSameAnswerForAMinute() {
        val c = ReplacedCheck(60_000)
        assertFalse(c.replaced("a", true, 0))
        assertFalse(c.replaced("a", true, 59_999))
        assertFalse(c.replaced("b", true, 60_000))   // each transaction has its own clock
        assertTrue(c.replaced("a", true, 60_000))
        assertFalse(c.replaced("a", false, 61_000))  // seen again: starts over
        assertFalse(c.replaced("a", true, 62_000))
    }
}
