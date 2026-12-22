package com.nzm.wallet.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import com.nzm.wallet.ui.theme.Tint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.storage.SavedContract
import com.nzm.wallet.storage.SavedContracts
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Helpers.shortAddress

private class CallSession(val saved: SavedContract?)

@Composable
fun ContractsScreen(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    address: String,
    onChainMenu: () -> Unit
) {
    LaunchedEffect(Unit) {
        SavedContracts.load(activity)
    }

    var session by remember { mutableStateOf<CallSession?>(null) }
    var toRemove by remember { mutableStateOf<SavedContract?>(null) }
    val chain = vm.selected
    val saved = SavedContracts.items
    var batch by remember { mutableStateOf(false) }
    val batchOk = rememberBatchSupport(chain, address)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = LocalNavPad.current)
            .padding(top = 12.dp, bottom = 24.dp)
    ) {
        TabHeader("Contracts", chain, onChainMenu)
        Spacer(Modifier.height(24.dp))
        PrimaryButton(
            "New call",
            onClick = { session = CallSession(null) },
            icon = Ic.Plus,
            enabled = chain != null,
            modifier = Modifier.height(60.dp)
        )
        if (batchOk) {
            Spacer(Modifier.height(10.dp))
            OutlineButton("Batch transaction", onClick = { batch = true }, icon = Ic.Rows, iconTint = Tint.Violet.fg)
        }
        Text(
            "Saved contracts", fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 6.dp, top = 28.dp, bottom = 8.dp)
        )
        if (saved.isEmpty()) {
            Text(
                "Save a contract from the call screen. It stays here with its ABI.",
                fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(start = 6.dp)
            )
        } else Column(
            Modifier
                .clip(RoundedCornerShape(26.dp))
                .background(Dim.Card)
                .padding(6.dp)
        ) {
            saved.forEachIndexed { i, c ->
                val cName =
                    vm.chains.firstOrNull { it.chainId == c.chainId }?.name ?: "Chain ${c.chainId}"
                Row(
                    Modifier
                        .riseIn(i)
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            if (vm.selected?.chainId != c.chainId) vm.selectChain(c.chainId)
                            session = CallSession(c)
                        }
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Tint.Violet.bg),
                        contentAlignment = Alignment.Center
                    ) { Icon(Ic.Code, null, Modifier.size(20.dp), tint = Tint.Violet.fg) }
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            shortAddress(c.address) + " · " + cName,
                            fontSize = 13.sp, color = Dim.Mid, maxLines = 1
                        )
                    }
                    if (c.abi != null) Text(
                        "ABI", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tint.Violet.fg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Tint.Violet.bg)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    IconButton(onClick = { toRemove = c }) {
                        Icon(Ic.Trash, "Remove ${c.name}", Modifier.size(20.dp), tint = Dim.Mid)
                    }
                }
            }
        }
    }

    toRemove?.let { c ->
        ConfirmDialog(
            title = "Remove ${c.name}?",
            text = "Only removes it from this list on this phone.",
            confirmLabel = "Remove",
            onConfirm = {
                SavedContracts.remove(c.id)
                vm.offerUndo("Removed ${c.name}") { SavedContracts.add(c.chainId, c.address, c.name, c.abi) }
                toRemove = null
            },
            onDismiss = { toRemove = null }
        )
    }

    val s = session
    if (s != null && chain != null && (s.saved == null || s.saved.chainId == chain.chainId)) {
        key(s) {
            ContractDialog(activity, vault, vm, chain, address, s.saved) { sent ->
                session = null
                if (sent) vm.refresh()
            }
        }
    }
    if (batch && chain != null) {
        BatchDialog(activity, vault, vm, chain, address) { sent ->
            batch = false
            if (sent) vm.refresh()
        }
    }
}
