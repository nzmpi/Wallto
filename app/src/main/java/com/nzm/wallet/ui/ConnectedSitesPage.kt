package com.nzm.wallet.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Helpers.sanitize
import com.nzm.wallet.wc.WcService

@Composable
fun ConnectedSitesPage(activity: FragmentActivity, vm: WalletViewModel, onBack: () -> Unit) {
    val ready by WcService.ready.collectAsState()
    val sessions by WcService.sessions.collectAsState()
    var projectId by remember { mutableStateOf(WcService.projectId(activity)) }
    var idDialog by remember { mutableStateOf(false) }
    var toDisconnect by remember { mutableStateOf<String?>(null) }
    var pasteError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(ready) { if (ready) WcService.refreshSessions() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 24.dp + LocalNavPad.current)
    ) {
        PageHeader("Connected sites", onBack)
        Spacer(Modifier.height(12.dp))

        if (projectId == null) {
            Text(
                "To connect to sites, add a free Reown project ID (dashboard.reown.com), then restart the app once.",
                fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(horizontal = 6.dp)
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Add project ID", onClick = { idDialog = true })
        } else {
            if (sessions.isNotEmpty()) ListCard {
                sessions.forEach { s ->
                    val name = s.metaData?.name?.sanitize(80)?.ifBlank { null } ?: "Unknown site"
                    val url = s.metaData?.url?.sanitize(200).orEmpty()
                    val wallet = if (vm.wallets.size > 1) " · " + (vm.wallets.firstOrNull {
                        it.address.equals(WcService.accountOf(s), true)
                    }?.name ?: "Removed wallet") else ""
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SiteTile(name, url, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                url.removePrefix("https://").trimEnd('/') + wallet, fontSize = 13.sp, color = Dim.Mid,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { toDisconnect = s.topic }) {
                            Icon(Ic.Trash, "Disconnect $name", Modifier.size(22.dp), tint = Dim.Mid)
                        }
                    }
                }
            } else Text(
                "No connected sites.", fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(start = 6.dp)
            )
            Text(
                "To connect, scan the site's QR code or paste its link.", fontSize = 13.sp, color = Dim.Mid,
                modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 16.dp)
            )
            OutlineButton("Paste link", icon = Ic.Paste, iconTint = Dim.Accent, onClick = {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val text =
                    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                if (text.isNullOrBlank()) pasteError = "Clipboard is empty"
                else {
                    pasteError = null; WcService.pair(text)
                }
            })
            pasteError?.let {
                Text(it, fontSize = 14.sp, color = Dim.Danger, modifier = Modifier.padding(start = 6.dp, top = 10.dp))
            }
            if (!ready) Text(
                "Starting WalletConnect…", fontSize = 14.sp, color = Dim.Mid,
                modifier = Modifier.padding(start = 6.dp, top = 10.dp)
            )
        }
    }

    toDisconnect?.let { topic ->
        ConfirmDialog(
            "Disconnect site?", "The site loses access to your address. Nothing onchain changes.",
            "Disconnect",
            onConfirm = { WcService.disconnect(topic); toDisconnect = null },
            onDismiss = { toDisconnect = null }
        )
    }

    if (idDialog) ReownDialog(activity) { idDialog = false; projectId = WcService.projectId(activity) }
}
