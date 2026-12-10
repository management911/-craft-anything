package com.example.data

import com.example.model.BinaryHeaderInfo
import com.example.model.BuildOutput
import com.example.model.BuiltArtifact
import com.example.model.CheckGapItem
import com.example.model.CheckReport
import com.example.model.DexAnalysisResult
import com.example.model.DexMethodInfo
import com.example.model.ElfAnalysisResult
import com.example.model.ElfSectionInfo
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.InvestigationUnknown
import com.example.model.PcapAnalysisResult
import com.example.model.PcapPacketSummary
import com.example.model.SqliteAnalysisResult
import com.example.model.SqliteTableInfo
import com.example.model.StructureEntry
import com.example.model.StudyComponent
import com.example.model.StudySpec
import com.example.model.TargetKind
import com.example.model.TargetStack
import com.example.model.UnknownStatus
import com.example.model.WasmAnalysisResult
import com.example.model.WasmSectionInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CraftWorkspace(
    val id: String,
    val title: String,
    val targetIdentifier: String,
    val targetKind: TargetKind,
    val modeUsed: InspectionMode,
    val targetStack: TargetStack,
    val evidence: InspectionEvidence,
    val studySpec: StudySpec?,
    val buildOutput: BuildOutput?,
    val checkReport: CheckReport?,
    val unknowns: List<InvestigationUnknown> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
)

class CraftRepository(private val dao: CraftProjectDao) {

    val workspacesFlow: Flow<List<CraftWorkspace>> = dao.observeAllProjects().map { list ->
        list.mapNotNull { entity -> runCatching { entityToWorkspace(entity) }.getOrNull() }
    }

    suspend fun saveWorkspace(workspace: CraftWorkspace) {
        dao.upsertProject(workspaceToEntity(workspace))
    }

    suspend fun deleteWorkspace(id: String) {
        dao.deleteProjectById(id)
    }

    fun newWorkspaceFromEvidence(
        evidence: InspectionEvidence,
        stack: TargetStack,
        existingId: String? = null
    ): CraftWorkspace {
        val now = System.currentTimeMillis()
        return CraftWorkspace(
            id = existingId ?: UUID.randomUUID().toString(),
            title = evidence.targetTitle,
            targetIdentifier = evidence.targetIdentifier,
            targetKind = evidence.targetKind,
            modeUsed = evidence.modeUsed,
            targetStack = stack,
            evidence = evidence,
            studySpec = null,
            buildOutput = null,
            checkReport = null,
            createdAt = now,
            updatedAt = now
        )
    }

    private fun workspaceToEntity(w: CraftWorkspace): CraftProjectEntity {
        return CraftProjectEntity(
            id = w.id,
            title = w.title,
            targetIdentifier = w.targetIdentifier,
            targetKind = w.targetKind.name,
            modeUsed = w.modeUsed.name,
            targetStack = w.targetStack.name,
            evidenceJson = encodeEvidence(w.evidence).toString(),
            studySpecJson = w.studySpec?.let { encodeStudy(it).toString() },
            buildOutputJson = w.buildOutput?.let { encodeBuild(it).toString() },
            checkReportJson = w.checkReport?.let { encodeCheck(it).toString() },
            unknownsJson = if (w.unknowns.isEmpty()) null else encodeUnknowns(w.unknowns).toString(),
            fidelityScore = w.checkReport?.fidelityScore,
            createdAt = w.createdAt,
            updatedAt = w.updatedAt
        )
    }

    private fun entityToWorkspace(e: CraftProjectEntity): CraftWorkspace {
        return CraftWorkspace(
            id = e.id,
            title = e.title,
            targetIdentifier = e.targetIdentifier,
            targetKind = TargetKind.valueOf(e.targetKind),
            modeUsed = InspectionMode.valueOf(e.modeUsed),
            targetStack = TargetStack.valueOf(e.targetStack),
            evidence = decodeEvidence(JSONObject(e.evidenceJson)),
            studySpec = e.studySpecJson?.let { decodeStudy(JSONObject(it)) },
            buildOutput = e.buildOutputJson?.let { decodeBuild(JSONObject(it)) },
            checkReport = e.checkReportJson?.let { decodeCheck(JSONObject(it)) },
            unknowns = e.unknownsJson?.let { decodeUnknowns(JSONArray(it)) } ?: emptyList(),
            createdAt = e.createdAt,
            updatedAt = e.updatedAt
        )
    }

    private fun encodeEvidence(ev: InspectionEvidence): JSONObject = JSONObject().apply {
        put("targetTitle", ev.targetTitle)
        put("targetIdentifier", ev.targetIdentifier)
        put("targetKind", ev.targetKind.name)
        put("modeUsed", ev.modeUsed.name)
        put("timestamp", ev.timestamp)
        put("summaryMetrics", JSONObject(ev.summaryMetrics))
        put("headersOrMetadata", JSONArray().apply {
            ev.headersOrMetadata.forEach { (k, v) ->
                put(JSONObject().put("k", k).put("v", v))
            }
        })
        put("designTokens", JSONArray(ev.designTokens))
        put("endpointsAndUrls", JSONArray(ev.endpointsAndUrls))
        put("extractedStrings", JSONArray(ev.extractedStrings))
        put("structureEntries", JSONArray().apply {
            ev.structureEntries.forEach { s ->
                put(JSONObject().put("name", s.name).put("kind", s.kind).put("sizeBytes", s.sizeBytes).put("detail", s.detail))
            }
        })
        ev.dexSummary?.let { dex ->
            put("dexSummary", JSONObject().apply {
                put("entryName", dex.entryName)
                put("dexVersion", dex.dexVersion)
                put("fileSizeBytes", dex.fileSizeBytes)
                put("stringCount", dex.stringCount)
                put("typeCount", dex.typeCount)
                put("protoCount", dex.protoCount)
                put("fieldCount", dex.fieldCount)
                put("methodCount", dex.methodCount)
                put("classDefCount", dex.classDefCount)
                put("sampleClasses", JSONArray(dex.sampleClasses))
                put("sampleStrings", JSONArray(dex.sampleStrings))
                put("sampleMethods", JSONArray().apply {
                    dex.sampleMethods.forEach { m ->
                        put(JSONObject()
                            .put("className", m.className)
                            .put("methodName", m.methodName)
                            .put("signature", m.signature)
                            .put("codeSizeBytes", m.codeSizeBytes)
                            .put("disassembly", JSONArray(m.disassembly)))
                    }
                })
            })
        }
        ev.elfSummary?.let { elf ->
            put("elfSummary", JSONObject().apply {
                put("entryName", elf.entryName)
                put("bitness", elf.bitness)
                put("endianness", elf.endianness)
                put("elfType", elf.elfType)
                put("architecture", elf.architecture)
                put("dynamicSymbols", JSONArray(elf.dynamicSymbols))
                put("disassemblyPreview", JSONArray(elf.disassemblyPreview))
                put("sections", JSONArray().apply {
                    elf.sections.forEach { s ->
                        put(JSONObject().put("name", s.name).put("type", s.type).put("offsetHex", s.offsetHex).put("sizeBytes", s.sizeBytes))
                    }
                })
            })
        }
        ev.sqliteSummary?.let { sq ->
            put("sqliteSummary", JSONObject().apply {
                put("fileName", sq.fileName)
                put("pageSize", sq.pageSize)
                put("tableCount", sq.tableCount)
                put("tables", JSONArray().apply {
                    sq.tables.forEach { t ->
                        put(JSONObject()
                            .put("name", t.name)
                            .put("rowCount", t.rowCount)
                            .put("columns", JSONArray(t.columns))
                            .put("sampleRows", JSONArray(t.sampleRows)))
                    }
                })
            })
        }
        ev.pcapSummary?.let { pc ->
            put("pcapSummary", JSONObject().apply {
                put("formatName", pc.formatName)
                put("totalPackets", pc.totalPackets)
                put("protocolsDetected", JSONObject(pc.protocolsDetected))
                put("packets", JSONArray().apply {
                    pc.packets.forEach { p ->
                        put(JSONObject()
                            .put("index", p.index)
                            .put("timestampSec", p.timestampSec)
                            .put("protocol", p.protocol)
                            .put("source", p.source)
                            .put("destination", p.destination)
                            .put("lengthBytes", p.lengthBytes)
                            .put("info", p.info))
                    }
                })
            })
        }
        ev.wasmSummary?.let { wm ->
            put("wasmSummary", JSONObject().apply {
                put("fileName", wm.fileName)
                put("version", wm.version)
                put("exportedNames", JSONArray(wm.exportedNames))
                put("sections", JSONArray().apply {
                    wm.sections.forEach { s ->
                        put(JSONObject().put("id", s.id).put("name", s.name).put("sizeBytes", s.sizeBytes))
                    }
                })
            })
        }
        ev.binaryHeaderSummary?.let { bh ->
            put("binaryHeaderSummary", JSONObject().apply {
                put("formatFamily", bh.formatFamily)
                put("architecture", bh.architecture)
                put("bitness", bh.bitness)
                put("subsystemOrFileType", bh.subsystemOrFileType)
                put("isDotNetClr", bh.isDotNetClr)
                put("sectionCount", bh.sectionCount)
                put("sections", JSONArray(bh.sections))
                put("importedOrCommandNotes", JSONArray(bh.importedOrCommandNotes))
            })
        }
        put("entropyScore", ev.entropyScore)
        put("hexPreview", JSONArray(ev.hexPreview))
        put("cleanRoomBlockedTools", JSONArray(ev.cleanRoomBlockedTools))
        put("rawPreviewText", ev.rawPreviewText)
        put("evidenceDigestForAi", ev.evidenceDigestForAi)
    }

    private fun decodeEvidence(o: JSONObject): InspectionEvidence {
        val metricsObj = o.optJSONObject("summaryMetrics") ?: JSONObject()
        val metrics = LinkedHashMap<String, String>()
        metricsObj.keys().forEach { k -> metrics[k] = metricsObj.optString(k) }

        val headersArr = o.optJSONArray("headersOrMetadata") ?: JSONArray()
        val headers = (0 until headersArr.length()).map { i ->
            val item = headersArr.getJSONObject(i)
            item.optString("k") to item.optString("v")
        }

        val structArr = o.optJSONArray("structureEntries") ?: JSONArray()
        val structs = (0 until structArr.length()).map { i ->
            val item = structArr.getJSONObject(i)
            StructureEntry(
                name = item.optString("name"),
                kind = item.optString("kind"),
                sizeBytes = item.optLong("sizeBytes"),
                detail = item.optString("detail")
            )
        }

        val dexObj = o.optJSONObject("dexSummary")
        val dex = dexObj?.let {
            val mArr = it.optJSONArray("sampleMethods") ?: JSONArray()
            val methods = (0 until mArr.length()).map { idx ->
                val m = mArr.getJSONObject(idx)
                DexMethodInfo(
                    className = m.optString("className"),
                    methodName = m.optString("methodName"),
                    signature = m.optString("signature"),
                    codeSizeBytes = m.optInt("codeSizeBytes"),
                    disassembly = jsonArrayToStringList(m.optJSONArray("disassembly"))
                )
            }
            DexAnalysisResult(
                entryName = it.optString("entryName"),
                dexVersion = it.optString("dexVersion"),
                fileSizeBytes = it.optInt("fileSizeBytes"),
                stringCount = it.optInt("stringCount"),
                typeCount = it.optInt("typeCount"),
                protoCount = it.optInt("protoCount"),
                fieldCount = it.optInt("fieldCount"),
                methodCount = it.optInt("methodCount"),
                classDefCount = it.optInt("classDefCount"),
                sampleClasses = jsonArrayToStringList(it.optJSONArray("sampleClasses")),
                sampleStrings = jsonArrayToStringList(it.optJSONArray("sampleStrings")),
                sampleMethods = methods
            )
        }

        val elfObj = o.optJSONObject("elfSummary")
        val elf = elfObj?.let {
            val sArr = it.optJSONArray("sections") ?: JSONArray()
            val secs = (0 until sArr.length()).map { idx ->
                val s = sArr.getJSONObject(idx)
                ElfSectionInfo(
                    name = s.optString("name"),
                    type = s.optString("type"),
                    offsetHex = s.optString("offsetHex"),
                    sizeBytes = s.optLong("sizeBytes")
                )
            }
            ElfAnalysisResult(
                entryName = it.optString("entryName"),
                bitness = it.optString("bitness"),
                endianness = it.optString("endianness"),
                elfType = it.optString("elfType"),
                architecture = it.optString("architecture"),
                sections = secs,
                dynamicSymbols = jsonArrayToStringList(it.optJSONArray("dynamicSymbols")),
                disassemblyPreview = jsonArrayToStringList(it.optJSONArray("disassemblyPreview"))
            )
        }

        val sqObj = o.optJSONObject("sqliteSummary")
        val sqlite = sqObj?.let {
            val tArr = it.optJSONArray("tables") ?: JSONArray()
            val tables = (0 until tArr.length()).map { idx ->
                val t = tArr.getJSONObject(idx)
                SqliteTableInfo(
                    name = t.optString("name"),
                    rowCount = t.optLong("rowCount"),
                    columns = jsonArrayToStringList(t.optJSONArray("columns")),
                    sampleRows = jsonArrayToStringList(t.optJSONArray("sampleRows"))
                )
            }
            SqliteAnalysisResult(
                fileName = it.optString("fileName"),
                pageSize = it.optInt("pageSize"),
                tableCount = it.optInt("tableCount"),
                tables = tables
            )
        }

        val pcObj = o.optJSONObject("pcapSummary")
        val pcap = pcObj?.let {
            val pMapObj = it.optJSONObject("protocolsDetected") ?: JSONObject()
            val pMap = LinkedHashMap<String, Int>()
            pMapObj.keys().forEach { k -> pMap[k] = pMapObj.optInt(k) }
            val pArr = it.optJSONArray("packets") ?: JSONArray()
            val pkts = (0 until pArr.length()).map { idx ->
                val p = pArr.getJSONObject(idx)
                PcapPacketSummary(
                    index = p.optInt("index"),
                    timestampSec = p.optString("timestampSec"),
                    protocol = p.optString("protocol"),
                    source = p.optString("source"),
                    destination = p.optString("destination"),
                    lengthBytes = p.optInt("lengthBytes"),
                    info = p.optString("info")
                )
            }
            PcapAnalysisResult(
                formatName = it.optString("formatName"),
                totalPackets = it.optInt("totalPackets"),
                protocolsDetected = pMap,
                packets = pkts
            )
        }

        val wmObj = o.optJSONObject("wasmSummary")
        val wasm = wmObj?.let {
            val sArr = it.optJSONArray("sections") ?: JSONArray()
            val secs = (0 until sArr.length()).map { idx ->
                val s = sArr.getJSONObject(idx)
                WasmSectionInfo(s.optInt("id"), s.optString("name"), s.optInt("sizeBytes"))
            }
            WasmAnalysisResult(
                fileName = it.optString("fileName"),
                version = it.optInt("version"),
                sections = secs,
                exportedNames = jsonArrayToStringList(it.optJSONArray("exportedNames"))
            )
        }

        val bhObj = o.optJSONObject("binaryHeaderSummary")
        val binaryHeader = bhObj?.let {
            BinaryHeaderInfo(
                formatFamily = it.optString("formatFamily"),
                architecture = it.optString("architecture"),
                bitness = it.optString("bitness"),
                subsystemOrFileType = it.optString("subsystemOrFileType"),
                isDotNetClr = it.optBoolean("isDotNetClr", false),
                sectionCount = it.optInt("sectionCount", 0),
                sections = jsonArrayToStringList(it.optJSONArray("sections")),
                importedOrCommandNotes = jsonArrayToStringList(it.optJSONArray("importedOrCommandNotes"))
            )
        }

        return InspectionEvidence(
            targetTitle = o.optString("targetTitle"),
            targetIdentifier = o.optString("targetIdentifier"),
            targetKind = TargetKind.valueOf(o.optString("targetKind", TargetKind.WEBSITE.name)),
            modeUsed = InspectionMode.valueOf(o.optString("modeUsed", InspectionMode.CLEAN_ROOM.name)),
            timestamp = o.optLong("timestamp"),
            summaryMetrics = metrics,
            headersOrMetadata = headers,
            designTokens = jsonArrayToStringList(o.optJSONArray("designTokens")),
            endpointsAndUrls = jsonArrayToStringList(o.optJSONArray("endpointsAndUrls")),
            extractedStrings = jsonArrayToStringList(o.optJSONArray("extractedStrings")),
            structureEntries = structs,
            dexSummary = dex,
            elfSummary = elf,
            sqliteSummary = sqlite,
            pcapSummary = pcap,
            wasmSummary = wasm,
            binaryHeaderSummary = binaryHeader,
            entropyScore = o.optDouble("entropyScore", 0.0),
            hexPreview = jsonArrayToStringList(o.optJSONArray("hexPreview")),
            cleanRoomBlockedTools = jsonArrayToStringList(o.optJSONArray("cleanRoomBlockedTools")),
            rawPreviewText = o.optString("rawPreviewText"),
            evidenceDigestForAi = o.optString("evidenceDigestForAi")
        )
    }

    private fun encodeStudy(s: StudySpec): JSONObject = JSONObject().apply {
        put("architectureOverview", s.architectureOverview)
        put("coreComponents", JSONArray().apply {
            s.coreComponents.forEach { c ->
                put(JSONObject().put("name", c.name).put("role", c.role).put("behaviors", JSONArray(c.behaviors)))
            }
        })
        put("dataFlow", s.dataFlow)
        put("designSystem", JSONArray(s.designSystem))
        put("cleanRoomRequirements", JSONArray(s.cleanRoomRequirements))
        put("techNotes", s.techNotes)
    }

    private fun decodeStudy(o: JSONObject): StudySpec {
        val compsArr = o.optJSONArray("coreComponents") ?: JSONArray()
        val comps = (0 until compsArr.length()).map { i ->
            val c = compsArr.getJSONObject(i)
            StudyComponent(
                name = c.optString("name"),
                role = c.optString("role"),
                behaviors = jsonArrayToStringList(c.optJSONArray("behaviors"))
            )
        }
        return StudySpec(
            architectureOverview = o.optString("architectureOverview"),
            coreComponents = comps,
            dataFlow = o.optString("dataFlow"),
            designSystem = jsonArrayToStringList(o.optJSONArray("designSystem")),
            cleanRoomRequirements = jsonArrayToStringList(o.optJSONArray("cleanRoomRequirements")),
            techNotes = o.optString("techNotes")
        )
    }

    private fun encodeBuild(b: BuildOutput): JSONObject = JSONObject().apply {
        put("stackName", b.stackName)
        put("summary", b.summary)
        put("setupInstructions", b.setupInstructions)
        put("files", JSONArray().apply {
            b.files.forEach { f ->
                put(JSONObject().put("fileName", f.fileName).put("language", f.language).put("purpose", f.purpose).put("code", f.code))
            }
        })
    }

    private fun decodeBuild(o: JSONObject): BuildOutput {
        val filesArr = o.optJSONArray("files") ?: JSONArray()
        val files = (0 until filesArr.length()).map { i ->
            val f = filesArr.getJSONObject(i)
            BuiltArtifact(
                fileName = f.optString("fileName"),
                language = f.optString("language"),
                purpose = f.optString("purpose"),
                code = f.optString("code")
            )
        }
        return BuildOutput(
            stackName = o.optString("stackName"),
            summary = o.optString("summary"),
            setupInstructions = o.optString("setupInstructions"),
            files = files
        )
    }

    private fun encodeCheck(c: CheckReport): JSONObject = JSONObject().apply {
        put("fidelityScore", c.fidelityScore)
        put("verdict", c.verdict)
        put("passedChecks", JSONArray(c.passedChecks))
        put("gaps", JSONArray().apply {
            c.gaps.forEach { g ->
                put(JSONObject()
                    .put("title", g.title)
                    .put("category", g.category)
                    .put("severity", g.severity)
                    .put("status", g.status)
                    .put("detail", g.detail)
                    .put("fixSuggestion", g.fixSuggestion))
            }
        })
    }

    private fun decodeCheck(o: JSONObject): CheckReport {
        val gapsArr = o.optJSONArray("gaps") ?: JSONArray()
        val gaps = (0 until gapsArr.length()).map { i ->
            val g = gapsArr.getJSONObject(i)
            CheckGapItem(
                title = g.optString("title"),
                category = g.optString("category"),
                severity = g.optString("severity"),
                status = g.optString("status"),
                detail = g.optString("detail"),
                fixSuggestion = g.optString("fixSuggestion")
            )
        }
        return CheckReport(
            fidelityScore = o.optInt("fidelityScore", 0),
            verdict = o.optString("verdict"),
            passedChecks = jsonArrayToStringList(o.optJSONArray("passedChecks")),
            gaps = gaps
        )
    }

    private fun encodeUnknowns(list: List<InvestigationUnknown>): JSONArray = JSONArray().apply {
        list.forEach { u ->
            put(
                JSONObject()
                    .put("id", u.id)
                    .put("question", u.question)
                    .put("status", u.status.name)
                    .put("evidenceNote", u.evidenceNote)
            )
        }
    }

    private fun decodeUnknowns(arr: JSONArray): List<InvestigationUnknown> {
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val status = runCatching {
                UnknownStatus.valueOf(o.optString("status", UnknownStatus.OPEN.name))
            }.getOrDefault(UnknownStatus.OPEN)
            InvestigationUnknown(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                question = o.optString("question"),
                status = status,
                evidenceNote = o.optString("evidenceNote")
            )
        }
    }

    private fun jsonArrayToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }
}
