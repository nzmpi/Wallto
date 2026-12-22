package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.chain.Batch
import com.nzm.wallet.chain.Delegation
import com.nzm.wallet.chain.Rpc.isContract
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Constants.ZERO
import com.nzm.wallet.utils.Helpers.shortAddress
import java.math.BigInteger
import kotlinx.coroutines.CancellationException
import org.web3j.crypto.Keys

@Composable
fun DelegationDialog(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    chain: Chain,
    from: String,
    onClose: (changed: Boolean) -> Unit
) {
    var chainMenu by remember { mutableStateOf(false) }
    // what is read or picked belongs to one chain
    var current by remember(chain.chainId) { mutableStateOf<String?>(null) }
    var batches by remember(chain.chainId) { mutableStateOf(false) }
    var pick by remember(chain.chainId) { mutableStateOf<String?>(null) }
    var custom by remember(chain.chainId) { mutableStateOf(false) }               // "Another contract" is picked
    var typed by remember(chain.chainId) { mutableStateOf("") }
    var askClose by remember { mutableStateOf(false) }
    var loaded by remember(chain.chainId) { mutableStateOf(false) }
    var loadError by remember(chain.chainId) { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }       // delegate address, ZERO = revoke
    val editor = rememberPlanEditor()
    var understood by remember { mutableStateOf(false) }
    var hash by remember { mutableStateOf<String?>(null) }
    val result = rememberTxResult(chain, hash)
    val runner = rememberBusyRunner()
    val busy = runner.busy
    val error = runner.error
    var changed by remember { mutableStateOf(false) }

    LaunchedEffect(chain.chainId, from) {
        loaded = false
        loadError = null
        try {
            val s = Batch.status(chain, from)
            current = s.delegate
            batches = s.supportsBatch
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: "Could not read the account"
        }
        loaded = true
    }

    LaunchedEffect(result) { if (result == "Confirmed") changed = true }


    val p = editor.plan
    val h = hash
    val tgt = target
    val revoke = tgt == ZERO
    val addr = typed.trim()
    val addrError = Delegation.addressError(addr, from, current)
    val chosen = if (custom) addr.takeIf { addrError == null } else pick

    fun prepare(delegate: String) = runner.launch {
        if (delegate != ZERO) {
            require(
                isContract(
                    chain.rpcUrl,
                    delegate
                )
            ) { "This contract is not deployed on ${chain.name}" }
            // delegations are not followed twice: every call to the account would fail
            require(Batch.status(chain, delegate).delegate == null) {
                "This is a delegated account, not a contract"
            }
        }
        val built = SendTx.plan(chain, from, from, BigInteger.ZERO)
            .let { it.copy(gasLimit = it.gasLimit.max(Delegation.GAS_LIMIT)) }
        editor.load(built)
        target = delegate
        understood = false
    }

    fun goBack() {
        when {
            busy -> {}
            h != null -> onClose(changed)
            p != null -> {
                editor.clear(); target = null
            }

            else -> onClose(changed)
        }
    }

    TxPage(
        onDismiss = { if (!busy && h == null) goBack() },
        error = error,
        overlay = {
            SendChainMenu(vm, chainMenu, { chainMenu = false }, {
                vm.selectChain(it)
                runner.error = null
                chainMenu = false
            })
        },
        bottom = {
            when {
                h != null -> TxSentButtons(activity, chain, h) { onClose(changed) }
                p != null && tgt != null -> {
                    OutlineButton("Back", { goBack() }, Modifier.weight(1f))
                    PrimaryButton(
                        if (busy) "Working…" else "Sign & send",
                        icon = Ic.Send,
                        color = if (revoke) Dim.Danger else Dim.Accent,
                        onClick = {
                            runner.launch {
                                vm.annotateNext(
                                    null,
                                    if (revoke) "Revoke delegation"
                                    else "Delegate to ${
                                        Delegation.knownName(tgt) ?: shortAddress(
                                            tgt
                                        )
                                    }"
                                )
                                try {
                                    hash = vault.withCredentials(activity) { creds ->
                                        Delegation.signAndSend(p, tgt, creds)
                                    }
                                } finally {
                                    vm.annotateNext(
                                        null,
                                        null
                                    ) // a canceled prompt must not label the next tx
                                }
                            }
                        },
                        enabled = !busy && (revoke || understood), modifier = Modifier.weight(2f)
                    )
                }

                else -> PrimaryButton(
                    if (busy) "Working…" else "Review", { chosen?.let { prepare(it) } }, enabled = !busy && chosen != null
                )
            }
        }
    ) {
        when {
            // ---------- status ----------
            h != null -> {
                SentTicket(
                    chain, result, h, if (revoke) "Revoked" else "Delegated",
                    if (revoke) "Back to a plain account" else Delegation.knownName(tgt)
                )
            }

            // ---------- review ----------
            p != null && tgt != null -> {
                ReviewHeader("Review") { if (!busy) askClose = true }
                Ticket(
                    top = {
                        Hero(
                            if (revoke) "Revoke delegation" else "Delegate account to",
                            if (revoke) "Plain account" else Delegation.knownName(tgt) ?: shortAddress(tgt),
                            rememberParty(vm, p.from).main, danger = !revoke
                        )
                        if (revoke) Notice("Your account stops running contract code. Funds are not affected.", Tint.Blue)
                        else {
                            Notice(
                                "This contract gets control of your account on ${chain.name}. " +
                                        "Scam sites ask for this to drain wallets.", Tint.Red
                            )
                            if (Delegation.knownName(tgt) == null) Notice("Not a contract this wallet knows.", Tint.Red)
                            SwitchRow("I trust this contract", understood, Modifier.padding(top = 8.dp)) { understood = it }
                        }
                    }
                ) {
                    if (!revoke) Exact("Delegate contract", Keys.toChecksumAddress(tgt))
                    NetworkRow(chain)
                    FeeRow(vm, chain, editor, busy)
                    TxAdvanced {
                        TxPlanRows(editor, busy)
                        Kv("Authorization chain", "${chain.name} only")
                        Kv("Authorization nonce", (p.nonce + BigInteger.ONE).toString())
                        if (revoke) Exact("Delegate address", "$ZERO (none)")
                    }
                }
            }

            // ---------- overview ----------
            else -> {
                FlowHeader("Smart account", chain, { if (!busy) chainMenu = true }) { goBack() }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(Dim.Card)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Delegated to", fontSize = 15.sp, color = Dim.Label, modifier = Modifier.weight(1f))
                        if (loaded && batches) Pill("Batches OK", Tint.Green)
                    }
                    val name = Delegation.knownName(current)
                    when {
                        loadError != null -> Text(loadError ?: "", fontSize = 14.sp, color = Dim.Danger)
                        !loaded -> Text("Checking…", fontSize = 17.sp, color = Dim.Mid)
                        current == null -> Text("Not delegated", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        else -> {
                            Text(
                                name ?: "Unknown contract", fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                color = if (name == null) Dim.Danger else Dim.Ink
                            )
                            TxMono(current ?: "")
                        }
                    }
                }
                if (loaded && loadError == null) {
                    ListCard(if (current == null) "Delegate to" else "Switch to") {
                        Delegation.KNOWN.filter { !it.address.equals(current, true) }.forEach { k ->
                            DelegateRow(
                                k.name, shortAddress(Keys.toChecksumAddress(k.address)), !custom && pick == k.address, !busy
                            ) { pick = k.address; custom = false }
                        }
                        DelegateRow("Another contract", "Enter its address", custom, !busy) { custom = true }
                        if (custom) Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 12.dp)) {
                            OutlinedTextField(
                                typed, { typed = it }, label = { Text("Delegate address") }, singleLine = true,
                                enabled = !busy, isError = addr.isNotEmpty() && addrError != null,
                                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)
                            )
                            if (addr.isNotEmpty()) {
                                val name = Delegation.knownName(addr)
                                Text(
                                    addrError ?: name ?: "Not a contract this wallet knows.",
                                    fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                                    color = if (addrError != null) Dim.Danger else (if (name != null) Tint.Green else Tint.Amber).fg
                                )
                            }
                        }
                    }
                    Text(
                        "Delegation is per chain. Your keys stay in this wallet.", fontSize = 13.sp, color = Dim.Mid,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                    if (current != null) TextButton(
                        onClick = { prepare(ZERO) }, enabled = !busy, modifier = Modifier.fillMaxWidth()
                    ) { Text("Revoke delegation", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Dim.Danger) }
                }
            }
        }
    }

    PlanEditorDialogs(editor)
    if (askClose) DiscardDialog({ askClose = false }) { onClose(changed) }
}

@Composable
private fun DelegateRow(name: String, sub: String, on: Boolean, enabled: Boolean, onPick: () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .height(62.dp)
        .clip(RoundedCornerShape(20.dp))
        .selectable(on, enabled = enabled, role = Role.RadioButton, onClick = onPick)
        .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    RadioButton(on, null)
    Column(Modifier.weight(1f)) {
        Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, fontSize = 13.sp, color = Dim.Mid)
    }
}
