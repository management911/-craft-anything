package com.example.model

enum class TargetKind(val displayName: String) {
    WEBSITE("Website"),
    ANDROID_APP("Android App"),
    LOCAL_FILE("File / Binary")
}

enum class InspectionMode(val displayName: String) {
    CLEAN_ROOM("Clean-Room"),
    DEEP("Deep Mode")
}

enum class TargetStack(val displayName: String, val languageHint: String) {
    KOTLIN_COMPOSE("Kotlin + Compose", "kotlin"),
    WEB_HTML_JS("HTML + CSS + JS", "html"),
    RUST_EGUI("Rust + egui", "rust"),
    TYPESCRIPT_REACT("TypeScript + React", "typescript"),
    PYTHON_FASTAPI("Python + FastAPI", "python")
}

enum class PipelineStage {
    STUDY,
    BUILD,
    CHECK
}

enum class UnknownStatus(val label: String) {
    OPEN("Open"),
    VERIFIED("Verified"),
    REFUTED("Refuted")
}

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val sourceDir: String,
    val isSystemApp: Boolean,
    val minSdk: Int,
    val targetSdk: Int
)

data class ToolDefinition(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val requiresDeepMode: Boolean,
    val supportedTargets: Set<TargetKind>
)

data class StructureEntry(
    val name: String,
    val kind: String,
    val sizeBytes: Long,
    val detail: String = ""
)

data class DexMethodInfo(
    val className: String,
    val methodName: String,
    val signature: String,
    val codeSizeBytes: Int,
    val disassembly: List<String>
)

data class DexAnalysisResult(
    val entryName: String,
    val dexVersion: String,
    val fileSizeBytes: Int,
    val stringCount: Int,
    val typeCount: Int,
    val protoCount: Int,
    val fieldCount: Int,
    val methodCount: Int,
    val classDefCount: Int,
    val sampleClasses: List<String>,
    val sampleStrings: List<String>,
    val sampleMethods: List<DexMethodInfo> = emptyList()
)

data class ElfSectionInfo(
    val name: String,
    val type: String,
    val offsetHex: String,
    val sizeBytes: Long
)

data class ElfAnalysisResult(
    val entryName: String,
    val bitness: String,
    val endianness: String,
    val elfType: String,
    val architecture: String,
    val sections: List<ElfSectionInfo> = emptyList(),
    val dynamicSymbols: List<String> = emptyList(),
    val disassemblyPreview: List<String> = emptyList()
)

data class SqliteTableInfo(
    val name: String,
    val rowCount: Long,
    val columns: List<String>,
    val sampleRows: List<String>
)

data class SqliteAnalysisResult(
    val fileName: String,
    val pageSize: Int,
    val tableCount: Int,
    val tables: List<SqliteTableInfo>
)

data class PcapPacketSummary(
    val index: Int,
    val timestampSec: String,
    val protocol: String,
    val source: String,
    val destination: String,
    val lengthBytes: Int,
    val info: String
)

data class PcapAnalysisResult(
    val formatName: String,
    val totalPackets: Int,
    val protocolsDetected: Map<String, Int>,
    val packets: List<PcapPacketSummary>
)

data class WasmSectionInfo(
    val id: Int,
    val name: String,
    val sizeBytes: Int
)

data class WasmAnalysisResult(
    val fileName: String,
    val version: Int,
    val sections: List<WasmSectionInfo>,
    val exportedNames: List<String>
)

data class BinaryHeaderInfo(
    val formatFamily: String,
    val architecture: String,
    val bitness: String,
    val subsystemOrFileType: String,
    val isDotNetClr: Boolean = false,
    val sectionCount: Int = 0,
    val sections: List<String> = emptyList(),
    val importedOrCommandNotes: List<String> = emptyList()
)

data class InvestigationUnknown(
    val id: String,
    val question: String,
    val status: UnknownStatus = UnknownStatus.OPEN,
    val evidenceNote: String = ""
)

data class CliLogEntry(
    val id: String,
    val command: String,
    val output: String,
    val timestamp: Long,
    val isError: Boolean = false
)

data class McpServerStatus(
    val isRunning: Boolean = false,
    val port: Int = 8765,
    val endpointUrl: String = "http://127.0.0.1:8765/mcp",
    val requestCount: Int = 0,
    val recentLogs: List<String> = emptyList()
)

data class InspectionEvidence(
    val targetTitle: String,
    val targetIdentifier: String,
    val targetKind: TargetKind,
    val modeUsed: InspectionMode,
    val timestamp: Long,
    val summaryMetrics: Map<String, String>,
    val headersOrMetadata: List<Pair<String, String>>,
    val designTokens: List<String>,
    val endpointsAndUrls: List<String>,
    val extractedStrings: List<String>,
    val structureEntries: List<StructureEntry>,
    val dexSummary: DexAnalysisResult?,
    val elfSummary: ElfAnalysisResult?,
    val sqliteSummary: SqliteAnalysisResult? = null,
    val pcapSummary: PcapAnalysisResult? = null,
    val wasmSummary: WasmAnalysisResult? = null,
    val binaryHeaderSummary: BinaryHeaderInfo? = null,
    val entropyScore: Double,
    val hexPreview: List<String>,
    val cleanRoomBlockedTools: List<String>,
    val rawPreviewText: String,
    val evidenceDigestForAi: String
)

data class StudyComponent(
    val name: String,
    val role: String,
    val behaviors: List<String>
)

data class StudySpec(
    val architectureOverview: String,
    val coreComponents: List<StudyComponent>,
    val dataFlow: String,
    val designSystem: List<String>,
    val cleanRoomRequirements: List<String>,
    val techNotes: String
)

data class BuiltArtifact(
    val fileName: String,
    val language: String,
    val purpose: String,
    val code: String
)

data class BuildOutput(
    val stackName: String,
    val summary: String,
    val setupInstructions: String,
    val files: List<BuiltArtifact>
)

data class CheckGapItem(
    val title: String,
    val category: String,
    val severity: String,
    val status: String,
    val detail: String,
    val fixSuggestion: String
)

data class CheckReport(
    val fidelityScore: Int,
    val verdict: String,
    val passedChecks: List<String>,
    val gaps: List<CheckGapItem>
)

data class AgentChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val timestamp: Long
)
