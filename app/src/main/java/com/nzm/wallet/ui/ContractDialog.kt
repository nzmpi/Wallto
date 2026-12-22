package com.nzm.wallet.ui

import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import com.nzm.wallet.abi.SelectorLookup
import com.nzm.wallet.ui.theme.Tint
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.abi.AbiCodec
import com.nzm.wallet.abi.AbiFn
import com.nzm.wallet.abi.FunctionSig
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
import com.nzm.wallet.utils.Constants.SHAPE
import com.nzm.wallet.utils.Helpers.fmt
import com.nzm.wallet.utils.Helpers.isValidAddress
import com.nzm.wallet.utils.Helpers.parseAmount
import com.nzm.wallet.utils.Helpers.shortAddress
import org.web3j.crypto.Keys
import org.web3j.utils.Numeric
import java.math.BigInteger

private class Prepared(
    val to: String,
    val sig: FunctionSig,
    val values: List<Any>,
    val data: ByteArray
)

private suspend fun prepare(
    chain: Chain,
    addr: String,
    sigText: String,
    argsText: String
): Prepared {
    require(isValidAddress(addr.trim())) { "Invalid contract address or checksum" }
    val to = Keys.toChecksumAddress(addr.trim())
    val sig = AbiCodec.parseSignature(sigText)
    val lines = if (sig.inputs.isEmpty()) emptyList()
    else argsText.replace("\r", "").trimEnd('\n').split("\n")
    require(lines.size == sig.inputs.size) {
        "Expected ${sig.inputs.size} argument(s), one per line. Got ${lines.size}."
    }
    val values = sig.inputs.mapIndexed { i, t ->
        try {
            AbiCodec.parseValue(t, lines[i])
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Argument ${i + 1} (${t.canonical}): ${e.message}")
        }
    }
    require(isContract(chain.rpcUrl, to)) { "No contract at this address on this chain" }
    return Prepared(to, sig, values, AbiCodec.encodeCall(sig, values))
}

private val SELECTOR = Regex("^0x[0-9a-fA-F]{8}$")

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
    var listOpen by remember { mutableStateOf(true) }
    val focus = LocalFocusManager.current

    val fns = remember(abi) { abi?.let { abiFunctions(it) } }
    val useAbi = !manual && fns != null
    // a bare selector like 0xa9059cbb is looked up to its function signature
    val selectorTyped = SELECTOR.matches(sigText.trim())
    val looked by produceState<Result<String?>?>(null, sigText) {
        value = null
        if (!selectorTyped) return@produceState
        delay(400.milliseconds)
        value = try {
            Result.success(SelectorLookup.guess(sigText.trim())?.signature)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val effSig = if (useAbi) fn?.sigText ?: "" else if (selectorTyped) looked?.getOrNull() ?: "" else sigText
    val effArgs = if (useAbi) argVals.joinToString("\n") else argsText
    val parsed = remember(effSig) {
        if (effSig.isBlank()) null else runCatching {
            AbiCodec.parseSignature(effSig)
        }
    }
    val validAddr = isValidAddress(contract.trim())
    val savedNow = if (validAddr) SavedContracts.find(chain.chainId, contract) else null
    val canGo = !busy && validAddr && effSig.isNotBlank()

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

    fun act() = runner.launch {
        readResult = null
        val pr = prepare(chain, contract, effSig, effArgs)
        if (!write) {
            val raw = ethCall(chain.rpcUrl, from, pr.to, data = pr.data)
            readResult = if (pr.sig.outputs.isEmpty()) {
                listOf("Raw output: ${Numeric.toHexString(raw)}")
            } else {
                AbiCodec.decodeOutputs(pr.sig.outputs, raw)
                    .mapIndexed { i, v -> "${i + 1}. ${pr.sig.outputs[i].canonical}: $v" }
            }
        } else {
            val value =
                if (valueText.isBlank()) BigInteger.ZERO else parseAmount(valueText, chain.decimals)
            val built = SendTx.plan(chain, from, pr.to, value, Numeric.toHexString(pr.data))
            prepared = pr
            editor.load(built)
        }
    }

    TxPage(
        onDismiss = { if (!busy && h == null) goBack() },
        bottom = {
            when {
                h != null -> TxSentButtons(activity, chain, h) { onClose(true) }
                p != null && prep != null -> {
                    OutlineButton("Back", { goBack() }, Modifier.weight(1f))
                    PrimaryButton(
                        if (busy) "Working…" else "Sign & send",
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
                        enabled = !busy, modifier = Modifier.weight(1f)
                    )
                }

                else -> {
                    OutlineButton("Close", { goBack() }, Modifier.weight(1f))
                    PrimaryButton(
                        if (busy) "Working…" else if (write) "Review" else "Call",
                        onClick = { act() }, enabled = canGo, modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    ) {
        when {
            // ---------- status ----------
            h != null -> {
                PageHeader("Sent") { onClose(true) }
                TxAmount("Called", prep?.sig?.signature?.substringBefore('(') ?: "Contract")
                TxCard {
                    TxPartyRow("From", rememberParty(vm, from))
                    TxLine()
                    TxPartyRow("Contract", contractParty(vm, p?.to ?: contract, savedNow))
                }
                TxStatusCard(status, h)
            }

            // ---------- review ----------
            p != null && prep != null -> {
                PageHeader("Review") { goBack() }
                val name = prep.sig.signature.substringBefore('(')
                TxAmount(
                    "Calling",
                    name,
                    if (p.value.signum() > 0) "with ${
                        fmt(
                            p.value,
                            chain,
                            chain.decimals
                        )
                    }" else null
                )
                TxCard {
                    TxPartyRow("From", rememberParty(vm, p.from))
                    TxLine()
                    TxPartyRow("Contract", contractParty(vm, p.to, savedNow))
                }
                TxCard {
                    TxLabel("Function", top = 4)
                    Text(prep.sig.signature, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Selector 0x${Numeric.toHexStringNoPrefix(prep.sig.selector)}",
                        fontSize = 12.sp,
                        color = Dim.Mid
                    )
                    prep.values.forEachIndexed { i, v ->
                        val t = prep.sig.inputs[i]
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Argument ${i + 1} (${t.canonical})",
                            fontSize = 13.sp,
                            color = Dim.Mid
                        )
                        TxMono(AbiCodec.display(t, v))
                    }
                    Spacer(Modifier.height(4.dp))
                }
                AbiCodec.riskNotes(prep.sig, prep.values).forEach {
                    Text("WARNING: $it", fontSize = 14.sp, color = Dim.Danger)
                }
                TxNetworkCard(chain)
                TxFeeCard(vm, chain, editor, busy)
                TxCard {
                    TxRow(
                        "Max total",
                        fmt(p.maxTotalWei, chain, chain.decimals)
                    )
                }
                SimulationCard(vm, chain, p)
                TxAdvanced {
                    TxPlanRows(editor, busy)
                    TxLabel("Calldata", top = 12)
                    TxMono(p.data)
                }
                Text(
                    "Only sign calls you understand. A site or chat telling you to call a contract is a common scam.",
                    fontSize = 13.sp, color = Dim.Mid
                )
            }

            // ---------- input ----------
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PageHeader("Contract call") { goBack() } }
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Dim.Chip)
                            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        com.nzm.wallet.storage.ChainIcon(chain, 22.dp)
                        Text(chain.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                Segmented(listOf("Read", "Write"), if (write) 1 else 0) {
                    write = it == 1; fn = null; listOpen = true; readResult = null
                }

                // contract
                TxCard {
                    OutlinedTextField(
                        contract, { contract = it.trim(); readResult = null },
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
                        OutlineButton("Load ABI", icon = Ic.Code, iconTint = Tint.Violet.fg, onClick = {
                            runner.launch {
                                val addr = Keys.toChecksumAddress(contract.trim())
                                val r = Sourcify.fetch(chain.chainId, addr)
                                abi = r.abi
                                abiNote = r.note
                                manual = false
                                fn = null
                                listOpen = true
                                argVals.clear()
                                savedNow?.let { SavedContracts.setAbi(it.id, r.abi) }
                            }
                        }, modifier = Modifier.weight(1f))
                        if (savedNow == null) {
                            OutlineButton("Save", { saveDialog = true }, Modifier.weight(1f), icon = Ic.Plus)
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
                                        .clickable {
                                            fn = f
                                            filter = f.name
                                            listOpen = false
                                            focus.clearFocus()
                                            readResult = null
                                            argVals.clear()
                                            repeat(f.inputTypes.size) { argVals.add("") }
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
                        TxCard {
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
                                OutlinedTextField(
                                    argVals.getOrElse(i) { "" },
                                    { v -> if (i < argVals.size) argVals[i] = v },
                                    label = {
                                        Text((f.inputNames.getOrNull(i)?.ifBlank { null }
                                            ?: "arg${i + 1}") + " ($t)")
                                    },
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
                        if (selectorTyped) Text(
                            when {
                                looked == null -> "Looking up selector…"
                                looked?.isFailure == true -> "Lookup failed: ${looked?.exceptionOrNull()?.message}"
                                looked?.getOrNull() == null -> "Unknown selector. Type the full signature."
                                else -> "Found ${looked?.getOrNull()}"
                            },
                            fontSize = 13.sp,
                            color = if (looked?.getOrNull() != null) Tint.Green.fg else if (looked == null) Dim.Mid else Dim.Danger,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        parsed?.let { r ->
                            val s = r.getOrNull()
                            if (s != null) {
                                val args = if (s.inputs.isEmpty()) "no arguments"
                                else s.inputs.mapIndexed { i, t -> "${i + 1}=${t.canonical}" }
                                    .joinToString("  ")
                                Text(
                                    "0x${Numeric.toHexStringNoPrefix(s.selector)}  ${s.signature}\nArgs: $args",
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
                        OutlinedTextField(
                            argsText,
                            { argsText = it },
                            label = { Text("Arguments, one per line") },
                            minLines = 2,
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
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            shape = SHAPE
                        )
                    }
                }

                readResult?.let { r ->
                    TxCard(color = Tint.Green.bg) {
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
        error?.let { Text(it, fontSize = 14.sp, color = Dim.Danger) }
        if (busy && p == null) Text("Working…", fontSize = 14.sp, color = Dim.Mid)
    }

    PlanEditorDialogs(editor)

    if (saveDialog && validAddr) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Save contract") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TxMono(contract)
                    Text(
                        "Saved on ${chain.name}, with its ABI if you loaded one.",
                        fontSize = 13.sp,
                        color = Dim.Mid
                    )
                    OutlinedTextField(
                        name, { name = it.take(32) }, label = { Text("Name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = SHAPE
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    SavedContracts.add(
                        chain.chainId,
                        Keys.toChecksumAddress(contract.trim()),
                        name,
                        abi
                    )
                    saveDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun contractParty(vm: WalletViewModel, address: String, saved: SavedContract?): Party {
    val party = rememberParty(vm, address)
    return if (party.sub == null && saved != null) Party(
        saved.name,
        shortAddress(address)
    ) else party
}
