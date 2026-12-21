package com.nzm.wallet.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.dbs.Chain
import kotlinx.coroutines.CancellationException

@Composable
internal fun rememberTxResult(chain: Chain, hash: String?): String {
    val result by produceState("Pending...", chain.rpcUrl, hash) {
        val h = hash ?: return@produceState
        value = try {
            when (SendTx.waitForReceipt(chain.rpcUrl, h)) {
                true -> "Confirmed"
                false -> "FAILED (reverted)"
                null -> "Not mined yet. Check explorer."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Status unknown: ${e.message}"
        }
    }
    return result
}

internal fun openTx(activity: FragmentActivity, chain: Chain, hash: String) {
    openLink(activity, "${chain.explorerUrl ?: return}/tx/$hash")
}

internal fun openLink(activity: FragmentActivity, url: String) {
    try {
        activity.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(activity, "No app can open web links", Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun RowScope.TxSentButtons(
    activity: FragmentActivity,
    chain: Chain,
    hash: String,
    onDone: () -> Unit
) {
    if (chain.explorerUrl != null) {
        OutlineButton("Explorer", { openTx(activity, chain, hash) }, Modifier.weight(1f))
    }
    PrimaryButton("Done", onDone, Modifier.weight(1f))
}
