package com.example.ai

import android.util.Log
import com.example.model.BuildOutput
import com.example.model.BuiltArtifact
import com.example.model.CheckGapItem
import com.example.model.CheckReport
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.StudyComponent
import com.example.model.StudySpec
import com.example.model.TargetStack
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "CraftAiAgent"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class CraftAiAgent {

    private val studySchema = Schema.obj(
        properties = mapOf(
            "architectureOverview" to Schema.string("Concise architectural synthesis of the target software"),
            "coreComponents" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string("Component or module name"),
                        "role" to Schema.string("Responsibility of this component"),
                        "behaviors" to Schema.array(Schema.string(), "Observed or inferred behaviors")
                    )
                ),
                description = "Core architectural modules and UI/API surfaces"
            ),
            "dataFlow" to Schema.string("How user inputs, state, and network/storage data flow"),
            "designSystem" to Schema.array(Schema.string(), "Extracted visual, layout, or UX design tokens"),
            "cleanRoomRequirements" to Schema.array(Schema.string(), "Testable behavioral requirements for a clean-room rebuild"),
            "techNotes" to Schema.string("Key constraints, dependencies, or protocol observations")
        )
    )

    private val buildSchema = Schema.obj(
        properties = mapOf(
            "stackName" to Schema.string("Target stack used for the clean-room build"),
            "summary" to Schema.string("Overview of the generated clean-room project"),
            "setupInstructions" to Schema.string("How to run or integrate the generated files"),
            "files" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "fileName" to Schema.string("Relative file path e.g. src/main.rs or MainScreen.kt"),
                        "language" to Schema.string("Language identifier"),
                        "purpose" to Schema.string("Short description of this file"),
                        "code" to Schema.string("Complete clean-room source code for this file")
                    )
                ),
                description = "Generated clean-room source files (3 to 5 focused, production-grade files)"
            )
        )
    )

    private val checkSchema = Schema.obj(
        properties = mapOf(
            "fidelityScore" to Schema.integer("Estimated behavioral parity score from 0 to 100"),
            "verdict" to Schema.string("Short summary verdict of the clean-room comparison"),
            "passedChecks" to Schema.array(Schema.string(), "Behaviors verified as present in the built code"),
            "gaps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string("Short gap title"),
                        "category" to Schema.string("UI, Architecture, Data, Security, or EdgeCase"),
                        "severity" to Schema.enumeration(listOf("Critical", "Warning", "Suggestion")),
                        "status" to Schema.enumeration(listOf("Missing", "Partial", "NeedsPolish")),
                        "detail" to Schema.string("Concrete comparison finding against the Study spec"),
                        "fixSuggestion" to Schema.string("Actionable code change to close this gap")
                    )
                ),
                description = "Gap analysis checklist comparing Built output against Study evidence"
            )
        )
    )

    private val agentSystemInstruction = content {
        text(
            "You are Craft Anything's senior reverse-engineering and clean-room software architect. " +
                "You follow the Study -> Build -> Check workflow: ground every claim strictly in the provided inspection evidence, " +
                "never fabricate proprietary code, and produce clean-room, idiomatic, functional architectures and code."
        )
    }

    private fun buildJsonModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = agentSystemInstruction
    )

    private val primaryStudyModel by lazy {
        buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, studySchema, 4096)
    }
    private val fallbackStudyModel by lazy {
        buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, studySchema, 4096)
    }

    private val primaryBuildModel by lazy {
        buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, buildSchema, 8192)
    }
    private val fallbackBuildModel by lazy {
        buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, buildSchema, 8192)
    }

    private val primaryCheckModel by lazy {
        buildJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, checkSchema, 4096)
    }
    private val fallbackCheckModel by lazy {
        buildJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, checkSchema, 4096)
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = agentSystemInstruction
        )
    }
    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = agentSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun runStudy(
        evidence: InspectionEvidence,
        onProgressChars: (Int) -> Unit
    ): StudySpec {
        val cleanRoomClause = if (evidence.modeUsed == InspectionMode.CLEAN_ROOM) {
            "Clean-Room Mode is ACTIVE: derive behavioral specifications strictly from external surface evidence without relying on internal source or bytecode."
        } else {
            "Deep Mode is ACTIVE: incorporate binary, AXML, DEX, ELF, and endpoint evidence into the architectural study."
        }

        val prompt = """
            Analyze the inspected target and produce a structured Study specification.
            $cleanRoomClause

            INSPECTION EVIDENCE:
            ${evidence.evidenceDigestForAi}
        """.trimIndent()

        val jsonString = runWithFallback(primaryStudyModel, fallbackStudyModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onProgressChars(buffer.length)
                }
            }
            buffer.toString()
        }

        val obj = JSONObject(jsonString)
        val compArr = obj.optJSONArray("coreComponents") ?: JSONArray()
        val comps = (0 until compArr.length()).map { idx ->
            val c = compArr.getJSONObject(idx)
            StudyComponent(
                name = c.optString("name"),
                role = c.optString("role"),
                behaviors = toStringList(c.optJSONArray("behaviors"))
            )
        }

        return StudySpec(
            architectureOverview = obj.optString("architectureOverview"),
            coreComponents = comps,
            dataFlow = obj.optString("dataFlow"),
            designSystem = toStringList(obj.optJSONArray("designSystem")),
            cleanRoomRequirements = toStringList(obj.optJSONArray("cleanRoomRequirements")),
            techNotes = obj.optString("techNotes")
        )
    }

    suspend fun runBuild(
        evidence: InspectionEvidence,
        study: StudySpec,
        stack: TargetStack,
        gapFeedback: CheckReport? = null,
        onProgressChars: (Int) -> Unit
    ): BuildOutput {
        val gapSection = if (gapFeedback != null && gapFeedback.gaps.isNotEmpty()) {
            val formatted = gapFeedback.gaps.joinToString("\n") {
                "- [${it.severity}] ${it.title}: ${it.detail} -> Fix: ${it.fixSuggestion}"
            }
            "\nPREVIOUS CHECK GAPS TO RESOLVE IN THIS ITERATION:\n$formatted\n"
        } else {
            ""
        }

        val prompt = """
            Build a clean-room implementation of the studied target using ${stack.displayName}.
            Create 3 to 4 cohesive, realistic, runnable source files that implement the core architecture, UI/endpoints, and data flow.
            Do NOT copy proprietary strings or code verbatim; write fresh, idiomatic ${stack.displayName} code.
            $gapSection
            TARGET: ${evidence.targetTitle} (${evidence.targetKind.displayName})
            ARCHITECTURE OVERVIEW: ${study.architectureOverview}
            DATA FLOW: ${study.dataFlow}
            DESIGN SYSTEM: ${study.designSystem.joinToString(", ")}
            REQUIREMENTS:
            ${study.cleanRoomRequirements.joinToString("\n") { "- $it" }}
            COMPONENTS:
            ${study.coreComponents.joinToString("\n") { "* ${it.name}: ${it.role} (${it.behaviors.joinToString("; ")})" }}
        """.trimIndent()

        val jsonString = runWithFallback(primaryBuildModel, fallbackBuildModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onProgressChars(buffer.length)
                }
            }
            buffer.toString()
        }

        val obj = JSONObject(jsonString)
        val filesArr = obj.optJSONArray("files") ?: JSONArray()
        val files = (0 until filesArr.length()).map { idx ->
            val f = filesArr.getJSONObject(idx)
            BuiltArtifact(
                fileName = f.optString("fileName"),
                language = f.optString("language", stack.languageHint),
                purpose = f.optString("purpose"),
                code = f.optString("code")
            )
        }

        return BuildOutput(
            stackName = obj.optString("stackName", stack.displayName),
            summary = obj.optString("summary"),
            setupInstructions = obj.optString("setupInstructions"),
            files = files
        )
    }

    suspend fun runCheck(
        evidence: InspectionEvidence,
        study: StudySpec,
        build: BuildOutput,
        onProgressChars: (Int) -> Unit
    ): CheckReport {
        val codeDigest = build.files.joinToString("\n\n") { file ->
            "=== FILE: ${file.fileName} ===\n${file.code.take(1800)}"
        }

        val prompt = """
            Compare the built clean-room implementation against the Study specification and original target evidence.
            Score behavioral fidelity (0-100), list what passed, and identify concrete gaps with fix suggestions.

            ORIGINAL TARGET: ${evidence.targetTitle} (${evidence.targetKind.displayName})
            STUDY REQUIREMENTS:
            ${study.cleanRoomRequirements.joinToString("\n") { "- $it" }}
            DESIGN TOKENS: ${evidence.designTokens.take(12).joinToString(", ")}

            BUILT STACK: ${build.stackName}
            BUILT SOURCE FILES:
            $codeDigest
        """.trimIndent()

        val jsonString = runWithFallback(primaryCheckModel, fallbackCheckModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onProgressChars(buffer.length)
                }
            }
            buffer.toString()
        }

        val obj = JSONObject(jsonString)
        val gapsArr = obj.optJSONArray("gaps") ?: JSONArray()
        val gaps = (0 until gapsArr.length()).map { idx ->
            val g = gapsArr.getJSONObject(idx)
            CheckGapItem(
                title = g.optString("title"),
                category = g.optString("category"),
                severity = g.optString("severity", "Warning"),
                status = g.optString("status", "Partial"),
                detail = g.optString("detail"),
                fixSuggestion = g.optString("fixSuggestion")
            )
        }

        return CheckReport(
            fidelityScore = obj.optInt("fidelityScore", 75).coerceIn(0, 100),
            verdict = obj.optString("verdict"),
            passedChecks = toStringList(obj.optJSONArray("passedChecks")),
            gaps = gaps
        )
    }

    suspend fun streamAgentChat(
        evidence: InspectionEvidence?,
        study: StudySpec?,
        history: List<Content>,
        userMessage: String,
        onStreamText: (String) -> Unit
    ): String {
        val contextPrefix = buildString {
            if (evidence != null) {
                appendLine("[Active Target Context: ${evidence.targetTitle} | ${evidence.targetKind.displayName} | ${evidence.modeUsed.displayName}]")
                appendLine(evidence.evidenceDigestForAi.take(1500))
            }
            if (study != null) {
                appendLine("[Study Overview]: ${study.architectureOverview}")
            }
        }
        val groundedPrompt = if (history.isEmpty() && contextPrefix.isNotBlank()) {
            "$contextPrefix\n\nUser Question: $userMessage"
        } else {
            userMessage
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(groundedPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamText(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun studyFunctionOrSymbol(
        evidence: InspectionEvidence,
        symbolTitle: String,
        disassemblyLines: List<String>,
        onStreamText: (String) -> Unit
    ): String {
        val prompt = """
            Perform a `native_function_study` clean-room behavioral decompilation of the following inspected function/method:
            TARGET: ${evidence.targetTitle} (${evidence.targetIdentifier})
            SYMBOL / METHOD: $symbolTitle

            DISASSEMBLY / BYTECODE / CONTEXT:
            ${disassemblyLines.joinToString("\n")}

            Provide:
            1. High-level behavioral summary & likely responsibility
            2. Reconstructed clean-room pseudocode
            3. Inputs, side effects, and security/API observations
        """.trimIndent()

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamText(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    private fun toStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }
}
