package com.nzm.wallet.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.storage.AssetIcon
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint

@Composable
fun AssetsScreen(
    activity: FragmentActivity,
    vm: WalletViewModel,
    address: String,
    onSend: (Token?) -> Unit,
    onWalletMenu: () -> Unit,
    onChainMenu: () -> Unit
) {
    val chain = vm.selected ?: return
    var qrOpen by remember { mutableStateOf(false) }
    val hide = vm.hideBalances
    val mask = "****"

    LaunchedEffect(address, chain.chainId, chain.rpcUrl, vm.tokens) { vm.refresh() }
    LaunchedEffect(address, vm.ensRpc) { vm.refreshEns() }

    var addToken by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<AssetLine?>(null) }

    // hidden only when the balance is known to be exactly 0; unknown or failed stays visible
    val shownTokens = vm.tokens.filter { vm.tokenBalances[it.address]?.signum() != 0 }
    val hiddenCount = vm.tokens.size - shownTokens.size

    val rows = buildList {
        add(AssetLine(chain.symbol, chain.name, vm.amountText(vm.nativeBalance, chain.decimals), vm.fiat(null, vm.nativeBalance), null))
        shownTokens.forEach { t ->
            val raw = vm.tokenBalances[t.address]
            add(
                AssetLine(
                    t.symbol, t.name,
                    if (vm.tokenBalances.containsKey(t.address)) vm.amountText(raw, t.decimals) else "…",
                    vm.fiat(t, raw), t
                )
            )
        }
    }
    val dim by animateFloatAsState(if (vm.loading) 0.45f else 1f, tween(300), label = "dim")
    val blur by animateDpAsState(if (vm.loading) 3.dp else 0.dp, tween(300), label = "blur")

    LazyColumn(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalNavPad.current)
    ) {
        item {
            val maxName = with(LocalDensity.current) {
                LocalWindowInfo.current.containerSize.width.toDp()
            } * 0.5f
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WalletChip(vm.walletLabel(address), Modifier.widthIn(max = maxName), onWalletMenu)
                Spacer(Modifier.weight(1f).widthIn(min = 12.dp))
                ChainChip(chain, onChainMenu)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 32.dp)) {
                Column(Modifier.weight(1f).graphicsLayer { alpha = dim }.blur(blur)) {
                    // one line height for both texts puts their baselines level at any size,
                    // so the symbol does not follow the animated amount
                    val line = LocalTextStyle.current.copy(
                        lineHeight = 60.sp,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimatedContent(
                            if (hide) mask else vm.amountText(vm.nativeBalance, chain.decimals),
                            transitionSpec = {
                                (slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(300))) togetherWith
                                        (slideOutVertically(tween(260)) { -it / 3 } + fadeOut(tween(160)))
                            },
                            modifier = Modifier.weight(1f, fill = false),
                            label = "balance"
                        ) { text ->
                            Text(
                                text,
                                style = line,
                                fontSize = 56.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-2).sp,
                                maxLines = 1,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(28.sp, 56.sp)
                            )
                        }
                        Text(chain.symbol, style = line, fontSize = 20.sp, color = Dim.Mid, maxLines = 1)
                    }
                    val sub = vm.fiat(null, vm.nativeBalance)
                    Text(
                        if (sub == null) "" else if (hide) mask else sub,
                        fontSize = 17.sp,
                        color = Dim.Mid,
                        modifier = Modifier.padding(top = 6.dp).height(24.dp)
                    )
                }
                HideBalancesButton(hide) { vm.toggleHideBalances() }
            }
            vm.balanceError?.let {
                Text(
                    "Can't load balances: $it",
                    fontSize = 13.sp, color = Dim.Danger, modifier = Modifier.padding(start = 6.dp, top = 8.dp)
                )
            }
            Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Send", onClick = { onSend(null) }, icon = Ic.Send, modifier = Modifier.weight(2f).height(60.dp))
                SecondaryButton("Receive", Ic.Qr, Tint.Green.fg, Modifier.weight(1f).height(60.dp)) { qrOpen = true }
            }
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Assets", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                RefreshButton(vm.loading) { vm.refresh(force = true) }
                TextButton(onClick = { addToken = true }) {
                    Text("Add token", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Dim.Accent)
                }
            }
        }
        item {
            Column(
                Modifier
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Dim.Card)
                    .padding(6.dp)
            ) {
                rows.forEachIndexed { i, r ->
                    key(r.token?.address ?: "native") {
                        AssetRow(
                            icon = { AssetIcon(chain, r.token, 42.dp, r.symbol.take(1).uppercase()) },
                            title = r.symbol,
                            subtitle = r.name,
                            amount = if (hide) mask else r.amount,
                            fiat = r.fiat?.let { if (hide) mask else it },
                            valueModifier = Modifier.graphicsLayer { alpha = dim }.blur(blur),
                            modifier = Modifier.riseIn(i),
                            onClick = { info = r }
                        )
                    }
                }
            }
            if (hiddenCount > 0) {
                Text(
                    "$hiddenCount zero-balance token${if (hiddenCount == 1) "" else "s"} hidden",
                    fontSize = 13.sp, color = Dim.Mid, modifier = Modifier.padding(start = 6.dp, top = 12.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (addToken) TokenDialog(chain, vm.tokenRepo) { addToken = false }
    info?.let { r ->
        TokenInfoDialog(
            activity, vm, chain, r.token, address,
            onSend = { info = null; onSend(r.token) }
        ) { info = null }
    }
    if (qrOpen) QrDialog(vm.walletLabel(address), address) { qrOpen = false }
}

private data class AssetLine(val symbol: String, val name: String, val amount: String, val fiat: String?, val token: Token?)
