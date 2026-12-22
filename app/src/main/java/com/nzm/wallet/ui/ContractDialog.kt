package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.abi.AbiCodec
import com.nzm.wallet.abi.AbiFn
import com.nzm.wallet.abi.FunctionSig
import com.nzm.wallet.abi.SelectorLookup
import com.nzm.wallet.abi.Sourcify
import com.nzm.wallet.abi.abiFunctions
import com.nzm.wallet.chain.Rpc.ethCall
import com.nzm.wallet.chain.Rpc.isContract
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.storage.SavedContract
import com.nzm.wallet.storage.SavedContracts
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Constants.SHAPE
import com.nzm.wallet.utils.Helpers.fmt
import com.nzm.wallet.utils.Helpers.isValidAddress
import com.nzm.wallet.utils.Helpers.parseCallValue
import com.nzm.wallet.utils.Helpers.shortAddress
import java.math.BigInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.web3j.crypto.Keys
import org.web3j.utils.Numeric

private class Prepared(
    val to: String,
    val sig: FunctionSig,
    val values: List<Any>,
    val data: ByteArray,
    val inputNames: List<String>? = null
)

private suspend fun prepare(
    chain: Chain,
    addr: String,
    sig: FunctionSig,
    values: List<Any>
): Prepared {
    require(isValidAddress(addr.trim())) { "Invalid contract address or checksum" }
    val to = Keys.toChecksumAddress(addr.trim())
    require(isContract(chain.rpcUrl, to)) { "No contract at this address on this chain" }
    return Prepared(to, sig, values, AbiCodec.encodeCall(sig, values))
}

/** Result of looking up a bare selector; null while it loads or when the text is not a selector. */
internal class PickedSelector(val typed: Boolean, val found: Result<String?>?) {
    /** The function signature to use for [text]: the one found for a selector, else the text itself. */
    fun signature(text: String) = if (typed) found?.getOrNull() ?: "" else text
}

/** Looks up a selector like 0xa9059cbb; anything else is taken as a signature. */
@Composable
internal fun rememberSelector(text: String): PickedSelector {
    val typed = AbiCodec.SELECTOR.matches(text.trim())
    val found by produceState<Result<String?>?>(null, text) {
        value = null
        if (!typed) return@produceState
        delay(400.milliseconds)
        value = try {
            Result.success(SelectorLookup.guess(text.trim())?.signature)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    return PickedSelector(typed, found)
}

@Composable
internal fun SelectorNote(text: String, p: PickedSelector) {
    if (!p.typed) return
    val f = p.found
    val sig = f?.getOrNull()
    val byTypes = "Add its argument types: ${text.trim()}(address,uint256)"
    Text(
        when {
            f == null -> "Looking up ${text.trim()}…"
            f.isFailure -> "Lookup failed: ${f.exceptionOrNull()?.message}. $byTypes"
            sig == null -> "Unknown selector. $byTypes"
            else -> "Found $sig"
        },
        fontSize = 13.sp,
        color = if (sig != null) Tint.Green.fg else if (f == null) Dim.Mid else Dim.Danger,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
fun ContractDialog(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    chain: Chain,
    from: String,
    saved: SavedContract? = null,
    onClose: (sent: Boolean) -> Unit
) {
    var write by remember { mutableStateOf(false) }
    var contract by remember { mutableStateOf(saved?.address ?: "") }
    var abi by remember { mutableStateOf(saved?.abi) }
    var abiNote by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(saved?.abi == null) }
    var fn by remember { mutableStateOf<AbiFn?>(null) }
    val argVals = remember { mutableStateListOf<String>() }
    var filter by remember { mutableStateOf("") }
    var sigText by remember { mutableStateOf("") }
    var argsText by remember { mutableStateOf("") }
    var valueText by remember { mutableStateOf("") }
    var prepared by remember { mutableStateOf<Prepared?>(null) }
    val editor = rememberPlanEditor()
    var readResult by remember { mutableStateOf<List<String>?>(null) }
    var hash by remember { mutableStateOf<String?>(null) }
    val status = rememberTxResult(chain, hash)
    val runner = rememberBusyRunner()
    val busy = runner.busy
    val error = runner.error
    var saveDialog by remember { mutableStateOf(false) }
    var askClose by remember { mutableStateOf(false) }
    var listOpen by remember { mutableStateOf(true) }
    var picks by remember { mutableIntStateOf(0) }
    val argsView = remember { BringIntoViewRequester() }
    val resultView = remember { BringIntoViewRequester() }

    val fns = remember(abi) { abi?.let { abiFunctions(it) } }
    val useAbi = !manual && fns != null
    val picked = rememberSelector(sigText)
    val effSig = if (useAbi) fn?.sigText ?: "" else picked.signature(sigText)
    val parsed = remember(effSig) {
        if (effSig.isBlank()) null else runCatching {
            AbiCodec.parseSignature(effSig)
        }
    }
    val validAddr = isValidAddress(contract.trim())
    val savedNow = if (validAddr) SavedContracts.find(chain.chainId, contract) else null
    val sig = parsed?.getOrNull()
    val values = sig?.let { s ->
        runCatching { AbiCodec.parseArgs(s, if (useAbi) argVals else argsText.replace("\r", "").split("\n")) }
    }
    val badValue = if (!write) null
    else runCatching { parseCallValue(valueText, chain.decimals) }.exceptionOrNull()?.message
    val canGo = !busy && validAddr && values?.isSuccess == true && badValue == null

    val p = editor.plan
    val h = hash
    val prep = prepared

    fun goBack() {
        when {
            busy -> {}
            h != null -> onClose(true)
            p != null -> {
                editor.clear(); prepared = null
            }

            else -> onClose(false)
        }
    }

    // after a frame, when the new card has its place on the page
    LaunchedEffect(picks) {
        if (picks > 0) {
            withFrameNanos { }; argsView.bringIntoView()
        }
    }
    LaunchedEffect(readResult) {
        if (readResult != null) {
            withFrameNanos { }; resultView.bringIntoView()
        }
    }

    fun act() = runner.launch {
        readResult = null
        // read now: the field can change while the network answers
        val value = if (write) parseCallValue(valueText, chain.decimals) else BigInteger.ZERO
        val names = fn?.inputNames
        val pr = prepare(chain, contract, sig ?: return@launch, values?.getOrNull() ?: return@launch)
        if (!write) {
            val raw = ethCall(chain.rpcUrl, from, pr.to, data = pr.data)
            readResult = if (pr.sig.outputs.isEmpty()) {
                listOf("Raw output: ${Numeric.toHexString(raw)}")
            } else {
                AbiCodec.decodeOutputs(pr.sig.outputs, raw)
                    .mapIndexed { i, v -> "${i + 1}. ${pr.sig.outputs[i].canonical}: $v" }
            }
        } else {
            val built = SendTx.plan(chain, from, pr.to, value, Numeric.toHexString(pr.data))
            prepared = Prepared(pr.to, pr.sig, pr.values, pr.data, names)
            editor.load(built)
        }
    }

    TxPage(
        onDismiss = { if (!busy && h == null) goBack() },
        error = error,
        step = if (h != null) 2 else if (p != null) 1 else 0,
        bottom = {
            val focus = LocalFocusManager.current // the one of this window
            when {
                h != null -> TxSentButtons(activity, chain, h) { onClose(true) }
                p != null && prep != null -> {
                    OutlineButton("Back", { goBack() }, Modifier.weight(1f))
                    PrimaryButton(
                        if (busy) "Working…" else "Sign & send",
                        icon = Ic.Send,
                        onClick = {
                            runner.launch {
                                hash = vault.withCredentials(activity) { creds ->
                                    SendTx.signAndSend(
                                        p,
                                        creds
                                    )
                                }
                            }
                        },
                        enabled = !busy, modifier = Modifier.weight(2f)
                    )
                }

                else -> PrimaryButton(
                    if (busy) "Working…" else if (write) "Review" else "Call",
                    icon = if (write) Ic.Send else Ic.Play,
                    onClick = { focus.clearFocus(); act() }, enabled = canGo
                )
            }
        }
    ) {
        when {
            // ---------- status ----------
            h != null -> {
                SentTicket(
                    chain, status, h, prep?.sig?.signature?.substringBefore('(') ?: "Contract call",
                    p?.value?.takeIf { it.signum() > 0 }?.let { "with ${fmt(it, chain)}" },
                    rememberParty(vm, from), contractParty(vm, chain, p?.to ?: contract), "Contract"
                )
            }

            // ---------- review ----------
            p != null && prep != null -> {
                ReviewHeader("Review") { if (!busy) askClose = true }
                Ticket(
                    top = {
                        Hero(
                            "Calling", prep.sig.signature.substringBefore('('),
                            if (p.value.signum() > 0) "with ${fmt(p.value, chain, chain.decimals)}" else null
                        )
                        Parties(rememberParty(vm, p.from), contractParty(vm, chain, p.to), "Contract")
                        if (prep.values.isNotEmpty()) Column(
                            Modifier
                                .padding(top = 14.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Dim.Card)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            prep.values.forEachIndexed { i, v ->
                                val t = prep.sig.inputs[i]
                                val name = prep.inputNames?.getOrNull(i)?.ifBlank { null } ?: "Argument ${i + 1}"
                                Column {
                                    Text("$name (${t.canonical})", fontSize = 13.sp, color = Dim.Mid)
                                    TxMono(AbiCodec.display(t, v))
                                }
                            }
                        }
                        AbiCodec.riskNotes(prep.sig, prep.values).forEach { Notice(it, Tint.Red) }
                        Notice("Only sign calls you understand.")
                    }
                ) {
                    NetworkRow(chain)
                    FeeRow(vm, chain, editor, busy)
                    Kv("Max total", fmt(p.maxTotalWei, chain))
                    SimulationRow(vm, chain, p)
                    TxAdvanced {
                        TxPlanRows(editor, busy)
                        Exact("Function", prep.sig.signature)
                        Exact("Selector", "0x${Numeric.toHexStringNoPrefix(prep.sig.selector)}")
                        Exact("Exact max total", fmt(p.maxTotalWei, chain, chain.decimals))
                        Exact("Contract", p.to)
                        Exact("Calldata", p.data)
                    }
                }
            }

            // ---------- input ----------
            else -> {
                val focus = LocalFocusManager.current
                FlowHeader("Contract call", chain) { goBack() }
                Segmented(listOf("Read", "Write"), if (write) 1 else 0, if (write) Tint.Amber.fg else Dim.Accent) {
                    if (!busy && write != (it == 1)) {
                        write = it == 1
                        fn = null; listOpen = true; filter = ""; argVals.clear()
                        sigText = ""; argsText = ""; valueText = ""
                        readResult = null; runner.error = null
                    }
                }

                // contract
                TxCard {
                    OutlinedTextField(
                        contract, {
                            val new = it.trim()
                            // the function list belongs to the old address
                            if (new != contract) {
                                abi = null; abiNote = null; fn = null; argVals.clear(); filter = ""
                            }
                            contract = new; readResult = null
                        },
                        label = { Text("Contract address") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = SHAPE
                    )
                    if (savedNow != null) {
                        Text(
                            "Saved as ${savedNow.name}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Tint.Green.fg,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineButton("Load ABI", icon = Ic.Download, iconTint = Tint.Violet.fg, onClick = {
                            runner.launch {
                                val asked = contract
                                val addr = Keys.toChecksumAddress(asked)
                                val r = Sourcify.fetch(chain.chainId, addr)
                                savedNow?.let { SavedContracts.setAbi(it.id, r.abi) }
                                if (contract != asked) return@launch // typed over while it loaded
                                abi = r.abi
                                abiNote = r.note
                                manual = false
                                fn = null
                                listOpen = true
                                argVals.clear()
                            }
                        }, modifier = Modifier.weight(1f), enabled = !busy)
                        if (savedNow == null) {
                            OutlineButton("Save", { saveDialog = true }, Modifier.weight(1f), icon = Ic.Plus, iconTint = Dim.Accent)
                        }
                    }
                    if (!validAddr && contract.isNotBlank()) {
                        Text(
                            "Invalid address or checksum",
                            fontSize = 13.sp,
                            color = Dim.Danger,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    Text(
                        "ABI from sourcify.dev (it sees the address you look up)",
                        fontSize = 12.sp, color = Dim.Mid, modifier = Modifier.padding(top = 8.dp)
                    )
                    abiNote?.let {
                        Text(
                            it,
                            fontSize = 13.sp,
                            color = Dim.Accent,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                // function
                if (useAbi) {
                    val shown = fns.list.filter { it.readOnly == !write }
                        .filter { filter.isBlank() || it.name.contains(filter.trim(), true) }
                    TxCard {
                        Text(
                            if (write) "Write functions" else "Read functions",
                            fontSize = 15.sp,
                            color = Dim.Mid
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            filter,
                            { filter = it; listOpen = true },
                            label = { Text("Search") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (it.isFocused) listOpen = true },
                            shape = SHAPE
                        )
                        if (listOpen) {
                            Spacer(Modifier.height(8.dp))
                            if (shown.isEmpty()) Text(
                                "No matching functions.",
                                fontSize = 14.sp,
                                color = Dim.Mid
                            )
                            shown.take(15).forEach { f ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (fn?.sigText == f.sigText) Dim.RaisedSelected else androidx.compose.ui.graphics.Color.Transparent)
                                        .clickable(enabled = !busy) {
                                            fn = f
                                            filter = f.name
                                            listOpen = false
                                            focus.clearFocus()
                                            readResult = null
                                            runner.error = null
                                            valueText = ""
                                            argVals.clear()
                                            repeat(f.inputTypes.size) { argVals.add("") }
                                            picks++
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) { Column(Modifier.weight(1f)) {
                                    Text(
                                        f.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        "(" + f.inputTypes.joinToString(", ") + ")" + if (f.payable) " payable" else "",
                                        fontSize = 12.sp, color = Dim.Mid, maxLines = 1
                                    )
                                }
                                    if (fn?.sigText == f.sigText) Icon(Ic.Check, "Selected", Modifier.size(18.dp), tint = Dim.Accent)
                                }
                            }
                            if (shown.size > 15) Text(
                                "Showing 15 of ${shown.size}. Search to narrow.",
                                fontSize = 12.sp,
                                color = Dim.Mid,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        if ((fns.skipped) > 0) Text(
                            "${fns.skipped} function(s) use types this wallet cannot encode.",
                            fontSize = 12.sp,
                            color = Dim.Mid,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = {
                            manual = true; fn = null; listOpen = true
                        }) { Text("Enter signature by hand") }
                    }
                    fn?.let { f ->
                        TxCard(Modifier.bringIntoViewRequester(argsView)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(f.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                val k = if (f.readOnly) Tint.Green else Tint.Amber
                                Text(
                                    if (f.readOnly) "read" else if (f.payable) "payable" else "write",
                                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = k.fg,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(k.bg)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (f.inputTypes.isEmpty()) Text(
                                "No arguments.",
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            f.inputTypes.forEachIndexed { i, t ->
                                Spacer(Modifier.height(10.dp))
                                val v = argVals.getOrElse(i) { "" }
                                val bad = if (v.isEmpty()) null
                                else runCatching { AbiCodec.parseValue(AbiCodec.parseType(t), v) }.exceptionOrNull()?.message
                                OutlinedTextField(
                                    v,
                                    { v -> if (i < argVals.size) argVals[i] = v },
                                    label = {
                                        Text((f.inputNames.getOrNull(i)?.ifBlank { null }
                                            ?: "arg${i + 1}") + " ($t)")
                                    },
                                    isError = bad != null,
                                    supportingText = bad?.let { { Text(it) } },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = SHAPE
                                )
                            }
                        }
                    }
                } else {
                    TxCard {
                        Text("Function", fontSize = 15.sp, color = Dim.Mid)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            sigText, { sigText = it },
                            label = { Text("Function or selector") },
                            placeholder = { Text("balanceOf(address) or 0x70a08231") },
                            modifier = Modifier.fillMaxWidth(), shape = SHAPE
                        )
                        SelectorNote(sigText, picked)
                        parsed?.let { r ->
                            val s = r.getOrNull()
                            if (s != null) {
                                val args = if (s.inputs.isEmpty()) "no arguments"
                                else s.inputs.mapIndexed { i, t -> "${i + 1}=${t.canonical}" }
                                    .joinToString("  ")
                                Text(
                                    // a typed selector already shows its signature above
                                    (if (picked.typed || s.nameless) "" else "0x${Numeric.toHexStringNoPrefix(s.selector)}  ${s.signature}\n") +
                                            "Args: $args",
                                    fontSize = 12.sp,
                                    color = Dim.Mid,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            } else {
                                Text(
                                    r.exceptionOrNull()?.message ?: "Bad signature",
                                    fontSize = 13.sp,
                                    color = Dim.Danger,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val badArgs = if (argsText.isBlank()) null else values?.exceptionOrNull()?.message
                        OutlinedTextField(
                            argsText,
                            { argsText = it },
                            label = { Text("Arguments, one per line") },
                            minLines = 2,
                            isError = badArgs != null,
                            supportingText = badArgs?.let { { Text(it) } },
                            modifier = Modifier.fillMaxWidth(),
                            shape = SHAPE
                        )
                        if (fns != null) {
                            TextButton(onClick = { manual = false }) { Text("Pick from ABI") }
                        }
                    }
                }

                if (write && (fn?.payable != false)) {
                    TxCard {
                        OutlinedTextField(
                            valueText,
                            { valueText = it },
                            label = { Text("Value (${chain.symbol}, optional)") },
                            isError = badValue != null,
                            supportingText = badValue?.let { { Text(it) } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            shape = SHAPE
                        )
                    }
                }

                readResult?.let { r ->
                    TxCard(Modifier.bringIntoViewRequester(resultView), Tint.Green.bg) {
                        Text("Result", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Tint.Green.fg)
                        Spacer(Modifier.height(6.dp))
                        r.forEach {
                            Text(
                                it,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
        if (busy && p == null) Text("Working…", fontSize = 14.sp, color = Dim.Mid)
    }

    PlanEditorDialogs(editor)

    if (saveDialog && validAddr) {
        var name by remember { mutableStateOf("") }
        SheetDialog(
            "Save contract", { saveDialog = false }, "Saved on ${chain.name}, with its ABI if you loaded one.",
            buttons = {
                SheetButtons({ saveDialog = false }, {
                    SavedContracts.add(chain.chainId, Keys.toChecksumAddress(contract.trim()), name, abi)
                    saveDialog = false
                }, enabled = name.isNotBlank())
            }
        ) {
            TxMono(contract)
            OutlinedTextField(
                name, { name = it.take(32) }, label = { Text("Name") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), shape = SHAPE
            )
        }
    }

    if (askClose) DiscardDialog({ askClose = false }) { onClose(false) }
}

@Composable
private fun contractParty(vm: WalletViewModel, chain: Chain, address: String): Party {
    // by the address of the plan: the form can change while the plan is built
    val saved = SavedContracts.find(chain.chainId, address)
    val party = rememberParty(vm, address)
    return if (party.sub == null && saved != null) Party(
        saved.name,
        shortAddress(address),
        address
    ) else party
}
