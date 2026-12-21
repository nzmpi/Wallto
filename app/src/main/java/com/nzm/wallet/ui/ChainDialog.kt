package com.nzm.wallet.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.dbs.ChainRepository
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Constants.SHAPE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ChainDialog(repo: ChainRepository, existing: Chain?, onDone: (Chain?) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var rpc by remember { mutableStateOf(existing?.rpcUrl ?: "") }
    var id by remember { mutableStateOf(existing?.chainId?.toString() ?: "") }
    var symbol by remember { mutableStateOf(existing?.symbol ?: "") }
    var explorer by remember { mutableStateOf(existing?.explorerUrl ?: "") }
    var testnet by remember { mutableStateOf(existing?.isTestnet ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun save() {
        busy = true
        error = null
        scope.launch {
            try {
                onDone(repo.saveChain(existing, name, rpc, id, symbol, explorer, testnet))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Failed"
                busy = false
            }
        }
    }

    SheetDialog(
        if (existing == null) "Add chain" else "Edit chain", { onDone(null) },
        buttons = {
            SheetButtons({ onDone(null) }, ::save, if (busy) "Saving…" else if (existing == null) "Add" else "Save", !busy)
        }
    ) {
        @Composable
        fun field(value: String, label: String, enabled: Boolean = true, number: Boolean = false, set: (String) -> Unit) =
            OutlinedTextField(
                value, set, label = { Text(label) }, singleLine = true, enabled = enabled, shape = SHAPE,
                keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
                modifier = Modifier.fillMaxWidth()
            )
        field(name, "Name") { name = it }
        field(id, "Chain ID", enabled = existing == null, number = true) { id = it }
        field(rpc, "RPC URL (https)") { rpc = it }
        field(symbol, "Currency symbol") { symbol = it }
        field(explorer, "Explorer URL (optional)") { explorer = it }
        SwitchRow("Testnet", testnet) { testnet = it }
        error?.let { Text(it, fontSize = 14.sp, color = Dim.Danger) }
    }
}
