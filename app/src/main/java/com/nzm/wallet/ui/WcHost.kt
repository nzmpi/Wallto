package com.nzm.wallet.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.storage.ChainIcon
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Helpers.sanitize
import com.nzm.wallet.wc.WcService

@Composable
fun WcHost(activity: FragmentActivity, vault: Vault, vm: WalletViewModel, address: String) {
    val proposals by WcService.proposals.collectAsState()
    val requests by WcService.requests.collectAsState()
    val p = proposals.firstOrNull()
    val r = requests.firstOrNull()
    if (p != null) {
        key(p.proposal.proposerPublicKey) { ProposalDialog(vm, address, p) }
    } else if (r != null) {
        key(r.request.request.id) {
            if (r.request.request.method == WcService.SEND_CALLS)
                WcBatchScreen(activity, vault, vm, address, r)
            else
                WcRequestScreen(activity, vault, vm, address, r)
        }
    }
}

/** [address] is the active wallet: a new connection always uses it. */
@Composable
private fun ProposalDialog(vm: WalletViewModel, address: String, item: WcService.Proposal) {
    val p = item.proposal
    val (warn, blocked) = verdict(item.verify)
    val verified = isVerified(item.verify)
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    TxPage(
        onDismiss = { },
        bottom = {
            OutlineButton("Reject", { WcService.reject(item) }, Modifier.weight(1f))
            PrimaryButton(
                if (busy) "Working…" else "Connect",
                icon = Ic.Link,
                color = if (verified) Dim.Accent else Dim.Danger,
                onClick = {
                    busy = true
                    WcService.approve(item, vm.chains, address) { err -> busy = false; error = err }
                },
                enabled = !blocked && !busy,
                modifier = Modifier.weight(1.6f)
            )
        }
    ) {
        ReviewHeader("Connect") { WcService.reject(item) }
        SiteCard(p.name, p.url, verified, warn)
        if (blocked) WarnCard(warn)

        val me = rememberParty(vm, address)
        val name = p.name.sanitize(80).ifBlank { "Unknown site" }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("wants to connect", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier.padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SiteTile(name, p.url, 56.dp)
                val run by rememberInfiniteTransition(label = "link").animateFloat(
                    0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "l"
                )
                Canvas(Modifier.size(38.dp, 2.dp)) {
                    val d = 4.dp.toPx()
                    drawLine(
                        Dim.Accent, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(d, d), -2 * d * run)
                    )
                }
                Letter(me.main, 56.dp, me.address)
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Dim.Card)
                .padding(horizontal = 4.dp, vertical = 8.dp)
        ) {
            KvRow("Wallet") {
                Column(horizontalAlignment = Alignment.End) {
                    Text(me.main, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    me.sub?.let { Text(it, fontSize = 13.sp, color = Dim.Mid) }
                }
            }
            KvRow("Networks") {
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    vm.chains.take(4).forEach { ChainIcon(it, 24.dp) }
                }
                Text("  ${vm.chains.size} saved", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            "Shares this address on all saved chains. Each request still needs your approval." +
                    if (vm.wallets.size > 1) "\nWrong wallet? Reject, switch wallet, then connect again." else "",
            fontSize = 13.sp, lineHeight = 19.sp, color = Dim.Mid, modifier = Modifier.padding(horizontal = 6.dp)
        )
        error?.let { WarnCard(it) }
    }
}
