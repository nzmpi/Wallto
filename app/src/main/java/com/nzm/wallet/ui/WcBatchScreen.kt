package com.nzm.wallet.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.abi.SelectorLookup
import com.nzm.wallet.chain.Batch
import com.nzm.wallet.chain.BatchItem
import com.nzm.wallet.chain.BatchStatus
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Helpers.shortAddress
import com.nzm.wallet.wc.WcService
import com.nzm.wallet.wc.WcSigner
import java.math.BigInteger
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import org.web3j.utils.Numeric

private sealed interface Req {
    class Ok(val version: String, val id: String, val chain: Chain, val items: List<BatchItem>) :
        Req

    class Bad(val why: String, val code: Int = 5700) : Req
}

@Composable
fun WcBatchScreen(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    address: String,
    item: WcService.Request
) {
    val tokens = rememberAllTokens(vm) ?: return
    val req = item.request
    val site = req.peerMetaData
    val (warn, blocked) = verdict(item.verify)
    val verified = isVerified(item.verify)

    val session = rememberSessionSigner(
        vault = vault,
        activity = activity,
        vm = vm,
        address = address,
        topic = req.topic,
        key = item
    )
    val signerNow = session.address
    val signerRow = session.row
    val isActive = session.isActive

    val parsed = remember(item, signerRow?.id, signerNow, tokens) {
        when {
            signerNow == null -> Req.Bad(
                "Could not read which wallet this site connected with. Disconnect the site, then connect again.",
                4100
            )

            signerRow == null -> Req.Bad(
                "The wallet ${shortAddress(signerNow)} this site connected with is not on this phone.",
                4100
            )

            else -> try {
                val r = WcSigner.parseCalls(
                    req.request.params, signerNow, vm.chains,
                    tokensFor = { id -> tokens.filter { it.chainId == id } },
                    idTaken = { WcService.hasCall(req.topic, it) }
                )
                Req.Ok(r.version, r.id, r.chain, r.items)
            } catch (e: WcSigner.Refused) {
                Req.Bad(e.message ?: "Refused", e.code)
            } catch (e: Exception) {
                Req.Bad("Could not read the request: ${e.message}", -32602)
            }
        }
    }

    var status by remember { mutableStateOf<BatchStatus?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }
    val editor = rememberPlanEditor()
    val runner = rememberBusyRunner()
    val busy = runner.busy
    val error = runner.error

    if (parsed is Req.Ok && signerNow != null) {
        LaunchedEffect(item) {
            try {
                val s = Batch.status(parsed.chain, signerNow)
                status = s
                if (s.supportsBatch) {
                    val built = SendTx.plan(
                        parsed.chain,
                        signerNow,
                        signerNow,
                        BigInteger.ZERO,
                        Batch.encode(parsed.items, true)
                    )
                    editor.load(built)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusError = e.message ?: "Could not prepare the batch"
            }
        }
    }

    var guesses by remember(item) { mutableStateOf<Map<Int, SelectorLookup.Guess>>(emptyMap()) }
    if (parsed is Req.Ok) {
        LaunchedEffect(item) {
            val found = HashMap<Int, SelectorLookup.Guess>()
            parsed.items.forEachIndexed { i, b ->
                if (b.data.isNotEmpty() && b.line.startsWith("Call 0x")) {
                    try {
                        SelectorLookup.guess(Numeric.toHexString(b.data))?.let { found[i] = it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }
            guesses = found
        }
    }

    fun reject() {
        if (busy) return
        val b = parsed as? Req.Bad
        if (b != null) WcService.respondError(item, b.code, b.why)
        else if (status != null && status?.supportsBatch == false)
            WcService.respondError(
                item,
                5760,
                "This account cannot run atomic batches on this chain"
            )
        else WcService.respondError(item, 4001, "User rejected")
    }

    val canSend = !blocked && !busy && editor.plan != null && parsed is Req.Ok
    val lines = (parsed as? Req.Ok)?.items.orEmpty().map { batchLineText(vm, it) }

    fun approve() {
        if (!canSend) return
        val pl = editor.plan ?: return
        runner.launch {
            val signed = session.sign { c -> SendTx.sign(pl, c) }
            WcService.answer(item) {
                vm.annotateNext(site?.name ?: site?.url, batchNote(lines))
                val hash = try {
                    WcService.broadcast(pl, signed)
                } finally {
                    vm.annotateNext(null, null) // a failed send must not label the next tx
                }
                val bundleId = parsed.id.ifBlank {
                    "0x" + ByteArray(32).also { SecureRandom().nextBytes(it) }
                        .joinToString("") { "%02x".format(it) }
                }
                WcService.saveCall(req.topic, bundleId, parsed.chain.chainId, hash)
                // EIP-5792 version 1 answers with the id alone, version 2 with an object
                if (parsed.version.startsWith("1")) bundleId
                else JSONObject().put("id", bundleId).toString()
            }
            if (isActive) vm.refresh()
        }
    }

    TxPage(
        onDismiss = { reject() },
        bottom = {
            OutlineButton(
                if (parsed is Req.Bad) "Close" else "Reject",
                { reject() },
                Modifier.weight(1f)
            )
            if (parsed is Req.Ok) PrimaryButton(
                if (busy) "Working…" else "Sign & send", { approve() }, Modifier.weight(1.6f),
                icon = Ic.Send, enabled = canSend, color = if (verified) Dim.Accent else Dim.Danger
            )
        }
    ) {
        ReviewHeader("Send batch") { reject() }
        WcSiteHeader(
            name = site?.name,
            url = site?.url,
            verified = verified,
            warn = warn,
            blocked = blocked,
            otherWallet = session.otherWallet,
            onDisconnect = { if (!busy) WcService.disconnect(req.topic) }
        )

        when (parsed) {
            is Req.Bad -> WarnCard(parsed.why)
            is Req.Ok -> {
                val c = parsed.chain
                statusError?.let { WarnCard(it) }
                val s = status
                if (s != null && !s.supportsBatch) WarnCard(
                    "This account cannot run batches on ${c.name}. Delegate it to a batch contract first (Settings → Smart account)."
                )
                Ticket(
                    top = {
                        Hero("Send batch", "${parsed.items.size} call${if (parsed.items.size == 1) "" else "s"}", "in one transaction")
                        // a decoded name replaces the "unknown call" text and its warning
                        CallList(
                            parsed.items.mapIndexed { i, b ->
                                if (guesses[i] == null) b else BatchItem(
                                    b.line, b.to, b.value, b.data, b.warnings - WcSigner.UNKNOWN_CALL,
                                    b.recipient, b.name, b.token, b.spend, b.link
                                )
                            },
                            lines.mapIndexed { i, l ->
                                guesses[i]?.let { g ->
                                    "Call ${g.signature.substringBefore('(')} on ${rememberParty(vm, parsed.items[i].to).main}"
                                } ?: l
                            }, c
                        )
                        parsed.items.indices.forEach { i -> guesses[i]?.let { GuessBox(it) } }
                        Text(
                            "If one call fails, none are applied.", fontSize = 13.sp, color = Dim.Mid,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                    }
                ) {
                    if (signerNow != null) rememberParty(vm, signerNow).let { Kv("Account", it.main) }
                    NetworkRow(c)
                    FeeRow(
                        vm, c, editor, busy,
                        waiting = if (statusError == null && status?.supportsBatch != false) "Preparing…" else "Unavailable"
                    )
                    val p = editor.plan
                    if (p != null) {
                        SimulationRow(vm, c, p)
                        TxAdvanced {
                            TxPlanRows(editor, busy)
                            status?.delegate?.let { Exact("Delegated to", it) }
                            Exact("Calldata", p.data)
                        }
                    }
                }
            }
        }
        error?.let { WarnCard(it) }
    }

    PlanEditorDialogs(editor)
}
