package com.nzm.wallet.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzm.wallet.chain.SimKey
import com.nzm.wallet.chain.SimResult
import com.nzm.wallet.chain.TxPlan
import com.nzm.wallet.chain.TxSim
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Helpers.shortAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun SimulationRow(vm: WalletViewModel, chain: Chain, plan: TxPlan) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(SimKey.get(ctx)) }
    var keyDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember(plan.from, plan.to, plan.value, plan.data) {
        mutableStateOf<SimResult?>(
            null
        )
    }
    var error by remember(
        plan.from,
        plan.to,
        plan.value,
        plan.data
    ) { mutableStateOf<String?>(null) }

    fun run(k: String) {
        busy = true
        error = null
        scope.launch {
            try {
                result = TxSim.run(chain, plan, k, vm.tokenDao.observe(chain.chainId).first())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                result = null
                error = e.message ?: "Simulation failed"
            } finally {
                busy = false
            }
        }
    }

    val supported = TxSim.supported(chain.chainId)
    val r0 = result
    // the row takes the colour of the outcome: red for a revert or an approval, green otherwise
    val bg by animateColorAsState(
        when {
            error != null -> Tint.Red.bg
            r0 == null -> Color.Transparent
            r0.failure != null || r0.approvals.isNotEmpty() -> Tint.Red.bg
            else -> Tint.Green.bg
        },
        tween(450), label = "simBg"
    )
    val pulse = rememberInfiniteTransition(label = "sim")
    val alpha by pulse.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    val sweep by pulse.animateFloat(-0.3f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "s")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(enabled = !busy && supported) {
                val k = key
                if (k == null) keyDialog = true else run(k)
            }
            .animateContentSize()
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Simulation", fontSize = 15.sp, color = Dim.Label, modifier = Modifier.weight(1f))
            Text(
                when {
                    !supported -> "Not available on ${chain.name}"
                    busy -> "Simulating…"
                    key == null -> "Add Alchemy key"
                    result != null || error != null -> "Tap to run again"
                    else -> "Tap to simulate"
                },
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (supported) Dim.Accent else Dim.Mid,
                modifier = if (busy) Modifier.graphicsLayer { this.alpha = alpha } else Modifier
            )
        }
        if (busy) Box(
            Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Dim.Line)
                .drawWithContent {
                    // a short highlight sweeping left to right while the simulation runs
                    drawRect(
                        Dim.Accent,
                        topLeft = Offset(size.width * sweep, 0f),
                        size = Size(size.width * 0.3f, size.height)
                    )
                }
        )
        error?.let {
            Text(
                it,
                fontSize = 14.sp,
                color = Dim.Danger,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        result?.let { r ->
            Spacer(Modifier.height(6.dp))
            if (r.failure != null) {
                Text(
                    r.failure,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Dim.Danger
                )
            } else {
                if (r.lines.isEmpty() && r.nfts.isEmpty()) {
                    Text(
                        "No token or coin changes for your address.",
                        fontSize = 14.sp,
                        color = Dim.Mid
                    )
                }
                r.lines.forEachIndexed { i, l ->
                    Column(Modifier.riseIn(i).padding(vertical = 4.dp)) {
                        Text(
                            if (l.incoming) "You receive" else "You send",
                            fontSize = 12.sp,
                            color = Dim.Mid
                        )
                        Text(
                            (if (l.incoming) "+ " else "− ") + l.amount.removePrefix("≈ ") + " " + l.symbol,
                            fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                            color = if (l.incoming) TxOk else Dim.Danger
                        )
                        l.unlistedAddress?.let {
                            Text(
                                "Not in your token list: ${shortAddress(it)}",
                                fontSize = 12.sp,
                                color = Dim.Mid
                            )
                        }
                    }
                }
                r.nfts.forEach {
                    Text(
                        it,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (it.startsWith("+")) TxOk else Dim.Danger,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                r.approvals.forEach { a ->
                    Text(
                        if (a.nft) "Gives ${a.spender} control of " +
                                (if (a.unlimited) "ALL your items" else "item ${a.amount}") + " in ${a.symbol}"
                        else "Approves ${a.spender} to spend " + (if (a.unlimited) "UNLIMITED" else a.amount) + " ${a.symbol}",
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Dim.Danger,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                r.gasUsed?.let {
                    Text(
                        "Gas used: $it",
                        fontSize = 12.sp,
                        color = Dim.Mid,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }

    if (keyDialog) AlchemyDialog(ctx) {
        keyDialog = false
        // a key was just added: run what the tap asked for
        SimKey.get(ctx)?.let { k -> key = k; run(k) }
    }
}
