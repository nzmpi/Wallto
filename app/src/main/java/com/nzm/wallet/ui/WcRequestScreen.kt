package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.abi.SelectorLookup
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Constants.MAX_UINT
import com.nzm.wallet.utils.Helpers.fmt
import com.nzm.wallet.utils.Helpers.shortAddress
import com.nzm.wallet.utils.Helpers.shortAmount
import com.nzm.wallet.utils.Helpers.stripFormat
import com.nzm.wallet.wc.CallKind
import com.nzm.wallet.wc.PersonalMsg
import com.nzm.wallet.wc.TypedReq
import com.nzm.wallet.wc.WcService
import com.nzm.wallet.wc.WcSigner
import com.nzm.wallet.wc.WcTx
import com.reown.walletkit.client.Wallet
import java.math.BigInteger
import kotlinx.coroutines.CancellationException
import org.web3j.utils.Numeric

/** Returns (line, blocked). Blocked sites cannot be approved. */
internal fun verdict(v: Wallet.Model.VerifyContext): Pair<String, Boolean> = when {
    v.isScam == true -> "WARNING: this site is flagged as a scam." to true
    v.validation == Wallet.Model.Validation.INVALID ->
        "WARNING: the site's domain does not match what it claims. Likely phishing." to true

    v.validation == Wallet.Model.Validation.VALID -> "Verified domain: ${v.origin}" to false
    else -> "Domain could not be verified. Check the name and address yourself." to false
}

internal fun isVerified(v: Wallet.Model.VerifyContext) =
    v.isScam != true && v.validation == Wallet.Model.Validation.VALID

private sealed interface Parsed {
    class Msg(val m: PersonalMsg) : Parsed
    class Typed(val t: TypedReq) : Parsed
    class Tx(val t: WcTx) : Parsed
    class Bad(val why: String) : Parsed
}

/** What a transaction does, in words. Only the common calls are decoded. */
private class Summary(
    val verb: String,
    val amount: String?,
    val fiatToken: Token?,
    val fiatNative: Boolean,
    val fiatRaw: BigInteger?,
    val party: String?,
    val partyLabel: String,
    val danger: Boolean,
    val plain: Boolean,
    val isTransfer: Boolean,
    val exact: String? = null
)

private fun analyze(tx: WcTx, chain: Chain, tokens: List<Token>): Summary {
    if (tx.data.isEmpty()) {
        return Summary(
            "Sending", shortAmount(tx.value, chain.decimals) + " " + chain.symbol,
            null, true, tx.value, tx.to, "To", danger = false, plain = true, isTransfer = true,
            exact = fmt(tx.value, chain, chain.decimals)
        )
    }
    val c = WcSigner.decodeCall(tx.to, tx.data, tokens) ?: return other(tx, chain)
    val raw = c.amount
    val label = WcSigner.amountLabel(raw, c.token)
    val exact = if (raw == MAX_UINT) "Unlimited"
    else c.token?.let { fmt(raw, it, it.decimals) } ?: "$raw raw units"
    return when (c.kind) {
        CallKind.TRANSFER -> Summary(
            "Sending", label, c.token, false, raw, c.party, "To",
            danger = false, plain = false, isTransfer = true, exact = exact
        )

        CallKind.APPROVE -> Summary(
            "Approving", label, null, false, null, c.party, "Spender",
            danger = true, plain = false, isTransfer = false, exact = exact
        )

        CallKind.APPROVE_ALL -> Summary(
            "Approving all tokens", null, null, false, null, c.party, "Operator",
            danger = true, plain = false, isTransfer = false
        )

        CallKind.REVOKE_ALL -> Summary(
            "Revoking approval for all tokens", null, null, false, null, c.party, "Operator",
            danger = false, plain = false, isTransfer = false
        )

        CallKind.TRANSFER_FROM -> Summary(
            "Transfer from ${c.from}", label, c.token, false, raw, c.party, "To",
            danger = false, plain = false, isTransfer = false, exact = exact
        )
    }
}

private fun other(tx: WcTx, chain: Chain) = Summary(
    "Contract call",
    if (tx.value.signum() > 0) shortAmount(tx.value, chain.decimals) + " " + chain.symbol else null,
    null, true, tx.value.takeIf { it.signum() > 0 }, tx.to, "Contract",
    danger = false,
    plain = false,
    isTransfer = false,
    exact = if (tx.value.signum() > 0) fmt(
        tx.value,
        chain,
        chain.decimals
    ) else null
)

/** Full-screen page for a request from a connected site. Signs with the wallet the site connected with. */
@Composable
fun WcRequestScreen(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    address: String,
    item: WcService.Request
) {
    val req = item.request
    val cid = req.chainId?.removePrefix("eip155:")?.toLongOrNull()
    val chain = vm.chains.firstOrNull { it.chainId == cid }
    // the request's own network, not the selected one. The page waits: it must not call a saved token unknown
    val tokens = (rememberAllTokens(vm) ?: return).filter { it.chainId == cid }
    val (warn, blocked) = verdict(item.verify)
    val verified = isVerified(item.verify)
    val site = req.peerMetaData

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

    val parsed = remember(item, signerRow?.id, signerNow) {
        if (chain == null) Parsed.Bad("Chain ${req.chainId} is not saved in this wallet. Add it first.")
        else if (signerNow == null)
            Parsed.Bad("Could not read which wallet this site connected with. Disconnect the site, then connect again.")
        else if (signerRow == null)
            Parsed.Bad("The wallet ${shortAddress(signerNow)} this site connected with is not on this phone. Disconnect the site, then connect again.")
        else try {
            when (req.request.method) {
                WcService.PERSONAL_SIGN -> Parsed.Msg(
                    WcSigner.parsePersonal(
                        req.request.params,
                        signerNow
                    )
                )

                WcService.TYPED_V4 -> {
                    val t = WcSigner.parseTyped(req.request.params, signerNow)
                    if (t.domainChainId != null && t.domainChainId != chain.chainId)
                        Parsed.Bad("Signed data is for chain ${t.domainChainId}, request is for ${chain.chainId}.")
                    else Parsed.Typed(t)
                }

                WcService.SEND_TX -> Parsed.Tx(WcSigner.parseTx(req.request.params, signerNow))
                else -> Parsed.Bad("Unsupported method")
            }
        } catch (e: Exception) {
            Parsed.Bad(e.message ?: "Could not read request")
        }
    }

    val editor = rememberPlanEditor()
    val runner = rememberBusyRunner()
    val busy = runner.busy
    val error = runner.error

    if (parsed is Parsed.Tx && chain != null && signerNow != null) {
        LaunchedEffect(item) {
            try {
                val p =
                    SendTx.plan(chain, signerNow, parsed.t.to, parsed.t.value, data = parsed.t.data)
                editor.load(p)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runner.error = e.message ?: "Could not prepare transaction"
            }
        }
    }

    val summary =
        if (parsed is Parsed.Tx && chain != null) analyze(parsed.t, chain, tokens) else null

    var guess by remember(item) { mutableStateOf<SelectorLookup.Guess?>(null) }
    if (parsed is Parsed.Tx && summary?.verb == "Contract call" && parsed.t.data.isNotEmpty()) {
        LaunchedEffect(item) {
            guess = try {
                SelectorLookup.guess(parsed.t.data)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    val title = when (parsed) {
        is Parsed.Msg -> "Sign message"
        is Parsed.Typed -> "Sign typed data"
        is Parsed.Tx -> if (summary?.isTransfer == true) "Send transaction" else "Contract call"
        is Parsed.Bad -> "Request"
    }
    val canApprove = !blocked && !busy && when (parsed) {
        is Parsed.Tx -> editor.plan != null
        is Parsed.Bad -> false
        else -> true
    }

    fun reject() {
        if (!busy) WcService.respondError(item)
    }

    fun approve() {
        if (!canApprove) return
        runner.launch {
            when (parsed) {
                is Parsed.Msg -> {
                    val signature = session.sign { WcSigner.signPersonal(it, parsed.m.bytes) }
                    WcService.answer(item) { signature }
                }

                is Parsed.Typed -> {
                    val signature = session.sign { WcSigner.signTyped(it, parsed.t) }
                    WcService.answer(item) { signature }
                }

                is Parsed.Tx -> {
                    val pl = editor.plan ?: return@launch
                    val desc = WcSigner.describe(parsed.t, tokens).first
                    val signed = session.sign { SendTx.sign(pl, it) }
                    WcService.answer(item) {
                        vm.annotateNext(site?.name ?: site?.url, desc.lineSequence().first())
                        try {
                            WcService.broadcast(pl, signed)
                        } finally {
                            vm.annotateNext(null, null) // a failed send must not label the next tx
                        }
                    }
                }

                is Parsed.Bad -> return@launch
            }
            if (parsed is Parsed.Tx && isActive) vm.refresh()
        }
    }

    TxPage(
        onDismiss = { reject() },
        bottom = {
            if (parsed is Parsed.Bad) OutlineButton("Close", { reject() }, Modifier.weight(1f))
            else {
                OutlineButton("Reject", { reject() }, Modifier.weight(1f))
                PrimaryButton(
                    if (busy) "Working…" else if (parsed is Parsed.Tx) "Sign & send" else "Sign",
                    { approve() }, Modifier.weight(1.6f),
                    icon = if (parsed is Parsed.Tx) Ic.Send else Ic.Check,
                    enabled = canApprove,
                    color = if (verified) Dim.Accent else Dim.Danger
                )
            }
        }
    ) {
        ReviewHeader(title) { reject() }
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
            is Parsed.Bad -> WarnCard(parsed.why)
            is Parsed.Msg -> MessageBody(parsed.m)
            is Parsed.Typed -> if (chain != null) TypedBody(vm, chain, parsed.t, tokens)
            is Parsed.Tx -> if (chain != null && summary != null && signerNow != null) {
                val raw = summary.fiatRaw
                val fiat = when {
                    raw == null || chain.chainId != vm.selected?.chainId -> null
                    summary.fiatNative -> vm.fiat(null, raw)
                    summary.fiatToken != null -> vm.fiat(summary.fiatToken, raw)
                    else -> null
                }
                Ticket(
                    top = {
                        Hero(
                            if (summary.amount == null) "Request" else summary.verb,
                            summary.amount ?: summary.verb, fiat, summary.danger
                        )
                        if (summary.party != null) Parties(
                            rememberParty(vm, signerNow), rememberParty(vm, summary.party), summary.partyLabel
                        )
                        // value sent along with a contract call
                        if (!summary.plain && parsed.t.value.signum() > 0 && !(summary.fiatNative && summary.amount != null))
                            Kv("Also sends", shortAmount(parsed.t.value, chain.decimals) + " " + chain.symbol, 0.dp)
                        if (!summary.plain && !summary.isTransfer) {
                            val (desc, danger) = WcSigner.describe(parsed.t, tokens)
                            if ("Not decoded" !in desc) Notice(desc, if (danger) Tint.Red else Tint.Blue)
                            else if (guess == null) Notice(WcSigner.UNKNOWN_CALL, Tint.Red)
                        }
                        guess?.let { GuessBox(it) }
                    }
                ) {
                    NetworkRow(chain)
                    FeeRow(vm, chain, editor, busy, waiting = if (error == null) "Preparing…" else "Unavailable")
                    editor.plan?.let { SimulationRow(vm, chain, it) }
                    TxAdvanced {
                        if (editor.plan != null) {
                            TxPlanRows(editor, busy)
                            summary.exact?.let { Exact("Exact amount", it) }
                        }
                        Exact("To", parsed.t.to)
                        if (parsed.t.data.isEmpty()) Exact("Data", "No data", mono = false)
                        else Exact("Data", parsed.t.data)
                    }
                }
            }
        }
        error?.let { WarnCard(it) }
    }

    PlanEditorDialogs(editor)
}

@Composable
private fun MessageBody(m: PersonalMsg) {
    if (!m.isText) WarnCard("Binary data, not readable text.")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Dim.Card)
            .padding(16.dp)
    ) {
        Text("Message", fontSize = 15.sp, color = Dim.Label)
        Box(
            Modifier
                .padding(vertical = 10.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Dim.Nav)
                .padding(14.dp)
        ) { Text(m.text, fontSize = 13.sp, lineHeight = 20.sp, fontFamily = FontFamily.Monospace) }
        if (m.isText) Text("Proves you own this address. It does not move funds.", fontSize = 13.sp, color = Dim.Mid)
        else Text("This can approve something you cannot see here.", fontSize = 13.sp, color = Dim.Danger)
    }
    TxAdvanced("Raw message (hex)") { Exact("Hex", Numeric.toHexString(m.bytes)) }
}

@Composable
private fun TypedBody(vm: WalletViewModel, chain: Chain, t: TypedReq, tokens: List<Token>) {
    val permit = remember(t) { WcSigner.permitOf(t) }
    if (permit != null) {
        val token = tokens.firstOrNull { it.address.equals(permit.token, true) }
        val spender = rememberParty(vm, permit.spender)
        WarnCard(
            "This signature can let ${spender.main} spend your ${token?.symbol ?: "tokens"} without a transaction. " +
                    "Only sign it on a site you trust."
        )
        Ticket(top = { Hero("Permit", WcSigner.amountLabel(permit.amount, token), "for ${spender.main}", danger = true) }) {
            Kv("Token", token?.name ?: "Not in your list")
            Exact("Token contract", permit.token)
            Exact("Spender", permit.spender)
            Kv("Expires", expiryText(permit.expires))
            SignedFor(chain, t)
        }
    } else {
        if (t.looksLikePermit) WarnCard(
            "This signature can let someone spend your tokens without a transaction. Only sign it on a site you trust."
        )
        Ticket(top = { Hero("Type", t.primaryType, t.domainName) }) {
            SignedFor(chain, t)
            t.verifyingContract?.let { Exact("Verifying contract", it) }
            Exact("Message", t.pretty)
        }
    }
    TxAdvanced("Raw typed data") { Exact("JSON", t.json.stripFormat()) }
}

/** The page refuses data for another chain than the request's, so a signed chain is [chain]. */
@Composable
private fun SignedFor(chain: Chain, t: TypedReq) =
    if (t.chainSigned) NetworkRow(chain, label = "Signed for")
    else Kv("Signed for", "Not tied to a network", color = Dim.Danger)

private fun expiryText(seconds: BigInteger): String =
    // past year 9999 is how sites write "never"
    if (seconds > BigInteger.valueOf(253_402_300_799L)) "Never"
    else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        .format(java.util.Date(seconds.toLong() * 1000))
