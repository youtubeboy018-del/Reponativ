package com.example.ui.screens.workspace

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.AssetStorageHelper
import com.example.engine.HtmlToNativeParser
import com.example.engine.LogoStorageHelper
import com.example.engine.TemplateCatalog
import com.example.model.AppProject
import com.example.model.CustomAssetItem
import com.example.model.RenderEngineMode
import com.example.model.ScreenOrientationMode
import com.example.model.SourceLanguage
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.JetBrainsMonoFontFamily

private val accentOptions = listOf(0xFF00DFAA, 0xFF7C8CFF, 0xFFFFB74D, 0xFF38BDF8, 0xFFF472B6)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HtmlDesignTab(
    project: AppProject,
    strings: StudioStrings,
    language: AppLanguage,
    onUploadHtmlClick: () -> Unit,
    onPickLogoUri: (Uri) -> Unit,
    onRemoveLogo: () -> Unit,
    onAddCustomAssets: (List<Uri>) -> Unit,
    onRenameCustomAsset: (assetId: String, newName: String) -> Unit,
    onRemoveCustomAsset: (assetId: String) -> Unit,
    onQuickBuildClick: (String) -> Unit,
    onHtmlChanged: (String) -> Unit,
    onIdentitySave: (
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int,
        engine: RenderEngineMode,
        sourceLang: SourceLanguage,
        phpEndpointUrl: String,
        orientation: ScreenOrientationMode,
        accent: Long
    ) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onFeedback: (String) -> Unit
) {
    val safeEditorCharLimit = 35_000
    val isBn = language == AppLanguage.BN
    val clipboardContext = LocalContext.current
    var htmlDraft by remember(project.id) { mutableStateOf(project.htmlContent) }
    var lastSavedHtml by remember(project.id) { mutableStateOf(project.htmlContent) }
    val submittedHtmlDigests = remember(project.id) { ArrayDeque<String>() }

    fun htmlDigest(value: String): String =
        "${value.length}:${value.hashCode()}:${value.take(24)}:${value.takeLast(24)}"

    fun recordSubmittedHtml(value: String) {
        val dig = htmlDigest(value)
        if (submittedHtmlDigests.lastOrNull() != dig) {
            if (submittedHtmlDigests.size >= 30) {
                submittedHtmlDigests.removeFirst()
            }
            submittedHtmlDigests.addLast(dig)
        }
    }

    val latestOnHtmlChanged by rememberUpdatedState(onHtmlChanged)
    val latestHtmlDraft by rememberUpdatedState(htmlDraft)

    fun commitHtmlIfDirty() {
        val current = latestHtmlDraft
        if (current != lastSavedHtml) {
            lastSavedHtml = current
            recordSubmittedHtml(current)
            latestOnHtmlChanged(current)
        }
    }

    fun pasteDirectFromClipboard() {
        val cm = clipboardContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val pasted = runCatching {
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(clipboardContext)?.toString()
            } else {
                null
            }
        }.getOrNull()
        if (pasted.isNullOrBlank()) {
            onFeedback(if (isBn) "ক্লিপবোর্ডে কোনো কোড নেই" else "Clipboard is empty")
            return
        }
        val maxChars = 10 * 1024 * 1024
        if (pasted.length > maxChars) {
            onFeedback(if (isBn) "HTML কোড ১০ MB-এর বেশি হতে পারবে না" else "HTML exceeds 10 MB limit")
            return
        }
        htmlDraft = pasted
        lastSavedHtml = pasted
        recordSubmittedHtml(pasted)
        latestOnHtmlChanged(pasted)
        val kb = (pasted.toByteArray(Charsets.UTF_8).size / 1024).coerceAtLeast(1)
        onFeedback(
            if (isBn) "কোড পেস্ট ও সেভ হয়েছে ($kb KB)!"
            else "HTML pasted & saved ($kb KB)!"
        )
    }

    LaunchedEffect(project.htmlContent) {
        val incomingDigest = htmlDigest(project.htmlContent)
        if (incomingDigest in submittedHtmlDigests) {
            lastSavedHtml = project.htmlContent
        } else if (project.htmlContent.length != htmlDraft.length || project.htmlContent != htmlDraft) {
            htmlDraft = project.htmlContent
            lastSavedHtml = project.htmlContent
        }
    }

    LaunchedEffect(htmlDraft) {
        if (htmlDraft.length <= safeEditorCharLimit && htmlDraft != lastSavedHtml) {
            delay(300L)
            commitHtmlIfDirty()
        }
    }

    var appName by remember(project.id) { mutableStateOf(project.appName) }
    var packageName by remember(project.id) { mutableStateOf(project.packageName) }
    var versionName by remember(project.id) { mutableStateOf(project.versionName) }
    var versionCodeText by remember(project.id) { mutableStateOf(project.versionCode.toString()) }
    var sourceLanguage by remember(project.id) { mutableStateOf(project.sourceLanguage) }
    var phpEndpointUrl by remember(project.id) { mutableStateOf(project.phpEndpointUrl) }
    var orientationMode by remember(project.id) { mutableStateOf(project.orientationMode) }
    var accentHex by remember(project.id) { mutableStateOf(project.accentColorHex) }

    val latestProject by rememberUpdatedState(project)
    val latestOnIdentitySave by rememberUpdatedState(onIdentitySave)

    fun isIdentityDirty(p: AppProject): Boolean {
        val codeInt = versionCodeText.toIntOrNull()?.coerceAtLeast(1) ?: p.versionCode
        return appName.trim() != p.appName ||
            packageName.trim() != p.packageName ||
            versionName.trim() != p.versionName ||
            codeInt != p.versionCode ||
            sourceLanguage != p.sourceLanguage ||
            phpEndpointUrl.trim() != p.phpEndpointUrl ||
            orientationMode != p.orientationMode ||
            accentHex != p.accentColorHex
    }

    fun flushIdentityIfDirty() {
        val p = latestProject
        if (isIdentityDirty(p)) {
            latestOnIdentitySave(
                appName.trim().ifBlank { p.appName },
                packageName.trim().ifBlank { p.packageName },
                versionName.trim().ifBlank { "1.0.0" },
                (versionCodeText.toIntOrNull() ?: p.versionCode).coerceAtLeast(1),
                RenderEngineMode.HYBRID_BRIDGE,
                sourceLanguage,
                phpEndpointUrl.trim(),
                orientationMode,
                accentHex
            )
        }
    }

    LaunchedEffect(
        appName,
        packageName,
        versionName,
        versionCodeText,
        sourceLanguage,
        phpEndpointUrl,
        orientationMode,
        accentHex
    ) {
        if (isIdentityDirty(latestProject)) {
            delay(250L)
            flushIdentityIfDirty()
        }
    }

    DisposableEffect(project.id) {
        onDispose {
            commitHtmlIfDirty()
            flushIdentityIfDirty()
        }
    }

    val clipboardManager = LocalClipboardManager.current
    var renamingAsset by remember { mutableStateOf<CustomAssetItem?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val logoBitmap = remember(project.logoPath) { LogoStorageHelper.loadBitmap(project.logoPath) }
    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickLogoUri(uri)
    }

    val galleryAssetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) onAddCustomAssets(uris)
    }

    val fileAssetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onAddCustomAssets(uris)
    }

    val parsed = remember(htmlDraft, appName) {
        HtmlToNativeParser.parse(htmlDraft, appName)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Custom App Logo + 1-Tap Build Card
            item(key = "logo_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = strings.appLogoLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(accentHex).copy(alpha = 0.16f))
                                    .border(1.dp, Color(accentHex).copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (logoBitmap != null) {
                                    Image(
                                        bitmap = logoBitmap.asImageBitmap(),
                                        contentDescription = stringResource(R.string.cd_project_logo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Android,
                                        contentDescription = null,
                                        tint = Color(accentHex),
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            logoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("workspace_pick_logo_button")
                                    ) {
                                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = stringResource(R.string.cd_pick_logo), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.pickLogoBtn, maxLines = 1)
                                    }

                                    if (project.logoPath != null) {
                                        OutlinedButton(
                                            onClick = onRemoveLogo,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("workspace_remove_logo_button")
                                        ) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                FilledTonalButton(
                                    onClick = {
                                        commitHtmlIfDirty()
                                        flushIdentityIfDirty()
                                        onQuickBuildClick(latestHtmlDraft)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("workspace_quick_build_button")
                                ) {
                                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.quickOneTapBuild)
                                }
                            }
                        }
                    }
                }
            }

            // Upload index.html / index.php Banner Card
            item(key = "upload_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = project.importedFileName,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${sourceLanguage.labelEn} • ${htmlDraft.length} chars",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = onUploadHtmlClick,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("workspace_upload_html_button")
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.uploadIndexHtml)
                            }
                        }

                        Text(
                            text = strings.detectedNativeNodes,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (sourceLanguage == SourceLanguage.WEBVIEW_URL) {
                                NodeCountChip("WebView Live")
                                NodeCountChip(phpEndpointUrl.ifBlank { "No URL set" }.take(28))
                            } else {
                                NodeCountChip("${project.customAssets.size} Assets / Pages")
                                NodeCountChip("${parsed.buttonCount} Buttons")
                                NodeCountChip("${parsed.inputCount} Inputs")
                            }
                        }
                    }
                }
            }

            // Optional Custom Assets Card (Gallery Images/Videos + CSS/JS/Audio/Font Files + Rename)
            item(key = "assets_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FolderZip,
                                    contentDescription = stringResource(R.string.cd_add_asset),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = strings.assetsSectionTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            NodeCountChip("${project.customAssets.size} files")
                        }

                        Text(
                            text = strings.assetsSectionSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    galleryAssetPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("add_gallery_asset_button")
                            ) {
                                Icon(Icons.Filled.PermMedia, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.addFromGalleryBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { fileAssetPicker.launch(arrayOf("*/*")) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("add_file_asset_button")
                            ) {
                                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.addAnyAssetBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (project.customAssets.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                project.customAssets.forEach { asset ->
                                    CustomAssetRow(
                                        asset = asset,
                                        onRename = {
                                            renamingAsset = asset
                                            renameDraft = asset.fileName
                                        },
                                        onCopyName = {
                                            clipboardManager.setText(AnnotatedString(asset.fileName))
                                            onFeedback("Copied: ${asset.fileName}")
                                        },
                                        onDelete = { onRemoveCustomAsset(asset.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // HTML / PHP Code Editor Card
            item(key = "editor_card") {
                val isLargeHtml = htmlDraft.length > safeEditorCharLimit
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = strings.pasteOrEditHtml,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (!isLargeHtml && htmlDraft != lastSavedHtml) {
                                FilledTonalButton(
                                    onClick = { commitHtmlIfDirty() },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("save_html_button")
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Apply")
                                }
                            }
                        }

                        // Direct clipboard paste bypasses Compose TextField freeze on giant HTML
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { pasteDirectFromClipboard() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("html_paste_large_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (isBn) "বড় কোড পেস্ট করুন" else "Paste Big HTML",
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = onUploadHtmlClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("html_import_inline_button")
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (isBn) "ফাইল / ZIP" else "File / ZIP",
                                    maxLines = 1
                                )
                            }
                        }

                        if (isLargeHtml) {
                            val sizeKb = remember(htmlDraft.length) { (htmlDraft.length / 1024).coerceAtLeast(1) }
                            val lineCount = remember(htmlDraft) { htmlDraft.count { it == '\n' } + 1 }
                            val previewSlice = remember(htmlDraft) { htmlDraft.take(2_500) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "বড় HTML Safe Mode • ~$sizeKb KB • $lineCount লাইন"
                                        } else {
                                            "Large HTML Safe Mode • ~$sizeKb KB • $lineCount lines"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "অ্যাপ যাতে ক্র্যাশ বা হ্যাং না করে তাই পুরো কোডটি নিরাপদে ফাইলে সেভ রাখা হয়েছে। APK/AAB বিল্ড ও প্রিভিউতে ১০০% সম্পূর্ণ কোডই কাজ করবে।"
                                        } else {
                                            "Full source is safely stored on disk to prevent editor crashes. 100% of your code is used in Preview and APK/AAB builds."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            ) {
                                Text(
                                    text = "$previewSlice\n\n... (${htmlDraft.length - previewSlice.length} more chars safely stored)",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .testTag("html_large_preview_text")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { pasteDirectFromClipboard() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("html_replace_clipboard_button")
                                ) {
                                    Text(if (isBn) "নতুন কোড পেস্ট" else "Replace from Clipboard", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        htmlDraft = TemplateCatalog.starterHtmlDefault
                                        commitHtmlIfDirty()
                                    },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("html_reset_starter_button")
                                ) {
                                    Text(if (isBn) "রিসেট" else "Reset")
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = htmlDraft,
                                onValueChange = { incoming ->
                                    if (incoming.length > safeEditorCharLimit) {
                                        htmlDraft = incoming
                                        lastSavedHtml = incoming
                                        recordSubmittedHtml(incoming)
                                        latestOnHtmlChanged(incoming)
                                        val kb = (incoming.length / 1024).coerceAtLeast(1)
                                        onFeedback(
                                            if (isBn) "বড় কোড ($kb KB) Safe Mode-এ সেভ হয়েছে!"
                                            else "Large HTML ($kb KB) saved in Safe Mode!"
                                        )
                                    } else {
                                        htmlDraft = incoming
                                    }
                                },
                                textStyle = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                ),
                                minLines = 10,
                                maxLines = 16,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("html_source_editor")
                            )
                        }
                    }
                }
            }

            // App Identity & Native Configuration
            item(key = "identity_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = strings.appIdentitySection,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        OutlinedTextField(
                            value = appName,
                            onValueChange = { appName = it.take(30) },
                            label = { Text(strings.appNameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text(strings.packageNameLabel) },
                            textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = versionName,
                                onValueChange = { versionName = it },
                                label = { Text(strings.versionNameLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = versionCodeText,
                                onValueChange = { v -> versionCodeText = v.filter { it.isDigit() } },
                                label = { Text(strings.versionCodeLabel) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(strings.presetPickerLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SourceLanguage.entries.forEach { langOpt ->
                                FilterChip(
                                    selected = sourceLanguage == langOpt,
                                    onClick = {
                                        sourceLanguage = langOpt
                                        flushIdentityIfDirty()
                                    },
                                    label = { Text(if (language == AppLanguage.BN) langOpt.labelBn else langOpt.labelEn) }
                                )
                            }
                        }

                        if (sourceLanguage == SourceLanguage.WEBVIEW_URL || sourceLanguage == SourceLanguage.PHP_HYBRID) {
                            OutlinedTextField(
                                value = phpEndpointUrl,
                                onValueChange = { phpEndpointUrl = it },
                                label = {
                                    Text(
                                        if (sourceLanguage == SourceLanguage.WEBVIEW_URL) strings.websiteUrlLabel
                                        else strings.phpEndpointLabel
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (sourceLanguage == SourceLanguage.WEBVIEW_URL) strings.websiteUrlHint
                                        else "https://api.example.com/index.php"
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("workspace_website_url_input")
                            )
                            if (sourceLanguage == SourceLanguage.WEBVIEW_URL) {
                                Text(
                                    text = strings.websitePresetHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Text(strings.orientationLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScreenOrientationMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = orientationMode == mode,
                                    onClick = {
                                        orientationMode = mode
                                        flushIdentityIfDirty()
                                    },
                                    label = { Text(if (language == AppLanguage.BN) mode.labelBn else mode.label, maxLines = 1) }
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onFullscreenChange(!project.fullscreenMode) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fullscreen,
                                    contentDescription = stringResource(R.string.cd_fullscreen_toggle),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.fullscreenModeLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = strings.fullscreenModeHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = project.fullscreenMode,
                                    onCheckedChange = onFullscreenChange,
                                    modifier = Modifier.testTag("design_fullscreen_switch")
                                )
                            }
                        }

                        Text(strings.accentColorLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            accentOptions.forEach { hex ->
                                val selected = accentHex == hex
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            accentHex = hex
                                            flushIdentityIfDirty()
                                        }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                commitHtmlIfDirty()
                                onIdentitySave(
                                    appName,
                                    packageName,
                                    versionName,
                                    versionCodeText.toIntOrNull() ?: 1,
                                    RenderEngineMode.HYBRID_BRIDGE,
                                    sourceLanguage,
                                    phpEndpointUrl,
                                    orientationMode,
                                    accentHex
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_identity_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.savedSuccess)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    renamingAsset?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingAsset = null },
            title = { Text(strings.renameAssetTitle, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("e.g. logo.png, css/style.css") },
                    textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_asset_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameDraft.isNotBlank()) {
                            onRenameCustomAsset(target.id, renameDraft)
                        }
                        renamingAsset = null
                    },
                    modifier = Modifier.testTag("rename_asset_confirm_button")
                ) {
                    Text(strings.renameBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingAsset = null }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }
}

@Composable
private fun CustomAssetRow(
    asset: CustomAssetItem,
    onRename: () -> Unit,
    onCopyName: () -> Unit,
    onDelete: () -> Unit
) {
    val thumb = remember(asset.storedPath) {
        if (AssetStorageHelper.isImageAsset(asset)) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(asset.storedPath, opts)?.asImageBitmap()
            }.getOrNull()
        } else null
    }
    val sizeKb = (asset.sizeBytes / 1024L).coerceAtLeast(1L)
    val extBadge = asset.fileName.substringAfterLast('.', "FILE").uppercase().take(4)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb,
                        contentDescription = asset.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = extBadge,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = asset.fileName,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$sizeKb KB • ${asset.mimeType.substringAfterLast('/')}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onRename,
                modifier = Modifier.testTag("rename_asset_${asset.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.cd_rename_asset),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onCopyName,
                modifier = Modifier.testTag("copy_asset_${asset.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_asset_name),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_asset_${asset.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_asset),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun NodeCountChip(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
