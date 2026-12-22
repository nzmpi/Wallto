package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.abi.AbiCodec
import com.nzm.wallet.chain.Batch
import com.nzm.wallet.chain.BatchItem
import com.nzm.wallet.chain.BatchStatus
import com.nzm.wallet.chain.Erc20
import com.nzm.wallet.chain.Rpc
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.storage.AssetIcon
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Constants.MAX_UINT
import com.nzm.wallet.utils.Constants.SHAPE
import com.nzm.wallet.utils.Constants.ZERO
import com.nzm.wallet.utils.Helpers.fmt
import com.nzm.wallet.utils.Helpers.isValidAddress
import com.nzm.wallet.utils.Helpers.parseAmount
import com.nzm.wallet.utils.Helpers.parseCallValue
import com.nzm.wallet.utils.Helpers.shortAddress
import com.nzm.wallet.utils.Helpers.shortAmount
import java.math.BigInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.web3j.crypto.Keys
import org.web3j.utils.Numeric

/** What the plan on the review page was built from: the list and the switch can change while it is built. */
private class Reviewed(val items: List<BatchItem>, val allOrNothing: Boolean)

private val NO_DATA = ByteArray(0)

@Composable
fun BatchDialog(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    chain: Chain,
    from: String,
    sharedItems: SnapshotStateList<BatchItem>? = null,
    onClose: (sent: Boolean) -> Unit
) {
    val items = sharedItems ?: remember { mutableStateListOf() }
    var adding by remember { mutableStateOf(false) }
    var allOrNothing by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<BatchStatus?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }
    val editor = rememberPlanEditor()
    var reviewed by remember { mutableStateOf<Reviewed?>(null) }
    var hash by remember { mutableStateOf<String?>(null) }
    val result = rememberTxResult(chain, hash)

    val runner = rememberBusyRunner()
    val busy = runner.busy
    val error = runner.error

    LaunchedEffect(chain.chainId, from) {
        status = null
        statusError = null
        try {
            status = Batch.status(chain, from)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            statusError = e.message ?: "Could not check the account"
        }
    }

    val p = editor.plan
    val h = hash
    val canBatch = status?.supportsBatch == true

    fun buildPlan() = runner.launch {
        val r = Reviewed(items.toList(), allOrNothing)
        val data = Batch.encode(r.items, r.allOrNothing)
        val built = SendTx.plan(chain, from, from, BigInteger.ZERO, data)
        reviewed = r
        editor.load(built)
    }

    fun goBack() {
        when {
            busy -> {}
            h != null -> onClose(true)
            p != null -> editor.clear()
            else -> onClose(false)
        }
    }

    // review and sent pages: only what is in the plan
    val r = reviewed.takeIf { p != null }
    val shown = r?.items ?: items
    val lines = shown.map { batchLineText(vm, it) }
    var askClose by remember { mutableStateOf(false) }
    val count = "${shown.size} call${if (shown.size == 1) "" else "s"}"
    TxPage(
        onDismiss = { if (!busy && h == null) goBack() },
        error = error,
        bottom = {
            when {
                h != null -> TxSentButtons(activity, chain, h) { onClose(true) }
                p != null -> {
                    OutlineButton("Back", { goBack() }, Modifier.weight(1f))
                    PrimaryButton(
                        if (busy) "Working…" else "Sign & send",
                        icon = Ic.Send,
                        onClick = {
                            runner.launch {
                                vm.annotateNext(null, batchNote(lines))
                                hash = try {
                                    vault.withCredentials(activity) { creds -> SendTx.signAndSend(p, creds) }
                                } finally {
                                    vm.annotateNext(null, null) // a canceled prompt must not label the next tx
                                }
                            }
                        },
                        enabled = !busy, modifier = Modifier.weight(2f)
                    )
                }

                else -> PrimaryButton(
                    if (busy) "Working…" else if (items.isEmpty()) "Review" else "Review $count",
                    onClick = { buildPlan() },
                    enabled = !busy && canBatch && items.isNotEmpty()
                )
            }
        }
    ) {
        when {
            // ---------- status ----------
            h != null -> {
                SentTicket(chain, result, h, count, "in one transaction")
            }

            // ---------- review ----------
            p != null -> {
                ReviewHeader("Review") { if (!busy) askClose = true }
                Ticket(
                    top = {
                        Hero("Sending", count, "in one transaction")
                        CallList(shown, lines, chain)
                        Kv("If a call fails", if (r?.allOrNothing == true) "Cancel all" else "Keep going", 0.dp)
                        Notice("Only sign batches you understand.")
                    }
                ) {
                    NetworkRow(chain)
                    FeeRow(vm, chain, editor, busy)
                    SimulationRow(vm, chain, p)
                    TxAdvanced {
                        TxPlanRows(editor, busy)
                        Exact("Account", p.from)
                        status?.delegate?.let { Exact("Delegated to", it) }
                        Exact("Calldata", p.data)
                    }
                }
            }

            // ---------- build ----------
            else -> {
                FlowHeader("Batch", chain) { goBack() }
                val me = rememberParty(vm, from)
                val s = status
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(Dim.Card)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AddressIcon(me.address, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(me.main, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            when {
                                statusError != null -> "Could not check the account"
                                s == null -> "Checking account…"
                                s.delegate == null -> "Not delegated"
                                else -> "Delegated to ${shortAddress(s.delegate)}"
                            },
                            fontSize = 13.sp, color = Dim.Mid, maxLines = 1
                        )
                    }
                    if (s?.supportsBatch == true) Pill("Batches OK", Tint.Green)
                }
                statusError?.let { WarnCard(it) }
                if (s != null && s.delegate == null) WarnCard(
                    "This account is not delegated on ${chain.name}, so it cannot batch calls here. Set it in Settings → Smart account."
                ) else if (s != null && !s.supportsBatch) WarnCard("This delegate does not support batches (ERC-7821).")

                Text(
                    "Calls", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp)
                )
                if (items.isEmpty()) Text(
                    "No calls yet.", fontSize = 14.sp, color = Dim.Mid, modifier = Modifier.padding(start = 6.dp)
                )
                items.forEachIndexed { i, it ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Dim.Card)
                            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CallNumber(i + 1, it.line, 30.dp)
                        Column(Modifier.weight(1f)) {
                            Text(lines[i], fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                            it.warnings.forEach { w ->
                                Text(w, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Dim.Danger)
                            }
                        }
                        IconButton(onClick = { items.removeAt(i) }) {
                            Icon(Ic.Trash, "Remove call ${i + 1}", Modifier.size(20.dp), tint = Dim.Mid)
                        }
                    }
                }
                OutlineButton("Add call", { adding = true }, icon = Ic.Plus, iconTint = Dim.Accent)

                Text(
                    "If a call fails", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp)
                )
                Segmented(
                    listOf("Cancel all", "Keep going"), if (allOrNothing) 0 else 1,
                    if (allOrNothing) Dim.Accent else Tint.Amber.fg
                ) { allOrNothing = it == 0 }
            }
        }
    }

    if (adding) {
        AddCallDialog(
            vm,
            chain,
            onAdd = { items.add(it); adding = false },
            onDismiss = { adding = false })
    }
    PlanEditorDialogs(editor)
    if (askClose) DiscardDialog({ askClose = false }) { onClose(false) }
}

/** Numbered calls of a batch, with what each one touches and any warning. */
@Composable
internal fun CallList(items: List<BatchItem>, lines: List<String>, chain: Chain) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEachIndexed { i, b ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CallNumber(i + 1, b.line)
                Column(Modifier.weight(1f)) {
                    Text(lines[i], fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    if (b.recipient != null) Text(
                        "Token contract ${shortAddress(b.to)}", fontSize = 13.sp, color = Dim.Mid
                    )
                    if (b.value.signum() > 0 && b.data.isNotEmpty()) Text(
                        "with ${fmt(b.value, chain)}", fontSize = 13.sp, color = Dim.Mid
                    )
                    b.warnings.forEach { w ->
                        Text(w, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Dim.Danger)
                    }
                }
            }
        }
    }
}

private enum class Kind(val label: String) {
    Send("Send"), Token("Token"), Approve("Approve"), Call(
        "Contract"
    )
}

@Composable
private fun AddCallDialog(
    vm: WalletViewModel,
    chain: Chain,
    onAdd: (BatchItem) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(Kind.Send) }
    var tokenAddr by remember { mutableStateOf(vm.tokens.firstOrNull()?.address) }
    var to by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var unlimited by remember { mutableStateOf(false) }
    var sig by remember { mutableStateOf("") }
    var args by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val token = vm.tokens.firstOrNull { it.address == tokenAddr }
    val picked = rememberSelector(sig)
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    fun addr(text: String, what: String): String {
        val t = text.trim()
        require(isValidAddress(t)) { "Invalid $what address or checksum" }
        return Keys.toChecksumAddress(t)
    }

    fun build(): BatchItem =
        when (kind) {
            Kind.Send -> {
                val dest = addr(to, "recipient")
                require(!dest.equals(ZERO, true)) { "Recipient is the zero address" }
                val units = parseAmount(amount, chain.decimals)
                require(units.signum() > 0) { "Enter an amount" }
                BatchItem(
                    "Send ${shortAmount(units, chain.decimals)} ${chain.symbol}",
                    dest,
                    units,
                    NO_DATA
                )
            }

            Kind.Token -> {
                val t = token ?: throw IllegalArgumentException("Add a token on this chain first")
                val dest = addr(to, "recipient")
                require(!dest.equals(ZERO, true)) { "Recipient is the zero address" }
                val units = parseAmount(amount, t.decimals)
                require(units.signum() > 0) { "Enter an amount" }
                require(
                    !dest.equals(
                        t.address,
                        true
                    )
                ) { "Recipient is the token contract. Tokens would be lost." }
                BatchItem(
                    "Send ${shortAmount(units, t.decimals)} ${t.symbol}",
                    t.address,
                    BigInteger.ZERO,
                    Numeric.hexStringToByteArray(Erc20.encodeTransfer(dest, units)),
                    recipient = dest,
                    token = t,
                    spend = units
                )
            }

            Kind.Approve -> {
                val t = token ?: throw IllegalArgumentException("Add a token on this chain first")
                val spender = addr(to, "spender")
                val units = if (unlimited) MAX_UINT else parseAmount(amount, t.decimals)
                BatchItem(
                    "Approve ${
                        if (unlimited) "UNLIMITED" else shortAmount(
                            units,
                            t.decimals
                        )
                    } ${t.symbol}",
                    t.address, BigInteger.ZERO, Batch.encodeApprove(spender, units),
                    if (unlimited) listOf("Unlimited approval lets ${shortAddress(spender)} spend all your ${t.symbol}.") else emptyList(),
                    recipient = spender, link = "for"
                )
            }

            Kind.Call -> {
                val dest = addr(to, "contract")
                val s = AbiCodec.parseSignature(picked.signature(sig))
                val values = AbiCodec.parseArgs(s, args.replace("\r", "").split("\n"))
                val v = parseCallValue(value, chain.decimals)
                BatchItem(
                    "Call " + s.signature.substringBefore('('),
                    dest,
                    v,
                    AbiCodec.encodeCall(s, values),
                    AbiCodec.riskNotes(s, values).toList(),
                    link = "on"
                )
            }
        }

    val item = runCatching { build() }
    // say what is wrong only when there is something to check
    val filled = to.isNotBlank() && when (kind) {
        Kind.Call -> picked.signature(sig).isNotBlank()
        Kind.Approve -> unlimited || amount.isNotBlank()
        else -> amount.isNotBlank()
    }
    val hint = if (filled) item.exceptionOrNull()?.message else null

    fun add() {
        busy = true
        error = null
        scope.launch {
            try {
                val b = item.getOrThrow()
                if (kind == Kind.Call) require(Rpc.isContract(chain.rpcUrl, b.to)) { "No contract at this address on this chain" }
                onAdd(b)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Invalid call"
            } finally {
                busy = false
            }
        }
    }

    SheetDialog(
        "Add call", onDismiss,
        buttons = { SheetButtons(onDismiss, ::add, if (busy) "Checking…" else "Add", !busy && item.isSuccess) }
    ) {
        Segmented(Kind.entries.map { it.label }, kind.ordinal) { kind = Kind.entries[it]; error = null }
        if (kind == Kind.Token || kind == Kind.Approve) {
            if (vm.tokens.isEmpty()) Text(
                "No tokens on ${chain.name}. Add one in Settings.", fontSize = 13.sp, color = Dim.Danger
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                vm.tokens.forEach { t ->
                    Row(
                        Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(21.dp))
                            .background(if (tokenAddr == t.address) Dim.RaisedSelected else Dim.Card)
                            .selectable(tokenAddr == t.address, role = Role.RadioButton) { tokenAddr = t.address }
                            .padding(start = 7.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssetIcon(chain, t, 28.dp, t.symbol.take(1).uppercase())
                        Text(t.symbol, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        @Composable
        fun field(value: String, label: String, lines: Int = 1, number: Boolean = false, set: (String) -> Unit) =
            OutlinedTextField(
                value, { set(it); error = null }, label = { Text(label) }, singleLine = lines == 1, minLines = lines,
                keyboardOptions = if (number) numeric else KeyboardOptions.Default,
                shape = SHAPE, modifier = Modifier.fillMaxWidth()
            )
        field(
            to, when (kind) {
                Kind.Approve -> "Spender address"; Kind.Call -> "Contract address"; else -> "Recipient address"
            }
        ) { to = it.trim() }
        if (kind == Kind.Send || kind == Kind.Token || (kind == Kind.Approve && !unlimited)) field(
            amount, "Amount (${if (kind == Kind.Send) chain.symbol else token?.symbol ?: "token"})", number = true
        ) { amount = it }
        if (kind == Kind.Approve) SwitchRow("Unlimited", unlimited) { unlimited = it }
        if (kind == Kind.Call) {
            field(sig, "Function or selector") { sig = it }
            SelectorNote(sig, picked)
            field(args, "Arguments, one per line", lines = 2) { args = it }
            field(value, "Value (${chain.symbol}, optional)", number = true) { value = it }
        }
        (error ?: hint)?.let { Text(it, fontSize = 14.sp, color = Dim.Danger) }
    }
}
