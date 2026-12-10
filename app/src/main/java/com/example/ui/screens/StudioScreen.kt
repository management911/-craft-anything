package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BuildOutput
import com.example.model.PipelineStage
import com.example.model.TargetKind
import com.example.model.TargetStack
import com.example.ui.CraftAppUiState
import com.example.ui.InspectionUiState
import com.example.ui.PipelineUiState
import com.example.ui.components.CodeBlockViewer
import com.example.ui.components.LiveBreakpointWebView
import com.example.ui.components.PipelineStepperBar
import com.example.ui.components.StatusPill

@Composable
fun StudioScreen(
    uiState: CraftAppUiState,
    onSelectStage: (PipelineStage) -> Unit,
    onSelectStack: (TargetStack) -> Unit,
    onSelectCodeFile: (Int) -> Unit,
    onSetBreakpointWidth: (Int) -> Unit,
    onRunStudy: () -> Unit,
    onRunBuild: (Boolean) -> Unit,
    onRunCheck: () -> Unit,
    onRunFullPipeline: () -> Unit,
    onSendChat: (String) -> Unit,
    onGoToWorkbench: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val readyEvidence = (uiState.inspectionState as? InspectionUiState.Ready)?.evidence
    var chatExpanded by rememberSaveable { mutableStateOf(false) }
    var chatInput by rememberSaveable { mutableStateOf("") }
    var compareBuiltPreview by rememberSaveable { mutableStateOf(true) }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val built = uiState.buildOutput
        if (uri != null && built != null) {
            val bundle = built.files.joinToString("\n\n") { "// === ${it.fileName} ===\n${it.code}" }
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bundle.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    if (readyEvidence == null) {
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
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(stringResource(R.string.empty_studio_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.empty_studio_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onGoToWorkbench,
                        modifier = Modifier.testTag("studio_go_workbench_button")
                    ) {
                        Text("Inspect a Target First")
                    }
                }
            }
        }
        return
    }

    val isPipelineRunning = uiState.pipelineState is PipelineUiState.Running
    val assembledHtmlPreview = remember(uiState.buildOutput) {
        assembleHtmlPreview(uiState.buildOutput)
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
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(readyEvidence.targetTitle, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "${readyEvidence.targetKind.displayName} • ${readyEvidence.modeUsed.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            uiState.checkReport?.let { report ->
                                StatusPill(
                                    text = "FIDELITY ${report.fidelityScore}%",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }

                        PipelineStepperBar(
                            activeStage = uiState.activeStudioStage,
                            studyDone = uiState.studySpec != null,
                            buildDone = uiState.buildOutput != null,
                            checkDone = uiState.checkReport != null,
                            onStageSelected = onSelectStage
                        )

                        Text("Output Craft Stack", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TargetStack.entries.forEach { stack ->
                                FilterChip(
                                    selected = uiState.selectedStack == stack,
                                    onClick = { onSelectStack(stack) },
                                    label = { Text(stack.displayName) },
                                    modifier = Modifier.testTag("stack_${stack.name.lowercase()}")
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onRunFullPipeline,
                            enabled = !isPipelineRunning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_full_pipeline_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Auto-Run Full Loop (Study -> Build -> Check)")
                        }
                    }
                }
            }

            when (val ps = uiState.pipelineState) {
                is PipelineUiState.Running -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Running ${ps.stage.name} via Gemini Agent (${ps.streamChars} chars streamed)...", style = MaterialTheme.typography.titleSmall)
                                }
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                is PipelineUiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(ps.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
                        }
                    }
                }
                PipelineUiState.Idle -> Unit
            }

            when (uiState.activeStudioStage) {
                PipelineStage.STUDY -> {
                    val study = uiState.studySpec
                    if (study == null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Step 1: Study Target Architecture", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Gemini will synthesize the extracted ${readyEvidence.modeUsed.displayName} evidence into components, data flow, design tokens, and testable clean-room requirements.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = onRunStudy,
                                        enabled = !isPipelineRunning,
                                        modifier = Modifier.fillMaxWidth().testTag("run_study_button")
                                    ) {
                                        Icon(Icons.Filled.Science, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Generate Study Spec")
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Architecture Overview", style = MaterialTheme.typography.titleMedium)
                                    Text(study.architectureOverview, style = MaterialTheme.typography.bodyMedium)
                                    Text("Data & Control Flow", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(study.dataFlow, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (study.techNotes.isNotBlank()) {
                                        Text("Technical Notes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                                        Text(study.techNotes, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        items(study.coreComponents) { comp ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(comp.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(comp.role, style = MaterialTheme.typography.bodySmall)
                                    comp.behaviors.forEach { b ->
                                        Text("• $b", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (study.cleanRoomRequirements.isNotEmpty()) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Clean-Room Requirements", style = MaterialTheme.typography.titleMedium)
                                        study.cleanRoomRequirements.forEachIndexed { idx, req ->
                                            Text("${idx + 1}. $req", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = onRunStudy, enabled = !isPipelineRunning, modifier = Modifier.testTag("rerun_study_button")) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Re-Study")
                                }
                                Button(
                                    onClick = { onRunBuild(false) },
                                    enabled = !isPipelineRunning,
                                    modifier = Modifier.weight(1f).testTag("proceed_to_build_button")
                                ) {
                                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Build in ${uiState.selectedStack.displayName}")
                                }
                            }
                        }
                    }
                }

                PipelineStage.BUILD -> {
                    val build = uiState.buildOutput
                    if (uiState.studySpec == null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Complete Step 1 (Study) First", style = MaterialTheme.typography.titleMedium)
                                    Button(onClick = onRunStudy, enabled = !isPipelineRunning) { Text("Run Study Now") }
                                }
                            }
                        }
                    } else if (build == null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Step 2: Build Clean-Room Implementation", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Generate clean-room ${uiState.selectedStack.displayName} source files derived strictly from the Study specification.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { onRunBuild(false) },
                                        enabled = !isPipelineRunning,
                                        modifier = Modifier.fillMaxWidth().testTag("run_build_button")
                                    ) {
                                        Icon(Icons.Filled.Build, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Generate Clean-Room Build")
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(build.stackName, style = MaterialTheme.typography.titleMedium)
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    val bundle = build.files.joinToString("\n\n") { "// === ${it.fileName} ===\n${it.code}" }
                                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_SUBJECT, "${readyEvidence.targetTitle} (${build.stackName})")
                                                        putExtra(Intent.EXTRA_TEXT, bundle)
                                                    }
                                                    context.startActivity(Intent.createChooser(sendIntent, "Export Crafted Code"))
                                                },
                                                modifier = Modifier.testTag("share_built_code_button")
                                            ) {
                                                Icon(Icons.Filled.Share, contentDescription = "Share code")
                                            }
                                            IconButton(
                                                onClick = { saveFileLauncher.launch("crafted_bundle.txt") },
                                                modifier = Modifier.testTag("save_built_code_button")
                                            ) {
                                                Icon(Icons.Filled.Download, contentDescription = "Save bundle")
                                            }
                                        }
                                    }
                                    Text(build.summary, style = MaterialTheme.typography.bodyMedium)
                                    if (build.setupInstructions.isNotBlank()) {
                                        Text("Setup: ${build.setupInstructions}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        if (!assembledHtmlPreview.isNullOrBlank()) {
                            item {
                                LiveBreakpointWebView(
                                    title = "Live Crafted Web App Preview",
                                    htmlContent = assembledHtmlPreview,
                                    breakpointWidthPx = uiState.breakpointWidthPx,
                                    onBreakpointSelected = onSetBreakpointWidth
                                )
                            }
                        }

                        if (build.files.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    build.files.forEachIndexed { idx, f ->
                                        FilterChip(
                                            selected = uiState.selectedCodeFileIndex == idx,
                                            onClick = { onSelectCodeFile(idx) },
                                            label = { Text(f.fileName) },
                                            modifier = Modifier.testTag("built_file_tab_$idx")
                                        )
                                    }
                                }
                            }
                            val activeFile = build.files.getOrElse(uiState.selectedCodeFileIndex) { build.files.first() }
                            item {
                                Text(activeFile.purpose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                CodeBlockViewer(title = "${activeFile.fileName} (${activeFile.language})", code = activeFile.code)
                            }
                        }

                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { onRunBuild(false) }, enabled = !isPipelineRunning) { Text("Rebuild") }
                                Button(
                                    onClick = onRunCheck,
                                    enabled = !isPipelineRunning,
                                    modifier = Modifier.weight(1f).testTag("proceed_to_check_button")
                                ) {
                                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Run Check Verification")
                                }
                            }
                        }
                    }
                }

                PipelineStage.CHECK -> {
                    val check = uiState.checkReport
                    if (uiState.buildOutput == null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Run Step 2 (Build) Before Checking", style = MaterialTheme.typography.titleMedium)
                                    Button(
                                        onClick = { if (uiState.studySpec == null) onRunStudy() else onRunBuild(false) },
                                        enabled = !isPipelineRunning
                                    ) {
                                        Text(if (uiState.studySpec == null) "Run Study First" else "Run Build First")
                                    }
                                }
                            }
                        }
                    } else if (check == null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Step 3: Check & Gap Analysis", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Compare the generated implementation against the Study spec and inspected evidence to produce a fidelity score and actionable gap checklist.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = onRunCheck,
                                        enabled = !isPipelineRunning,
                                        modifier = Modifier.fillMaxWidth().testTag("run_check_button")
                                    ) {
                                        Icon(Icons.Filled.VerifiedUser, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Run Parity Check")
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f))
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Fidelity Parity Score", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${check.fidelityScore}%",
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (check.fidelityScore / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(10.dp)
                                    )
                                    Text(check.verdict, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        // Visual Side-by-Side Comparison when inspecting a Website & building HTML/JS
                        if (readyEvidence.targetKind == TargetKind.WEBSITE && !assembledHtmlPreview.isNullOrBlank()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = compareBuiltPreview,
                                            onClick = { compareBuiltPreview = true },
                                            label = { Text("View Built App") }
                                        )
                                        FilterChip(
                                            selected = !compareBuiltPreview,
                                            onClick = { compareBuiltPreview = false },
                                            label = { Text("View Original Target") }
                                        )
                                    }
                                    LiveBreakpointWebView(
                                        title = if (compareBuiltPreview) "Built Clean-Room App (${uiState.breakpointWidthPx}px)" else "Original Target (${uiState.breakpointWidthPx}px)",
                                        url = if (compareBuiltPreview) null else readyEvidence.targetIdentifier,
                                        htmlContent = if (compareBuiltPreview) assembledHtmlPreview else null,
                                        breakpointWidthPx = uiState.breakpointWidthPx,
                                        onBreakpointSelected = onSetBreakpointWidth
                                    )
                                }
                            }
                        }

                        if (check.passedChecks.isNotEmpty()) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Verified Checks (${check.passedChecks.size})", style = MaterialTheme.typography.titleMedium)
                                        check.passedChecks.forEach { passed ->
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                                                Text(passed, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        items(check.gaps) { gap ->
                            val isCritical = gap.severity.equals("Critical", ignoreCase = true)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                border = BorderStroke(1.dp, if (isCritical) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Filled.Warning, contentDescription = null, tint = if (isCritical) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(gap.title, style = MaterialTheme.typography.titleSmall)
                                        }
                                        StatusPill(
                                            text = "${gap.severity} • ${gap.status}",
                                            containerColor = if (isCritical) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = if (isCritical) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Text(gap.detail, style = MaterialTheme.typography.bodySmall)
                                    Text("Fix: ${gap.fixSuggestion}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = { onRunBuild(true) },
                                enabled = !isPipelineRunning,
                                modifier = Modifier.fillMaxWidth().testTag("iterate_fix_gaps_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Iterate & Fix Gaps in Build")
                            }
                        }
                    }
                }
            }

            // Collapsible AI Coding Agent Chat Panel
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Ask Craft Agent (${uiState.chatMessages.size})", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(
                                onClick = { chatExpanded = !chatExpanded },
                                modifier = Modifier.testTag("toggle_agent_chat_button")
                            ) {
                                Icon(if (chatExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = "Toggle chat")
                            }
                        }

                        AnimatedVisibility(visible = chatExpanded) {
                            Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                uiState.chatMessages.forEach { msg ->
                                    val isUser = msg.role == "user"
                                    Surface(
                                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                                if (!uiState.streamingChatReply.isNullOrBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(uiState.streamingChatReply, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = chatInput,
                                        onValueChange = { chatInput = it },
                                        placeholder = { Text("Ask about behavior, endpoints, or code...") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("agent_chat_input")
                                    )
                                    IconButton(
                                        onClick = {
                                            val q = chatInput
                                            if (q.isNotBlank()) {
                                                chatInput = ""
                                                onSendChat(q)
                                            }
                                        },
                                        enabled = !uiState.isChatSending && chatInput.isNotBlank(),
                                        modifier = Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)).testTag("send_agent_chat_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.onPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun assembleHtmlPreview(build: BuildOutput?): String? {
    if (build == null || build.files.isEmpty()) return null
    val htmlFile = build.files.firstOrNull { it.fileName.endsWith(".html", ignoreCase = true) } ?: return null
    val css = build.files.filter { it.fileName.endsWith(".css", ignoreCase = true) }.joinToString("\n") { it.code }
    val js = build.files.filter { it.fileName.endsWith(".js", ignoreCase = true) }.joinToString("\n") { it.code }
    return buildString {
        append(htmlFile.code)
        if (css.isNotBlank()) append("\n<style>\n$css\n</style>")
        if (js.isNotBlank()) append("\n<script>\n$js\n</script>")
    }
}
