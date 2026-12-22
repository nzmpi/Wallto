package com.nzm.wallet.ui

import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.nzm.wallet.dbs.Token
import com.nzm.wallet.storage.Vault
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint
import com.nzm.wallet.utils.ScanResult
import com.nzm.wallet.utils.parseScan
import com.nzm.wallet.utils.scanQr
import com.nzm.wallet.wc.WcService

enum class HomeTab(val label: String, val icon: ImageVector) {
    Assets("Assets", Ic.Rows),
    Activity("Activity", Ic.Clock),
    Connect("Connect", Ic.Scan),
    Contracts("Contracts", Ic.Code),
    Settings("Settings", Ic.Sliders)
}

enum class SettingsPage { Root, Wallets, Chains, Tokens, Contacts, Sites }
private data class SendRequest(val token: Token?, val to: String)

@Composable
fun MainShell(
    activity: FragmentActivity,
    vault: Vault,
    vm: WalletViewModel,
    address: String,
    onReveal: () -> Unit,
    onWipe: () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.Assets) }
    var settingsPage by rememberSaveable { mutableStateOf(SettingsPage.Root) }
    var leftSettingsAt by rememberSaveable { mutableLongStateOf(0L) }
    var chainMenuOpen by remember { mutableStateOf(false) }
    var walletMenuOpen by remember { mutableStateOf(false) }
    var sendReq by remember { mutableStateOf<SendRequest?>(null) }
    // tab that opened Settings → Chains through "Manage chains"; back returns there
    var chainsFrom by rememberSaveable { mutableStateOf<HomeTab?>(null) }
    var askExit by remember { mutableStateOf(false) }
    var navHidden by remember { mutableStateOf(false) }
    val hideOnScroll = remember {
        object : NestedScrollConnection {
            // after the page scrolled: a swipe that moves nothing must not hide the menu, but one down always shows it
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < -6f) navHidden = true else if (consumed.y + available.y > 6f) navHidden = false
                return Offset.Zero
            }
        }
    }

    // errors from the WalletConnect side appear as a toast, whatever tab you are on
    val wcStatus by WcService.status.collectAsState()
    LaunchedEffect(wcStatus) {
        wcStatus?.let {
            Toast.makeText(activity, it, Toast.LENGTH_LONG).show()
            WcService.clearStatus()
        }
    }

    val wcReady by WcService.ready.collectAsState()
    LaunchedEffect(vm.pendingWcUri, wcReady) {
        val u = vm.pendingWcUri ?: return@LaunchedEffect
        if (wcReady) {
            vm.pendingWcUri = null
            Toast.makeText(activity, "Connecting…", Toast.LENGTH_SHORT).show()
            WcService.pair(u)
        } else if (WcService.projectId(activity) == null) {
            vm.pendingWcUri = null
            Toast.makeText(
                activity,
                "Add the Reown project ID in Settings → Connected sites first",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun goTab(t: HomeTab) {
        val now = SystemClock.elapsedRealtime()
        if (t == HomeTab.Settings) {
            // an open settings page only survives a short misclick on another tab
            if (tab == HomeTab.Settings || now - leftSettingsAt > 3_000) settingsPage = SettingsPage.Root
        } else if (tab == HomeTab.Settings) leftSettingsAt = now
        tab = t; chainMenuOpen = false; walletMenuOpen = false; navHidden = false; chainsFrom = null
    }
    BackHandler(
        enabled = !chainMenuOpen && !walletMenuOpen && tab == HomeTab.Settings && settingsPage != SettingsPage.Root
    ) {
        val from = chainsFrom
        settingsPage = SettingsPage.Root
        if (from != null) goTab(from)
    }
    BackHandler(
        enabled = !chainMenuOpen && !walletMenuOpen && tab != HomeTab.Assets &&
                !(tab == HomeTab.Settings && settingsPage != SettingsPage.Root)
    ) { goTab(HomeTab.Assets) }
    BackHandler(enabled = !chainMenuOpen && !walletMenuOpen && tab == HomeTab.Assets && sendReq == null) {
        askExit = true
    }

    fun scan() {
        scanQr(
            activity,
            onResult = { raw ->
                when (val r = parseScan(raw)) {
                    is ScanResult.WalletConnect -> {
                        Toast.makeText(activity, "Connecting…", Toast.LENGTH_SHORT).show()
                        WcService.pair(r.uri)
                    }

                    is ScanResult.Address -> sendReq = SendRequest(null, r.value)
                    is ScanResult.Unsupported ->
                        Toast.makeText(activity, r.why, Toast.LENGTH_LONG).show()

                    ScanResult.Unknown ->
                        Toast.makeText(
                            activity,
                            "Not a WalletConnect or address QR code",
                            Toast.LENGTH_LONG
                        ).show()
                }
            },
            onError = { Toast.makeText(activity, it, Toast.LENGTH_LONG).show() }
        )
    }

    val navPad = 18.dp + 68.dp + 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavPad provides navPad) {
            AnimatedContent(
                targetState = tab,
                modifier = Modifier
                    .fillMaxSize()
                    .blurUnderSheet()
                    .statusBarsPadding()
                    .nestedScroll(hideOnScroll),
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { dir * it / 8 } + fadeIn(tween(220))) togetherWith
                            fadeOut(tween(120))
                },
                label = "tab"
            ) { t ->
                when (t) {
                    HomeTab.Assets -> AssetsScreen(
                        activity, vm, address,
                        onSend = { sendReq = SendRequest(it, "") },
                        onWalletMenu = { chainMenuOpen = false; walletMenuOpen = true },
                        onChainMenu = { walletMenuOpen = false; chainMenuOpen = true }
                    )

                    HomeTab.Activity -> ActivityScreen(activity, vm, address)
                    HomeTab.Connect -> Unit // an action, not a tab
                    HomeTab.Contracts -> ContractsScreen(
                        activity,
                        vault,
                        vm,
                        address
                    ) { chainMenuOpen = true }

                    HomeTab.Settings -> SettingsScreen(
                        activity, vault, vm, address, settingsPage,
                        onPage = { settingsPage = it; if (it == SettingsPage.Root) chainsFrom?.let { f -> goTab(f) } },
                        onReveal = onReveal,
                        onWipe = onWipe
                    )
                }
            }
        }
        NavIsland(
            tab,
            hidden = navHidden && !chainMenuOpen && !walletMenuOpen,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) { t -> if (t == HomeTab.Connect) scan() else goTab(t) }
        SendChainMenu(
            vm = vm,
            open = chainMenuOpen,
            onDismiss = { chainMenuOpen = false },
            onSelect = { vm.selectChain(it); chainMenuOpen = false },
            onManage = {
                val from = tab
                goTab(HomeTab.Settings); settingsPage = SettingsPage.Chains; chainsFrom = from
            }
        )
        val walletRows = vm.wallets.filter { it.address.isNotBlank() }
        WalletMenu(
            rows = walletRows.map { Triple(it.name, it.address, it.id == vm.activeWalletId) },
            open = walletMenuOpen,
            onDismiss = { walletMenuOpen = false },
            onSelect = { vm.switchWallet(vault, walletRows[it].id); walletMenuOpen = false },
            onAdd = { walletMenuOpen = false; vm.addWalletRequest = true }
        )
        WcHost(activity, vault, vm, address)
        sendReq?.let { r ->
            key(r) {
                SendScreen(activity, vault, vm, address, r.token, r.to) { sent ->
                    sendReq = null
                    if (sent) vm.refresh()
                }
            }
        }
        UndoToast(vm, Modifier.align(Alignment.TopCenter))
        if (askExit) ConfirmDialog(
            "Close Wallto?", "", "Close",
            onConfirm = { askExit = false; activity.finish() },
            onDismiss = { askExit = false }
        )
    }
}

/** Dark-on-light pill at the top that springs in after a removal, with Undo. */
@Composable
private fun UndoToast(vm: WalletViewModel, modifier: Modifier) {
    val u = vm.undo
    var last by remember { mutableStateOf<WalletViewModel.Undo?>(null) }
    if (u != null) last = u
    AnimatedVisibility(
        visible = u != null,
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 12.dp),
        enter = slideInVertically(spring(dampingRatio = 0.6f, stiffness = 400f)) { -it * 2 } + fadeIn(),
        exit = slideOutVertically(tween(220)) { -it * 2 } + fadeOut(tween(180))
    ) {
        Row(
            Modifier
                .shadow(12.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(Dim.Ink)
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(last?.text ?: "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Dim.OnAccent)
            Box(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(Color(0xFFDDE3FF))
                    .clickable(role = Role.Button) { vm.undoLast() }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) { Text("Undo", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3446A8)) }
        }
    }
}

/** Bottom space each tab leaves so its last row can scroll above the floating nav island. */
val LocalNavPad = compositionLocalOf { 0.dp }

private val TabColor = mapOf(
    HomeTab.Assets to Tint.Blue.fg,
    HomeTab.Activity to Tint.Green.fg,
    HomeTab.Contracts to Tint.Violet.fg,
    HomeTab.Settings to Tint.Amber.fg
)

@Composable
private fun NavIsland(selected: HomeTab, hidden: Boolean, modifier: Modifier, onSelect: (HomeTab) -> Unit) {
    val shift by animateDpAsState(if (hidden) 130.dp else 0.dp, tween(380, easing = FastOutSlowInEasing), label = "navHide")
    val pick = TabColor[selected] ?: Dim.Accent
    val barColor by animateColorAsState(pick, tween(300), label = "navColor")
    val tabs = HomeTab.entries
    BoxWithConstraints(
        modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
            .offset { IntOffset(0, shift.roundToPx()) }
            .fillMaxWidth()
            .height(68.dp)
            .shadow(16.dp, RoundedCornerShape(34.dp))
            .clip(RoundedCornerShape(34.dp))
            .background(Dim.Nav)
            .padding(6.dp)
    ) {
        val cell = maxWidth / tabs.size
        val x by animateDpAsState(
            cell * selected.ordinal + (cell - 22.dp) / 2,
            spring(dampingRatio = 0.62f, stiffness = 500f),
            label = "navX"
        )
        Box(
            Modifier
                .offset(x = x, y = 52.dp)
                .size(22.dp, 4.dp)
                .shadow(8.dp, RoundedCornerShape(2.dp), ambientColor = barColor, spotColor = barColor)
                .background(barColor, RoundedCornerShape(2.dp))
        )
        Row(Modifier.fillMaxSize().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { t ->
                if (t == HomeTab.Connect) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Dim.Accent)
                                .clickable(role = Role.Button, onClickLabel = "Scan QR code") { onSelect(t) },
                            contentAlignment = Alignment.Center
                        ) { Icon(t.icon, "Scan QR code", Modifier.size(26.dp), tint = Dim.OnAccent) }
                    }
                } else {
                    val active = t == selected
                    val color by animateColorAsState(if (active) TabColor[t] ?: Dim.Accent else Dim.Mid, tween(250), label = "tabColor")
                    val lift by animateDpAsState(if (active) (-2).dp else 0.dp, spring(dampingRatio = 0.5f), label = "lift")
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // no ripple: the colour and the bar already show the tap
                            .selectable(
                                selected = active, interactionSource = null, indication = null,
                                role = Role.Tab, onClick = { onSelect(t) }
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(t.icon, null, Modifier.size(22.dp).offset(y = lift), tint = color)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            t.label, fontSize = 11.5.sp, color = color,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
