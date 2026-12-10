package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.TargetKind
import com.example.model.ToolDefinition
import com.example.model.UnknownStatus
import com.example.ui.CraftAppUiState
import com.example.ui.InspectionUiState
import com.example.ui.components.CleanRoomGuardCard
import com.example.ui.components.CodeBlockViewer
import com.example.ui.components.LiveBreakpointWebView
import com.example.ui.components.ModeSegmentedSelector
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun InspectorScreen(
    uiState: CraftAppUiState,
    toolsForTarget: List<ToolDefinition>,
    onModeChangedAndReinspect: (InspectionMode) -> Unit,
    onRunStudy: () -> Unit,
    onRunTool: (ToolDefinition) -> Unit,
    onClearToolBanner: () -> Unit,
    onSetBreakpointWidth: (Int) -> Unit,
    onFeatureSearchChanged: (String) -> Unit,
    onAddUnknown: (String) -> Unit,
    onCycleUnknown: (String) -> Unit,
    onDeleteUnknown: (String) -> Unit,
    onStudyFunction: (String, List<String>) -> Unit,
    onDismissFunctionStudy: () -> Unit,
    onBuildDossier: () -> String?,
    onGoToWorkbench: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val readyState = uiState.inspectionState as? InspectionUiState.Ready
    if (readyState == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.widthIn(max = 520.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = stringResource(R.string.empty_inspector_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = stringResource(R.string.empty_inspector_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onGoToWorkbench,
                        modifier = Modifier.testTag("empty_go_workbench_button")
                    ) {
                        Text("Open Workbench")
                    }
                }
            }
        }
        return
    }

    val ev: InspectionEvidence = readyState.evidence
    var inspectorSubTab by rememberSaveable { mutableIntStateOf(0) }
    var newUnknownInput by rememberSaveable { mutableStateOf("") }
    val subTabs = listOf("Overview", "Disasm & Formats", "Hex & Search", "Tools & Unknowns")

    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val dossier = onBuildDossier()
        if (uri != null && dossier != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(dossier.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Target Header + CTA to Study + Export Dossier
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ev.targetTitle,
                                    style = MaterialTheme.typography.headlineSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = ev.targetIdentifier,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(
                                text = ev.modeUsed.displayName.uppercase(),
                                containerColor = if (ev.modeUsed == InspectionMode.CLEAN_ROOM) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = if (ev.modeUsed == InspectionMode.CLEAN_ROOM) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ev.summaryMetrics.forEach { (k, v) ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(v, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }

                        ModeSegmentedSelector(
                            mode = ev.modeUsed,
                            onModeSelected = { selected ->
                                if (selected != ev.modeUsed) {
                                    onModeChangedAndReinspect(selected)
                                }
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onRunStudy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("send_to_study_button")
                            ) {
                                Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("AI Study")
                            }
                            IconButton(
                                onClick = {
                                    val dossier = onBuildDossier() ?: return@IconButton
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Craft Dossier: ${ev.targetTitle}")
                                        putExtra(Intent.EXTRA_TEXT, dossier)
                                    }
                                    context.startActivity(Intent.createChooser(send, "Export Dossier"))
                                },
                                modifier = Modifier.testTag("share_dossier_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "Share dossier")
                            }
                            IconButton(
                                onClick = { exportDocLauncher.launch("${ev.targetTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_")}_dossier.md") },
                                modifier = Modifier.testTag("save_dossier_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = "Save dossier")
                            }
                        }
                    }
                }
            }

            // AI Decompile / Function Study Result Sheet Card
            if (!uiState.functionStudyTitle.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "native_function_study: ${uiState.functionStudyTitle}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = onDismissFunctionStudy) {
                                    Icon(Icons.Filled.Close, contentDescription = "Close")
                                }
                            }
                            if (uiState.isFunctionStudying) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            }
                            Text(
                                text = uiState.functionStudyResult.orEmpty(),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (!uiState.toolOutputBanner.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uiState.toolOutputBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onClearToolBanner) {
                                Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subTabs.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = inspectorSubTab == idx,
                            onClick = { inspectorSubTab = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("inspector_subtab_$idx")
                        )
                    }
                }
            }

            when (inspectorSubTab) {
                0 -> {
                    // Live Multi-Viewport WebView Breakpoint Probe for Websites
                    if (ev.targetKind == TargetKind.WEBSITE) {
                        item {
                            LiveBreakpointWebView(
                                title = "Live Clean-Room Viewport Probe",
                                url = ev.targetIdentifier,
                                breakpointWidthPx = uiState.breakpointWidthPx,
                                onBreakpointSelected = onSetBreakpointWidth
                            )
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Target Headers & Metadata", style = MaterialTheme.typography.titleMedium)
                                ev.headersOrMetadata.forEach { (k, v) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(0.38f))
                                        Text(v, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.62f))
                                    }
                                }
                            }
                        }
                    }

                    if (ev.designTokens.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Extracted Design Tokens", style = MaterialTheme.typography.titleMedium)
                                    ev.designTokens.take(24).forEach { token ->
                                        Text("• $token", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    if (ev.endpointsAndUrls.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Discovered Links & Endpoints", style = MaterialTheme.typography.titleMedium)
                                    ev.endpointsAndUrls.take(30).forEach { url ->
                                        Text(url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    if (ev.rawPreviewText.isNotBlank()) {
                        item {
                            CodeBlockViewer(title = "Content / Manifest Preview", code = ev.rawPreviewText)
                        }
                    }
                }

                1 -> {
                    if (ev.modeUsed == InspectionMode.CLEAN_ROOM && ev.structureEntries.isEmpty()) {
                        item { CleanRoomGuardCard(onEnableDeepMode = { onModeChangedAndReinspect(InspectionMode.DEEP) }) }
                    } else {
                        // DEX Disassembler & Method Study
                        ev.dexSummary?.let { dex ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.DataObject, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(8.dp))
                                            Text("DEX Disassembler (${dex.dexVersion})", style = MaterialTheme.typography.titleMedium)
                                        }
                                        Text(
                                            text = "Classes: ${dex.classDefCount} • Methods: ${dex.methodCount} • Fields: ${dex.fieldCount} • Strings: ${dex.stringCount}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        if (dex.sampleClasses.isNotEmpty()) {
                                            CodeBlockViewer(title = "Sample DEX Class Descriptors", code = dex.sampleClasses.joinToString("\n"))
                                        }
                                    }
                                }
                            }
                            items(dex.sampleMethods.take(15)) { m ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${m.methodName}${m.signature}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                                Text(m.className, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    onStudyFunction("${m.className}.${m.methodName}", m.disassembly)
                                                }
                                            ) {
                                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("AI Decompile")
                                            }
                                        }
                                        if (m.disassembly.isNotEmpty()) {
                                            CodeBlockViewer(
                                                title = "Dalvik Opcodes (${m.codeSizeBytes}B)",
                                                code = m.disassembly.joinToString("\n")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // ELF Native Sections, Symbols & Disassembly
                        ev.elfSummary?.let { elf ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("ELF Binary (${elf.architecture})", style = MaterialTheme.typography.titleMedium)
                                            OutlinedButton(
                                                onClick = {
                                                    onStudyFunction(
                                                        elf.entryName,
                                                        elf.disassemblyPreview + elf.dynamicSymbols.take(20)
                                                    )
                                                }
                                            ) {
                                                Text("AI Decompile")
                                            }
                                        }
                                        Text("${elf.bitness} • ${elf.endianness} • ${elf.elfType}", style = MaterialTheme.typography.bodySmall)
                                        if (elf.sections.isNotEmpty()) {
                                            CodeBlockViewer(
                                                title = "ELF Sections (${elf.sections.size})",
                                                code = elf.sections.joinToString("\n") { "${it.name.padEnd(18)} ${it.type.padEnd(10)} ${it.offsetHex} (${it.sizeBytes}B)" }
                                            )
                                        }
                                        if (elf.dynamicSymbols.isNotEmpty()) {
                                            CodeBlockViewer(
                                                title = "Dynamic Symbols (.dynstr)",
                                                code = elf.dynamicSymbols.joinToString("\n")
                                            )
                                        }
                                        if (elf.disassemblyPreview.isNotEmpty()) {
                                            CodeBlockViewer(
                                                title = ".text Instruction Slice",
                                                code = elf.disassemblyPreview.joinToString("\n")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // SQLite Database Inspector
                        ev.sqliteSummary?.let { sq ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                            Spacer(Modifier.width(8.dp))
                                            Text("SQLite Inspector (${sq.tableCount} tables)", style = MaterialTheme.typography.titleMedium)
                                        }
                                        sq.tables.forEach { t ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text("${t.name} (${t.rowCount} rows)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                                    Text(t.columns.joinToString(", "), style = MaterialTheme.typography.labelSmall)
                                                    t.sampleRows.forEach { r ->
                                                        Text(r, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // PCAP / HAR Packet Capture Viewer
                        ev.pcapSummary?.let { pc ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.NetworkCheck, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                            Spacer(Modifier.width(8.dp))
                                            Text("${pc.formatName} (${pc.totalPackets} packets)", style = MaterialTheme.typography.titleMedium)
                                        }
                                        Text("Protocols: ${pc.protocolsDetected.entries.joinToString { "${it.key}=${it.value}" }}", style = MaterialTheme.typography.labelMedium)
                                        pc.packets.take(25).forEach { pkt ->
                                            Text("#${pkt.index} [${pkt.timestampSec}] ${pkt.info}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }

                        // WebAssembly (WASM) Viewer
                        ev.wasmSummary?.let { wm ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("WebAssembly Module v${wm.version} (${wm.sections.size} sections)", style = MaterialTheme.typography.titleMedium)
                                        wm.sections.forEach { sec ->
                                            Text("• [${sec.id}] ${sec.name}: ${sec.sizeBytes} bytes", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (wm.exportedNames.isNotEmpty()) {
                                            Text("Exports: ${wm.exportedNames.joinToString(", ")}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }

                        // PE / .NET / Mach-O Binary Header Viewer
                        ev.binaryHeaderSummary?.let { bh ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("${bh.formatFamily} Header (${bh.architecture})", style = MaterialTheme.typography.titleMedium)
                                        Text("${bh.bitness} • ${bh.subsystemOrFileType}", style = MaterialTheme.typography.bodySmall)
                                        if (bh.sections.isNotEmpty()) {
                                            CodeBlockViewer(
                                                title = "Sections / Segments (${bh.sectionCount})",
                                                code = bh.sections.joinToString("\n")
                                            )
                                        }
                                        if (bh.importedOrCommandNotes.isNotEmpty()) {
                                            CodeBlockViewer(
                                                title = "CLR / Load Commands",
                                                code = bh.importedOrCommandNotes.joinToString("\n")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(ev.structureEntries.take(80)) { entry ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (entry.detail.isNotBlank()) {
                                            Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    StatusPill(
                                        text = entry.kind,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    // Feature Finder (core_feature_find) + Hex & Entropy
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("core_feature_find (Cross-Artifact Search)", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(
                                    value = uiState.featureSearchQuery,
                                    onValueChange = onFeatureSearchChanged,
                                    label = { Text("Trace keyword (e.g. auth, http, token, sql)") },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("feature_finder_input")
                                )
                                if (uiState.featureSearchQuery.isNotBlank()) {
                                    if (uiState.featureSearchHits.isEmpty()) {
                                        Text("No matches found.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        uiState.featureSearchHits.forEach { hit ->
                                            Text(hit, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (ev.modeUsed == InspectionMode.CLEAN_ROOM) {
                        item { CleanRoomGuardCard(onEnableDeepMode = { onModeChangedAndReinspect(InspectionMode.DEEP) }) }
                    } else {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Shannon Entropy: ${String.format("%.3f", ev.entropyScore)} / 8.000 bits/byte", style = MaterialTheme.typography.titleSmall)
                                    LinearProgressIndicator(
                                        progress = { (ev.entropyScore / 8.0).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                    )
                                }
                            }
                        }

                        if (ev.hexPreview.isNotEmpty()) {
                            item {
                                CodeBlockViewer(title = "Hex + ASCII Dump (Header Slice)", code = ev.hexPreview.joinToString("\n"))
                            }
                        }

                        if (ev.extractedStrings.isNotEmpty()) {
                            item {
                                CodeBlockViewer(title = "Extracted Printable Strings (${ev.extractedStrings.size})", code = ev.extractedStrings.take(120).joinToString("\n"))
                            }
                        }
                    }
                }

                3 -> {
                    // Hypotheses & Unknowns Tracker (core_unknown_add / core_unknown_verify)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Hypotheses & Unknowns Ledger", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newUnknownInput,
                                        onValueChange = { newUnknownInput = it },
                                        placeholder = { Text("Add open question or hypothesis...") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("unknown_input")
                                    )
                                    IconButton(
                                        onClick = {
                                            if (newUnknownInput.isNotBlank()) {
                                                onAddUnknown(newUnknownInput)
                                                newUnknownInput = ""
                                            }
                                        },
                                        modifier = Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = "Add unknown", tint = MaterialTheme.colorScheme.onPrimary)
                                    }
                                }

                                uiState.unknowns.forEach { unk ->
                                    val pillBg = when (unk.status) {
                                        UnknownStatus.OPEN -> MaterialTheme.colorScheme.secondaryContainer
                                        UnknownStatus.VERIFIED -> MaterialTheme.colorScheme.tertiaryContainer
                                        UnknownStatus.REFUTED -> MaterialTheme.colorScheme.errorContainer
                                    }
                                    val pillFg = when (unk.status) {
                                        UnknownStatus.OPEN -> MaterialTheme.colorScheme.onSecondaryContainer
                                        UnknownStatus.VERIFIED -> MaterialTheme.colorScheme.onTertiaryContainer
                                        UnknownStatus.REFUTED -> MaterialTheme.colorScheme.onErrorContainer
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(unk.question, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        StatusPill(
                                            text = unk.status.label,
                                            containerColor = pillBg,
                                            contentColor = pillFg,
                                            modifier = Modifier.clickable { onCycleUnknown(unk.id) }
                                        )
                                        IconButton(onClick = { onDeleteUnknown(unk.id) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Tools Runner
                    items(toolsForTarget, key = { it.id }) { tool ->
                        val blocked = tool.requiresDeepMode && ev.modeUsed == InspectionMode.CLEAN_ROOM
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tool.name, style = MaterialTheme.typography.titleSmall)
                                    Text(tool.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedButton(
                                    onClick = { onRunTool(tool) },
                                    modifier = Modifier.testTag("run_tool_${tool.id}")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (blocked) "Locked" else "Run")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
