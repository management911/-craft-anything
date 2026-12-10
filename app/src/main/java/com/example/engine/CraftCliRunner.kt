package com.example.engine

import android.content.Context
import android.os.Build
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.InvestigationUnknown
import com.example.model.StudySpec
import com.google.firebase.FirebaseApp

object CraftCliRunner {

    fun runCommand(
        context: Context,
        rawCommand: String,
        activeEvidence: InspectionEvidence?,
        mode: InspectionMode,
        unknowns: List<InvestigationUnknown>,
        studySpec: StudySpec? = null,
        savedTargetCount: Int,
        mcpRunning: Boolean,
        breakpointWidthPx: Int = 375,
        onAddUnknown: (String) -> Unit,
        onVerifyUnknown: (String) -> String = { "Unknown updated." },
        onTriggerStudy: () -> Unit = {},
        onTriggerBuild: () -> Unit = {},
        onTriggerCheck: () -> Unit = {},
        onTriggerFunctionStudy: ((String, List<String>) -> Unit)? = null,
        onStartMcp: () -> Unit,
        onStopMcp: () -> Unit
    ): Pair<String, Boolean> {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return "" to false

        val normalized = trimmed.removePrefix("craft-anything-cli").trim()
        val parts = normalized.split(Regex("\\s+"), limit = 2)
        val cmd = parts.getOrNull(0)?.lowercase().orEmpty()
        val arg = parts.getOrNull(1)?.trim().orEmpty()

        // Alias mapping from short CLI commands to unified ToolCatalog IDs
        val mappedToolId = when (cmd) {
            "dex_disasm" -> "dex_bytecode_inspector"
            "elf_symbols" -> "elf_native_probe"
            "sqlite_tables" -> "sqlite_schema_probe"
            "pcap_summary" -> "pcap_network_probe"
            "wasm_sections" -> "wasm_module_probe"
            else -> cmd.takeIf { id -> ToolCatalog.allTools.any { it.id == id } }
        }

        if (mappedToolId != null) {
            val result = ToolExecutor.execute(
                toolId = mappedToolId,
                evidence = activeEvidence,
                mode = mode,
                query = arg,
                unknowns = unknowns,
                studySpec = studySpec,
                breakpointWidthPx = breakpointWidthPx,
                onVerifyUnknown = onVerifyUnknown,
                onTriggerFunctionStudy = onTriggerFunctionStudy
            )
            return result.output to result.isError
        }

        return when (cmd) {
            "help", "?" -> buildString {
                appendLine("Craft Anything CLI (Android Engine)")
                appendLine("Commands:")
                appendLine("  doctor                 - Run engine & Firebase diagnostics")
                appendLine("  core_targets_list      - Show active target & saved workspaces")
                appendLine("  core_evidence_show     - Print current target evidence digest")
                appendLine("  core_evidence_export   - Export Markdown investigation dossier")
                appendLine("  core_feature_find <q>  - Search strings, DEX, SQLite, PCAP, DOM")
                appendLine("  core_unknown_add <q>   - Add open architectural question")
                appendLine("  core_unknown_verify <q>- Cycle status of matching unknown")
                appendLine("  study | build | check  - Trigger AI Study / Build / Check stage")
                appendLine("  mcp start | stop | status - Control local JSON-RPC 2.0 MCP server")
                appendLine("Plus all ${ToolCatalog.allTools.size} registered probe IDs (e.g. web_http_probe, dex_disasm, elf_symbols, magic_signature_probe).")
            } to false

            "doctor" -> buildString {
                val fbReady = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
                appendLine("[OK] Runtime: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("[OK] Pure-Kotlin Decoders: DEX Disassembler, ELF64, PE/.NET, Mach-O, AXML, SQLite, PCAP/PCAPNG/HAR, WASM, ZIP")
                appendLine("[OK] Tool Registry: ${ToolCatalog.allTools.size} registered tools")
                appendLine("[OK] Isolation Mode: ${mode.displayName}")
                appendLine(if (fbReady) "[OK] Firebase AI Logic + App Check: Initialized" else "[WARN] FirebaseApp not initialized")
                appendLine("[INFO] MCP Server: ${if (mcpRunning) "RUNNING on 127.0.0.1:8765" else "STOPPED"}")
            } to false

            "core_targets_list" -> buildString {
                appendLine("Saved local workspaces: $savedTargetCount")
                if (activeEvidence != null) {
                    appendLine("Active target: ${activeEvidence.targetTitle} (${activeEvidence.targetKind.displayName}) [${activeEvidence.modeUsed.displayName}]")
                } else {
                    appendLine("No active target loaded.")
                }
            } to false

            "core_unknown_add" -> {
                if (arg.isBlank()) "Usage: core_unknown_add <question>" to true
                else {
                    onAddUnknown(arg)
                    "Added unknown #${unknowns.size + 1}: $arg" to false
                }
            }

            "study" -> {
                if (activeEvidence == null) "Inspect a target first before running 'study'." to true
                else {
                    onTriggerStudy()
                    "Launched Gemini Study pipeline for '${activeEvidence.targetTitle}'." to false
                }
            }

            "build" -> {
                if (activeEvidence == null || studySpec == null) "Complete Step 1 (Study) before running 'build'." to true
                else {
                    onTriggerBuild()
                    "Launched Gemini Clean-Room Build pipeline." to false
                }
            }

            "check" -> {
                if (activeEvidence == null || studySpec == null) "Complete Step 2 (Build) before running 'check'." to true
                else {
                    onTriggerCheck()
                    "Launched Gemini Parity Check pipeline." to false
                }
            }

            "mcp" -> when (arg.lowercase()) {
                "start" -> {
                    onStartMcp()
                    "Starting local MCP server on http://127.0.0.1:8765/mcp..." to false
                }
                "stop" -> {
                    onStopMcp()
                    "Stopping local MCP server..." to false
                }
                else -> "MCP Server status: ${if (mcpRunning) "RUNNING (http://127.0.0.1:8765/mcp)" else "STOPPED"}" to false
            }

            else -> "Unknown command '$cmd'. Type 'help' to see available craft-anything-cli commands." to true
        }
    }
}
