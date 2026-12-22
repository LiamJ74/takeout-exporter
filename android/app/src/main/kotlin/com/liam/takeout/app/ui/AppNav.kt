package com.liam.takeout.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.liam.takeout.app.Graph
import com.liam.takeout.app.dest.DestConfig
import com.liam.takeout.app.dest.TestResult
import com.liam.takeout.app.google.SignInActivity
import com.liam.takeout.app.ui.screens.*

/**
 * Single-Activity navigation. The permanent landing (once signed in) is the Home hub, a pure function
 * of [UiState]; the flow screens (preparation, transfer, result) and Destinations/Settings are reached
 * from it as overlays. Signed out shows the connect screen. Compact = one pane; unfolded = destinations
 * pane on the left, the current view on the right.
 */
@Composable
fun AppNav(vm: AppViewModel, width: WindowWidthSizeClass) {
    val ctx = LocalContext.current
    var ui by remember { mutableStateOf(vm.ui) }
    DisposableEffect(vm) { vm.listener = { ui = it }; ui = vm.ui; onDispose { vm.listener = null } }
    LaunchedEffect(Unit) { vm.restore(Graph.last) }

    var dests by remember { mutableStateOf(Graph.dests.load()) }
    val results = remember { mutableStateMapOf<String, TestResult>() }
    var picked by remember { mutableStateOf<String?>(null) }
    var showDests by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showFlow by remember { mutableStateOf(false) }

    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) vm.refresh()
    }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            picked = uri.toString()
        }
    }
    val doSignIn = { signIn.launch(Intent(ctx, SignInActivity::class.java)) }

    // Home's primary button: an action for resting states, otherwise open the live detail screen.
    val onPrimary: () -> Unit = {
        when (val s = ui) {
            UiState.SignedOut -> doSignIn()
            UiState.NeedDestinations -> showDests = true
            is UiState.Preparing -> { if (!s.created) vm.createExport(); showFlow = true }
            is UiState.Ready -> { vm.transferAll(); showFlow = true }
            else -> showFlow = true
        }
    }

    val destPane: @Composable (Boolean) -> Unit = { withContinue ->
        DestinationsScreen(
            dests, results, picked, { pickTree.launch(null) },
            onAdd = { c: DestConfig, s -> Graph.dests.add(c, s); dests = Graph.dests.load(); picked = null },
            onTest = { c -> Thread { results[c.id] = Graph.testDest(c) }.start() },
            onDelete = { c -> Graph.dests.remove(c.id); dests = Graph.dests.load() },
            onContinue = if (withContinue) ({ showDests = false; vm.refresh() }) else null,
        )
    }

    // The flow detail reached from Home (preparation / transfer / result). Ready lives on Home itself.
    val flow: @Composable () -> Unit = {
        when (val s = ui) {
            is UiState.Preparing -> PreparationScreen(s.created, vm::createExport)
            is UiState.Finished -> TermineScreen(s.sent, s.destinations, dests, vm::refresh)
            UiState.SignedOut, UiState.NeedDestinations, is UiState.Ready -> Unit
            else -> TransfertScreen(s, doSignIn, vm::recreate, vm::resume, vm::refresh)
        }
    }

    val body: @Composable () -> Unit = {
        when {
            showSettings -> SettingsScreen(Graph.settings, onBack = { showSettings = false }, onDestinations = { showSettings = false; showDests = true })
            showDests -> Column {
                BackBar { showDests = false }
                Box(Modifier.weight(1f)) { destPane(true) }
            }
            showFlow -> Column {
                BackBar { showFlow = false }
                Box(Modifier.weight(1f)) { flow() }
            }
            else -> HomeScreen(
                ui, bytesOf(ui), partsOf(ui), dests,
                Graph.history.lastAt, Graph.history.lastPhotos, Graph.history.spaceSavedBytes,
                onSettings = { showSettings = true }, onDestinations = { showDests = true }, onPrimary = onPrimary,
            )
        }
    }

    Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = com.liam.takeout.app.ui.theme.P.Bg) {
        when {
            ui == UiState.SignedOut -> ConnexionScreen(doSignIn)
            width == WindowWidthSizeClass.Compact -> body()
            else -> Row {
                Box(Modifier.weight(1f)) { destPane(false) }
                Box(Modifier.weight(1f)) { body() }
            }
        }
    }
}

private fun bytesOf(ui: UiState) = (ui as? UiState.Ready)?.bytes ?: 0
private fun partsOf(ui: UiState) = (ui as? UiState.Ready)?.parts ?: 0

@Composable
private fun BackBar(onBack: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        IconButton(onBack) { BackIcon(22.dp, com.liam.takeout.app.ui.theme.P.Faint) }
    }
