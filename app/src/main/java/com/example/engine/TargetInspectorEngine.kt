package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.model.BinaryHeaderInfo
import com.example.model.DexAnalysisResult
import com.example.model.ElfAnalysisResult
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.InstalledAppInfo
import com.example.model.InvestigationUnknown
import com.example.model.PcapAnalysisResult
import com.example.model.SqliteAnalysisResult
import com.example.model.StructureEntry
import com.example.model.StudySpec
import com.example.model.TargetKind
import com.example.model.WasmAnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

class TargetInspectorEngine(
    private val webInspector: WebInspector = WebInspector()
) {

    suspend fun inspectWebsite(url: String, mode: InspectionMode): InspectionEvidence {
        return webInspector.inspectUrl(url, mode)
    }

    suspend fun listLaunchableApps(context: Context): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }

            resolveInfos
                .mapNotNull { ri ->
                    val appInfo = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val pkgInfo = getPackageInfoCompat(pm, appInfo.packageName)
                    val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        pkgInfo?.longVersionCode ?: 0L
                    } else {
                        @Suppress("DEPRECATION")
                        (pkgInfo?.versionCode?.toLong() ?: 0L)
                    }
                    InstalledAppInfo(
                        packageName = appInfo.packageName,
                        label = ri.loadLabel(pm).toString(),
                        versionName = pkgInfo?.versionName ?: "1.0",
                        versionCode = versionCode,
                        sourceDir = appInfo.sourceDir ?: "",
                        isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                        minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 24,
                        targetSdk = appInfo.targetSdkVersion
                    )
                }
                .distinctBy { it.packageName }
                .sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.label.lowercase() })
        }

    suspend fun inspectInstalledApp(
        context: Context,
        app: InstalledAppInfo,
        mode: InspectionMode
    ): InspectionEvidence = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val pkgInfo = getPackageInfoCompat(pm, app.packageName, includePermissions = true)
        val apkFile = File(app.sourceDir)
        val apkSize = if (apkFile.exists()) apkFile.length() else 0L

        val baseMetadata = mutableListOf(
            "App Label" to app.label,
            "Package ID" to app.packageName,
            "Version" to "${app.versionName} (${app.versionCode})",
            "Target SDK" to "API ${app.targetSdk}",
            "Min SDK" to "API ${app.minSdk}",
            "App Class" to if (app.isSystemApp) "System / Preinstalled" else "User Installed",
            "APK Size" to formatBytes(apkSize)
        )

        if (mode == InspectionMode.CLEAN_ROOM) {
            val digest = buildString {
                appendLine("TARGET TYPE: ANDROID APP (Clean-Room Surface Mode)")
                appendLine("APP NAME: ${app.label}")
                appendLine("PACKAGE: ${app.packageName}")
                appendLine("VERSION: ${app.versionName} (${app.versionCode})")
                appendLine("SDK TARGETS: minSdk=${app.minSdk}, targetSdk=${app.targetSdk}")
                appendLine("ESTIMATED PACKAGE SIZE: ${formatBytes(apkSize)}")
                appendLine("NOTE: Clean-Room mode active. Internal DEX bytecode, AXML manifest internals, and native libraries were not read.")
            }
            return@withContext InspectionEvidence(
                targetTitle = app.label,
                targetIdentifier = app.packageName,
                targetKind = TargetKind.ANDROID_APP,
                modeUsed = mode,
                timestamp = System.currentTimeMillis(),
                summaryMetrics = mapOf(
                    "Version" to app.versionName,
                    "Target SDK" to "${app.targetSdk}",
                    "APK Size" to formatBytes(apkSize),
                    "Mode" to "Clean-Room"
                ),
                headersOrMetadata = baseMetadata,
                designTokens = emptyList(),
                endpointsAndUrls = emptyList(),
                extractedStrings = listOf(app.label, app.packageName, "API ${app.targetSdk}"),
                structureEntries = emptyList(),
                dexSummary = null,
                elfSummary = null,
                entropyScore = 0.0,
                hexPreview = emptyList(),
                cleanRoomBlockedTools = listOf(
                    "apk_archive_walker",
                    "axml_string_decoder",
                    "dex_bytecode_inspector",
                    "native_function_study",
                    "elf_native_probe",
                    "sqlite_schema_probe",
                    "entropy_hex_dumper",
                    "printable_strings_harvester"
                ),
                rawPreviewText = "Clean-Room Surface Summary:\n${baseMetadata.joinToString("\n") { "${it.first}: ${it.second}" }}",
                evidenceDigestForAi = digest
            )
        }

        // DEEP MODE: Inspect APK ZIP, AXML, DEX, Native ELF, bundled SQLite/WASM
        val permissions = pkgInfo?.requestedPermissions?.toList().orEmpty()
        permissions.take(25).forEach { perm ->
            baseMetadata.add("Permission" to perm.removePrefix("android.permission."))
        }

        val structureEntries = mutableListOf<StructureEntry>()
        var dexResult: DexAnalysisResult? = null
        var elfResult: ElfAnalysisResult? = null
        var sqliteResult: SqliteAnalysisResult? = null
        var wasmResult: WasmAnalysisResult? = null
        var axmlStrings = emptyList<String>()
        var primaryHex = emptyList<String>()
        var entropy = 0.0
        val urls = LinkedHashSet<String>()
        val collectedStrings = LinkedHashSet<String>()

        if (apkFile.exists() && apkFile.canRead()) {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries().asSequence().toList()
                val sorted = entries.sortedByDescending { it.size }

                sorted.take(160).forEach { entry ->
                    val kind = when {
                        entry.name.endsWith(".dex") -> "DEX Bytecode"
                        entry.name.endsWith(".so") -> "Native ELF (.so)"
                        entry.name.endsWith(".db") || entry.name.endsWith(".sqlite") -> "SQLite DB"
                        entry.name.endsWith(".wasm") -> "WebAssembly"
                        entry.name == "AndroidManifest.xml" -> "Binary AXML"
                        entry.name.startsWith("assets/") -> "Asset"
                        entry.name.startsWith("res/") -> "Resource"
                        entry.name.startsWith("META-INF/") -> "Signature / Meta"
                        else -> "Archive Entry"
                    }
                    structureEntries.add(
                        StructureEntry(
                            name = entry.name,
                            kind = kind,
                            sizeBytes = maxOf(0L, entry.size),
                            detail = "Compressed: ${formatBytes(maxOf(0L, entry.compressedSize))}"
                        )
                    )
                }

                zip.getEntry("AndroidManifest.xml")?.let { manifestEntry ->
                    val manifestBytes = readLimitedEntry(zip, manifestEntry, 512 * 1024)
                    axmlStrings = BinaryParsers.extractAxmlStrings(manifestBytes)
                    axmlStrings.forEach { s ->
                        if (s.startsWith("http://") || s.startsWith("https://")) urls.add(s)
                        collectedStrings.add(s)
                    }
                    entropy = BinaryParsers.calculateShannonEntropy(manifestBytes)
                    primaryHex = BinaryParsers.buildHexPreview(manifestBytes, 24)
                }

                zip.getEntry("classes.dex")?.let { dexEntry ->
                    val dexBytes = readLimitedEntry(zip, dexEntry, 6 * 1024 * 1024)
                    dexResult = BinaryParsers.parseDex(dexEntry.name, dexBytes)
                    dexResult?.sampleStrings?.forEach { s ->
                        if (s.startsWith("http://") || s.startsWith("https://")) urls.add(s)
                        collectedStrings.add(s)
                    }
                    if (primaryHex.isEmpty()) {
                        primaryHex = BinaryParsers.buildHexPreview(dexBytes, 24)
                        entropy = BinaryParsers.calculateShannonEntropy(dexBytes)
                    }
                }

                entries.firstOrNull { it.name.startsWith("lib/") && it.name.endsWith(".so") }?.let { soEntry ->
                    val soBytes = readLimitedEntry(zip, soEntry, 1024 * 1024)
                    elfResult = BinaryParsers.parseElf(soEntry.name, soBytes)
                }

                entries.firstOrNull { it.name.endsWith(".db") || it.name.endsWith(".sqlite") }?.let { dbEntry ->
                    val dbBytes = readLimitedEntry(zip, dbEntry, 3 * 1024 * 1024)
                    sqliteResult = FormatInspectors.parseSqlite(context, dbEntry.name, dbBytes)
                }

                entries.firstOrNull { it.name.endsWith(".wasm") }?.let { wasmEntry ->
                    val wasmBytes = readLimitedEntry(zip, wasmEntry, 2 * 1024 * 1024)
                    wasmResult = BinaryParsers.parseWasm(wasmEntry.name, wasmBytes)
                }
            }
        }

        val digest = buildString {
            appendLine("TARGET TYPE: ANDROID APK (Deep Mode)")
            appendLine("APP NAME: ${app.label} | PACKAGE: ${app.packageName}")
            appendLine("VERSION: ${app.versionName} (${app.versionCode}) | minSdk=${app.minSdk}, targetSdk=${app.targetSdk}")
            appendLine("APK SIZE: ${formatBytes(apkSize)} | ARCHIVE ENTRIES SAMPLED: ${structureEntries.size}")
            if (permissions.isNotEmpty()) {
                appendLine("PERMISSIONS (${permissions.size}): ${permissions.take(15).joinToString(", ")}")
            }
            dexResult?.let { dex ->
                appendLine("DEX (${dex.dexVersion}): ${dex.classDefCount} classes, ${dex.methodCount} methods, ${dex.stringCount} strings")
                if (dex.sampleClasses.isNotEmpty()) {
                    appendLine("SAMPLE CLASSES: ${dex.sampleClasses.take(20).joinToString(", ")}")
                }
                if (dex.sampleMethods.isNotEmpty()) {
                    appendLine("SAMPLED METHODS: ${dex.sampleMethods.take(10).joinToString(", ") { "${it.className}.${it.methodName}" }}")
                }
            }
            elfResult?.let { elf ->
                appendLine("NATIVE LIB: ${elf.entryName} -> ${elf.architecture} ${elf.bitness} ${elf.elfType}, symbols=${elf.dynamicSymbols.size}")
            }
            sqliteResult?.let { sq ->
                appendLine("EMBEDDED SQLITE: ${sq.fileName} (${sq.tableCount} tables: ${sq.tables.joinToString { it.name }})")
            }
            if (urls.isNotEmpty()) {
                appendLine("EMBEDDED URLS: ${urls.take(15).joinToString(", ")}")
            }
            if (axmlStrings.isNotEmpty()) {
                appendLine("AXML MANIFEST TOKENS: ${axmlStrings.take(30).joinToString(", ")}")
            }
        }

        InspectionEvidence(
            targetTitle = app.label,
            targetIdentifier = app.packageName,
            targetKind = TargetKind.ANDROID_APP,
            modeUsed = mode,
            timestamp = System.currentTimeMillis(),
            summaryMetrics = buildMap {
                put("APK Size", formatBytes(apkSize))
                put("Permissions", "${permissions.size}")
                dexResult?.let {
                    put("Classes", "${it.classDefCount}")
                    put("Methods", "${it.methodCount}")
                }
                put("Entropy", String.format("%.2f b/B", entropy))
            },
            headersOrMetadata = baseMetadata,
            designTokens = emptyList(),
            endpointsAndUrls = urls.toList(),
            extractedStrings = collectedStrings.take(140).toList(),
            structureEntries = structureEntries,
            dexSummary = dexResult,
            elfSummary = elfResult,
            sqliteSummary = sqliteResult,
            wasmSummary = wasmResult,
            entropyScore = entropy,
            hexPreview = primaryHex,
            cleanRoomBlockedTools = emptyList(),
            rawPreviewText = axmlStrings.take(60).joinToString("\n"),
            evidenceDigestForAi = digest
        )
    }

    suspend fun inspectLocalFile(
        context: Context,
        uri: Uri,
        mode: InspectionMode
    ): InspectionEvidence = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = uri.lastPathSegment ?: "local_target"
        var declaredSize = -1L

        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) declaredSize = cursor.getLong(sizeIdx)
            }
        }

        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val maxRead = 6 * 1024 * 1024
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (total < maxRead) {
                val read = input.read(buffer, 0, minOf(buffer.size, maxRead - total))
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toByteArray()
        } ?: ByteArray(0)

        val actualSize = if (declaredSize > 0) declaredSize else bytes.size.toLong()
        val formatLabel = BinaryParsers.detectMagicFormat(bytes, displayName)
        val baseMetadata = listOf(
            "File Name" to displayName,
            "MIME Type" to mimeType,
            "Detected Format" to formatLabel,
            "File Size" to formatBytes(actualSize),
            "URI" to uri.toString()
        )

        if (mode == InspectionMode.CLEAN_ROOM) {
            val digest = buildString {
                appendLine("TARGET TYPE: LOCAL FILE (Clean-Room Mode)")
                appendLine("NAME: $displayName | FORMAT: $formatLabel")
                appendLine("MIME: $mimeType | SIZE: ${formatBytes(actualSize)}")
                appendLine("NOTE: Clean-Room mode active. Raw binary hex, entropy, SQLite tables, PCAP packets, WASM sections, and archive internals were withheld.")
            }
            return@withContext InspectionEvidence(
                targetTitle = displayName,
                targetIdentifier = uri.toString(),
                targetKind = TargetKind.LOCAL_FILE,
                modeUsed = mode,
                timestamp = System.currentTimeMillis(),
                summaryMetrics = mapOf(
                    "Format" to formatLabel.substringBefore(" "),
                    "Size" to formatBytes(actualSize),
                    "Mode" to "Clean-Room"
                ),
                headersOrMetadata = baseMetadata,
                designTokens = emptyList(),
                endpointsAndUrls = emptyList(),
                extractedStrings = listOf(displayName, formatLabel, mimeType),
                structureEntries = emptyList(),
                dexSummary = null,
                elfSummary = null,
                entropyScore = 0.0,
                hexPreview = emptyList(),
                cleanRoomBlockedTools = listOf(
                    "apk_archive_walker",
                    "axml_string_decoder",
                    "dex_bytecode_inspector",
                    "native_function_study",
                    "elf_native_probe",
                    "sqlite_schema_probe",
                    "pcap_network_probe",
                    "wasm_module_probe",
                    "entropy_hex_dumper",
                    "printable_strings_harvester"
                ),
                rawPreviewText = "Clean-Room File Summary:\n$displayName ($formatLabel, ${formatBytes(actualSize)})",
                evidenceDigestForAi = digest
            )
        }

        // DEEP MODE
        val entropy = BinaryParsers.calculateShannonEntropy(bytes)
        val hexPreview = BinaryParsers.buildHexPreview(bytes, 32)
        val printableStrings = BinaryParsers.extractPrintableStrings(bytes)
        val urls = printableStrings.filter {
            it.startsWith("http://") || it.startsWith("https://") || it.startsWith("/api/")
        }.distinct()

        val structureEntries = mutableListOf<StructureEntry>()
        var dexResult: DexAnalysisResult? = BinaryParsers.parseDex(displayName, bytes)
        var elfResult: ElfAnalysisResult? = BinaryParsers.parseElf(displayName, bytes)
        var sqliteResult: SqliteAnalysisResult? = FormatInspectors.parseSqlite(context, displayName, bytes)
        var pcapResult: PcapAnalysisResult? = FormatInspectors.parsePcapOrHar(displayName, bytes)
        var wasmResult: WasmAnalysisResult? = BinaryParsers.parseWasm(displayName, bytes)
        val binaryHeaderResult: BinaryHeaderInfo? = BinaryParsers.parsePeOrMachO(bytes)

        if (formatLabel.contains("ZIP") || formatLabel.contains("APK") || formatLabel.contains("JAR") || formatLabel.contains("IPA")) {
            runCatching {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    var count = 0
                    while (entry != null && count < 150) {
                        structureEntries.add(
                            StructureEntry(
                                name = entry.name,
                                kind = when {
                                    entry.name.endsWith(".dex") -> "DEX Bytecode"
                                    entry.name.endsWith(".so") -> "Native ELF"
                                    entry.name.endsWith(".db") || entry.name.endsWith(".sqlite") -> "SQLite DB"
                                    entry.name.endsWith(".wasm") -> "WebAssembly"
                                    entry.name == "AndroidManifest.xml" -> "Binary AXML"
                                    else -> "Archive Entry"
                                },
                                sizeBytes = maxOf(0L, entry.size)
                            )
                        )
                        if (entry.name == "classes.dex" && dexResult == null) {
                            dexResult = BinaryParsers.parseDex("classes.dex", zis.readBytes())
                        } else if (entry.name.endsWith(".so") && elfResult == null) {
                            val soBytes = zis.readBytes()
                            elfResult = BinaryParsers.parseElf(entry.name, soBytes)
                        } else if ((entry.name.endsWith(".db") || entry.name.endsWith(".sqlite")) && sqliteResult == null) {
                            sqliteResult = FormatInspectors.parseSqlite(context, entry.name, zis.readBytes())
                        } else if (entry.name.endsWith(".wasm") && wasmResult == null) {
                            wasmResult = BinaryParsers.parseWasm(entry.name, zis.readBytes())
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                        count++
                    }
                }
            }
        }

        val rawPreview = if (formatLabel.contains("Text") || formatLabel.contains("JSON") ||
            formatLabel.contains("HTML") || formatLabel.contains("XML") || formatLabel.contains("HAR")
        ) {
            String(bytes.copyOfRange(0, minOf(bytes.size, 4000)), Charsets.UTF_8)
        } else {
            printableStrings.take(50).joinToString("\n")
        }

        val digest = buildString {
            appendLine("TARGET TYPE: LOCAL FILE (Deep Mode)")
            appendLine("FILE: $displayName | FORMAT: $formatLabel | SIZE: ${formatBytes(actualSize)}")
            appendLine("SHANNON ENTROPY: ${String.format("%.3f", entropy)} bits/byte")
            dexResult?.let { dex ->
                appendLine("DEX: ${dex.dexVersion}, ${dex.classDefCount} classes, ${dex.methodCount} methods")
                appendLine("CLASSES: ${dex.sampleClasses.take(20).joinToString(", ")}")
            }
            elfResult?.let { elf ->
                appendLine("ELF: ${elf.architecture} ${elf.bitness} ${elf.elfType}, symbols=${elf.dynamicSymbols.take(15).joinToString(", ")}")
            }
            sqliteResult?.let { sq ->
                appendLine("SQLITE (${sq.tableCount} tables): ${sq.tables.joinToString { "${it.name}(${it.rowCount} rows: ${it.columns.take(6).joinToString()})" }}")
            }
            pcapResult?.let { pc ->
                appendLine("CAPTURE (${pc.formatName}): ${pc.totalPackets} packets, protocols=${pc.protocolsDetected}")
                pc.packets.take(10).forEach { p -> appendLine("  #${p.index} ${p.info}") }
            }
            wasmResult?.let { wm ->
                appendLine("WASM v${wm.version}: sections=${wm.sections.joinToString { "${it.name}(${it.sizeBytes}B)" }}, exports=${wm.exportedNames.take(15)}")
            }
            binaryHeaderResult?.let { bh ->
                appendLine("BINARY HEADER: ${bh.formatFamily} | ${bh.architecture} ${bh.bitness} | ${bh.subsystemOrFileType}")
                if (bh.sections.isNotEmpty()) appendLine("SECTIONS: ${bh.sections.take(15).joinToString(", ")}")
                if (bh.importedOrCommandNotes.isNotEmpty()) appendLine("LOAD/CLR NOTES: ${bh.importedOrCommandNotes.take(10).joinToString(", ")}")
            }
            if (structureEntries.isNotEmpty()) {
                appendLine("ARCHIVE ENTRIES: ${structureEntries.take(25).joinToString(", ") { it.name }}")
            }
            if (urls.isNotEmpty()) {
                appendLine("URLS/ENDPOINTS: ${urls.take(15).joinToString(", ")}")
            }
            appendLine("EXCERPT:\n${rawPreview.take(1500)}")
        }

        InspectionEvidence(
            targetTitle = displayName,
            targetIdentifier = uri.toString(),
            targetKind = TargetKind.LOCAL_FILE,
            modeUsed = mode,
            timestamp = System.currentTimeMillis(),
            summaryMetrics = buildMap {
                put("Format", formatLabel.substringBefore(" "))
                put("Size", formatBytes(actualSize))
                put("Entropy", String.format("%.2f b/B", entropy))
                binaryHeaderResult?.let { put("Arch", it.architecture.substringBefore(" ")) }
                sqliteResult?.let { put("Tables", "${it.tableCount}") }
                pcapResult?.let { put("Packets", "${it.totalPackets}") }
                wasmResult?.let { put("WASM Secs", "${it.sections.size}") }
                if (sqliteResult == null && pcapResult == null && wasmResult == null && binaryHeaderResult == null) {
                    put("Strings", "${printableStrings.size}")
                }
            },
            headersOrMetadata = baseMetadata,
            designTokens = emptyList(),
            endpointsAndUrls = urls,
            extractedStrings = printableStrings,
            structureEntries = structureEntries,
            dexSummary = dexResult,
            elfSummary = elfResult,
            sqliteSummary = sqliteResult,
            pcapSummary = pcapResult,
            wasmSummary = wasmResult,
            binaryHeaderSummary = binaryHeaderResult,
            entropyScore = entropy,
            hexPreview = hexPreview,
            cleanRoomBlockedTools = emptyList(),
            rawPreviewText = rawPreview,
            evidenceDigestForAi = digest
        )
    }

    fun searchFeatureAcrossEvidence(ev: InspectionEvidence, query: String): List<String> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val hits = mutableListOf<String>()
        ev.headersOrMetadata.filter { it.first.contains(q, true) || it.second.contains(q, true) }
            .take(10).forEach { hits.add("[Meta] ${it.first}: ${it.second}") }
        ev.endpointsAndUrls.filter { it.contains(q, true) }
            .take(15).forEach { hits.add("[URL/Endpoint] $it") }
        ev.dexSummary?.sampleClasses?.filter { it.contains(q, true) }
            ?.take(15)?.forEach { hits.add("[DEX Class] $it") }
        ev.dexSummary?.sampleMethods?.filter {
            it.methodName.contains(q, true) || it.className.contains(q, true)
        }?.take(10)?.forEach { hits.add("[DEX Method] ${it.className}.${it.methodName}${it.signature}") }
        ev.elfSummary?.dynamicSymbols?.filter { it.contains(q, true) }
            ?.take(10)?.forEach { hits.add("[ELF Symbol] $it") }
        ev.sqliteSummary?.tables?.filter {
            it.name.contains(q, true) || it.columns.any { col -> col.contains(q, true) }
        }?.forEach { hits.add("[SQLite Table] ${it.name} (${it.columns.joinToString()})") }
        ev.pcapSummary?.packets?.filter { it.info.contains(q, true) || it.protocol.contains(q, true) }
            ?.take(10)?.forEach { hits.add("[Packet #${it.index}] ${it.info}") }
        ev.wasmSummary?.exportedNames?.filter { it.contains(q, true) }
            ?.take(10)?.forEach { hits.add("[WASM Export] $it") }
        ev.binaryHeaderSummary?.let { bh ->
            bh.sections.filter { it.contains(q, true) }.take(10).forEach { hits.add("[${bh.formatFamily} Section] $it") }
            bh.importedOrCommandNotes.filter { it.contains(q, true) }.take(10).forEach { hits.add("[${bh.formatFamily} Note] $it") }
        }
        ev.designTokens.filter { it.contains(q, true) }
            .take(10).forEach { hits.add("[Design Token] $it") }
        ev.extractedStrings.filter { it.contains(q, true) }
            .take(20).forEach { hits.add("[String] $it") }
        return hits.distinct()
    }

    fun buildMarkdownDossier(
        ev: InspectionEvidence,
        study: StudySpec?,
        unknowns: List<InvestigationUnknown> = emptyList()
    ): String = buildString {
        appendLine("# Craft Anything Investigation Dossier")
        appendLine("- **Target**: ${ev.targetTitle} (`${ev.targetIdentifier}`)")
        appendLine("- **Kind**: ${ev.targetKind.displayName}")
        appendLine("- **Isolation Mode**: ${ev.modeUsed.displayName}")
        appendLine()
        appendLine("## Metrics")
        ev.summaryMetrics.forEach { (k, v) -> appendLine("- **$k**: $v") }
        appendLine()
        appendLine("## Evidence Digest")
        appendLine("```")
        appendLine(ev.evidenceDigestForAi)
        appendLine("```")
        if (unknowns.isNotEmpty()) {
            appendLine()
            appendLine("## Tracked Hypotheses & Unknowns")
            unknowns.forEach { u ->
                appendLine("- [${u.status.label}] ${u.question}")
            }
        }
        study?.let {
            appendLine()
            appendLine("## AI Study Specification")
            appendLine(it.architectureOverview)
            appendLine()
            appendLine("### Requirements")
            it.cleanRoomRequirements.forEachIndexed { idx, r -> appendLine("${idx + 1}. $r") }
        }
    }

    private fun getPackageInfoCompat(
        pm: PackageManager,
        packageName: String,
        includePermissions: Boolean = false
    ): PackageInfo? {
        return runCatching {
            val flags = if (includePermissions) PackageManager.GET_PERMISSIONS.toLong() else 0L
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags.toInt())
            }
        }.getOrNull()
    }

    private fun readLimitedEntry(zip: ZipFile, entry: ZipEntry, maxBytes: Int): ByteArray {
        return zip.getInputStream(entry).use { input ->
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (total < maxBytes) {
                val r = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                if (r <= 0) break
                out.write(buf, 0, r)
                total += r
            }
            out.toByteArray()
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
