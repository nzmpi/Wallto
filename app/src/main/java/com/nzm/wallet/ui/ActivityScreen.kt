package com.nzm.wallet.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.abi.SelectorLookup
import com.nzm.wallet.dbs.TxRecord
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Helpers.formatUnits
import java.math.BigInteger
import java.text.DateFormat
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@Composable
fun ActivityScreen(activity: FragmentActivity, vm: WalletViewModel, address: String) {
    val items = vm.history.filter { it.sender.equals(address, true) }
    val anyPending = items.any { it.status == 0 }
    var open by remember { mutableStateOf<TxRecord?>(null) }
    var filter by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 sent, 2 calls

    LaunchedEffect(Unit) { vm.refreshHistory() }
    // while something is pending and this tab is open, keep checking
    LaunchedEffect(anyPending) {
        while (anyPending) {
            delay(15_000.milliseconds)
            vm.refreshHistory()
        }
    }

    fun chainName(id: Long) = vm.chains.firstOrNull { it.chainId == id }?.name ?: "Chain $id"
    val shown = items.filter {
        when (filter) {
            1 -> it.kind != "call"; 2 -> it.kind == "call"; else -> true
        }
    }
    val days = shown.groupBy { dayLabel(it.createdAt) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalNavPad.current)
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScreenTitle("Activity")
                RefreshButton(vm.historyRefreshing) { vm.refreshHistory() }
            }
            Row(
                Modifier.padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "Sent", "Contract calls").forEachIndexed { k, name ->
                    val on = k == filter
                    val bg by animateColorAsState(if (on) Tint.Green.bg else Dim.Chip, label = "chip")
                    Box(
                        Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(19.dp))
                            .background(bg)
                            .selectable(on, role = Role.Tab) { filter = k }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = if (on) Tint.Green.fg else Dim.Mid
                        )
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    if (items.isEmpty()) "Transactions you send from this wallet appear here, from every chain."
                    else "Nothing here yet.",
                    fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(start = 6.dp, top = 16.dp)
                )
            }
        }
        days.forEach { (day, rows) ->
            item(key = "day:$day:$filter") {
                Text(
                    day, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid,
                    modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp)
                )
                Column(
                    Modifier
                        .clip(RoundedCornerShape(26.dp))
                        .background(Dim.Card)
                        .padding(6.dp)
                ) {
                    rows.forEachIndexed { i, r ->
                        key(r.chainId, r.hash) {
                            ActivityRow(vm, r, chainName(r.chainId), Modifier.riseIn(i)) { open = r }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    open?.let { o ->
        // the live row, so a pending transaction turns confirmed while its sheet is open
        val r = items.firstOrNull { it.chainId == o.chainId && it.hash == o.hash } ?: o
        ActivityDetail(activity, vm, r) { open = null }
    }
}

@Composable
private fun ActivityRow(vm: WalletViewModel, r: TxRecord, chain: String, modifier: Modifier, onClick: () -> Unit) {
    val isCall = r.kind == "call"
    val to = rememberParty(vm, r.recipient).main
    val note = noteText(r.note)
    val sub = (if (isCall) note?.lineSequence()?.first() ?: "To $to" else "To $to") + " · " + chain
    Row(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TxTile(r, 44.dp, dot = true)
        Column(Modifier.weight(1f)) {
            Text(
                if (isCall) r.dapp ?: "Contract call" else "Sent",
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
            Text(sub, fontSize = 13.sp, color = Dim.Mid, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (!isCall || r.amount != "0") {
                Text("− " + amountText(r), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
            val (text, color) = when (r.status) {
                0 -> "Pending" to Tint.Amber.fg
                2 -> "Failed" to Tint.Red.fg
                3 -> "Replaced" to Tint.Amber.fg
                else -> (if (System.currentTimeMillis() - r.createdAt < DateUtils.MINUTE_IN_MILLIS) "Just now"
                else DateUtils.getRelativeTimeSpanString(
                    r.createdAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                ).toString()) to Dim.Mid
            }
            Text(text, fontSize = 13.sp, color = color, modifier = if (r.status == 0) Modifier.pulse() else Modifier)
        }
    }
}

/** Kind icon on a tinted square; [dot] adds the status dot (pulsing while pending). */
@Composable
private fun TxTile(r: TxRecord, size: Dp, dot: Boolean) {
    val tint = if (r.status == 2) Tint.Red else if (r.kind == "call") Tint.Violet else Tint.Blue
    Box(Modifier.size(size)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(size * 0.32f))
                .background(tint.bg),
            contentAlignment = Alignment.Center
        ) { Icon(if (r.kind == "call") Ic.Code else Ic.Send, null, Modifier.size(size * 0.45f), tint = tint.fg) }
        if (dot) Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(3.dp, 3.dp)
                .size(14.dp)
                .clip(CircleShape)
                .background(Dim.Card)
                .padding(3.dp)
                .clip(CircleShape)
                .background(statusTint(r.status).fg)
                .then(if (r.status == 0) Modifier.pulse() else Modifier)
        )
    }
}

private fun statusTint(status: Int) = when (status) {
    0, 3 -> Tint.Amber; 1 -> Tint.Green; else -> Tint.Red
}

@Composable
private fun Modifier.pulse(): Modifier {
    val a by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 0.35f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a"
    )
    return graphicsLayer { alpha = a }
}

private fun dayLabel(t: Long): String = when {
    DateUtils.isToday(t) -> "Today"
    DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t))
}

private fun amountText(r: TxRecord) =
    formatUnits(BigInteger(r.amount), r.decimals, 6) + " " + r.symbol

private val SELECTOR_IN_NOTE = Regex("function ([0-9a-f]{8})")

@Composable
private fun noteText(note: String?): String? {
    val sel = note?.let { SELECTOR_IN_NOTE.find(it)?.groupValues?.get(1) }
    val name by produceState<String?>(null, sel) {
        value = if (sel == null) null else try {
            SelectorLookup.guess("0x$sel")?.signature?.substringBefore('(')?.let { "Call $it" }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    return name ?: note
}

@Composable
private fun ActivityDetail(
    activity: FragmentActivity,
    vm: WalletViewModel,
    r: TxRecord,
    onClose: () -> Unit
) {
    val chain = vm.chains.firstOrNull { it.chainId == r.chainId }
    var confirmRemove by remember { mutableStateOf(false) }
    var callsOpen by remember { mutableStateOf(false) }
    val isCall = r.kind == "call"
    val hasAmount = !isCall || r.amount != "0"
    val note = noteText(r.note)
    // batch notes: first line is the title, the rest are the calls
    val calls = r.note?.lines()?.drop(1)?.filter { it.isNotBlank() }.orEmpty()
    val action = r.note?.lines()?.firstOrNull()?.let { if (calls.isEmpty()) note else it }
    val st = statusTint(r.status)

    AppSheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TxTile(r, 46.dp, dot = false)
            Text(
                if (isCall) r.dapp ?: "Contract call" else "Sent",
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(15.dp))
                    .background(st.bg)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .then(if (r.status == 0) Modifier.pulse() else Modifier)
                        .background(st.fg, CircleShape)
                )
                Text(
                    when (r.status) {
                        0 -> "Pending"; 1 -> "Confirmed"; 3 -> "Replaced"; else -> "Failed (reverted)"
                    },
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = st.fg
                )
            }
        }
        // a plain transfer is already titled "Sent"
        if (isCall) Text(
            if (hasAmount) "Also sent" else "Called",
            fontSize = 15.sp, color = Dim.Label, modifier = Modifier.padding(top = 14.dp)
        )
        Text(
            if (hasAmount) amountText(r) else action ?: "Contract call",
            fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp,
            modifier = Modifier.padding(top = if (isCall) 0.dp else 14.dp, bottom = 6.dp)
        )
        CopyParty("From", rememberParty(vm, r.sender))
        // a batch runs from the account itself: the same address twice says nothing
        if (!isCall || !r.recipient.equals(r.sender, ignoreCase = true))
            CopyParty(if (isCall) "Contract" else "To", rememberParty(vm, r.recipient))
        Box(
            Modifier
                .padding(vertical = 8.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(Dim.MenuLine)
        )
        if (chain != null) NetworkRow(chain, 0.dp) else Kv("Network", "Chain ${r.chainId} (not saved)", 0.dp)
        Kv(
            "Time",
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(r.createdAt)), 0.dp
        )
        if (calls.isNotEmpty()) {
            val turn by animateFloatAsState(if (callsOpen) 180f else 0f, label = "calls")
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { callsOpen = !callsOpen },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Calls", fontSize = 15.sp, color = Dim.Label, modifier = Modifier.weight(1f))
                Text(action ?: "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Dim.Accent)
                Icon(
                    Ic.ChevronDown, if (callsOpen) "Hide calls" else "Show calls",
                    Modifier
                        .padding(start = 6.dp)
                        .size(16.dp)
                        .rotate(turn),
                    tint = Dim.Accent
                )
            }
            AnimatedVisibility(callsOpen) {
                Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    calls.forEachIndexed { i, c ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CallNumber(i + 1, c)
                            Text(c, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (isCall && hasAmount && action != null) Kv("Action", action, 0.dp)
        r.tokenAddress?.let { CopyBlock("Token contract", it) }
        CopyBlock("Transaction hash", r.hash)
        if (chain?.explorerUrl != null) PrimaryButton(
            "View on explorer", { openTx(activity, chain, r.hash) }, Modifier.padding(top = 12.dp)
        )
        TextButton(
            onClick = { confirmRemove = true },
            modifier = Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
        ) { Text("Remove from history", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Dim.Danger) }
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove from history?",
            text = "Only removes this entry on this phone. The transaction stays on the blockchain.",
            confirmLabel = "Remove",
            onConfirm = {
                vm.removeTx(r.chainId, r.hash)
                vm.offerUndo("Removed from history") { vm.restoreTx(r) }
                confirmRemove = false; onClose()
            },
            onDismiss = { confirmRemove = false }
        )
    }
}
