package com.example.engine

import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.InvestigationUnknown
import com.example.model.StudySpec
import com.example.model.UnknownStatus

data class ToolExecutionResult(
    val output: String,
    val isError: Boolean = false,
    val launchedAsyncAction: Boolean = false
)

object ToolExecutor {

    fun execute(
        toolId: String,
        evidence: InspectionEvidence?,
        mode: InspectionMode,
        query: String = "",
        unknowns: List<InvestigationUnknown> = emptyList(),
        studySpec: StudySpec? = null,
        breakpointWidthPx: Int = 375,
        onVerifyUnknown: ((String) -> String)? = null,
        onTriggerFunctionStudy: ((title: String, lines: List<String>) -> Unit)? = null
    ): ToolExecutionResult {
        val tool = ToolCatalog.allTools.firstOrNull { it.id == toolId }
            ?: return ToolExecutionResult("Unknown tool '$toolId'.", isError = true)

        if (tool.requiresDeepMode && mode == InspectionMode.CLEAN_ROOM) {
            return ToolExecutionResult(
                output = "Clean-Room Guard blocked '${tool.name}'. Enable Deep Mode to run internal binary/script probes.",
                isError = true
            )
        }

        if (evidence == null) {
            return ToolExecutionResult(
                output = "No active target inspected. Inspect a Website, App, or Local File first.",
                isError = true
            )
        }

        if (evidence.targetKind !in tool.supportedTargets) {
            return ToolExecutionResult(
                output = "'${tool.name}' applies only to ${tool.supportedTargets.joinToString { it.displayName }} targets (active: ${evidence.targetKind.displayName}).",
                isError = true
            )
        }

        val engine = TargetInspectorEngine()

        return when (tool.id) {
            "core_evidence_show" -> ToolExecutionResult(
                output = buildString {
                    appendLine("Evidence Ledger: ${evidence.targetTitle} (${evidence.modeUsed.displayName})")
                    appendLine("Metadata: ${evidence.headersOrMetadata.size} | Strings: ${evidence.extractedStrings.size} | Structure: ${evidence.structureEntries.size}")
                    appendLine(evidence.evidenceDigestForAi)
                }.trimEnd()
            )

            "core_evidence_export" -> ToolExecutionResult(
                output = engine.buildMarkdownDossier(evidence, studySpec, unknowns)
            )

            "core_feature_find" -> {
                val q = query.trim()
                if (q.isBlank()) {
                    ToolExecutionResult(
                        output = "Feature Finder ready across ${evidence.extractedStrings.size} strings, DEX/ELF/SQLite/PCAP/WASM/DOM. Pass a keyword (e.g. 'core_feature_find auth')."
                    )
                } else {
                    val hits = engine.searchFeatureAcrossEvidence(evidence, q)
                    ToolExecutionResult(
                        output = if (hits.isEmpty()) "No matches found for '$q'." else hits.joinToString("\n")
                    )
                }
            }

            "core_unknown_verify" -> {
                if (query.isNotBlank() && onVerifyUnknown != null) {
                    ToolExecutionResult(output = onVerifyUnknown(query))
                } else if (unknowns.isEmpty()) {
                    ToolExecutionResult("No hypotheses tracked yet. Add one via 'core_unknown_add <question>' or in Tools & Unknowns.")
                } else {
                    val verified = unknowns.count { it.status == UnknownStatus.VERIFIED }
                    val open = unknowns.count { it.status == UnknownStatus.OPEN }
                    val refuted = unknowns.count { it.status == UnknownStatus.REFUTED }
                    val lines = unknowns.joinToString("\n") { "- [${it.status.label}] ${it.question}" }
                    ToolExecutionResult("Unknowns ($verified verified, $open open, $refuted refuted):\n$lines")
                }
            }

            "web_http_probe" -> ToolExecutionResult(
                output = "HTTP Probe:\n" + evidence.headersOrMetadata.take(12).joinToString("\n") { "${it.first}: ${it.second}" }
            )

            "web_dom_surface" -> {
                val headings = evidence.structureEntries.filter { it.kind == "Heading" }
                val jsonLd = evidence.structureEntries.filter { it.kind == "JSON-LD" || it.kind == "Hydration JSON" }
                ToolExecutionResult(
                    output = buildString {
                        appendLine("DOM Surface: ${headings.size} headings, ${evidence.endpointsAndUrls.size} links")
                        if (headings.isNotEmpty()) appendLine("Headings: ${headings.take(12).joinToString(" | ") { it.name }}")
                        if (jsonLd.isNotEmpty()) appendLine("Structured JSON: ${jsonLd.joinToString { "${it.name}(${it.detail})" }}")
                    }.trimEnd()
                )
            }

            "web_breakpoint_probe" -> ToolExecutionResult(
                output = "Breakpoint Probe active at ${breakpointWidthPx}px (Mobile 375px / Tablet 768px / Desktop 1280px) on ${evidence.targetIdentifier}."
            )

            "design_token_harvester" -> ToolExecutionResult(
                output = if (evidence.designTokens.isEmpty()) {
                    "No inline CSS design tokens harvested from ${evidence.targetTitle}."
                } else {
                    "Design Tokens (${evidence.designTokens.size}):\n" + evidence.designTokens.take(24).joinToString("\n") { "• $it" }
                }
            )

            "web_script_bundle_probe" -> {
                val scripts = evidence.structureEntries.filter { it.kind == "Script Bundle" }
                val apis = evidence.structureEntries.filter { it.kind == "API Path" }
                ToolExecutionResult(
                    output = buildString {
                        appendLine("Deep Web Probe: ${scripts.size} script bundles, ${apis.size} API paths")
                        if (scripts.isNotEmpty()) appendLine("Scripts:\n" + scripts.take(12).joinToString("\n") { "  ${it.name}" })
                        if (apis.isNotEmpty()) appendLine("API Paths:\n" + apis.take(12).joinToString("\n") { "  ${it.name}" })
                    }.trimEnd()
                )
            }

            "app_public_manifest_probe" -> ToolExecutionResult(
                output = "Public App Profile:\n" + evidence.headersOrMetadata.take(8).joinToString("\n") { "${it.first}: ${it.second}" }
            )

            "apk_archive_walker" -> {
                val dexCount = evidence.structureEntries.count { it.kind.contains("DEX") }
                val elfCount = evidence.structureEntries.count { it.kind.contains("ELF") }
                ToolExecutionResult(
                    output = buildString {
                        appendLine("Archive Walker: ${evidence.structureEntries.size} entries ($dexCount DEX, $elfCount native ELF)")
                        evidence.structureEntries.take(20).forEach {
                            appendLine("  [${it.kind}] ${it.name} (${it.sizeBytes}B)")
                        }
                    }.trimEnd()
                )
            }

            "axml_string_decoder" -> {
                val perms = evidence.headersOrMetadata.filter { it.first == "Permission" }
                ToolExecutionResult(
                    output = buildString {
                        appendLine("AXML Decoder: ${perms.size} permissions, ${evidence.extractedStrings.size} decoded tokens")
                        if (perms.isNotEmpty()) appendLine("Permissions: ${perms.take(20).joinToString { it.second }}")
                    }.trimEnd()
                )
            }

            "dex_bytecode_inspector" -> evidence.dexSummary?.let { dex ->
                ToolExecutionResult(
                    output = buildString {
                        appendLine("${dex.dexVersion}: ${dex.classDefCount} classes, ${dex.methodCount} methods, ${dex.stringCount} strings")
                        dex.sampleMethods.take(6).forEach { m ->
                            appendLine("${m.className}.${m.methodName}${m.signature} [${m.codeSizeBytes}B]")
                            m.disassembly.take(4).forEach { appendLine("  $it") }
                        }
                    }.trimEnd()
                )
            } ?: ToolExecutionResult("No DEX bytecode found in active target.", isError = true)

            "native_function_study" -> {
                val targetMethod = evidence.dexSummary?.sampleMethods?.firstOrNull {
                    query.isBlank() || it.methodName.contains(query, true) || it.className.contains(query, true)
                }
                if (targetMethod != null && onTriggerFunctionStudy != null) {
                    onTriggerFunctionStudy("${targetMethod.className}.${targetMethod.methodName}", targetMethod.disassembly)
                    ToolExecutionResult(
                        output = "Launched AI Decompile for ${targetMethod.className}.${targetMethod.methodName}.",
                        launchedAsyncAction = true
                    )
                } else if (evidence.elfSummary != null && onTriggerFunctionStudy != null) {
                    val elf = evidence.elfSummary
                    onTriggerFunctionStudy(elf.entryName, elf.disassemblyPreview + elf.dynamicSymbols.take(20))
                    ToolExecutionResult(
                        output = "Launched AI Decompile for ${elf.entryName}.",
                        launchedAsyncAction = true
                    )
                } else if (targetMethod != null) {
                    ToolExecutionResult(
                        output = "Selected ${targetMethod.className}.${targetMethod.methodName}:\n" +
                            targetMethod.disassembly.joinToString("\n")
                    )
                } else if (evidence.elfSummary != null) {
                    ToolExecutionResult(
                        output = "Native ELF ${evidence.elfSummary.entryName}:\n" +
                            evidence.elfSummary.disassemblyPreview.joinToString("\n")
                    )
                } else {
                    ToolExecutionResult("Open a DEX or ELF target in Deep Mode to study functions.", isError = true)
                }
            }

            "elf_native_probe" -> evidence.elfSummary?.let { elf ->
                ToolExecutionResult(
                    output = buildString {
                        appendLine("${elf.entryName}: ${elf.architecture} ${elf.bitness} ${elf.elfType}")
                        if (elf.sections.isNotEmpty()) appendLine("Sections: ${elf.sections.joinToString { "${it.name}(${it.sizeBytes}B)" }}")
                        if (elf.dynamicSymbols.isNotEmpty()) appendLine("Symbols: ${elf.dynamicSymbols.take(20).joinToString(", ")}")
                        if (elf.disassemblyPreview.isNotEmpty()) appendLine(".text:\n${elf.disassemblyPreview.joinToString("\n")}")
                    }.trimEnd()
                )
            } ?: ToolExecutionResult("No native ELF binary detected.", isError = true)

            "sqlite_schema_probe" -> evidence.sqliteSummary?.let { sq ->
                ToolExecutionResult(
                    output = buildString {
                        appendLine("SQLite ${sq.fileName} (page=${sq.pageSize}B, ${sq.tableCount} tables)")
                        sq.tables.forEach { t ->
                            appendLine("- ${t.name} (${t.rowCount} rows): ${t.columns.joinToString()}")
                        }
                    }.trimEnd()
                )
            } ?: ToolExecutionResult("No SQLite database found in target.", isError = true)

            "pcap_network_probe" -> evidence.pcapSummary?.let { pc ->
                ToolExecutionResult(
                    output = buildString {
                        appendLine("${pc.formatName}: ${pc.totalPackets} packets | ${pc.protocolsDetected}")
                        pc.packets.take(15).forEach { appendLine("#${it.index} [${it.timestampSec}] ${it.info}") }
                    }.trimEnd()
                )
            } ?: ToolExecutionResult("No PCAP/PCAPNG/HAR capture found in target.", isError = true)

            "wasm_module_probe" -> evidence.wasmSummary?.let { wm ->
                ToolExecutionResult(
                    output = buildString {
                        appendLine("WASM ${wm.fileName} v${wm.version} (${wm.sections.size} sections)")
                        wm.sections.forEach { appendLine("  [${it.id}] ${it.name}: ${it.sizeBytes} bytes") }
                        if (wm.exportedNames.isNotEmpty()) appendLine("Exports: ${wm.exportedNames.joinToString(", ")}")
                    }.trimEnd()
                )
            } ?: ToolExecutionResult("No WebAssembly module found.", isError = true)

            "magic_signature_probe" -> {
                val bh = evidence.binaryHeaderSummary
                val base = "Magic Format: ${evidence.summaryMetrics["Format"] ?: evidence.headersOrMetadata.firstOrNull { it.first == "Detected Format" }?.second ?: "Unknown"}"
                val extra = bh?.let {
                    "\nHeader: ${it.formatFamily} | ${it.architecture} ${it.bitness} | ${it.subsystemOrFileType}" +
                        if (it.sections.isNotEmpty()) "\nSections: ${it.sections.joinToString(", ")}" else ""
                }.orEmpty()
                ToolExecutionResult(output = base + extra)
            }

            "entropy_hex_dumper" -> ToolExecutionResult(
                output = buildString {
                    appendLine("Shannon Entropy: ${String.format("%.3f", evidence.entropyScore)} bits/byte | ${evidence.hexPreview.size} hex rows")
                    evidence.hexPreview.take(12).forEach { appendLine(it) }
                }.trimEnd()
            )

            "printable_strings_harvester" -> ToolExecutionResult(
                output = buildString {
                    appendLine("Strings Harvester: ${evidence.extractedStrings.size} strings, ${evidence.endpointsAndUrls.size} URLs")
                    evidence.extractedStrings.take(25).forEach { appendLine("  $it") }
                }.trimEnd()
            )

            else -> ToolExecutionResult("Executed ${tool.name} on ${evidence.targetTitle}.")
        }
    }
}
