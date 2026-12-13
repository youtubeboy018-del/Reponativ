package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.NativeHardwareBridge
import com.example.model.AppProject
import com.example.model.PermissionCatalog
import com.example.model.ProtectionLevel
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.screens.workspace.NativePreviewSurface
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RunnerScreen(
    project: AppProject?,
    strings: StudioStrings,
    language: AppLanguage,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showPermissionsSheet by remember { mutableStateOf(false) }
    var permissionRefreshNonce by remember { mutableIntStateOf(0) }
    var pickedMediaLabel by remember { mutableStateOf<String?>(null) }
    val askDbOnLaunch = project?.notificationConfig?.let { it.adminPushEnabled && it.adminAskConnectOnLaunch } == true
    var showDbPrompt by remember(project?.id, askDbOnLaunch) { mutableStateOf(askDbOnLaunch) }
    var dbConnected by remember(project?.id, askDbOnLaunch) { mutableStateOf(!askDbOnLaunch) }

    fun showMsg(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val runtimePermsToPrompt = remember(project?.enabledPermissions) {
        buildList {
            val enabled = project?.enabledPermissions.orEmpty()
            if ("CAMERA" in enabled) add(Manifest.permission.CAMERA)
            if ("RECORD_AUDIO" in enabled) add(Manifest.permission.RECORD_AUDIO)
            if ("ACCESS_COARSE_LOCATION" in enabled || "ACCESS_FINE_LOCATION" in enabled) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if ("POST_NOTIFICATIONS" in enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if ("BLUETOOTH_CONNECT" in enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if ("ACCESS_MEDIA_LOCATION" in enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
            if ("BODY_SENSORS" in enabled) {
                add(Manifest.permission.BODY_SENSORS)
            }
        }.distinct()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionRefreshNonce++
        val grantedCount = results.count { it.value }
        if (results.isNotEmpty()) {
            showMsg("Runtime permissions: $grantedCount/${results.size} granted")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedMediaLabel = uri.lastPathSegment ?: "Selected media"
            showMsg("Photo Picker selected: $pickedMediaLabel")
        }
    }

    // Apply true immersive fullscreen mode in live preview when project.fullscreenMode is enabled
    val isFullscreen = project?.fullscreenMode == true
    DisposableEffect(isFullscreen) {
        val activity = context as? Activity
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controller != null && isFullscreen) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Automatically request enabled runtime permissions when entering the launched app!
    LaunchedEffect(project?.id, runtimePermsToPrompt) {
        if (project != null && runtimePermsToPrompt.isNotEmpty()) {
            val missing = runtimePermsToPrompt.filter { !NativeHardwareBridge.hasPermission(context, it) }
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    Scaffold(
        contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.systemBars,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (!isFullscreen) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("runner_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                        Column {
                            Text(
                                text = project?.appName ?: "Native App",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Live Native Runtime • ${project?.enabledPermissions?.size ?: 0} perms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showPermissionsSheet = true }
                            .testTag("runner_permissions_hud_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Perms & API",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
            }
        }
    ) { innerPadding ->
        if (project == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .let {
                        if (isFullscreen) it.imePadding()
                        else it.padding(innerPadding).navigationBarsPadding().imePadding()
                    }
            ) {
                NativePreviewSurface(
                    project = project,
                    dbConnected = dbConnected,
                    onDbConnectRequested = { dbConnected = true },
                    onActionFeedback = ::showMsg,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showDbPrompt && project != null) {
        val isBn = language == AppLanguage.BN
        AlertDialog(
            onDismissRequest = { showDbPrompt = false },
            title = {
                Text(if (isBn) "Firebase / ডাটাবেস কানেকশন" else "Firebase / Database Connection")
            },
            text = {
                Text(
                    if (isBn) {
                        "অ্যাপটি কি আপনার Firebase / ডাটাবেস এবং লাইভ নোটিফিকেশনের সাথে কানেক্ট করবে?"
                    } else {
                        "Connect this app to live Firebase / Database & push notifications now?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        dbConnected = true
                        showDbPrompt = false
                        showMsg(if (isBn) "ডাটাবেস ও পুশ সিস্টেম চালু হয়েছে!" else "Database & push system connected!")
                    },
                    modifier = Modifier.testTag("runner_db_connect_yes_button")
                ) {
                    Text(if (isBn) "হ্যাঁ (Yes)" else "Yes")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        dbConnected = false
                        showDbPrompt = false
                        showMsg(if (isBn) "অফলাইন মোডে চালু হয়েছে" else "Running without live database")
                    },
                    modifier = Modifier.testTag("runner_db_connect_no_button")
                ) {
                    Text(if (isBn) "না (No)" else "No")
                }
            }
        )
    }

    if (showPermissionsSheet && project != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val enabledSpecs = remember(project.enabledPermissions, permissionRefreshNonce) {
            project.enabledPermissions.mapNotNull { PermissionCatalog.findById(it) }
        }

        ModalBottomSheet(
            onDismissRequest = { showPermissionsSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.testBridgeActions,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (runtimePermsToPrompt.isNotEmpty()) {
                    Button(
                        onClick = { permissionLauncher.launch(runtimePermsToPrompt.toTypedArray()) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("runner_request_all_perms_button")
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.requestEnabledPermsNow)
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {
                            if ("VIBRATE" in project.enabledPermissions) {
                                NativeHardwareBridge.vibrate(context, 140L)
                                showMsg("Haptic vibration triggered!")
                            } else {
                                showMsg("Enable VIBRATE permission in Studio")
                            }
                        },
                        leadingIcon = { Icon(Icons.Filled.Vibration, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Vibrate") }
                    )
                    AssistChip(
                        onClick = {
                            if ("POST_NOTIFICATIONS" in project.enabledPermissions) {
                                val sent = NativeHardwareBridge.sendNotification(
                                    context,
                                    project.appName,
                                    "Live Native Notification works!"
                                )
                                showMsg(if (sent) "Notification dispatched!" else "Allow Notifications permission first")
                            } else {
                                showMsg("Enable POST_NOTIFICATIONS in Studio")
                            }
                        },
                        leadingIcon = { Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Notify") }
                    )
                    AssistChip(
                        onClick = { showMsg(NativeHardwareBridge.getCoarseLocationSummary(context)) },
                        leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("GPS Read") }
                    )
                    AssistChip(
                        onClick = { showMsg(NativeHardwareBridge.getDeviceSummary(context)) },
                        leadingIcon = { Icon(Icons.Filled.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Device Info") }
                    )
                    AssistChip(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.PermMedia, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Photo Picker") }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = enabledSpecs, key = { it.id }) { spec ->
                        val isGranted = if (spec.protectionLevel == ProtectionLevel.NORMAL) {
                            true
                        } else if (spec.canTestLiveInSandbox) {
                            NativeHardwareBridge.hasPermission(context, spec.manifestName)
                        } else {
                            false
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (language == AppLanguage.BN) spec.titleBn else spec.titleEn,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = spec.manifestName,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isGranted) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = when {
                                            spec.protectionLevel == ProtectionLevel.NORMAL -> strings.permStatusNormal
                                            isGranted -> strings.permStatusGranted
                                            spec.canTestLiveInSandbox -> strings.permStatusNotGranted
                                            else -> "Exported"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
