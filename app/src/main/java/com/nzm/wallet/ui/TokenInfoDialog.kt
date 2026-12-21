package com.nzm.wallet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.chain.Erc20
import com.nzm.wallet.dbs.Chain
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.storage.AssetIcon
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Helpers.fmt
import java.math.BigInteger
import kotlinx.coroutines.CancellationException

/** Details of a token, or of the network's own coin when [token] is null. */
@Composable
fun TokenInfoDialog(
    activity: FragmentActivity,
    vm: WalletViewModel,
    chain: Chain,
    token: Token?,
    owner: String,
    onSend: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    var tokenRaw by remember { mutableStateOf<BigInteger?>(null) }
    var balanceError by remember { mutableStateOf<String?>(null) }
    if (token != null) LaunchedEffect(token.address) {
        try {
            tokenRaw = Erc20.balanceOf(chain.rpcUrl, token.address, owner)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            balanceError = e.message ?: "error"
        }
    }
    val raw = if (token == null) vm.nativeBalance else tokenRaw
    val symbol = token?.symbol ?: chain.symbol
    val hide = vm.hideBalances

    AppSheet(onClose) {
        Row(
            Modifier.padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AssetIcon(chain, token, 46.dp, symbol.take(1).uppercase())
            Column(Modifier.weight(1f)) {
                Text(symbol, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(token?.name ?: chain.name, fontSize = 15.sp, color = Dim.Label, maxLines = 1)
            }
        }
        Kv(
            "Balance",
            when {
                hide -> "****"
                raw != null -> if (token == null) fmt(raw, chain, chain.decimals) else fmt(raw, token, token.decimals)
                balanceError != null -> "Unavailable"
                else -> "Loading…"
            },
            0.dp
        )
        balanceError?.let { Text(it, fontSize = 13.sp, color = Dim.Danger) }
        vm.fiat(token, raw)?.let { Kv("Value", if (hide) "****" else it, 0.dp) }
        NetworkRow(chain, 0.dp)
        Kv("Chain ID", chain.chainId.toString(), 0.dp)
        Kv("Decimals", (token?.decimals ?: chain.decimals).toString(), 0.dp)
        if (token == null) Kv("Type", "Native coin", 0.dp) else CopyKv("Contract", token.address)
        if (raw != null && !hide) CopyKv("Raw units", raw.toString())
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (chain.explorerUrl != null) OutlineButton(
                "Explorer",
                { openLink(activity, "${chain.explorerUrl}/address/${token?.address ?: owner}") },
                Modifier.weight(1f)
            )
            if (onSend != null) PrimaryButton("Send $symbol", onSend, Modifier.weight(1.6f))
        }
    }
}
