package com.nzm.wallet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzm.wallet.chain.Erc20
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.dbs.TokenRepository
import com.nzm.wallet.storage.AssetIcon
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Constants.SHAPE
import com.nzm.wallet.utils.Helpers.isValidAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.web3j.crypto.Keys

@Composable
fun TokenDialog(chain: Chain, repo: TokenRepository, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<Token?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val f = found

    fun next() {
        busy = true
        error = null
        scope.launch {
            try {
                if (f == null) {
                    val input = address.trim()
                    require(isValidAddress(input)) { "Invalid contract address or checksum" }
                    repo.get(chain.chainId, Keys.toChecksumAddress(input))?.let {
                        throw IllegalArgumentException("Already added: ${it.symbol} (${it.name})")
                    }
                    found = Erc20.fetchInfo(chain.rpcUrl, chain.chainId, input)
                } else {
                    repo.add(f)
                    onClose()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Failed"
            } finally {
                busy = false
            }
        }
    }

    SheetDialog(
        "Add token", onClose, "On ${chain.name}",
        buttons = {
            OutlineButton(if (f != null) "Back" else "Cancel", { if (f != null) found = null else onClose() }, Modifier.weight(1f))
            PrimaryButton(
                if (busy) "Working…" else if (f == null) "Look up" else "Add",
                onClick = { next() },
                enabled = !busy && (f != null || address.isNotBlank()),
                modifier = Modifier.weight(1.4f)
            )
        }
    ) {
        if (f == null) OutlinedTextField(
            address, { address = it.trim(); error = null }, label = { Text("Token contract address") },
            modifier = Modifier.fillMaxWidth(), shape = SHAPE
        ) else Column {
            Row(
                Modifier.padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AssetIcon(chain, f, 46.dp, f.symbol.take(1).uppercase())
                Column {
                    Text(f.symbol, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(f.name, fontSize = 15.sp, color = Dim.Label)
                }
            }
            Kv("Decimals", f.decimals.toString(), 0.dp)
            CopyBlock("Contract", f.address)
            Notice("Anyone can create a token with any name. Check this address on the project's official site.", Tint.Red)
        }
        error?.let { Text(it, fontSize = 14.sp, color = Dim.Danger) }
    }
}
