package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.ToolCatalog
import com.example.model.InspectionMode
import com.example.model.InstalledAppInfo
import com.example.model.TargetKind
import com.example.ui.CraftAppUiState
import com.example.ui.InspectionUiState
import com.example.ui.components.ModeSegmentedSelector
import com.example.ui.components.StatusPill

@Composable
fun WorkbenchScreen(
    uiState: CraftAppUiState,
    onSelectTargetKind: (TargetKind) -> Unit,
    onUpdateUrl: (String) -> Unit,
    onInspectWebsite: (String?) -> Unit,
    onUpdateAppSearch: (String) -> Unit,
    onRefreshApps: () -> Unit,
    onInspectApp: (InstalledAppInfo) -> Unit,
    onInspectFile: (Uri) -> Unit,
    onModeChanged: (InspectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectFile(uri)
        }
    }

    val toolsForKind = ToolCatalog.allTools.filter { uiState.selectedTargetKind in it.supportedTargets }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Workbench Banner
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(168.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_workbench_1796927333925),
                            contentDescription = "Craft Anything Workbench Blueprint",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0x660B0F17),
                                            Color(0xEE0B0F17)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusPill(
                                    text = "STUDY -> BUILD -> CHECK",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                StatusPill(
                                    text = uiState.mode.displayName.uppercase(),
                                    containerColor = if (uiState.mode == InspectionMode.CLEAN_ROOM) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    contentColor = if (uiState.mode == InspectionMode.CLEAN_ROOM) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                )
                            }
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = stringResource(R.string.hero_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }

            // Mode Toggle Card (Clean-Room vs Deep Mode)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Inspection Isolation Mode",
                            style = MaterialTheme.typography.titleMedium
                        )
                        ModeSegmentedSelector(
                            mode = uiState.mode,
                            onModeSelected = onModeChanged
                        )
                        Text(
                            text = if (uiState.mode == InspectionMode.CLEAN_ROOM) {
                                stringResource(R.string.mode_clean_room_desc)
                            } else {
                                stringResource(R.string.mode_deep_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Target Kind Selector + Point Form
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "1. Point at a Software Target",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TargetKind.entries.forEach { kind ->
                                val icon = when (kind) {
                                    TargetKind.WEBSITE -> Icons.Filled.Language
                                    TargetKind.ANDROID_APP -> Icons.Filled.Android
                                    TargetKind.LOCAL_FILE -> Icons.Filled.FolderOpen
                                }
                                FilterChip(
                                    selected = uiState.selectedTargetKind == kind,
                                    onClick = { onSelectTargetKind(kind) },
                                    label = { Text(kind.displayName) },
                                    leadingIcon = {
                                        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    modifier = Modifier.testTag("target_kind_${kind.name.lowercase()}")
                                )
                            }
                        }

                        when (uiState.selectedTargetKind) {
                            TargetKind.WEBSITE -> {
                                OutlinedTextField(
                                    value = uiState.urlInput,
                                    onValueChange = onUpdateUrl,
                                    label = { Text(stringResource(R.string.target_website)) },
                                    placeholder = { Text("https://example.com") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { onInspectWebsite(null) }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("website_url_input")
                                )
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        "https://example.com",
                                        "https://news.ycombinator.com",
                                        "https://github.com/storytold/craft-anything"
                                    ).forEach { preset ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.clickable {
                                                onUpdateUrl(preset)
                                            }
                                        ) {
                                            Text(
                                                text = preset.removePrefix("https://"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onInspectWebsite(null) },
                                    enabled = uiState.inspectionState !is InspectionUiState.Loading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("inspect_website_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.action_inspect))
                                }
                            }

                            TargetKind.ANDROID_APP -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = uiState.appSearchQuery,
                                        onValueChange = onUpdateAppSearch,
                                        label = { Text("Filter installed apps") },
                                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("app_search_input")
                                    )
                                    IconButton(
                                        onClick = onRefreshApps,
                                        modifier = Modifier.testTag("refresh_apps_button")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh apps")
                                    }
                                }
                                if (uiState.isLoadingApps) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Text("Scanning launchable Android packages...", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }

                            TargetKind.LOCAL_FILE -> {
                                Text(
                                    text = "Pick any .apk, .zip, .dex, .so, .json, .html, .xml, .pdf, or binary file via Android's Storage Access Framework.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                    enabled = uiState.inspectionState !is InspectionUiState.Loading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("pick_file_button")
                                ) {
                                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.action_pick_file))
                                }
                            }
                        }

                        if (uiState.inspectionState is InspectionUiState.Loading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = uiState.inspectionState.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (uiState.inspectionState is InspectionUiState.Error) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = uiState.inspectionState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Installed apps list when ANDROID_APP is active
            if (uiState.selectedTargetKind == TargetKind.ANDROID_APP) {
                val filteredApps = uiState.installedApps.filter { app ->
                    val q = uiState.appSearchQuery.trim()
                    q.isBlank() || app.label.contains(q, ignoreCase = true) || app.packageName.contains(q, ignoreCase = true)
                }.take(40)

                items(filteredApps, key = { it.packageName }) { app ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_item_${app.packageName}")
                            .clickable { onInspectApp(app) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "v${app.versionName} • targetSdk ${app.targetSdk}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { onInspectApp(app) }) {
                                Text("Inspect")
                            }
                        }
                    }
                }
            }

            // Engine Toolset Readiness Preview
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Craft Engine Probes (${toolsForKind.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        toolsForKind.forEach { tool ->
                            val locked = tool.requiresDeepMode && uiState.mode == InspectionMode.CLEAN_ROOM
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    contentDescription = if (locked) "Locked in Clean-Room" else "Active",
                                    tint = if (locked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tool.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        tool.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    text = if (locked) "DEEP ONLY" else "READY",
                                    containerColor = if (locked) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    },
                                    contentColor = if (locked) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
