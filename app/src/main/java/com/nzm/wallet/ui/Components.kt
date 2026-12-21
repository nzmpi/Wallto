package com.nzm.wallet.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.chain.Batch
import com.nzm.wallet.chain.BatchItem
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.dbs.WalletRow
import com.nzm.wallet.storage.ChainIcon
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Helpers.sanitize
import com.nzm.wallet.utils.Helpers.shortAddress
import com.nzm.wallet.wc.WcService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.web3j.crypto.Credentials
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Dim.Line)
    )
}

@Composable
fun ScreenTitle(text: String) {
    Text(
        text,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .wrapContentHeight(Alignment.CenterVertically)
    )
}

@Composable
fun SectionLabel(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid)
}

@Composable
fun TabHeader(title: String, chain: Chain?, onChainMenu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ScreenTitle(title)
        if (chain != null) {
            ChainChip(chain, onChainMenu)
        }
    }
}

@Composable
fun PageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
            Icon(Ic.ChevronLeft, "Back", Modifier.size(24.dp))
        }
        Box(Modifier.offset(x = (-12).dp)) { ScreenTitle(title) }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(22.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Dim.Accent,
            contentColor = Dim.OnAccent,
            disabledContainerColor = Dim.Raised,
            disabledContentColor = Dim.Mid
        )
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: androidx.compose.ui.graphics.Color = Dim.Ink
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(22.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Dim.Nav, contentColor = Dim.Ink)
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = iconTint)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChainChip(chain: Chain, onClick: () -> Unit) {
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Row(
        Modifier
            .height(48.dp)
            .menuAnchor { bounds = it }
            .clip(RoundedCornerShape(24.dp))
            .background(Dim.Chip)
            .clickable(role = Role.Button) { MenuAnchor.chain = bounds; onClick() }
            .padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChainIcon(chain, 28.dp)
        Text(
            chain.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
            modifier = Modifier
                .weight(1f, fill = false)
                .basicMarquee(iterations = Int.MAX_VALUE)
        )
        Icon(Ic.ChevronDown, "Switch network", Modifier.size(16.dp), tint = Dim.Mid)
    }
}

/** Name shown in the header: ENS, else your own name, else short address. */
fun WalletViewModel.walletLabel(address: String): String {
    val custom = activeWallet?.name?.takeIf { !Regex("Wallet \\d+").matches(it) }
    return ensName ?: custom ?: shortAddress(address)
}

@Composable
fun WalletChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Row(
        modifier
            .height(48.dp)
            .menuAnchor { bounds = it }
            .clip(RoundedCornerShape(24.dp))
            .background(Dim.Chip)
            .clickable(role = Role.Button) { MenuAnchor.wallet = bounds; onClick() }
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Letter(label, 32.dp)
        Text(
            label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
            modifier = Modifier
                .weight(1f, fill = false)
                .basicMarquee(iterations = Int.MAX_VALUE)
        )
        Icon(Ic.ChevronDown, "Switch wallet", Modifier.size(16.dp), tint = Dim.Mid)
    }
}

@Composable
fun RefreshButton(spinning: Boolean, onClick: () -> Unit) {
    val angle = if (spinning) {
        val t = rememberInfiniteTransition(label = "spin")
        t.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "angle"
        ).value
    } else 0f
    IconButton(onClick = onClick) {
        Icon(
            Ic.Refresh, "Refresh", Modifier
                .size(20.dp)
                .rotate(angle), tint = Dim.Mid
        )
    }
}

@Composable
fun HideBalancesButton(hidden: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (hidden) Ic.EyeOff else Ic.Eye,
            if (hidden) "Show balances" else "Hide balances",
            Modifier.size(22.dp),
            tint = Dim.Mid
        )
    }
}

@Composable
fun AssetRow(
    initial: String,
    icon: (@Composable () -> Unit)? = null,
    title: String,
    subtitle: String,
    amount: String,
    fiat: String?,
    native: Boolean = false,
    modifier: Modifier = Modifier,
    valueModifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val base = modifier
        .fillMaxWidth()
        .height(64.dp)
        .clip(RoundedCornerShape(20.dp))
    Row(
        (if (onClick != null) base.clickable(onClick = onClick) else base).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) icon() else {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (native) Dim.Ink else Dim.Avatar),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    initial,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (native) Dim.OnAccent else Dim.Ink
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 13.sp, color = Dim.Mid, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(valueModifier, horizontalAlignment = Alignment.End) {
            Text(amount, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            if (fiat != null) Text(fiat, fontSize = 13.sp, color = Dim.Mid)
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    icon: ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Dim.Nav)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = iconTint)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Fades and lifts a list row in, a little later for each [index]. */
@Composable
fun Modifier.riseIn(index: Int): Modifier {
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((40L * index.coerceAtMost(5)).milliseconds)
        a.animateTo(1f, tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 10.dp.toPx()
    }
}

@Composable
fun SettingsRow(
    label: String,
    value: String? = null,
    danger: Boolean = false,
    icon: ImageVector? = null,
    tint: com.nzm.wallet.ui.theme.Tint = com.nzm.wallet.ui.theme.Tint.Blue,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.bg),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(19.dp), tint = tint.fg) }
        Text(
            label,
            fontSize = 16.sp,
            fontWeight = if (danger) FontWeight.SemiBold else FontWeight.Medium,
            color = if (danger) Dim.Danger else Dim.Ink,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (value != null) Text(value, fontSize = 14.sp, color = Dim.Mid, maxLines = 1)
        if (!danger) Icon(Ic.ChevronRight, null, Modifier.size(16.dp), tint = Dim.Mid)
    }
}

/** Rows grouped on one rounded card, optionally under a small heading. */
@Composable
fun ListCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (title != null) Text(
        title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid,
        modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 8.dp)
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Dim.Card)
            .padding(6.dp),
        content = content
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = Dim.Danger
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun batchLineText(vm: WalletViewModel, b: BatchItem): String {
    val who = b.name ?: rememberParty(vm, b.recipient ?: b.to).main
    return "${b.line} ${b.link} $who"
}

/**
 * The requesting site: letter tile, name and URL. The site picks its own name, so only a
 * verified URL gets the green check; an unverified one is shown in red.
 */
@Composable
internal fun SiteCard(name: String?, url: String?, verified: Boolean, onClick: () -> Unit) {
    val shown = name?.sanitize(80)?.ifBlank { null } ?: "Unknown site"
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Dim.Card)
            .clickable(onClickLabel = "Domain check", onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Letter(shown, 46.dp)
        Column(Modifier.weight(1f)) {
            Text(
                shown, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                color = if (verified) Dim.Ink else Dim.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(url ?: "", fontSize = 14.sp, color = Dim.Mid, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val t = if (verified) com.nzm.wallet.ui.theme.Tint.Green else com.nzm.wallet.ui.theme.Tint.Red
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(t.bg)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(if (verified) Ic.Check else Ic.Warn, null, Modifier.size(14.dp), tint = t.fg)
            Text(if (verified) "Verified" else "Unverified", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = t.fg)
        }
    }
}

/** Red card with a warning icon, for anything that should stop the user. */
@Composable
fun WarnCard(text: String) {
    val t = com.nzm.wallet.ui.theme.Tint.Red
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(t.bg)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Ic.Warn, null, Modifier.size(20.dp), tint = t.fg)
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = t.fg)
    }
}

/** Two or more options in a pill, with the picked one on a sliding highlight. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Dim.Card)
            .padding(4.dp)
    ) {
        val w = maxWidth / options.size
        val x by androidx.compose.animation.core.animateDpAsState(
            w * selected, androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 500f), label = "seg"
        )
        Box(
            Modifier
                .offset(x = x)
                .width(w)
                .fillMaxHeight()
                .clip(RoundedCornerShape(20.dp))
                .background(Dim.RaisedSelected)
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            options.forEachIndexed { i, o ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .selectable(i == selected, role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        o, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = if (i == selected) Dim.Ink else Dim.Mid
                    )
                }
            }
        }
    }
}

/** History note for a batch: a title line, then one line per call (Activity lists them). */
fun batchNote(lines: List<String>): String =
    (listOf("Batch of ${lines.size} call${if (lines.size == 1) "" else "s"}") + lines).joinToString("\n").take(4000)

/** True when [account] is delegated on [chain] to a contract that runs ERC-7821 batches. */
@Composable
fun rememberBatchSupport(chain: Chain?, account: String): Boolean {
    var ok by remember(chain?.chainId, account) { mutableStateOf(false) }
    LaunchedEffect(chain?.chainId, account) {
        ok = false
        if (chain == null) return@LaunchedEffect
        ok = try {
            Batch.status(chain, account).supportsBatch
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
    return ok
}

@Composable
internal fun WcSiteHeader(
    name: String?,
    url: String?,
    verified: Boolean,
    warn: String,
    blocked: Boolean,
    otherWallet: String?,
    onDisconnect: () -> Unit
) {
    var info by remember { mutableStateOf(false) }
    val siteUrl = url?.sanitize(200)

    SiteCard(name, siteUrl, verified) { info = true }
    if (blocked) WarnCard(warn)
    if (otherWallet != null) WarnCard("Not your active wallet. This will be signed by $otherWallet.")
    // a site can queue requests faster than you reject them: this ends the session and drops them all
    Text(
        "Disconnect this site",
        fontSize = 14.sp,
        color = Dim.Accent,
        modifier = Modifier
            .clickable(onClick = onDisconnect)
            .padding(vertical = 4.dp)
    )

    if (info) {
        AlertDialog(
            onDismissRequest = { info = false },
            title = { Text("Domain check") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(warn, color = if (blocked || !verified) Dim.Danger else TxOk)
                    Text("Site says: ${siteUrl ?: "unknown"}", fontSize = 14.sp, color = Dim.Mid)
                }
            },
            confirmButton = { TextButton(onClick = { info = false }) { Text("Close") } }
        )
    }
}

@Stable
class BusyRunner(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun launch(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Failed"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun rememberBusyRunner(): BusyRunner {
    val scope = rememberCoroutineScope()
    return remember { BusyRunner(scope) }
}

@Stable
class SessionSigner(
    val address: String?,
    val row: WalletRow?,
    val isActive: Boolean,
    private val vault: Vault,
    private val activity: FragmentActivity
) {
    val otherWallet: String?
        get() = if (row != null && address != null && !isActive)
            "${row.name} (${shortAddress(address)})" else null

    suspend fun <T> sign(block: suspend (Credentials) -> T): T {
        val r = row ?: error("Wallet not found")
        val a = address ?: error("Wallet not found")
        return vault.withCredentials(activity, r.id) { c ->
            check(c.address.equals(a, ignoreCase = true)) {
                "Wallet key does not match the site's account"
            }
            block(c)
        }
    }
}

@Composable
fun rememberSessionSigner(
    vm: WalletViewModel,
    vault: Vault,
    activity: FragmentActivity,
    address: String,
    topic: String,
    key: Any
): SessionSigner {
    val signer by produceState(WcService.sessionAddress(topic), key) {
        var tries = 0
        while (value == null && tries < 10) {
            delay(300.milliseconds)
            value = WcService.sessionAddress(topic)
            tries++
        }
    }
    val s = signer
    val row = vm.wallets.firstOrNull { it.address.equals(s, ignoreCase = true) }
        ?: if (s != null && s.equals(address, ignoreCase = true)) vm.activeWallet else null
    val active = s != null && s.equals(address, ignoreCase = true)
    return SessionSigner(s, row, active, vault, activity)
}