package com.nzm.wallet.core

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nzm.wallet.chain.SimKey
import com.nzm.wallet.dbs.WalletRow
import com.nzm.wallet.storage.KeystoreVault
import com.nzm.wallet.storage.SecretType
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.AppSheet
import com.nzm.wallet.ui.ConfirmDialog
import com.nzm.wallet.ui.Ic
import com.nzm.wallet.ui.AddressIcon
import com.nzm.wallet.ui.MainShell
import com.nzm.wallet.ui.Notice
import com.nzm.wallet.ui.OutlineButton
import com.nzm.wallet.ui.PrimaryButton
import com.nzm.wallet.ui.ScreenTitle
import com.nzm.wallet.ui.WalletViewModel
import com.nzm.wallet.ui.riseIn
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.Constants.SHAPE
import com.nzm.wallet.wc.WcService
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SHELL = "shell"

/** Disconnects every site whose session account is [address]. */
private fun disconnectSessionsOf(address: String) {
    runCatching {
        WcService.allTopics()
            .filter { (_, account) -> account.equals(address, ignoreCase = true) }
            .forEach { (topic, _) -> WcService.disconnect(topic) }
    }
}

@Composable
fun WalletGate(activity: FragmentActivity, vault: Vault, vm: WalletViewModel) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var hasWallet by remember { mutableStateOf(vault.exists()) }
    var keyLost by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var backup by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf<Pair<SecretType, String>?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var autoTried by rememberSaveable { mutableStateOf(false) }
    var unlockTick by remember { mutableIntStateOf(0) }
    // keeps the open tab and page while "Add wallet" is on screen, so Cancel returns there
    val shell = rememberSaveableStateHolder()

    fun launchSafe(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (KeystoreVault.isKeyGone(e)) {
                    keyLost = true
                } else {
                    status = e.message ?: "Something went wrong"
                    if (vm.address != null) Toast.makeText(activity, status, Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
    }

    suspend fun unlock() {
        val id = vault.activeId ?: error("No wallet")
        vault.withCredentials(activity, id) { creds ->
            vm.onUnlocked(
                vault,
                id,
                WalletCore.addressOf(creds)
            )
        }
        status = null
    }

    fun lock() {
        vm.clearSession()
        shell.removeState(SHELL)
        backup = null
        revealed = null
        confirmWipe = false
        status = null
        unlockTick++
    }

    fun createWallet() {
        status = null
        launchSafe {
            val m = WalletCore.generateMnemonic()
            val bytes = m.toByteArray()
            val id = try {
                vault.save(activity, SecretType.MNEMONIC, bytes)
            } finally {
                bytes.fill(0)
            }
            hasWallet = true
            vm.addWallet(vault, id, WalletCore.addressOf(WalletCore.deriveCredentials(m)))
            vm.addWalletRequest = false
            shell.removeState(SHELL)
            backup = m
        }
    }

    fun importWallet() {
        status = null
        launchSafe {
            val pk = WalletCore.normalizePrivateKey(input)
            val (type, bytes, importedAddress) = when {
                WalletCore.isValidMnemonic(input) -> Triple(
                    SecretType.MNEMONIC,
                    WalletCore.normalize(input).toByteArray(),
                    WalletCore.addressOf(WalletCore.deriveCredentials(input))
                )

                pk != null -> Triple(
                    SecretType.PRIVATE_KEY,
                    pk.toByteArray(),
                    WalletCore.addressOf(WalletCore.credentialsFromPrivateKey(pk))
                )

                else -> {
                    status = "That is not a valid recovery phrase or private key."
                    return@launchSafe
                }
            }
            if (vm.hasAddress(importedAddress)) {
                bytes.fill(0)
                status = "This wallet is already added."
                return@launchSafe
            }
            val id = try {
                vault.save(activity, type, bytes)
            } finally {
                bytes.fill(0)
            }
            hasWallet = true
            vm.addWallet(vault, id, importedAddress)
            vm.addWalletRequest = false
            shell.removeState(SHELL)
            input = ""
            activity.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
        }
    }

    suspend fun deleteWallet(row: WalletRow) {
        // biometric prompt; throws if canceled or failed, so nothing is deleted
        val (_, bytes) = vault.load(activity, row.id)
        bytes.fill(0)
        disconnectSessionsOf(row.address)
        vault.delete(row.id)
        vm.forgetWallet(row.id)
        if (!vault.exists()) {
            hasWallet = false
            backup = null
            status = null
            vm.clearHistory()
            vm.clearSession()
            return
        }
        if (row.id == vm.activeWalletId) {
            val next = vm.wallets.firstOrNull { it.id != row.id && it.address.isNotBlank() }
            if (next != null) vm.switchWallet(vault, next.id) else vm.clearSession()
        }
    }

    // auto unlock: once per app launch, and again after each lock
    LaunchedEffect(unlockTick) {
        if (hasWallet && vm.address == null && !keyLost) {
            if (unlockTick == 0 && autoTried) return@LaunchedEffect
            autoTried = true
            launchSafe { unlock() }
        }
    }

    // lock after the configured time in background
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> vm.backgroundedAt = SystemClock.elapsedRealtime()
                Lifecycle.Event.ON_START -> {
                    val t = vm.backgroundedAt
                    if (t != 0L &&
                        vm.address != null &&
                        SystemClock.elapsedRealtime() - t > vm.lockAfterMs &&
                        vault.exists()
                    ) lock()
                    vm.backgroundedAt = 0L
                }

                else -> {}
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    val addr = vm.address
    val phrase = backup
    when {
        !hasWallet -> OnboardingScreen(
            input = input,
            onInput = { input = it },
            status = status,
            onCreate = ::createWallet,
            onImport = ::importWallet,
            onCancel = null
        )

        keyLost -> KeyLostScreen { confirmReset = true }

        addr != null && phrase != null -> BackupScreen(phrase) { backup = null }
        addr == null -> LockedScreen(status) { launchSafe { unlock() } }
        vm.addWalletRequest -> {
            val cancel = { vm.addWalletRequest = false; input = ""; status = null }
            BackHandler(onBack = cancel)
            OnboardingScreen(
                input = input,
                onInput = { input = it },
                status = status,
                onCreate = ::createWallet,
                onImport = ::importWallet,
                onCancel = cancel
            )
        }

        else -> shell.SaveableStateProvider(SHELL) {
            MainShell(
                activity = activity,
                vault = vault,
                vm = vm,
                address = addr,
                onReveal = {
                    launchSafe {
                        val (type, bytes) = vault.load(activity)
                        try {
                            revealed = type to String(bytes)
                        } finally {
                            bytes.fill(0)
                        }
                    }
                },
                onWipe = { confirmWipe = true }
            )
        }
    }

    revealed?.let { (type, secret) ->
        RevealDialog(vm.activeWallet?.name ?: "Wallet", vm.activeWallet?.address.orEmpty(), type, secret) { revealed = null }
    }

    vm.deleteWalletRequest?.let { id ->
        val row = vm.wallets.firstOrNull { it.id == id }
        if (row == null) {
            vm.deleteWalletRequest = null
        } else {
            ConfirmDialog(
                title = "Delete ${row.name}?",
                text = "Removes this wallet from this phone and disconnects its sites. " +
                        "Without its written phrase or private key it cannot be recovered.\n\n${row.address}",
                confirmLabel = "Delete",
                onConfirm = {
                    vm.deleteWalletRequest = null
                    launchSafe { deleteWallet(row) }
                },
                onDismiss = { vm.deleteWalletRequest = null }
            )
        }
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "Reset all wallets?",
            text = "This deletes every wallet from this device. Restore each one afterwards from its written recovery phrase or private key.",
            confirmLabel = "Reset",
            onConfirm = {
                confirmReset = false
                // the wallets these sites connected with are gone
                runCatching { WcService.allTopics().forEach { WcService.disconnect(it.first) } }
                vault.delete()
                hasWallet = false
                keyLost = false
                vm.clearSession()
                scope.launch { vm.wipeWallets() }
                status = null
            },
            onDismiss = { confirmReset = false }
        )
    }

    if (confirmWipe) {
        ConfirmDialog(
            title = "Wipe all wallets?",
            text = "This deletes every wallet from this device. Without the written phrases or private keys, they cannot be recovered.",
            confirmLabel = "Wipe",
            onConfirm = {
                confirmWipe = false
                launchSafe {
                    // biometric prompt; throws if canceled or failed, so nothing is deleted
                    val (_, bytes) = vault.load(activity)
                    bytes.fill(0)
                    runCatching { WcService.allTopics().forEach { WcService.disconnect(it.first) } }
                    vault.delete()
                    vm.wipeWallets()
                    hasWallet = false
                    backup = null
                    status = null
                    SimKey.set(ctx, null)
                    vm.clearHistory()
                    vm.clearSession()
                }
            },
            onDismiss = { confirmWipe = false }
        )
    }
}

/** Big tinted tile with an icon and a slow breathing halo: the top of the gate screens. */
@Composable
private fun Mark(tint: Tint, icon: ImageVector) {
    val t = rememberInfiniteTransition(label = "breathe")
    val halo by t.animateFloat(4f, 14f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "halo")
    Box(
        Modifier
            .size(84.dp)
            .drawBehind {
                drawRoundRect(
                    tint.bg.copy(alpha = 0.35f),
                    topLeft = Offset(-halo.dp.toPx(), -halo.dp.toPx()),
                    size = Size(size.width + 2 * halo.dp.toPx(), size.height + 2 * halo.dp.toPx()),
                    cornerRadius = CornerRadius((28 + halo).dp.toPx())
                )
            }
            .clip(RoundedCornerShape(28.dp))
            .background(tint.bg),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, Modifier.size(38.dp), tint = tint.fg) }
}

@Composable
private fun OnboardingScreen(
    input: String,
    onInput: (String) -> Unit,
    status: String?,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onCancel: (() -> Unit)?
) {
    val adding = onCancel != null
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        Spacer(Modifier.height(40.dp))
        Mark(Tint.Blue, Ic.Wallet)
        Spacer(Modifier.height(30.dp))
        ScreenTitle(if (adding) "Add wallet" else "Your wallet")
        Text(
            if (adding) "Each wallet has its own phrase or key."
            else "Keys are created on this phone and stay on it.",
            fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(top = 8.dp)
        )
        Spacer(Modifier.height(36.dp))
        PrimaryButton(if (adding) "Create new wallet" else "Create wallet", onCreate, Modifier.height(60.dp), icon = Ic.Plus)
        Row(
            Modifier.padding(top = 28.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.weight(1f).height(1.dp).background(Dim.Line))
            Text("or import", fontSize = 13.sp, color = Dim.Mid)
            Box(Modifier.weight(1f).height(1.dp).background(Dim.Line))
        }
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            label = { Text("Recovery phrase or private key") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        status?.let {
            Text(it, fontSize = 13.sp, color = Dim.Danger, modifier = Modifier.padding(start = 4.dp, top = 10.dp))
        }
        Spacer(Modifier.height(14.dp))
        OutlineButton("Import", onImport)

        if (adding) {
            Spacer(Modifier.height(40.dp))
            TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Cancel", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Dim.Mid)
            }
        }
    }
}

@Composable
private fun BackupScreen(phrase: String, onDone: () -> Unit) {
    val words = phrase.split(" ")
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(32.dp))
            ScreenTitle("Write down your recovery phrase")
            Text(
                "Anyone with these words can take your funds. Keep them offline.",
                fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(top = 10.dp)
            )
            Spacer(Modifier.height(22.dp))
            WordGrid(words, Dim.Chip)
            Text(
                "You can show them again in Settings.",
                fontSize = 13.sp, color = Dim.Mid, modifier = Modifier.padding(start = 4.dp, top = 8.dp)
            )
        }
        PrimaryButton("I wrote it down", onDone, Modifier.height(60.dp))
    }
}

@Composable
private fun LockedScreen(status: String?, onUnlock: () -> Unit) {
    val t = rememberInfiniteTransition(label = "ring")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600)), label = "r")
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(start = 28.dp, end = 28.dp, bottom = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Mark(Tint.Blue, Ic.Lock)
        Text(
            "Wallet locked", fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 30.dp)
        )
        status?.let {
            Text(
                it, fontSize = 15.sp, color = Tint.Amber.fg, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        Box(
            Modifier
                .padding(top = 44.dp)
                .size(104.dp)
                .drawBehind {
                    // a ring that grows out and fades, inviting a tap
                    drawCircle(
                        Tint.Blue.fg.copy(alpha = 0.9f * (1f - ring)),
                        radius = size.minDimension / 2 * (0.95f + 0.3f * ring),
                        style = Stroke(2.dp.toPx())
                    )
                }
                .clip(CircleShape)
                .background(Tint.Blue.bg)
                .clickable(onClickLabel = "Unlock with fingerprint", onClick = onUnlock),
            contentAlignment = Alignment.Center
        ) { Icon(Ic.Fingerprint, "Unlock", Modifier.size(52.dp), tint = Tint.Blue.fg) }
        Text("Tap to unlock", fontSize = 15.sp, color = Dim.Mid, modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun KeyLostScreen(onReset: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(start = 28.dp, end = 28.dp, bottom = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Mark(Tint.Red, Ic.Warn)
        Text(
            "Wallet key lost", fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 30.dp)
        )
        Text(
            "Your biometrics or screen lock changed, so Android deleted the key that protects your wallets. Reset, then restore each one from its phrase or key.",
            fontSize = 15.sp, color = Dim.Mid, textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 12.dp)
                .widthIn(max = 310.dp)
        )
        OutlinedButton(
            onClick = onReset,
            modifier = Modifier
                .padding(top = 32.dp)
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, Dim.Danger),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Dim.Danger)
        ) { Text("Reset wallets on this device", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** The secret of [wallet], for 60 seconds. */
@Composable
private fun RevealDialog(wallet: String, address: String, type: SecretType, secret: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    var copied by remember { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(60) }

    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1_000.milliseconds)
            left--
        }
        onClose()
    }

    // Runs on every way out: Done, the timer, back press, or the sheet leaving composition.
    DisposableEffect(Unit) {
        onDispose { if (copied) clipboard.clearPrimaryClip() }
    }

    AppSheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AddressIcon(address, 40.dp)
            Column {
                Text(wallet, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    if (type == SecretType.MNEMONIC) "Recovery phrase" else "Private key",
                    fontSize = 15.sp, color = Dim.Label
                )
            }
        }
        Notice("Anyone with this can take all funds. Never share it.", Tint.Red)
        Spacer(Modifier.height(12.dp))
        if (type == SecretType.MNEMONIC) WordGrid(secret.split(" "), Dim.SheetButton)
        else Text(
            secret, fontSize = 15.sp, lineHeight = 24.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Dim.SheetButton)
                .padding(14.dp)
        )
        Text(
            if (copied) "Copied. The clipboard is cleared when this closes." else "Hides in $left s",
            fontSize = 13.sp, color = Dim.Label, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
        )
        val bar by animateFloatAsState(left / 60f, tween(1000, easing = LinearEasing), label = "left")
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(Dim.SheetButton)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(bar)
                    .fillMaxHeight()
                    .background(Tint.Red.fg)
            )
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineButton(if (copied) "Copied" else "Copy", {
                val clip = ClipData.newPlainText("secret", secret).apply {
                    // keeps the value out of the clipboard preview (Android 13+)
                    description.extras = PersistableBundle().apply {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
                clipboard.setPrimaryClip(clip)
                copied = true
            }, Modifier.weight(1f), icon = if (copied) Ic.Check else Ic.Copy, iconTint = if (copied) Tint.Green.fg else Dim.Ink)
            PrimaryButton("Done", onClose, Modifier.weight(1f))
        }
    }
}

/** Numbered words in two columns. */
@Composable
private fun WordGrid(words: List<String>, color: Color) {
    words.chunked(2).forEachIndexed { row, pair ->
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEachIndexed { i, w ->
                val n = row * 2 + i
                Row(
                    Modifier
                        .weight(1f)
                        .riseIn(n)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(color)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "${n + 1}", fontSize = 13.sp, color = Dim.Mid,
                        textAlign = TextAlign.End, modifier = Modifier.width(20.dp)
                    )
                    Text(w, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
