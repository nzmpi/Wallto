package com.nzm.wallet.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.storage.ChainIcon
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Helpers.shortAddress
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

// ---------- headers ----------

@Composable
fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Dim.Chip)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, description, Modifier.size(22.dp)) }
}

/** Close on the left, title in the middle: reviews and site requests. */
@Composable
fun ReviewHeader(title: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart)) { RoundIcon(Ic.Close, "Close", onClose) }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Back, title and the network this page works on. The network is a button only with [onChain]. */
@Composable
fun FlowHeader(title: String, chain: Chain, onChain: (() -> Unit)? = null, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RoundIcon(Ic.ChevronLeft, "Back", onBack)
        // the title shrinks instead of being cut; the network name gives way first
        Text(
            title, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1.2f),
            autoSize = TextAutoSize.StepBased(9.sp, 20.sp)
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (onChain != null) ChainChip(chain, onChain)
            else Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChainIcon(chain, 24.dp)
                Text(
                    chain.name, fontSize = 15.sp, color = Dim.Mid, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ---------- the ticket ----------

/** One card with a perforated line: what happens on top, the details below. */
@Composable
fun Ticket(top: @Composable ColumnScope.() -> Unit, details: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Dim.Ticket)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = top
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .height(24.dp)
        ) {
            val r = size.height / 2
            drawCircle(Dim.Bg, r, Offset(0f, r))
            drawCircle(Dim.Bg, r, Offset(size.width, r))
            drawLine(
                Dim.Outline, Offset(r * 1.8f, r), Offset(size.width - r * 1.8f, r), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
            content = details
        )
    }
}

/** Big centred amount with a small label above and a line below. */
@Composable
fun Hero(label: String, amount: String, sub: String? = null, danger: Boolean = false) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 15.sp, color = Dim.Mid)
        Text(
            amount,
            fontSize = if (amount.length > 16) 28.sp else 40.sp,
            lineHeight = if (amount.length > 16) 34.sp else 46.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp,
            color = if (danger) Dim.Danger else Dim.Ink, textAlign = TextAlign.Center
        )
        if (!sub.isNullOrEmpty()) Text(sub, fontSize = 16.sp, color = Dim.Mid, textAlign = TextAlign.Center)
    }
}

/** From → To, side by side. */
@Composable
internal fun Parties(from: Party, to: Party, toLabel: String = "To") {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalAlignment = Alignment.Top
    ) {
        PartyCell("From", from, Alignment.Start, Modifier.weight(1f))
        Canvas(
            Modifier
                .padding(horizontal = 8.dp)
                .size(50.dp, 36.dp)
        ) {
            val y = size.height / 2
            val a = 7.dp.toPx()
            val w = 2.dp.toPx()
            drawLine(Dim.Accent, Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
            drawLine(Dim.Accent, Offset(size.width - a, y - a), Offset(size.width, y), w, StrokeCap.Round)
            drawLine(Dim.Accent, Offset(size.width - a, y + a), Offset(size.width, y), w, StrokeCap.Round)
        }
        PartyCell(toLabel, to, Alignment.End, Modifier.weight(1f))
    }
}

@Composable
private fun PartyCell(label: String, p: Party, align: Alignment.Horizontal, modifier: Modifier) {
    Column(modifier, horizontalAlignment = align) {
        AddressIcon(p.address, 36.dp)
        Text(label, fontSize = 13.sp, color = Dim.Mid, modifier = Modifier.padding(top = 6.dp))
        Text(p.main, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        p.sub?.let { Text(it, fontSize = 13.sp, color = Dim.Mid, maxLines = 1) }
    }
}

/** Tinted note inside a card. */
@Composable
fun Notice(text: String, tint: Tint = Tint.Amber) {
    Text(
        text, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = tint.fg,
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tint.bg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    )
}

/** Colour of a batch call by what it does. */
fun callTint(line: String) = when {
    line.startsWith("Approve") -> Tint.Amber
    line.startsWith("Send") -> Tint.Blue
    else -> Tint.Violet
}

@Composable
fun CallNumber(n: Int, line: String, size: Dp = 26.dp) {
    val t = callTint(line)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(t.bg),
        contentAlignment = Alignment.Center
    ) { Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = t.fg) }
}

// ---------- rows ----------

/** Label on the left, any value on the right. [pad] is 0 in a sheet, which has its own padding. */
@Composable
fun KvRow(label: String, pad: Dp = 12.dp, value: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = pad)
            .heightIn(min = 40.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = Dim.Label)
        Spacer(Modifier.width(16.dp))
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            content = value
        )
    }
}

@Composable
fun Kv(label: String, value: String, pad: Dp = 12.dp, color: Color = Dim.Ink) = KvRow(label, pad) {
    Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.End)
}

@Composable
fun NetworkRow(chain: Chain, pad: Dp = 12.dp, label: String = "Network") = KvRow(label, pad) {
    ChainIcon(chain, 24.dp)
    Spacer(Modifier.width(8.dp))
    Text(chain.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    if (chain.isTestnet) Text("  testnet", fontSize = 13.sp, color = Dim.Mid)
}

/** Small label with a long value under it. */
@Composable
fun Exact(label: String, value: String, mono: Boolean = true) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, fontSize = 13.sp, color = Dim.Mid)
        if (mono) TxMono(value) else Text(value, fontSize = 14.sp)
    }
}

@Composable
fun Pill(text: String, tint: Tint) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tint.fg,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.bg)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

// ---------- tap to copy ----------

/** Copies [value] when tapped; [content] gets the icon, which turns into a check for a moment. */
@Composable
private fun Copying(label: String, value: String, content: @Composable (copy: () -> Unit, icon: @Composable () -> Unit) -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500.milliseconds); copied = false
        }
    }
    val pop by animateFloatAsState(if (copied) 1f else 0f, spring(dampingRatio = 0.4f), label = "pop")
    content({
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(label, value))
        copied = true
    }) {
        Icon(
            if (copied) Ic.Check else Ic.Copy, if (copied) "Copied" else "Copy $label",
            Modifier
                .size(20.dp)
                .graphicsLayer { scaleX = 1f + 0.25f * pop; scaleY = 1f + 0.25f * pop },
            tint = if (copied) Tint.Green.fg else Dim.Mid
        )
    }
}

@Composable
fun CopyButton(label: String, value: String) = Copying(label, value) { copy, icon -> IconButton(copy) { icon() } }

/** Tap anywhere on the row to copy [value]. */
@Composable
private fun CopyRow(
    label: String, value: String, pad: Dp, content: @Composable RowScope.() -> Unit
) = Copying(label, value) { copy, icon ->
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = "Copy $label", onClick = copy)
            .padding(horizontal = pad)
            .heightIn(min = 40.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        content()
        icon()
    }
}

/** One line: label, then the value in mono. */
@Composable
fun CopyKv(label: String, value: String) = CopyRow(label, value, 0.dp) {
    Text(label, fontSize = 15.sp, color = Dim.Label)
    Text(
        value, fontSize = 12.5.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1f)
    )
}

/** Label above a long value, such as a hash. */
@Composable
fun CopyBlock(label: String, value: String, pad: Dp = 0.dp) = CopyRow(label, value, pad) {
    Column(Modifier.weight(1f)) {
        Text(label, fontSize = 13.sp, color = Dim.Mid)
        Text(value, fontSize = 12.5.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace)
    }
}

/** Avatar, role and name, with the short address; copies the full one. */
@Composable
internal fun CopyParty(label: String, p: Party) = CopyRow("$label address", p.address, 0.dp) {
    AddressIcon(p.address, 36.dp)
    Column(Modifier.weight(1f)) {
        Text(label, fontSize = 13.sp, color = Dim.Mid)
        Text(p.main, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (p.sub != null) Text(shortAddress(p.address), fontSize = 13.sp, color = Dim.Mid)
}

// ---------- sent ----------

/** The ticket after sending. The badge follows [result]: waiting, confirmed or failed. */
@Composable
internal fun SentTicket(
    chain: Chain, result: String, hash: String,
    amount: String, sub: String?, from: Party? = null, to: Party? = null, toLabel: String = "To"
) {
    val tint = when {
        result == "Confirmed" -> Tint.Green
        result.startsWith("FAILED") -> Tint.Red
        else -> Tint.Amber
    }
    Box(Modifier.padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.padding(top = 44.dp)) {
            Ticket(
                top = {
                    Spacer(Modifier.height(36.dp))
                    Hero("Sent", amount, sub)
                    if (from != null && to != null) Parties(from, to, toLabel)
                }
            ) {
                NetworkRow(chain)
                KvRow("Status") {
                    Pill(
                        when {
                            result.startsWith("FAILED") -> "Failed (reverted)"
                            result == "Pending..." -> "Pending"
                            else -> result
                        }, tint
                    )
                }
                CopyBlock("Transaction hash", hash, 12.dp)
            }
        }
        val pulse by rememberInfiniteTransition(label = "wait")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(1400)), label = "w")
        Box(
            Modifier
                .size(88.dp)
                .drawBehind {
                    if (tint == Tint.Amber) drawCircle(
                        tint.fg.copy(alpha = 0.5f * (1f - pulse)), size.minDimension / 2 * (1f + 0.25f * pulse)
                    )
                }
                .clip(CircleShape)
                .background(tint.fg),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                tint,
                transitionSpec = {
                    (scaleIn(spring(dampingRatio = 0.45f, stiffness = 300f), 0.3f) + fadeIn()) togetherWith fadeOut()
                },
                label = "badge"
            ) {
                Icon(
                    when (it) {
                        Tint.Green -> Ic.Check; Tint.Red -> Ic.Close; else -> Ic.Clock
                    },
                    null, Modifier.size(42.dp), tint = Dim.OnAccent
                )
            }
        }
    }
}
