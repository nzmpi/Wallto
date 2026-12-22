package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzm.wallet.chain.Ens
import com.nzm.wallet.chain.Fee
import com.nzm.wallet.chain.TxPlan
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Constants.SHAPE
import com.nzm.wallet.utils.Helpers.shortAddress
import java.math.BigDecimal
import java.math.BigInteger
import kotlinx.coroutines.CancellationException

/** Shared by the WalletConnect request page and the Send review page. */
internal val TxOk = Color(0xFF4CC38A)
private val DEFAULT_NAME = Regex("Wallet \\d+")

/** [main] is the best name known, [sub] the short address when that name is not already it. */
internal class Party(val main: String, val sub: String?, val address: String)

/** ENS name, else your own name for it (wallet or contact), else short address. */
@Composable
internal fun rememberParty(vm: WalletViewModel, address: String): Party {
    val rpc = vm.ensRpc
    val cached = if (address.equals(vm.address, ignoreCase = true)) vm.ensName else null
    val looked by produceState<String?>(null, address, rpc) {
        value = if (rpc == null) null else try {
            Ens.reverse(rpc, address)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    val own = vm.wallets.firstOrNull { it.address.equals(address, true) }?.name
        ?.takeIf { !DEFAULT_NAME.matches(it) }
    val contact = vm.contacts.firstOrNull { it.address.equals(address, true) }?.name
    val short = shortAddress(address)
    val main = cached ?: looked ?: own ?: contact ?: short
    return Party(main, if (main == short) null else short, address)
}

/** The saved tokens of every network, null while they load. */
@Composable
internal fun rememberAllTokens(vm: WalletViewModel): List<Token>? =
    remember(vm) { vm.tokenDao.observeAll() }.collectAsState(null).value

@Composable
internal fun TxCard(
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = Dim.Card,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .then(modifier)
            .background(color)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        content = content
    )
}

@Composable
internal fun TxMono(text: String) {
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Dim.Ink)
}

internal fun gwei(w: BigInteger) =
    BigDecimal(w).movePointLeft(9).stripTrailingZeros().toPlainString()

/** Plain gwei digits ("1e3" or "-1" give null). Zero is allowed: a 0 tip is normal on many L2s. */
internal fun weiOf(gweiText: String): BigInteger? =
    gweiText.trim().takeIf { GWEI_TEXT.matches(it) }?.replace(',', '.')?.toBigDecimal()
        ?.movePointRight(9)?.toBigInteger()

private val GWEI_TEXT = Regex("\\d+([.,]\\d*)?|[.,]\\d+")

@Composable
internal fun TxFeeDialog(plan: TxPlan, base: TxPlan, onSave: (Fee) -> Unit, onDismiss: () -> Unit) {
    val f = plan.fee
    var max by remember {
        mutableStateOf(
            when (f) {
                is Fee.Eip1559 -> gwei(f.maxFeePerGas)
                is Fee.Legacy -> gwei(f.gasPrice)
            }
        )
    }
    var tip by remember {
        mutableStateOf((f as? Fee.Eip1559)?.let { gwei(it.maxPriorityFeePerGas) } ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    fun save() {
        val m = weiOf(max)?.takeIf { it.signum() > 0 }
        if (m == null) {
            error = "Enter a valid number above 0"; return
        }
        if (f !is Fee.Eip1559) return onSave(Fee.Legacy(m))
        val t = weiOf(tip)
        when {
            t == null -> error = "Enter a valid priority fee"
            t > m -> error = "Priority fee cannot be above max fee"
            else -> onSave(Fee.Eip1559(m, t))
        }
    }
    SheetDialog(
        "Network fee", onDismiss, "In gwei. A low fee may be slow.",
        buttons = {
            SheetButtons(onDismiss, ::save, extra = if (plan.fee == base.fee) null else {
                { OutlineButton("Reset", { onSave(base.fee) }, Modifier.weight(1f)) }
            })
        }
    ) {
        OutlinedTextField(
            max, { max = it; error = null }, singleLine = true, keyboardOptions = numeric,
            label = { Text(if (f is Fee.Eip1559) "Max fee per gas" else "Gas price") },
            modifier = Modifier.fillMaxWidth(), shape = SHAPE
        )
        if (f is Fee.Eip1559) OutlinedTextField(
            tip, { tip = it; error = null }, singleLine = true, keyboardOptions = numeric,
            label = { Text("Priority fee") }, modifier = Modifier.fillMaxWidth(), shape = SHAPE
        )
        error?.let { Text(it, color = Dim.Danger, fontSize = 14.sp) }
    }
}

@Composable
internal fun TxNonceDialog(
    current: BigInteger,
    onSave: (BigInteger) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(current.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    SheetDialog(
        "Nonce", onDismiss, "Change only to replace a stuck transaction.",
        buttons = {
            SheetButtons(onDismiss, {
                val n = text.toBigIntegerOrNull()
                if (n == null) error = "Enter a number" else onSave(n)
            })
        }
    ) {
        OutlinedTextField(
            text, { text = it.filter(Char::isDigit); error = null }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(), shape = SHAPE
        )
        error?.let { Text(it, color = Dim.Danger, fontSize = 14.sp) }
    }
}

@Composable
internal fun TxGasDialog(
    current: BigInteger,
    base: BigInteger,
    onSave: (BigInteger) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(current.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    SheetDialog(
        "Gas limit", onDismiss, "Estimated: $base",
        buttons = {
            SheetButtons(
                onDismiss,
                {
                    val n = text.toBigIntegerOrNull()
                    when {
                        n == null -> error = "Enter a number"
                        n < BigInteger.valueOf(21_000) -> error = "Minimum is 21000"
                        else -> onSave(n)
                    }
                },
                extra = if (current == base) null else {
                    { OutlineButton("Reset", { onSave(base) }, Modifier.weight(1f)) }
                }
            )
        }
    ) {
        OutlinedTextField(
            text, { text = it.filter(Char::isDigit); error = null }, singleLine = true, shape = SHAPE,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        val n = text.toBigIntegerOrNull()
        if (n != null && n < base) Text(
            "Below the estimate. It will probably fail.", color = Dim.Danger, fontSize = 14.sp
        )
        error?.let { Text(it, color = Dim.Danger, fontSize = 14.sp) }
    }
}
