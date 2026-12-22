package com.nzm.wallet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.storage.AssetIcon
import com.nzm.wallet.storage.ChainIcon
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Helpers.shortAddress


/** Where the chip that opened a menu sits, so the menu can grow out of it and fold back in. */
object MenuAnchor {
    var wallet by mutableStateOf<Rect?>(null)
    var chain by mutableStateOf<Rect?>(null)
    var token by mutableStateOf<Rect?>(null)
}

/** Remembers this element's bounds; call [set] with them when the element opens a menu. */
@Composable
fun Modifier.menuAnchor(set: (Rect) -> Unit): Modifier = onGloballyPositioned { set(it.boundsInRoot()) }

private class MorphShape(val from: Rect, val p: Float, val fromR: Float, val toR: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = lerp(fromR, toR, p)
        return Outline.Rounded(
            RoundRect(
                lerp(from.left, 0f, p), 0f, lerp(from.right, size.width, p), lerp(from.height, size.height, p),
                CornerRadius(r, r)
            )
        )
    }
}

/**
 * A drop-down that grows out of [anchor] (a chip, in root coordinates) and shrinks back into it.
 * Falls back to [fallbackTop] under the status bar when the anchor is unknown.
 */
@Composable
private fun BoxScope.MorphMenu(
    open: Boolean,
    anchor: Rect?,
    alignEnd: Boolean,
    fallbackTop: Dp,
    onDismiss: () -> Unit,
    width: Dp = 284.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(open, onDismiss)
    MenuScrim(open, onDismiss)
    val p by animateFloatAsState(
        if (open) 1f else 0f,
        if (open) spring(dampingRatio = 0.82f, stiffness = 420f) else spring(stiffness = 700f),
        label = "menu"
    )
    if (!open && p < 0.01f) return
    val d = LocalDensity.current
    var parent by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.matchParentSize().onGloballyPositioned { parent = it.boundsInRoot() })
    with(d) {
        val w = width.toPx()
        val margin = 16.dp.toPx()
        val chip = anchor?.translate(-parent.left, -parent.top)
            ?: Rect(0f, 0f, 120.dp.toPx(), 48.dp.toPx()).translate(
                if (alignEnd) parent.width - margin - 120.dp.toPx() else margin,
                fallbackTop.toPx()
            )
        val x = (if (alignEnd) chip.right - w else chip.left).coerceIn(margin, (parent.width - margin - w).coerceAtLeast(margin))
        val y = chip.bottom + 8.dp.toPx()
        val from = chip.translate(-x, -y)
        val contentAlpha = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
        Column(
            Modifier
                .offset { IntOffset(x.toInt(), y.toInt()) }
                .width(width)
                .heightIn(max = 420.dp)
                .graphicsLayer {
                    translationY = from.top * (1f - p)
                    alpha = if (open) 1f else (p / 0.3f).coerceIn(0f, 1f)
                    shadowElevation = 14.dp.toPx() * p.coerceIn(0f, 1f)
                    shape = MorphShape(from, p, from.height / 2f, 26.dp.toPx())
                    clip = true
                }
                .drawBehind { drawRect(lerp(Dim.Chip, Dim.Menu, p.coerceIn(0f, 1f))) }
                .graphicsLayer { alpha = contentAlpha }
                .verticalScroll(rememberScrollState())
                .padding(6.dp),
            content = content
        )
    }
}

@Composable
private fun MenuScrim(open: Boolean, onDismiss: () -> Unit) {
    AnimatedVisibility(visible = open, enter = fadeIn(tween(140)), exit = fadeOut(tween(100))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Dim.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
    }
}

@Composable
private fun MenuItem(
    title: String, selected: Boolean, trailing: String? = null,
    color: Color = Dim.Ink, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Dim.RaisedSelected else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading(); Spacer(Modifier.width(12.dp))
        }
        Text(
            title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) Text(
            trailing,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Dim.Mid,
            maxLines = 1
        )
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Ic.Check, "Selected", Modifier.size(18.dp), tint = Dim.Accent)
        }
    }
}

@Composable
fun MenuLine() {
    Box(
        Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(Dim.MenuLine)
    )
}

@Composable
fun BoxScope.SendChainMenu(
    vm: WalletViewModel, open: Boolean, onDismiss: () -> Unit, onSelect: (Long) -> Unit,
    onManage: (() -> Unit)? = null
) {
    MorphMenu(open, MenuAnchor.chain, alignEnd = true, fallbackTop = 40.dp, onDismiss = onDismiss) {
        val current = vm.selected?.chainId
        val mainnets = vm.chains.filter { !it.isTestnet }
        val testnets = vm.chains.filter { it.isTestnet }
        mainnets.forEach {
            MenuItem(it.name, it.chainId == current, leading = { ChainIcon(it, 30.dp) }) { onSelect(it.chainId) }
        }
        if (mainnets.isNotEmpty() && testnets.isNotEmpty()) MenuLine()
        testnets.forEach {
            MenuItem(it.name, it.chainId == current, "testnet", leading = { ChainIcon(it, 30.dp) }) { onSelect(it.chainId) }
        }
        if (onManage != null) {
            MenuLine()
            MenuAction("Manage chains", Ic.ChevronRight, onManage)
        }
    }
}

@Composable
fun MenuAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Dim.Accent, modifier = Modifier.weight(1f))
        Icon(icon, null, Modifier.size(18.dp), tint = Dim.Accent)
    }
}

/** tokenAddr null = native coin. */
@Composable
fun BoxScope.SendTokenMenu(
    vm: WalletViewModel,
    chain: Chain,
    tokenAddr: String?,
    open: Boolean,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
    onAdd: () -> Unit
) {
    MorphMenu(open, MenuAnchor.token, alignEnd = false, fallbackTop = 140.dp, onDismiss = onDismiss) {
        MenuItem(
            chain.symbol, tokenAddr == null, vm.amountText(vm.nativeBalance, chain.decimals),
            leading = { AssetIcon(chain, null, 30.dp, chain.symbol.take(1).uppercase()) }
        ) { onPick(null) }
        vm.tokens
            .filter { it.address == tokenAddr || vm.tokenBalances[it.address]?.signum() != 0 }
            .forEach { t ->
                MenuItem(
                    t.symbol, t.address == tokenAddr, vm.amountText(vm.tokenBalances[t.address], t.decimals),
                    leading = { AssetIcon(chain, t, 30.dp, t.symbol.take(1).uppercase()) }
                ) { onPick(t.address) }
            }
        MenuLine()
        MenuAction("Add token…", Ic.Plus, onAdd)
    }
}

/** The wallet switcher at the top of Assets. */
@Composable
fun BoxScope.WalletMenu(
    rows: List<Triple<String, String, Boolean>>, // name, address, active
    open: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit
) {
    MorphMenu(open, MenuAnchor.wallet, alignEnd = false, fallbackTop = 40.dp, onDismiss = onDismiss) {
        rows.forEachIndexed { i, (name, address, on) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (on) Dim.RaisedSelected else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Letter(name, 34.dp, address)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(shortAddress(address), fontSize = 13.sp, color = Dim.Mid, maxLines = 1)
                }
                if (on) Icon(Ic.Check, "Selected", Modifier.size(18.dp), tint = Dim.Accent)
            }
        }
        MenuLine()
        MenuAction("Add wallet", Ic.Plus, onAdd)
    }
}

private val AvatarTints = Tint.entries - Tint.Red

/** Round avatar. The colour comes from [seed] (an address when there is one), so it is the same on every screen. */
@Composable
fun Letter(text: String, size: Dp, seed: String = text) {
    val t = AvatarTints[(seed.lowercase().hashCode() and 0x7fffffff) % AvatarTints.size]
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(t.fg),
        contentAlignment = Alignment.Center
    ) {
        // a bare address has no meaningful first letter
        if (text.startsWith("0x")) Icon(Ic.User, null, Modifier.size(size * 0.55f), tint = Dim.OnAccent)
        else Text(
            text.take(1).uppercase(),
            fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = Dim.OnAccent
        )
    }
}
