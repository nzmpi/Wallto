package com.nzm.wallet.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.SecureFlagPolicy
import com.nzm.wallet.ui.theme.Dim

private var openSheets by mutableIntStateOf(0)
private var closingSheets by mutableIntStateOf(0)

/** Blurs a full-screen page while a sheet is open over it. Does nothing below Android 12. */
@Composable
fun Modifier.blurUnderSheet(): Modifier {
    val r by animateDpAsState(
        if (openSheets > 0) 10.dp else 0.dp,
        // clears while the sheet slides out, or at once when a button removed it without a slide
        if (openSheets > 0) tween(250) else if (closingSheets > 0) tween(80, easing = LinearOutSlowInEasing) else snap(), label = "sheetBlur"
    )
    return if (r > 0.dp) blur(r) else this
}

/** Background of secondary buttons: lighter inside a sheet, which is itself raised. */
val LocalSecondary = compositionLocalOf { Dim.Nav }

/** Floating bottom sheet: rounded on all sides, with a small gap to the screen edges. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    bottom: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // hidden is also the state before the first frame, so closing means: was shown, now on its way out
    var shown by remember { mutableStateOf(false) }
    if (sheet.targetValue != SheetValue.Hidden) shown = true
    val closing = shown && sheet.targetValue == SheetValue.Hidden
    DisposableEffect(closing) {
        if (closing) closingSheets++ else openSheets++
        onDispose { if (closing) closingSheets-- else openSheets-- }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = Color.Transparent,
        contentColor = Dim.Ink,
        scrimColor = Dim.Scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
        // sheets are separate windows: FLAG_SECURE on the activity does not cover them
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn)
    ) {
        CompositionLocalProvider(LocalSecondary provides Dim.SheetButton) {
            Column(
                Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(Dim.Raised)
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp)
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 14.dp)
                        .size(36.dp, 4.dp)
                        .background(Dim.Handle, RoundedCornerShape(2.dp))
                )
                // the buttons stay in view when the keyboard leaves little room
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
                if (bottom != null) Row(
                    Modifier.padding(top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), content = bottom
                )
            }
        }
    }
}

/** A sheet with a title, an optional line of text, content, and a row of buttons. */
@Composable
fun SheetDialog(
    title: String,
    onDismiss: () -> Unit,
    text: String? = null,
    buttons: @Composable RowScope.() -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null
) = AppSheet(onDismiss, buttons) {
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    if (!text.isNullOrEmpty()) Text(
        text, fontSize = 15.sp, color = Dim.Label, modifier = Modifier.padding(top = 6.dp)
    )
    if (content != null) Column(
        Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content
    )
}

/** Cancel and Save, plus an optional [extra] button ("Remove", "Reset") on the left. */
@Composable
fun RowScope.SheetButtons(
    onCancel: () -> Unit,
    onSave: () -> Unit,
    save: String = "Save",
    enabled: Boolean = true,
    extra: (@Composable RowScope.() -> Unit)? = null
) {
    extra?.invoke(this)
    OutlineButton("Cancel", onCancel, Modifier.weight(1f))
    PrimaryButton(save, onSave, Modifier.weight(if (extra == null) 1.4f else 1.2f), enabled = enabled)
}
