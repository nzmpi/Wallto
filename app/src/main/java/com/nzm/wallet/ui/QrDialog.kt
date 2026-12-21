package com.nzm.wallet.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set

/** Receive sheet: wallet name, QR with the wallet's letter in the middle, grouped address, Copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrDialog(name: String, address: String, onDismiss: () -> Unit) {
    val qr = remember(address) { qrBitmap(address) }
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500.milliseconds); copied = false
        }
    }
    val bg by animateColorAsState(if (copied) Tint.Green.fg else Dim.Accent, label = "copy")
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Dim.Raised,
        contentColor = Dim.Ink,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Box(
                Modifier
                    .padding(top = 16.dp, bottom = 18.dp)
                    .size(248.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(QR_LIGHT)
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(qr, "QR code of $address", Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(QR_LIGHT)
                        .padding(5.dp),
                    contentAlignment = Alignment.Center
                ) { Letter(name, 42.dp) }
            }
            // 0x, then groups of 4; the ends are coloured so they are easy to compare
            val parts = listOf("0x") + address.removePrefix("0x").chunked(4)
            Text(
                buildAnnotatedString {
                    parts.forEachIndexed { i, t ->
                        val edge = i < 2 || i == parts.lastIndex
                        withStyle(SpanStyle(color = if (edge) Dim.Accent else Dim.Ink, fontWeight = if (edge) FontWeight.Bold else FontWeight.Medium)) { append(t) }
                        if (i < parts.lastIndex) append(" ")
                    }
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 18.sp,
                lineHeight = 26.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .semantics { contentDescription = address }
            )
            Button(
                onClick = {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("address", address))
                    copied = true
                },
                modifier = Modifier
                    .padding(top = 20.dp)
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = Dim.OnAccent)
            ) {
                Icon(if (copied) Ic.Check else Ic.Copy, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (copied) "Copied" else "Copy address", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private val QR_LIGHT = Color(0xFFF4F5F8)

private fun qrBitmap(text: String): ImageBitmap {
    // high error correction: the letter badge covers the middle
    val m = QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H, EncodeHintType.MARGIN to 0)
    )
    val bmp = createBitmap(m.width, m.height)
    for (x in 0 until m.width) for (y in 0 until m.height) {
        bmp[x, y] = if (m[x, y]) 0xFF14161B.toInt() else 0xFFF4F5F8.toInt()
    }
    return bmp.asImageBitmap()
}
