package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.CraftAiAgent
import com.example.data.CraftDatabase
import com.example.data.CraftPreferences
import com.example.data.CraftRepository
import com.example.data.CraftWorkspace
import com.example.data.UserSettings
import com.example.engine.CraftCliRunner
import com.example.engine.CraftMcpServer
import com.example.engine.TargetInspectorEngine
import com.example.engine.ToolCatalog
import com.example.engine.ToolExecutor
import com.example.model.AgentChatMessage
import com.example.model.BuildOutput
import com.example.model.CheckReport
import com.example.model.CliLogEntry
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.InstalledAppInfo
import com.example.model.InvestigationUnknown
import com.example.model.McpServerStatus
import com.example.model.PipelineStage
import com.example.model.StudySpec
import com.example.model.TargetKind
import com.example.model.TargetStack
import com.example.model.ToolDefinition
import com.example.model.UnknownStatus
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "CraftViewModel"

sealed interface PipelineUiState {
    data object Idle : PipelineUiState
    data class Running(val stage: PipelineStage, val streamChars: Int = 0) : PipelineUiState
    data class Error(val message: String) : PipelineUiState
}

sealed interface InspectionUiState {
    data object Idle : InspectionUiState
    data class Loading(val label: String) : InspectionUiState
    data class Ready(val evidence: InspectionEvidence) : InspectionUiState
    data class Error(val message: String) : InspectionUiState
}

data class CraftAppUiState(
    val selectedTab: Int = 0,
    val selectedTargetKind: TargetKind = TargetKind.WEBSITE,
    val urlInput: String = "https://example.com",
    val mode: InspectionMode = InspectionMode.CLEAN_ROOM,
    val selectedStack: TargetStack = TargetStack.KOTLIN_COMPOSE,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val appSearchQuery: String = "",
    val selectedApp: InstalledAppInfo? = null,
    val selectedFileUri: Uri? = null,
    val activeWorkspaceId: String? = null,
    val inspectionState: InspectionUiState = InspectionUiState.Idle,
    val pipelineState: PipelineUiState = PipelineUiState.Idle,
    val activeStudioStage: PipelineStage = PipelineStage.STUDY,
    val studySpec: StudySpec? = null,
    val buildOutput: BuildOutput? = null,
    val checkReport: CheckReport? = null,
    val selectedCodeFileIndex: Int = 0,
    val chatMessages: List<AgentChatMessage> = emptyList(),
    val streamingChatReply: String? = null,
    val isChatSending: Boolean = false,
    val toolOutputBanner: String? = null,
    val breakpointWidthPx: Int = 375,
    val featureSearchQuery: String = "",
    val featureSearchHits: List<String> = emptyList(),
    val unknowns: List<InvestigationUnknown> = emptyList(),
    val functionStudyTitle: String? = null,
    val functionStudyResult: String? = null,
    val isFunctionStudying: Boolean = false,
    val cliLogs: List<CliLogEntry> = listOf(
        CliLogEntry(
            id = "boot",
            command = "craft-anything-cli doctor",
            output = "Craft Anything Android Engine ready. Type 'help' to list all commands.",
            timestamp = System.currentTimeMillis()
        )
    ),
    val mcpTestOutput: String? = null
)

class CraftViewModel(application: Application) : AndroidViewModel(application) {

    private val database = CraftDatabase.getInstance(application)
    private val repository = CraftRepository(database.craftProjectDao())
    private val preferences = CraftPreferences(application)
    private val inspectorEngine = TargetInspectorEngine()
    private val aiAgent = CraftAiAgent()

    private val _uiState = MutableStateFlow(CraftAppUiState())
    val uiState: StateFlow<CraftAppUiState> = _uiState.asStateFlow()

    private val mcpServer = CraftMcpServer(
        scope = viewModelScope,
        activeEvidenceProvider = { (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence },
        modeProvider = { _uiState.value.mode },
        unknownsProvider = { _uiState.value.unknowns },
        studySpecProvider = { _uiState.value.studySpec },
        savedTargetCountProvider = { savedWorkspaces.value.size }
    )
    val mcpStatus: StateFlow<McpServerStatus> = mcpServer.status

    val settings: StateFlow<UserSettings> = preferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val savedWorkspaces: StateFlow<List<CraftWorkspace>> = repository.workspacesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val chatHistory = mutableListOf<Content>()

    init {
        viewModelScope.launch {
            preferences.settingsFlow.collect { pref ->
                _uiState.update { state ->
                    if (state.inspectionState is InspectionUiState.Idle) {
                        state.copy(mode = pref.defaultMode, selectedStack = pref.defaultStack)
                    } else {
                        state
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        mcpServer.stop()
    }

    fun selectTab(index: Int) {
        _uiState.update { it.copy(selectedTab = index) }
        if (index == 0 && _uiState.value.selectedTargetKind == TargetKind.ANDROID_APP && _uiState.value.installedApps.isEmpty()) {
            loadInstalledApps()
        }
    }

    fun selectTargetKind(kind: TargetKind) {
        _uiState.update { it.copy(selectedTargetKind = kind) }
        if (kind == TargetKind.ANDROID_APP && _uiState.value.installedApps.isEmpty()) {
            loadInstalledApps()
        }
    }

    fun updateUrlInput(url: String) {
        _uiState.update { it.copy(urlInput = url) }
    }

    fun updateAppSearchQuery(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun setBreakpointWidth(widthPx: Int) {
        _uiState.update { it.copy(breakpointWidthPx = widthPx) }
    }

    fun setInspectionMode(mode: InspectionMode, reinspectIfReady: Boolean = false) {
        _uiState.update { it.copy(mode = mode) }
        viewModelScope.launch {
            preferences.setDefaultMode(mode)
        }
        if (reinspectIfReady) {
            val current = _uiState.value
            if (current.inspectionState is InspectionUiState.Ready) {
                when (current.selectedTargetKind) {
                    TargetKind.WEBSITE -> inspectWebsite()
                    TargetKind.ANDROID_APP -> current.selectedApp?.let { inspectApp(it) }
                    TargetKind.LOCAL_FILE -> current.selectedFileUri?.let { inspectFile(it) }
                }
            }
        }
    }

    fun selectStack(stack: TargetStack) {
        _uiState.update { it.copy(selectedStack = stack) }
        viewModelScope.launch { preferences.setDefaultStack(stack) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkTheme(enabled) }
    }

    fun selectStudioStage(stage: PipelineStage) {
        _uiState.update { it.copy(activeStudioStage = stage) }
    }

    fun selectCodeFile(index: Int) {
        _uiState.update { it.copy(selectedCodeFileIndex = index) }
    }

    fun clearToolBanner() {
        _uiState.update { it.copy(toolOutputBanner = null) }
    }

    fun updateFeatureSearch(query: String) {
        val ev = (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence
        val hits = if (ev != null && query.isNotBlank()) {
            inspectorEngine.searchFeatureAcrossEvidence(ev, query)
        } else {
            emptyList()
        }
        _uiState.update { it.copy(featureSearchQuery = query, featureSearchHits = hits) }
    }

    fun addUnknown(question: String) {
        val q = question.trim()
        if (q.isBlank()) return
        val item = InvestigationUnknown(id = UUID.randomUUID().toString(), question = q)
        _uiState.update { it.copy(unknowns = listOf(item) + it.unknowns) }
        viewModelScope.launch { persistCurrentWorkspace() }
    }

    fun cycleUnknownStatus(id: String) {
        _uiState.update { state ->
            state.copy(
                unknowns = state.unknowns.map { item ->
                    if (item.id != id) item
                    else {
                        val next = when (item.status) {
                            UnknownStatus.OPEN -> UnknownStatus.VERIFIED
                            UnknownStatus.VERIFIED -> UnknownStatus.REFUTED
                            UnknownStatus.REFUTED -> UnknownStatus.OPEN
                        }
                        item.copy(status = next)
                    }
                }
            )
        }
        viewModelScope.launch { persistCurrentWorkspace() }
    }

    fun verifyMatchingUnknown(query: String): String {
        val q = query.trim()
        val match = _uiState.value.unknowns.firstOrNull {
            it.question.contains(q, ignoreCase = true) || it.id == q
        } ?: return "No unknown matched '$q'."
        cycleUnknownStatus(match.id)
        val updated = _uiState.value.unknowns.firstOrNull { it.id == match.id }
        return "Updated '${match.question}' -> ${updated?.status?.label ?: "Updated"}"
    }

    fun deleteUnknown(id: String) {
        _uiState.update { state -> state.copy(unknowns = state.unknowns.filterNot { it.id == id }) }
        viewModelScope.launch { persistCurrentWorkspace() }
    }

    fun buildExportDossier(): String? {
        val ev = (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence ?: return null
        return inspectorEngine.buildMarkdownDossier(ev, _uiState.value.studySpec, _uiState.value.unknowns)
    }

    fun studyFunctionWithAi(symbolTitle: String, disassemblyLines: List<String>) {
        val ev = (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence ?: return
        _uiState.update {
            it.copy(
                functionStudyTitle = symbolTitle,
                functionStudyResult = "Analyzing $symbolTitle...",
                isFunctionStudying = true
            )
        }
        viewModelScope.launch {
            try {
                val res = aiAgent.studyFunctionOrSymbol(ev, symbolTitle, disassemblyLines) { partial ->
                    _uiState.update { it.copy(functionStudyResult = partial) }
                }
                _uiState.update { it.copy(functionStudyResult = res, isFunctionStudying = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Function study failed", e)
                _uiState.update {
                    it.copy(
                        functionStudyResult = "Error: ${e.localizedMessage ?: "Function study failed."}",
                        isFunctionStudying = false
                    )
                }
            }
        }
    }

    fun dismissFunctionStudy() {
        _uiState.update { it.copy(functionStudyTitle = null, functionStudyResult = null, isFunctionStudying = false) }
    }

    fun runCliCommand(command: String) {
        val state = _uiState.value
        val activeEv = (state.inspectionState as? InspectionUiState.Ready)?.evidence
        val (output, isErr) = CraftCliRunner.runCommand(
            context = getApplication(),
            rawCommand = command,
            activeEvidence = activeEv,
            mode = state.mode,
            unknowns = state.unknowns,
            studySpec = state.studySpec,
            savedTargetCount = savedWorkspaces.value.size,
            mcpRunning = mcpStatus.value.isRunning,
            breakpointWidthPx = state.breakpointWidthPx,
            onAddUnknown = ::addUnknown,
            onVerifyUnknown = ::verifyMatchingUnknown,
            onTriggerStudy = ::runStudyStep,
            onTriggerBuild = { runBuildStep(false) },
            onTriggerCheck = ::runCheckStep,
            onTriggerFunctionStudy = ::studyFunctionWithAi,
            onStartMcp = { mcpServer.start() },
            onStopMcp = { mcpServer.stop() }
        )
        if (output.isBlank()) return
        val entry = CliLogEntry(
            id = UUID.randomUUID().toString(),
            command = command,
            output = output,
            timestamp = System.currentTimeMillis(),
            isError = isErr
        )
        _uiState.update { it.copy(cliLogs = (it.cliLogs + entry).takeLast(40)) }
    }

    fun toggleMcpServer() {
        if (mcpStatus.value.isRunning) mcpServer.stop() else mcpServer.start()
    }

    fun testMcpRpc(method: String) {
        val payload = when (method) {
            "tools/list" -> """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
            "core_evidence_show" -> """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"core_evidence_show","arguments":{}}}"""
            else -> """{"jsonrpc":"2.0","id":3,"method":"initialize"}"""
        }
        val response = mcpServer.executeJsonRpc(payload)
        _uiState.update { it.copy(mcpTestOutput = response) }
    }

    fun loadInstalledApps() {
        if (_uiState.value.isLoadingApps) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            try {
                val apps = inspectorEngine.listLaunchableApps(getApplication())
                _uiState.update {
                    it.copy(
                        installedApps = apps,
                        isLoadingApps = false,
                        selectedApp = it.selectedApp ?: apps.firstOrNull()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to list installed apps", e)
                _uiState.update { it.copy(isLoadingApps = false) }
            }
        }
    }

    fun inspectWebsite(customUrl: String? = null) {
        val targetUrl = (customUrl ?: _uiState.value.urlInput).trim()
        if (targetUrl.isBlank()) {
            _uiState.update { it.copy(inspectionState = InspectionUiState.Error("Please enter a valid website URL.")) }
            return
        }
        _uiState.update {
            it.copy(
                selectedTargetKind = TargetKind.WEBSITE,
                urlInput = targetUrl,
                inspectionState = InspectionUiState.Loading("Probing $targetUrl...")
            )
        }
        viewModelScope.launch {
            try {
                val evidence = inspectorEngine.inspectWebsite(targetUrl, _uiState.value.mode)
                applyNewEvidence(evidence)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Website inspection failed", e)
                _uiState.update {
                    it.copy(
                        inspectionState = InspectionUiState.Error(
                            e.localizedMessage ?: "Failed to connect to $targetUrl"
                        )
                    )
                }
            }
        }
    }

    fun inspectApp(app: InstalledAppInfo) {
        _uiState.update {
            it.copy(
                selectedTargetKind = TargetKind.ANDROID_APP,
                selectedApp = app,
                inspectionState = InspectionUiState.Loading("Inspecting ${app.label}...")
            )
        }
        viewModelScope.launch {
            try {
                val evidence = inspectorEngine.inspectInstalledApp(
                    getApplication(),
                    app,
                    _uiState.value.mode
                )
                applyNewEvidence(evidence)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "App inspection failed", e)
                _uiState.update {
                    it.copy(
                        inspectionState = InspectionUiState.Error(
                            e.localizedMessage ?: "Unable to inspect ${app.packageName}"
                        )
                    )
                }
            }
        }
    }

    fun inspectFile(uri: Uri) {
        _uiState.update {
            it.copy(
                selectedTargetKind = TargetKind.LOCAL_FILE,
                selectedFileUri = uri,
                inspectionState = InspectionUiState.Loading("Analyzing selected file...")
            )
        }
        viewModelScope.launch {
            try {
                val evidence = inspectorEngine.inspectLocalFile(
                    getApplication(),
                    uri,
                    _uiState.value.mode
                )
                applyNewEvidence(evidence)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "File inspection failed", e)
                _uiState.update {
                    it.copy(
                        inspectionState = InspectionUiState.Error(
                            e.localizedMessage ?: "Failed to read selected file."
                        )
                    )
                }
            }
        }
    }

    private suspend fun applyNewEvidence(evidence: InspectionEvidence) {
        val workspace = repository.newWorkspaceFromEvidence(
            evidence = evidence,
            stack = _uiState.value.selectedStack
        )
        repository.saveWorkspace(workspace)
        chatHistory.clear()
        _uiState.update {
            it.copy(
                activeWorkspaceId = workspace.id,
                inspectionState = InspectionUiState.Ready(evidence),
                pipelineState = PipelineUiState.Idle,
                studySpec = null,
                buildOutput = null,
                checkReport = null,
                unknowns = emptyList(),
                selectedCodeFileIndex = 0,
                chatMessages = emptyList(),
                streamingChatReply = null,
                featureSearchQuery = "",
                featureSearchHits = emptyList(),
                selectedTab = 1
            )
        }
    }

    fun runSingleTool(tool: ToolDefinition) {
        val state = _uiState.value
        val ev = (state.inspectionState as? InspectionUiState.Ready)?.evidence
        val result = ToolExecutor.execute(
            toolId = tool.id,
            evidence = ev,
            mode = state.mode,
            query = state.featureSearchQuery,
            unknowns = state.unknowns,
            studySpec = state.studySpec,
            breakpointWidthPx = state.breakpointWidthPx,
            onVerifyUnknown = ::verifyMatchingUnknown,
            onTriggerFunctionStudy = ::studyFunctionWithAi
        )
        _uiState.update { it.copy(toolOutputBanner = result.output) }
    }

    fun runStudyStep() {
        val ev = (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence ?: return
        _uiState.update {
            it.copy(
                selectedTab = 2,
                activeStudioStage = PipelineStage.STUDY,
                pipelineState = PipelineUiState.Running(PipelineStage.STUDY, 0)
            )
        }
        viewModelScope.launch {
            try {
                val spec = aiAgent.runStudy(ev) { chars ->
                    _uiState.update { it.copy(pipelineState = PipelineUiState.Running(PipelineStage.STUDY, chars)) }
                }
                val newUnknowns = spec.cleanRoomRequirements.take(3).map { req ->
                    InvestigationUnknown(
                        id = UUID.randomUUID().toString(),
                        question = "Verify requirement: $req",
                        status = UnknownStatus.OPEN
                    )
                }
                _uiState.update {
                    it.copy(
                        studySpec = spec,
                        unknowns = if (it.unknowns.isEmpty()) newUnknowns else it.unknowns,
                        pipelineState = PipelineUiState.Idle
                    )
                }
                persistCurrentWorkspace()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Study timed out", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error("Study timed out. Please try again.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study failed", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error(e.localizedMessage ?: "Study failed.")) }
            }
        }
    }

    fun runBuildStep(withGapFeedback: Boolean = false) {
        val state = _uiState.value
        val ev = (state.inspectionState as? InspectionUiState.Ready)?.evidence ?: return
        val study = state.studySpec ?: return
        val feedback = if (withGapFeedback) state.checkReport else null

        _uiState.update {
            it.copy(
                selectedTab = 2,
                activeStudioStage = PipelineStage.BUILD,
                pipelineState = PipelineUiState.Running(PipelineStage.BUILD, 0)
            )
        }
        viewModelScope.launch {
            try {
                val built = aiAgent.runBuild(ev, study, state.selectedStack, feedback) { chars ->
                    _uiState.update { it.copy(pipelineState = PipelineUiState.Running(PipelineStage.BUILD, chars)) }
                }
                _uiState.update {
                    it.copy(
                        buildOutput = built,
                        checkReport = null,
                        selectedCodeFileIndex = 0,
                        pipelineState = PipelineUiState.Idle
                    )
                }
                persistCurrentWorkspace()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Build timed out", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error("Build timed out. Please try again.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Build failed", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error(e.localizedMessage ?: "Build failed.")) }
            }
        }
    }

    fun runCheckStep() {
        val state = _uiState.value
        val ev = (state.inspectionState as? InspectionUiState.Ready)?.evidence ?: return
        val study = state.studySpec ?: return
        val built = state.buildOutput ?: return

        _uiState.update {
            it.copy(
                selectedTab = 2,
                activeStudioStage = PipelineStage.CHECK,
                pipelineState = PipelineUiState.Running(PipelineStage.CHECK, 0)
            )
        }
        viewModelScope.launch {
            try {
                val report = aiAgent.runCheck(ev, study, built) { chars ->
                    _uiState.update { it.copy(pipelineState = PipelineUiState.Running(PipelineStage.CHECK, chars)) }
                }
                _uiState.update {
                    it.copy(
                        checkReport = report,
                        pipelineState = PipelineUiState.Idle
                    )
                }
                persistCurrentWorkspace()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Check timed out", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error("Check timed out. Please try again.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Check failed", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error(e.localizedMessage ?: "Check failed.")) }
            }
        }
    }

    fun runFullPipeline() {
        val state = _uiState.value
        val ev = (state.inspectionState as? InspectionUiState.Ready)?.evidence ?: return
        if (state.pipelineState is PipelineUiState.Running) return

        viewModelScope.launch {
            try {
                // 1. Study
                _uiState.update {
                    it.copy(
                        selectedTab = 2,
                        activeStudioStage = PipelineStage.STUDY,
                        pipelineState = PipelineUiState.Running(PipelineStage.STUDY, 0)
                    )
                }
                val spec = aiAgent.runStudy(ev) { chars ->
                    _uiState.update { it.copy(pipelineState = PipelineUiState.Running(PipelineStage.STUDY, chars)) }
                }
                val newUnknowns = spec.cleanRoomRequirements.take(3).map { req ->
                    InvestigationUnknown(
                        id = UUID.randomUUID().toString(),
                        question = "Verify requirement: $req",
                        status = UnknownStatus.OPEN
                    )
                }
                _uiState.update {
                    it.copy(
                        studySpec = spec,
                        unknowns = if (it.unknowns.isEmpty()) newUnknowns else it.unknowns
                    )
                }
                persistCurrentWorkspace()

                // 2. Build
                _uiState.update {
                    it.copy(
                        activeStudioStage = PipelineStage.BUILD,
                        pipelineState = PipelineUiState.Running(PipelineStage.BUILD, 0)
                    )
                }
                val built = aiAgent.runBuild(ev, spec, _uiState.value.selectedStack, null) { chars ->
                    _uiState.update { it.copy(pipelineState = PipelineUiState.Running(PipelineStage.BUILD, chars)) }
                }
                _uiState.update {
                    it.copy(
                        buildOutput = built,
                        checkReport = null,
                        selectedCodeFileIndex = 0
                    )
                }
                persistCurrentWorkspace()

                // 3. Check
                _uiState.update {
                    it.copy(
                        activeStudioStage = PipelineStage.CHECK,
                        pipelineState = PipelineUiState.Running(PipelineStage.CHECK, 0)
                    )
                }
                val report = aiAgent.runCheck(ev, spec, built) { chars ->
                    _uiState.update { it.copy(pipelineState = PipelineUiState.Running(PipelineStage.CHECK, chars)) }
                }
                _uiState.update {
                    it.copy(
                        checkReport = report,
                        pipelineState = PipelineUiState.Idle
                    )
                }
                persistCurrentWorkspace()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Full pipeline timed out", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error("Pipeline timed out. Please retry.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Full pipeline failed", e)
                _uiState.update { it.copy(pipelineState = PipelineUiState.Error(e.localizedMessage ?: "Pipeline failed.")) }
            }
        }
    }

    fun sendAgentMessage(message: String) {
        val trimmed = message.trim()
        if (trimmed.isBlank() || _uiState.value.isChatSending) return

        val userMsg = AgentChatMessage(
            id = UUID.randomUUID().toString(),
            role = "user",
            text = trimmed,
            timestamp = System.currentTimeMillis()
        )
        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg,
                isChatSending = true,
                streamingChatReply = ""
            )
        }

        val ev = (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence
        val study = _uiState.value.studySpec

        viewModelScope.launch {
            try {
                val fullReply = aiAgent.streamAgentChat(
                    evidence = ev,
                    study = study,
                    history = chatHistory.toList(),
                    userMessage = trimmed
                ) { partial ->
                    _uiState.update { it.copy(streamingChatReply = partial) }
                }
                if (fullReply.isNotBlank()) {
                    chatHistory.add(content("user") { text(trimmed) })
                    chatHistory.add(content("model") { text(fullReply) })
                    val modelMsg = AgentChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = "model",
                        text = fullReply,
                        timestamp = System.currentTimeMillis()
                    )
                    _uiState.update {
                        it.copy(
                            chatMessages = it.chatMessages + modelMsg,
                            streamingChatReply = null,
                            isChatSending = false
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            streamingChatReply = null,
                            isChatSending = false,
                            pipelineState = PipelineUiState.Error("Agent returned an empty response.")
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _uiState.update {
                    it.copy(
                        streamingChatReply = null,
                        isChatSending = false,
                        pipelineState = PipelineUiState.Error("Agent chat timed out. Please try again.")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent chat failed", e)
                _uiState.update {
                    it.copy(
                        streamingChatReply = null,
                        isChatSending = false,
                        pipelineState = PipelineUiState.Error(e.localizedMessage ?: "Agent chat failed.")
                    )
                }
            }
        }
    }

    fun openSavedWorkspace(workspace: CraftWorkspace) {
        chatHistory.clear()
        _uiState.update {
            it.copy(
                activeWorkspaceId = workspace.id,
                selectedTargetKind = workspace.targetKind,
                mode = workspace.modeUsed,
                selectedStack = workspace.targetStack,
                urlInput = if (workspace.targetKind == TargetKind.WEBSITE) workspace.targetIdentifier else it.urlInput,
                inspectionState = InspectionUiState.Ready(workspace.evidence),
                studySpec = workspace.studySpec,
                buildOutput = workspace.buildOutput,
                checkReport = workspace.checkReport,
                unknowns = workspace.unknowns,
                pipelineState = PipelineUiState.Idle,
                selectedCodeFileIndex = 0,
                chatMessages = emptyList(),
                streamingChatReply = null,
                selectedTab = if (workspace.studySpec != null) 2 else 1
            )
        }
    }

    fun deleteSavedWorkspace(id: String) {
        viewModelScope.launch {
            repository.deleteWorkspace(id)
            if (_uiState.value.activeWorkspaceId == id) {
                _uiState.update {
                    it.copy(
                        activeWorkspaceId = null,
                        inspectionState = InspectionUiState.Idle,
                        studySpec = null,
                        buildOutput = null,
                        checkReport = null,
                        unknowns = emptyList()
                    )
                }
            }
        }
    }

    private suspend fun persistCurrentWorkspace() {
        val state = _uiState.value
        val ev = (state.inspectionState as? InspectionUiState.Ready)?.evidence ?: return
        val id = state.activeWorkspaceId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val workspace = CraftWorkspace(
            id = id,
            title = ev.targetTitle,
            targetIdentifier = ev.targetIdentifier,
            targetKind = ev.targetKind,
            modeUsed = ev.modeUsed,
            targetStack = state.selectedStack,
            evidence = ev,
            studySpec = state.studySpec,
            buildOutput = state.buildOutput,
            checkReport = state.checkReport,
            unknowns = state.unknowns,
            createdAt = ev.timestamp,
            updatedAt = now
        )
        repository.saveWorkspace(workspace)
        _uiState.update { it.copy(activeWorkspaceId = id) }
    }

    fun getToolsForCurrentTarget(): List<ToolDefinition> {
        val kind = (_uiState.value.inspectionState as? InspectionUiState.Ready)?.evidence?.targetKind
            ?: _uiState.value.selectedTargetKind
        return ToolCatalog.allTools.filter { kind in it.supportedTargets }
    }
}
