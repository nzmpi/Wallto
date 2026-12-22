package com.nzm.wallet.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.nzm.wallet.ui.theme.Dim

@Composable
internal fun TxPage(
    onDismiss: () -> Unit,
    bottom: @Composable RowScope.() -> Unit,
    error: String? = null, // shown above the buttons, so it is in view wherever the page is scrolled
    step: Int = 0, // a later step starts at the top of the page
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val scroll = rememberScrollState()
    LaunchedEffect(step) { if (step > 0) scroll.scrollTo(0) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = Dim.Bg, contentColor = Dim.Ink) {
            Column(
                Modifier
                    .fillMaxSize()
                    .blurUnderSheet()
                    .systemBarsPadding()
                    .imePadding()
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(scroll)
                        .padding(horizontal = 16.dp)
                        .padding(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content
                )
                if (error != null) Text(
                    error, fontSize = 14.sp, color = Dim.Danger,
                    modifier = Modifier
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp)
                        .heightIn(max = 120.dp)
                        .verticalScroll(rememberScrollState())
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    content = bottom
                )
            }
            Box(Modifier.fillMaxSize(), content = overlay)
        }
    }
}

/** "Advanced details", closed until tapped. */
@Composable
internal fun TxAdvanced(label: String = "Advanced details", content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "adv")
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { open = !open }
                .padding(horizontal = 12.dp)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 15.sp, color = Dim.Label, modifier = Modifier.weight(1f))
            Icon(
                Ic.ChevronDown, if (open) "Hide" else "Show",
                Modifier
                    .size(18.dp)
                    .rotate(turn),
                tint = Dim.Mid
            )
        }
        AnimatedVisibility(open) { Column(content = content) }
    }
}
