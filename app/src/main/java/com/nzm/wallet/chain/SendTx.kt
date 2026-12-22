package com.nzm.wallet.chain

import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.utils.Helpers.fmt
import com.nzm.wallet.utils.Helpers.formatUnits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import org.web3j.crypto.Credentials
import org.web3j.crypto.Hash
import org.web3j.crypto.RawTransaction
import org.web3j.crypto.SignedRawTransaction
import org.web3j.crypto.TransactionDecoder
import org.web3j.crypto.TransactionEncoder
import org.web3j.protocol.Web3j
import org.web3j.protocol.core.DefaultBlockParameterName
import org.web3j.protocol.core.Response
import org.web3j.protocol.core.methods.request.Transaction
import org.web3j.protocol.core.methods.response.EthSendTransaction
import org.web3j.protocol.exceptions.ClientConnectionException
import org.web3j.utils.Numeric
import java.io.IOException
import java.math.BigInteger
import kotlin.time.Duration.Companion.milliseconds

sealed interface Fee {
    data class Eip1559(val maxFeePerGas: BigInteger, val maxPriorityFeePerGas: BigInteger) : Fee
    data class Legacy(val gasPrice: BigInteger) : Fee
}

data class TxPlan(
    val chain: Chain,
    val from: String,
    val to: String,
    val value: BigInteger,
    val nonce: BigInteger,
    val gasLimit: BigInteger,
    val fee: Fee,
    val data: String = "",
    val recipient: String? = null,
    val token: Token? = null,
    val tokenAmount: BigInteger? = null,
    val recipientName: String? = null // ENS name the recipient was typed as
) {
    val maxFeeWei: BigInteger
        get() = gasLimit * when (fee) {
            is Fee.Eip1559 -> fee.maxFeePerGas
            is Fee.Legacy -> fee.gasPrice
        }
    val maxTotalWei: BigInteger get() = value + maxFeeWei
}

/** The transaction may or may not have been sent. It is in the history as pending under [hash]. */
class UnclearSendException(val hash: String, why: String?) : IOException(
    "No clear answer from the network (${why?.take(200)}). The transaction may have been sent: " +
            "check Activity before sending again."
)

/** Calls a transaction replaced only when every look for [holdMs] says so. A look that failed is not passed in. */
class ReplacedCheck(private val holdMs: Long = 60_000) {
    private val since = HashMap<String, Long>()

    fun replaced(hash: String, gone: Boolean, nowMs: Long): Boolean {
        if (!gone) since.remove(hash)
        return gone && nowMs - since.getOrPut(hash) { nowMs } >= holdMs
    }
}

object SendTx {
    private val GWEI = BigInteger.valueOf(1_000_000_000L)

    /** Called after every successful broadcast. The history records from here. */
    @Volatile
    var onBroadcast: ((TxPlan, String) -> Unit)? = null

    // geth, erigon and reth: "already known"; nethermind: "AlreadyKnown"; besu: "Known transaction"; anvil: "already imported"
    private val ALREADY_KNOWN = Regex("already ?known|\\bknown transaction|already imported", RegexOption.IGNORE_CASE)

    // a proxy that lost its node answers with an error, but the node may have the transaction.
    // A revert reason is a clear answer, whatever words the contract picked.
    private val UNCLEAR = Regex(
        "^(?!.*revert).*(time(d )?[ -]?out|deadline exceeded|bad gateway|service unavailable|connection reset|\\bEOF\\b)",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private fun <T : Response<*>> T.ok(): T {
        if (hasError()) throw IOException(Rpc.describeError(error))
        return this
    }

    suspend fun plan(
        chain: Chain, from: String, to: String, value: BigInteger,
        data: String = "", recipient: String? = null,
        token: Token? = null, tokenAmount: BigInteger? = null
    ): TxPlan = withContext(Dispatchers.IO) {
        val web3 = Rpc.web3(chain.rpcUrl)
        val nonce = web3.ethGetTransactionCount(from, DefaultBlockParameterName.PENDING)
            .send().ok().transactionCount
        val callTx =
            if (data.isEmpty()) Transaction.createEtherTransaction(
                from,
                null,
                null,
                null,
                to,
                value
            )
            else Transaction.createFunctionCallTransaction(
                from,
                null,
                null,
                null,
                to,
                value,
                data
            )
        val est = web3.ethEstimateGas(callTx).send().ok().amountUsed
        val gasLimit =
            if (est == BigInteger.valueOf(21000)) est
            else est * BigInteger.valueOf(11) / BigInteger.TEN // 10% headroom for contract recipients

        val plan = TxPlan(
            chain,
            from,
            to,
            value,
            nonce,
            gasLimit,
            fee(web3),
            data,
            recipient,
            token,
            tokenAmount
        )
        val balance =
            web3.ethGetBalance(from, DefaultBlockParameterName.LATEST).send().ok().balance
        require(balance >= plan.maxTotalWei) {
            "Insufficient funds. Need up to ${fmt(plan.maxTotalWei, chain, 8)}" +
                    ", have ${formatUnits(balance, chain.decimals, 8)}"
        }
        plan
    }

    /** Returns tx hash. Caller supplies short-lived credentials. */
    suspend fun signAndSend(plan: TxPlan, credentials: Credentials): String =
        broadcast(plan, sign(plan, credentials))

    /** The signed transaction bytes, checked against the plan. Nothing is sent. */
    suspend fun sign(plan: TxPlan, credentials: Credentials): ByteArray =
        withContext(Dispatchers.Default) {
            val c = plan.chain
            check(
                plan.from.equals(
                    credentials.address,
                    ignoreCase = true
                )
            ) { "Key does not match wallet address" }

            val raw = when (val f = plan.fee) {
                is Fee.Eip1559 -> RawTransaction.createTransaction(
                    c.chainId, plan.nonce, plan.gasLimit, plan.to, plan.value, plan.data,
                    f.maxPriorityFeePerGas, f.maxFeePerGas
                )

                is Fee.Legacy -> RawTransaction.createTransaction(
                    plan.nonce, f.gasPrice, plan.gasLimit, plan.to, plan.value, plan.data
                )
            }
            val signed = TransactionEncoder.signMessage(raw, c.chainId, credentials)
            val hex = Numeric.toHexString(signed)

            val decoded = TransactionDecoder.decode(hex) as SignedRawTransaction
            check(
                decoded.from.equals(
                    credentials.address,
                    ignoreCase = true
                )
            ) { "Signature check failed" }
            check(decoded.to.equals(plan.to, ignoreCase = true)) { "Target mismatch" }
            check(decoded.value == plan.value) { "Value mismatch" }
            check(
                Numeric.cleanHexPrefix(decoded.data)
                    .equals(Numeric.cleanHexPrefix(plan.data), ignoreCase = true)
            ) { "Data mismatch" }

            signed
        }

    /**
     * The one way a signed transaction leaves the app: checks the RPC still serves the plan's chain,
     * sends, and records it. A send that fails without an answer may still have reached the node,
     * so it is recorded as pending too: sending again from a fresh plan would pay twice.
     */
    internal suspend fun broadcast(plan: TxPlan, signed: ByteArray): String =
        withContext(Dispatchers.IO) {
            val c = plan.chain
            check(Rpc.chainId(c.rpcUrl) == c.chainId) { "RPC chain ID changed. Aborting." }
            val hash = Numeric.toHexString(Hash.sha3(signed))
            fun unclear(why: String?): Nothing {
                record(plan, hash)
                throw UnclearSendException(hash, why)
            }
            // web3j throws unchecked exceptions for an HTTP error page or a broken answer
            val r = try {
                Rpc.web3(c.rpcUrl).ethSendRawTransaction(Numeric.toHexString(signed)).send()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rejected = (e as? ClientConnectionException)?.let(::rejection)
                if (rejected != null) EthSendTransaction().apply { error = rejected } else unclear(e.message)
            }
            val error = r?.error
            when {
                error == null -> if (r?.transactionHash == null) unclear("empty answer")
                // the node has these exact bytes: sent
                ALREADY_KNOWN.containsMatchIn(error.message.orEmpty()) -> {}
                UNCLEAR.containsMatchIn(error.message.orEmpty()) -> unclear(error.message)
                else -> throw IOException(Rpc.describeError(error))
            }
            record(plan, hash)
            hash
        }

    /** The JSON-RPC error in the body of an HTTP 4xx answer: some providers refuse a transaction that way. */
    private fun rejection(e: ClientConnectionException): Response.Error? =
        if (e.code !in 400..499) null else try {
            val o = JSONObject(e.message.orEmpty().substringAfter("; ")).getJSONObject("error")
            Response.Error(o.optInt("code"), o.getString("message"))
        } catch (_: JSONException) {
            null
        }

    private fun record(plan: TxPlan, hash: String) {
        try {
            onBroadcast?.invoke(plan, hash)
        } catch (_: Exception) { /* history must never break a tx */
        }
    }

    /** true = success, false = reverted, null = not mined in time. Throws when the last try got no answer. */
    suspend fun waitForReceipt(rpcUrl: String, hash: String, timeoutMs: Long = 120_000): Boolean? =
        withContext(Dispatchers.IO) {
            val web3 = Rpc.web3(rpcUrl)
            val end = System.currentTimeMillis() + timeoutMs
            var failure: Exception? = null
            while (System.currentTimeMillis() < end) {
                try {
                    val receipt = web3.ethGetTransactionReceipt(hash).send().ok().transactionReceipt
                    if (receipt.isPresent) return@withContext receipt.get().isStatusOK
                    failure = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e // one bad answer says nothing about the transaction: ask again
                }
                delay(3000.milliseconds)
            }
            failure?.let { throw it }
            null
        }

    /** true = success, false = reverted, null = no receipt yet. */
    suspend fun receiptStatus(rpcUrl: String, hash: String): Boolean? =
        withContext(Dispatchers.IO) {
            val receipt = Rpc.web3(rpcUrl).ethGetTransactionReceipt(hash).send().ok().transactionReceipt
            if (receipt.isPresent) receipt.get().isStatusOK else null
        }

    /**
     * True when the account's confirmed nonce has passed [nonce] and the node does not know [hash].
     * One look is not proof: nodes behind one URL can lag. See [ReplacedCheck].
     */
    suspend fun nonceGone(rpcUrl: String, sender: String, nonce: BigInteger, hash: String): Boolean =
        withContext(Dispatchers.IO) {
            val web3 = Rpc.web3(rpcUrl)
            // the nonce first: a transaction mined between the two calls is then found by its hash
            val next = web3.ethGetTransactionCount(sender, DefaultBlockParameterName.LATEST)
                .send().ok().transactionCount
            next > nonce && !web3.ethGetTransactionByHash(hash).send().ok().transaction.isPresent
        }

    /** The one fee rule: 2 x base fee + tip on EIP-1559 chains, the node's gas price otherwise. */
    private fun fee(web3: Web3j): Fee {
        val block =
            web3.ethGetBlockByNumber(DefaultBlockParameterName.LATEST, false).send().ok().block
        if (block.baseFeePerGasRaw == null) return Fee.Legacy(
            web3.ethGasPrice().send().ok().gasPrice
        )
        val tip = try {
            web3.ethMaxPriorityFeePerGas().send().ok().maxPriorityFeePerGas
        } catch (_: Exception) {
            GWEI
        }
        return Fee.Eip1559(block.baseFeePerGas * BigInteger.valueOf(2) + tip, tip)
    }

    /** Fee per gas the same way plan() picks it. Used to compute "Max" for the native coin. */
    suspend fun maxFeePerGas(chain: Chain): BigInteger = withContext(Dispatchers.IO) {
        when (val f = fee(Rpc.web3(chain.rpcUrl))) {
            is Fee.Eip1559 -> f.maxFeePerGas
            is Fee.Legacy -> f.gasPrice
        }
    }

    /**
     * Native amount to keep back for fees when sending "max". Uses the real gas estimate of a
     * transfer, applies the same x1.1 headroom plan() uses when the estimate is above 21000, then
     * adds 10% for fee movement between now and signing. Some dust may be left over.
     */
    suspend fun feeReserve(chain: Chain, from: String): BigInteger {
        val fee = maxFeePerGas(chain)
        val base = BigInteger.valueOf(21_000)
        val est = withContext(Dispatchers.IO) {
            try {
                val r = Rpc.web3(chain.rpcUrl).ethEstimateGas(
                    Transaction.createEtherTransaction(from, null, null, null, from, BigInteger.ONE)
                ).send()
                if (r.hasError()) base else r.amountUsed.max(base)
            } catch (_: Exception) {
                base
            }
        }
        val gas = if (est == base) est else est * BigInteger.valueOf(11) / BigInteger.TEN
        return gas * fee * BigInteger.valueOf(11) / BigInteger.TEN
    }
}
