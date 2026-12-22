package com.nzm.wallet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import com.nzm.wallet.ui.theme.Tint
import android.content.ClipboardManager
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.chain.BatchItem
import com.nzm.wallet.chain.Ens
import com.nzm.wallet.chain.Erc20
import com.nzm.wallet.chain.SendTx
import com.nzm.wallet.chain.TxPlan
import com.nzm.wallet.dbs.Contact
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.storage.AssetIcon
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.utils.Constants.ZERO
import com.nzm.wallet.utils.Helpers.fmt
import com.nzm.wallet.utils.Helpers.formatUnits
import com.nzm.wallet.utils.Helpers.isValidAddress
import com.nzm.wallet.utils.Helpers.parseAmount
import com.nzm.wallet.utils.Helpers.shortAddress
import com.nzm.wallet.utils.Helpers.shortAmount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.web3j.crypto.Keys
import org.web3j.utils.Numeric
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SendScreen(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    from: String,
    initialToken: Token?,
    initialTo: String = "",
    onClose: (sent: Boolean) -> Unit
) {
    val chain = vm.selected ?: return
    val scope = rememberCoroutineScope()

    var tokenAddr by remember { mutableStateOf(initialToken?.address) }
    val token = vm.tokens.firstOrNull { it.address == tokenAddr }
    val symbol = token?.symbol ?: chain.symbol
    val decimals = token?.decimals ?: chain.decimals
    val balance: BigInteger? =
        if (token == null) vm.nativeBalance else vm.tokenBalances[token.address]

    var to by remember { mutableStateOf(initialTo) }
    var amount by remember { mutableStateOf("") }
    var resolved by remember { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var ensError by remember { mutableStateOf<String?>(null) }
    val editor = rememberPlanEditor()
    var hash by remember { mutableStateOf<String?>(null) }
    val result = rememberTxResult(chain, hash)
    val runner = rememberBusyRunner()
    val busy = runner.busy
    val error = runner.error
    var chainMenu by remember { mutableStateOf(false) }
    var tokenMenu by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    var addToken by remember { mutableStateOf(false) }
    var knownAddrs by remember { mutableStateOf<Set<String>?>(null) }
    val batchItems = remember { mutableStateListOf<BatchItem>() }
    var batchOpen by remember { mutableStateOf(false) }
    val batchOk = rememberBatchSupport(chain, from)
    var planName by remember { mutableStateOf<String?>(null) }
    var contactsOpen by remember { mutableStateOf(false) }
    // amount Max filled in, with the fee it keeps back (native coin only)
    var feeNote by remember { mutableStateOf<Pair<String, String>?>(null) }

    val p = editor.plan
    val h = hash
    val ensName: String? = if (resolved != null) to.trim() else planName

    val target: String? = resolved ?: to.trim().takeIf { isValidAddress(it) }
    val saved = target?.let { t -> vm.contacts.firstOrNull { it.address.equals(t, true) } }
    val typedIsName = Ens.looksLikeName(to)
    val canReview =
        !busy && !resolving && to.isNotBlank() && amount.isNotBlank() && (!typedIsName || resolved != null)

    fun committed(): BigInteger = batchItems.fold(BigInteger.ZERO) { acc, b ->
        acc + when {
            token == null -> b.value
            b.token?.address.equals(token.address, ignoreCase = true) -> b.spend
            else -> BigInteger.ZERO
        }
    }

    val remaining: BigInteger? = balance?.let { (it - committed()).max(BigInteger.ZERO) }

    fun isFirstTime(a: String?): Boolean =
        a != null &&
                vm.contacts.none { it.address.equals(a, true) } &&
                !vm.hasAddress(a) &&
                !vm.hasSentTo(a)

    // chain or token changed: the old amount no longer applies
    LaunchedEffect(chain.chainId, tokenAddr) { amount = ""; runner.error = null }

    // ENS name typed in the To field
    LaunchedEffect(to) {
        resolved = null
        ensError = null
        resolving = false
        val name = to.trim()
        if (!Ens.looksLikeName(name)) return@LaunchedEffect
        val rpc = vm.ensRpc
        if (rpc == null) {
            ensError = "Add Ethereum Mainnet (chain ID 1) to resolve ENS names"
            return@LaunchedEffect
        }
        delay(600.milliseconds)
        resolving = true
        try {
            resolved = Ens.resolve(rpc, name) ?: run { ensError = "This name has no address"; null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ensError = e.message ?: "Could not resolve"
        } finally {
            resolving = false
        }
    }

    // after adding a token in the dialog, select it automatically
    LaunchedEffect(vm.tokens) {
        val known = knownAddrs ?: return@LaunchedEffect
        vm.tokens.firstOrNull { it.address !in known }?.let {
            tokenAddr = it.address
            knownAddrs = null
        }
    }

    fun requestClose() {
        when {
            busy -> {}
            h != null -> onClose(true)
            p != null -> editor.clear()
            to.isNotBlank() || amount.isNotBlank() || batchItems.isNotEmpty() -> discardDialog =
                true

            else -> onClose(false)
        }
    }

    fun fill(pct: Int) {
        val b = remaining ?: return
        scope.launch {
            var v = b * BigInteger.valueOf(pct.toLong()) / BigInteger.valueOf(100)
            if (token == null && pct == 100) {
                try {
                    // leave room for the fee, with headroom
                    val reserve = SendTx.feeReserve(chain, from)
                    v = (b - reserve).max(BigInteger.ZERO)
                    feeNote = BigDecimal(v).movePointLeft(decimals).stripTrailingZeros().toPlainString() to
                            shortAmount(reserve, decimals)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    runner.error = "Could not estimate the fee: ${e.message}"
                    return@launch
                }
            }
            runner.error = null
            amount = BigDecimal(v).movePointLeft(decimals).stripTrailingZeros().toPlainString()
        }
    }

    fun review() = runner.launch {
        val typed = to.trim()
        if (Ens.looksLikeName(typed)) require(ensName != null) {
            ensError ?: "Name not resolved yet"
        }
        val dest = resolved ?: typed
        require(isValidAddress(dest)) { "Invalid recipient address or checksum" }
        require(!dest.equals(ZERO, ignoreCase = true)) { "Recipient is the zero address" }
        val units = parseAmount(amount, decimals)
        val built = if (token == null) {
            SendTx.plan(chain, from, dest, units)
        } else {
            require(!dest.equals(token.address, ignoreCase = true)) {
                "Recipient is the token contract. Tokens would be lost."
            }
            val bal = Erc20.balanceOf(chain.rpcUrl, token.address, from)
            require(bal >= units) {
                "Insufficient ${token.symbol}. You have ${
                    formatUnits(bal, token.decimals, token.decimals)
                }"
            }
            SendTx.plan(
                chain, from, token.address, BigInteger.ZERO,
                Erc20.encodeTransfer(dest, units), dest, token, units
            )
        }
        planName = null
        editor.load(built)
    }

    suspend fun buildBatchItem(): BatchItem {
        val typed = to.trim()
        if (Ens.looksLikeName(typed)) require(resolved != null) {
            ensError ?: "Name not resolved yet"
        }
        val dest = resolved ?: typed
        require(isValidAddress(dest)) { "Invalid recipient address or checksum" }
        require(!dest.equals(ZERO, ignoreCase = true)) { "Recipient is the zero address" }
        val units = parseAmount(amount, decimals)
        require(units.signum() > 0) { "Enter an amount" }
        val ens = if (resolved != null) typed else null
        return if (token == null) {
            val have = balance ?: throw IllegalArgumentException("Balance not loaded yet")
            val left = (have - committed()).max(BigInteger.ZERO)
            require(units <= left) {
                "Only ${
                    shortAmount(
                        left,
                        decimals
                    )
                } ${chain.symbol} left after the batch"
            }
            BatchItem(
                "Send ${shortAmount(units, decimals)} ${chain.symbol}",
                dest,
                units,
                ByteArray(0),
                name = ens
            )
        } else {
            require(
                !dest.equals(
                    token.address,
                    ignoreCase = true
                )
            ) { "Recipient is the token contract. Tokens would be lost." }
            val bal = Erc20.balanceOf(chain.rpcUrl, token.address, from)
            val left = (bal - committed()).max(BigInteger.ZERO)
            require(units <= left) {
                "Only ${
                    shortAmount(
                        left,
                        token.decimals
                    )
                } ${token.symbol} left after the batch"
            }
            BatchItem(
                "Send ${shortAmount(units, decimals)} ${token.symbol}",
                token.address,
                BigInteger.ZERO,
                Numeric.hexStringToByteArray(Erc20.encodeTransfer(dest, units)),
                recipient = dest,
                name = ens,
                token = token,
                spend = units
            )
        }
    }

    fun addToBatch(thenOpen: Boolean = false) = runner.launch {
        batchItems.add(buildBatchItem())
        to = ""
        amount = ""
        tokenAddr = initialToken?.address
        if (thenOpen) batchOpen = true
    }

    fun reviewSingle(b: BatchItem) = runner.launch {
        val t = b.token
        val built = if (t == null) {
            SendTx.plan(chain, from, b.to, b.value)
        } else {
            SendTx.plan(
                chain, from, t.address, BigInteger.ZERO,
                Numeric.toHexString(b.data), b.recipient, t, b.spend
            )
        }
        planName = b.name
        editor.load(built)
    }

    fun sign(pl: TxPlan) = runner.launch {
        hash = vault.withCredentials(activity) { creds -> SendTx.signAndSend(pl, creds) }
    }

    Dialog(
        onDismissRequest = { requestClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = Dim.Bg, contentColor = Dim.Ink) {
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .imePadding()
                        .padding(horizontal = 20.dp)
                ) {
                    // header (input page only; review and status have their own)
                    if (h == null && p == null) Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { requestClose() },
                            modifier = Modifier.offset(x = (-12).dp)
                        ) {
                            Icon(Ic.ChevronLeft, "Back", Modifier.size(24.dp))
                        }
                        ChainChip(chain) { if (!busy && batchItems.isEmpty()) chainMenu = true }
                    }

                    when {
                        // ---------- status ----------
                        h != null -> {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 8.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Sent", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                if (p != null) {
                                    val tk = p.token
                                    val ta = p.tokenAmount
                                    val dest = p.recipient ?: p.to
                                    SendHero(
                                        "Sent",
                                        if (tk != null && ta != null) fmt(ta, tk) else fmt(p.value, chain),
                                        if (tk != null && ta != null) vm.fiat(tk, ta) else vm.fiat(null, p.value),
                                        rememberParty(vm, p.from),
                                        if (ensName != null) Party(ensName, shortAddress(dest)) else rememberParty(vm, dest)
                                    )
                                }
                                TxStatusCard(result, h)
                            }
                            if (chain.explorerUrl != null) {
                                OutlineButton(
                                    "View on explorer",
                                    onClick = { openTx(activity, chain, h) })
                                Spacer(Modifier.height(12.dp))
                            }
                            PrimaryButton("Done", onClick = { onClose(true) })
                            Spacer(Modifier.height(16.dp))
                        }

                        // ---------- review ----------
                        p != null -> {
                            val dest = p.recipient ?: p.to
                            Column(
                                Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 8.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { if (!busy) discardDialog = true },
                                        modifier = Modifier.offset(x = (-12).dp)
                                    ) { Icon(Ic.Close, "Close", Modifier.size(22.dp)) }
                                    Text(
                                        "Review", fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.offset(x = (-8).dp)
                                    )
                                }
                                val tk = p.token
                                val ta = p.tokenAmount
                                SendHero(
                                    "Sending",
                                    if (tk != null && ta != null) fmt(ta, tk) else fmt(p.value, chain),
                                    if (tk != null && ta != null) vm.fiat(tk, ta) else vm.fiat(null, p.value),
                                    rememberParty(vm, p.from),
                                    if (ensName != null) Party(ensName, shortAddress(dest)) else rememberParty(vm, dest)
                                )
                                if (isFirstTime(dest)) {
                                    Text(
                                        "First time sending to this address.",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Tint.Amber.fg
                                    )
                                }
                                if (ensName != null && chain.chainId != 1L) {
                                    Text(
                                        "Resolved on Ethereum. Check it is yours on ${chain.name}.",
                                        fontSize = 14.sp, color = Dim.Danger
                                    )
                                }

                                TxNetworkCard(chain)
                                TxFeeCard(vm, chain, editor, busy)
                                SimulationCard(vm, chain, p)

                                // native sends: amount plus the most the fee can be
                                if (p.token == null) {
                                    TxCard {
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(36.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Max total",
                                                fontSize = 15.sp,
                                                color = Dim.Mid,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    fmt(
                                                        p.maxTotalWei,
                                                        chain
                                                    ),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }

                                TxAdvanced {
                                    TxPlanRows(editor, busy)
                                    TxLabel("Exact amount", top = 12)
                                    TxMono(
                                        if (tk != null && ta != null)
                                            fmt(ta, tk, tk.decimals)
                                        else fmt(p.value, chain, chain.decimals)
                                    )
                                    TxLabel("Exact max fee", top = 12)
                                    TxMono(fmt(p.maxFeeWei, chain, chain.decimals))
                                    if (tk != null) {
                                        Text(
                                            "Token",
                                            fontSize = 15.sp,
                                            color = Dim.Mid,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                        Text("${tk.symbol} (${tk.name})", fontSize = 14.sp)
                                        Text(
                                            "Token contract",
                                            fontSize = 15.sp,
                                            color = Dim.Mid,
                                            modifier = Modifier.padding(
                                                top = 12.dp,
                                                bottom = 8.dp
                                            )
                                        )
                                        TxMono(tk.address)
                                    }
                                    Text(
                                        "Recipient",
                                        fontSize = 15.sp,
                                        color = Dim.Mid,
                                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                                    )
                                    TxMono(dest)
                                    if (resolved != null) {
                                        Text(
                                            "ENS name",
                                            fontSize = 15.sp,
                                            color = Dim.Mid,
                                            modifier = Modifier.padding(
                                                top = 12.dp,
                                                bottom = 8.dp
                                            )
                                        )
                                        Text(ensName ?: "", fontSize = 14.sp)
                                    }
                                    Text(
                                        "Data",
                                        fontSize = 15.sp,
                                        color = Dim.Mid,
                                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                                    )
                                    if (p.data.isEmpty()) Text(
                                        "No data",
                                        fontSize = 14.sp
                                    ) else TxMono(p.data)

                                }
                            }
                            error?.let {
                                Text(
                                    it,
                                    color = Dim.Danger,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }
                            if (busy) Text(
                                "Working…",
                                color = Dim.Mid,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlineButton(
                                    "Back",
                                    onClick = { if (!busy) editor.clear() },
                                    modifier = Modifier.weight(1f)
                                )
                                PrimaryButton(
                                    "Sign & send",
                                    onClick = { sign(p) },
                                    enabled = !busy,
                                    modifier = Modifier.weight(2f)
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                        }

                        // ---------- input ----------
                        else -> {
                            val units = try {
                                parseAmount(amount, decimals)
                            } catch (_: Exception) {
                                null
                            }
                            val over = units != null && remaining != null && units > remaining
                            val shake = remember { Animatable(0f) }
                            LaunchedEffect(over) {
                                if (over) for (x in listOf(-7f, 7f, -7f, 7f, 0f)) shake.animateTo(x, tween(50))
                            }
                            Column(
                                Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 12.dp)
                            ) {
                                // amount
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(26.dp))
                                        .background(Dim.Card)
                                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 16.dp)
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "Send", fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(enabled = remaining != null, onClick = { fill(100) }) {
                                            Text(
                                                "Max: " + (remaining?.let { vm.amountText(it, decimals) } ?: "…"),
                                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Dim.Accent
                                            )
                                        }
                                    }
                                    BasicTextField(
                                        value = amount,
                                        onValueChange = { v ->
                                            // keep the comma: parseAmount reads it and refuses "1,000"
                                            if (v.count { it == '.' || it == ',' } <= 1 && v.all { it.isDigit() || it == '.' || it == ',' }) amount =
                                                v
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 54.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp,
                                            color = Dim.Ink, textAlign = TextAlign.Center
                                        ),
                                        cursorBrush = SolidColor(Dim.Accent),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        decorationBox = { inner ->
                                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                if (amount.isEmpty()) Text(
                                                    "0", fontSize = 54.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid
                                                )
                                                inner()
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 8.dp)
                                            .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                                    )
                                    val note = feeNote
                                    Text(
                                        when {
                                            over -> "Not enough $symbol"
                                            note != null && token == null && amount == note.first ->
                                                "Keeps ~${note.second} $symbol for the fee"

                                            else -> vm.fiat(token, units) ?: ""
                                        },
                                        fontSize = 15.sp,
                                        color = if (over) Dim.Danger else Dim.Mid,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 8.dp)
                                            .height(22.dp)
                                    )
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp, end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        var tokBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
                                        Row(
                                            Modifier
                                                .height(46.dp)
                                                .menuAnchor { tokBounds = it }
                                                .clip(RoundedCornerShape(23.dp))
                                                .background(Dim.Avatar)
                                                .clickable { MenuAnchor.token = tokBounds; tokenMenu = true }
                                                .padding(start = 7.dp, end = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            AssetIcon(chain, token, 32.dp, symbol.take(1).uppercase())
                                            Text(symbol, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Icon(Ic.ChevronDown, "Choose asset", Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.weight(1f))
                                        PctChip("25%", remaining != null) { fill(25) }
                                        PctChip("50%", remaining != null) { fill(50) }
                                    }
                                }

                                // recipient
                                Column(
                                    Modifier
                                        .padding(top = 10.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(26.dp))
                                        .background(Dim.Card)
                                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
                                ) {
                                    Text("To", fontSize = 14.sp, color = Dim.Mid)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BasicTextField(
                                            value = to,
                                            onValueChange = { to = it.trimStart() },
                                            singleLine = true,
                                            textStyle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Dim.Ink),
                                            cursorBrush = SolidColor(Dim.Accent),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                            decorationBox = { inner ->
                                                Box(contentAlignment = Alignment.CenterStart) {
                                                    if (to.isEmpty()) Text(
                                                        "Address or ENS name",
                                                        fontSize = 17.sp,
                                                        color = Dim.Mid
                                                    )
                                                    inner()
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .wrapContentHeight(Alignment.CenterVertically)
                                        )
                                        if (to.isEmpty()) {
                                            IconButton(onClick = {
                                                val cm =
                                                    activity.getSystemService(ClipboardManager::class.java)
                                                val t = cm.primaryClip?.takeIf { it.itemCount > 0 }
                                                    ?.getItemAt(0)?.text?.toString()
                                                if (!t.isNullOrBlank()) to = t.trim()
                                            }) {
                                                Icon(Ic.Paste, "Paste", Modifier.size(22.dp), tint = Dim.Mid)
                                            }
                                        } else {
                                            if (target != null && saved == null) {
                                                IconButton(onClick = { saveDialog = true }) {
                                                    Icon(Ic.UserPlus, "Save contact", Modifier.size(22.dp), tint = Dim.Accent)
                                                }
                                            }
                                            IconButton(onClick = { to = "" }) {
                                                Icon(Ic.Close, "Clear", Modifier.size(20.dp), tint = Dim.Mid)
                                            }
                                        }
                                        TextButton(onClick = { contactsOpen = true }) {
                                            Text("Contacts", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Dim.Accent)
                                        }
                                    }
                                    // last people you sent to, one tap to fill
                                    val recents = remember(vm.history, vm.contacts) {
                                        vm.history.filter { it.kind != "call" }
                                            .sortedByDescending { it.createdAt }
                                            .map { it.recipient }
                                            .distinctBy { it.lowercase() }
                                            .take(3)
                                    }
                                    if (to.isEmpty() && recents.isNotEmpty()) Row(
                                        Modifier
                                            .padding(top = 4.dp)
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        recents.forEach { a ->
                                            Box(
                                                Modifier
                                                    .height(34.dp)
                                                    .clip(RoundedCornerShape(17.dp))
                                                    .background(Dim.Avatar)
                                                    .clickable { to = a }
                                                    .padding(horizontal = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    vm.contacts.firstOrNull { it.address.equals(a, true) }?.name
                                                        ?: shortAddress(a),
                                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                    if (resolving) Text("Resolving…", fontSize = 13.sp, color = Dim.Mid)
                                    resolved?.let {
                                        Text("→ $it", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Dim.Mid)
                                    }
                                    saved?.let {
                                        Text(
                                            "Saved as ${it.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            color = Tint.Green.fg, modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    if (saved == null && isFirstTime(target)) {
                                        Text(
                                            "First time sending to this address",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Tint.Amber.fg,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    ensError?.let {
                                        Text(it, fontSize = 13.sp, color = Dim.Danger, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }

                                if (batchItems.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    TxCard {
                                        Text("Batch (${batchItems.size})", fontSize = 15.sp, color = Dim.Mid)
                                        batchItems.forEachIndexed { i, b ->
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "${i + 1}. ${batchLineText(vm, b)}",
                                                    fontSize = 14.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(
                                                    Ic.Trash,
                                                    "Remove",
                                                    Modifier
                                                        .size(20.dp)
                                                        .clickable { batchItems.removeAt(i) },
                                                    tint = Dim.Mid
                                                )
                                            }
                                        }
                                        Text(
                                            "The network is locked while the batch has calls.",
                                            fontSize = 12.sp,
                                            color = Dim.Mid,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }

                                // contacts that match what is typed
                                val q = to.trim().lowercase()
                                val shown = if (q.isEmpty() || saved != null) emptyList() else vm.contacts.filter {
                                    it.name.lowercase().contains(q) || it.address.lowercase().startsWith(q)
                                }
                                if (shown.isNotEmpty()) {
                                    Spacer(Modifier.height(20.dp))
                                    SectionLabel("Matching contacts")
                                    Spacer(Modifier.height(4.dp))
                                    shown.forEach { c -> ContactRow(c) { to = c.address } }
                                }
                                Spacer(Modifier.height(16.dp))
                            }
                            error?.let {
                                Text(
                                    it,
                                    color = Dim.Danger,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }
                            val inBatch = batchItems.isNotEmpty()
                            val single = batchItems.size == 1 && !canReview
                            val count = batchItems.size + if (canReview) 1 else 0
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (batchOk || inBatch) OutlineButton(
                                    "Add to batch",
                                    onClick = { addToBatch() },
                                    modifier = Modifier.weight(1f)
                                )
                                PrimaryButton(
                                    when {
                                        busy -> "Working…"
                                        !inBatch || single -> "Review"
                                        else -> "Review batch ($count)"
                                    },
                                    onClick = {
                                        when {
                                            !inBatch -> review()
                                            single -> reviewSingle(batchItems[0])
                                            canReview -> addToBatch(thenOpen = true)
                                            else -> batchOpen = true
                                        }
                                    },
                                    enabled = if (inBatch) !busy else canReview && !over,
                                    modifier = Modifier.weight(2f)
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }

                SendChainMenu(
                    vm = vm,
                    open = chainMenu,
                    onDismiss = { chainMenu = false },
                    onSelect = {
                        vm.selectChain(it)
                        chainMenu = false
                    }
                )
                SendTokenMenu(
                    vm, chain, tokenAddr, tokenMenu, { tokenMenu = false },
                    onPick = { tokenAddr = it; tokenMenu = false },
                    onAdd = {
                        tokenMenu = false
                        knownAddrs = vm.tokens.map { it.address }.toSet()
                        addToken = true
                    }
                )
            }
        }
    }

    if (discardDialog) {
        ConfirmDialog(
            title = "Discard this transfer?",
            text = "The recipient and amount you entered will be cleared.",
            confirmLabel = "Discard",
            onConfirm = { discardDialog = false; onClose(false) },
            onDismiss = { discardDialog = false }
        )
    }

    if (batchOpen) {
        BatchDialog(activity, vault, vm, chain, from, sharedItems = batchItems) { sent ->
            batchOpen = false
            if (sent) onClose(true)
        }
    }

    PlanEditorDialogs(editor)

    if (addToken) TokenDialog(chain, vm.tokenRepo) { addToken = false }

    if (contactsOpen) AlertDialog(
        onDismissRequest = { contactsOpen = false },
        title = { Text("Contacts") },
        text = {
            if (vm.contacts.isEmpty()) Text("No contacts yet. Save one with the person icon in the To field.", color = Dim.Mid)
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                vm.contacts.forEach { c -> ContactRow(c) { to = c.address; contactsOpen = false } }
            }
        },
        confirmButton = { TextButton(onClick = { contactsOpen = false }) { Text("Close") } }
    )

    if (saveDialog && target != null) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Save contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    if (typedIsName) Text(
                        "Saves the address this name points to now, not the name itself.",
                        fontSize = 13.sp,
                        color = Dim.Mid
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(32) },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.saveContact(
                        Contact(
                            address = Keys.toChecksumAddress(target),
                            name = name.trim(),
                            ens = to.trim().takeIf { Ens.looksLikeName(it) }
                        )
                    )
                    saveDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Cancel") } }
        )
    }
}

/** Amount on top, a perforated line, then From → To: the ticket at the top of Review and Sent. */
@Composable
private fun SendHero(label: String, amount: String, fiat: String?, from: Party, to: Party) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Dim.Card)
            .padding(18.dp)
    ) {
        Text(label, fontSize = 15.sp, color = Dim.Mid)
        Text(amount, fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.3).sp)
        Text(fiat ?: "", fontSize = 17.sp, color = Dim.Mid)
        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .height(1.dp)
        ) {
            drawLine(
                Dim.Outline, Offset(0f, 0f), Offset(size.width, 0f), 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PartyCell("From", from, Alignment.Start, Modifier.weight(1f))
            Icon(Ic.ChevronRight, null, Modifier.size(20.dp), tint = Dim.Mid)
            PartyCell("To", to, Alignment.End, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PartyCell(label: String, p: Party, align: Alignment.Horizontal, modifier: Modifier) {
    Column(modifier, horizontalAlignment = align) {
        Letter(p.main, 36.dp)
        Text(label, fontSize = 13.sp, color = Dim.Mid, modifier = Modifier.padding(top = 6.dp))
        Text(p.main, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        p.sub?.let { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Dim.Mid, maxLines = 1) }
    }
}

@Composable
private fun ContactRow(c: Contact, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Letter(c.name, 40.dp)
        Column {
            Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                shortAddress(c.address) + (c.ens?.let { " · $it" } ?: ""),
                fontSize = 13.sp, color = Dim.Mid, maxLines = 1
            )
        }
    }
}

@Composable
private fun PctChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(60.dp, 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Dim.Nav)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) Dim.Ink else Dim.Mid
        )
    }
}
