package com.example.engine

import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.StructureEntry
import com.example.model.TargetKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class WebInspector {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun inspectUrl(rawUrl: String, mode: InspectionMode): InspectionEvidence =
        withContext(Dispatchers.IO) {
            val normalized = normalizeUrl(rawUrl)
            val startNs = System.nanoTime()
            val request = Request.Builder()
                .url(normalized)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) CraftAnything/1.0"
                )
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                val finalUrl = response.request.url.toString()
                val bodyBytes = response.body?.bytes() ?: ByteArray(0)
                val bodyText = String(bodyBytes, Charsets.UTF_8)
                val contentType = response.header("Content-Type") ?: "unknown"

                val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(bodyText)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()
                val pageTitle = titleMatch?.takeIf { it.isNotBlank() } ?: response.request.url.host

                val metaDesc = Regex(
                    "<meta[^>]+name=[\"']description[\"'][^>]+content=[\"']([^\"']*)[\"']",
                    RegexOption.IGNORE_CASE
                ).find(bodyText)?.groupValues?.get(1)?.trim()

                val headings = Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .findAll(bodyText)
                    .map { stripTags(it.groupValues[1]) }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(25)
                    .toList()

                val visibleText = stripTags(
                    bodyText
                        .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                        .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                ).take(2200)

                val hexColors = Regex("#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{3})\\b")
                    .findAll(bodyText)
                    .map { it.value.uppercase() }
                    .distinct()
                    .take(24)
                    .toList()

                val fontFamilies = Regex("font-family\\s*:\\s*([^;\"'}]+)", RegexOption.IGNORE_CASE)
                    .findAll(bodyText)
                    .map { it.groupValues[1].trim() }
                    .distinct()
                    .take(12)
                    .toList()

                val cssVars = Regex("--[a-zA-Z0-9_-]{2,40}")
                    .findAll(bodyText)
                    .map { it.value }
                    .distinct()
                    .take(20)
                    .toList()

                val designTokens = buildList {
                    hexColors.forEach { add("Color $it") }
                    fontFamilies.forEach { add("Font $it") }
                    cssVars.forEach { add("CSS Var $it") }
                }

                val links = Regex("(?:href|src|action)=[\"']([^\"'#]+)[\"']", RegexOption.IGNORE_CASE)
                    .findAll(bodyText)
                    .map { it.groupValues[1].trim() }
                    .filter { it.isNotBlank() && !it.startsWith("data:") }
                    .distinct()
                    .take(50)
                    .toList()

                val scriptTags = Regex("<script[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                    .findAll(bodyText)
                    .map { it.groupValues[1].trim() }
                    .distinct()
                    .take(25)
                    .toList()

                val apiPaths = Regex("[\"'](/[a-zA-Z0-9_\\-/]+(?:api|v1|v2|graphql|auth|json)[a-zA-Z0-9_\\-/]*)[\"']")
                    .findAll(bodyText)
                    .map { it.groupValues[1] }
                    .distinct()
                    .take(25)
                    .toList()

                val jsonLdTypes = Regex(
                    "<script[^>]+type=[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                ).findAll(bodyText).mapNotNull { match ->
                    runCatching {
                        val rawJson = match.groupValues[1].trim()
                        val obj = org.json.JSONObject(rawJson)
                        obj.optString("@type").ifBlank { "JSON-LD" }
                    }.getOrNull()
                }.distinct().take(10).toList()

                val nextDataInfo = Regex(
                    "<script[^>]+id=[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script>",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                ).find(bodyText)?.let { match ->
                    runCatching {
                        val obj = org.json.JSONObject(match.groupValues[1].trim())
                        val page = obj.optString("page")
                        val keys = obj.optJSONObject("props")?.optJSONObject("pageProps")
                            ?.keys()?.asSequence()?.toList()?.take(12).orEmpty()
                        "page=${page.ifBlank { "/" }} keys=${keys.joinToString(",")}"
                    }.getOrNull()
                }

                val publicHeaders = listOf(
                    "HTTP Status" to "${response.code} ${response.message}",
                    "Protocol" to response.protocol.toString(),
                    "Final URL" to finalUrl,
                    "Content-Type" to contentType,
                    "Payload Size" to "${bodyBytes.size} bytes",
                    "Latency" to "${elapsedMs} ms"
                ) + listOfNotNull(
                    if (jsonLdTypes.isNotEmpty()) "JSON-LD Schemas" to jsonLdTypes.joinToString(", ") else null,
                    nextDataInfo?.let { "__NEXT_DATA__" to it }
                )

                val allHeaders = if (mode == InspectionMode.DEEP) {
                    publicHeaders + response.headers.names().map { name ->
                        name to (response.header(name) ?: "")
                    }
                } else {
                    publicHeaders + listOfNotNull(metaDesc?.let { "Meta Description" to it })
                }

                val structureEntries = mutableListOf<StructureEntry>()
                headings.forEach { h ->
                    structureEntries.add(StructureEntry(name = h, kind = "Heading", sizeBytes = h.length.toLong(), detail = "Visible section"))
                }
                jsonLdTypes.forEach { schema ->
                    structureEntries.add(StructureEntry(name = schema, kind = "JSON-LD", sizeBytes = 0L, detail = "Structured schema"))
                }
                nextDataInfo?.let { info ->
                    structureEntries.add(StructureEntry(name = "__NEXT_DATA__", kind = "Hydration JSON", sizeBytes = 0L, detail = info))
                }
                if (mode == InspectionMode.DEEP) {
                    scriptTags.forEach { s ->
                        structureEntries.add(StructureEntry(name = s, kind = "Script Bundle", sizeBytes = 0L, detail = "External JS"))
                    }
                    apiPaths.forEach { api ->
                        structureEntries.add(StructureEntry(name = api, kind = "API Path", sizeBytes = 0L, detail = "Embedded route"))
                    }
                }

                val blockedTools = if (mode == InspectionMode.CLEAN_ROOM) {
                    listOf("web_script_bundle_probe", "entropy_hex_dumper")
                } else {
                    emptyList()
                }

                val entropy = if (mode == InspectionMode.DEEP) BinaryParsers.calculateShannonEntropy(bodyBytes) else 0.0
                val hexPreview = if (mode == InspectionMode.DEEP) BinaryParsers.buildHexPreview(bodyBytes, 24) else emptyList()

                val endpoints = if (mode == InspectionMode.DEEP) {
                    (links + scriptTags + apiPaths).distinct()
                } else {
                    links.filter { !it.endsWith(".js", ignoreCase = true) }.take(25)
                }

                val digest = buildString {
                    appendLine("TARGET TYPE: WEBSITE (${mode.displayName})")
                    appendLine("TITLE: $pageTitle")
                    appendLine("URL: $finalUrl | STATUS: ${response.code} | SIZE: ${bodyBytes.size} bytes")
                    if (!metaDesc.isNullOrBlank()) appendLine("DESCRIPTION: $metaDesc")
                    if (headings.isNotEmpty()) appendLine("HEADINGS: ${headings.joinToString(" | ")}")
                    if (jsonLdTypes.isNotEmpty()) appendLine("JSON-LD: ${jsonLdTypes.joinToString(", ")}")
                    if (nextDataInfo != null) appendLine("NEXT_DATA: $nextDataInfo")
                    if (designTokens.isNotEmpty()) appendLine("DESIGN TOKENS: ${designTokens.take(20).joinToString(", ")}")
                    if (endpoints.isNotEmpty()) appendLine("LINKS/ENDPOINTS: ${endpoints.take(20).joinToString(", ")}")
                    appendLine("VISIBLE CONTENT EXCERPT:\n$visibleText")
                    if (mode == InspectionMode.DEEP && scriptTags.isNotEmpty()) {
                        appendLine("DEEP SCRIPTS: ${scriptTags.joinToString(", ")}")
                    }
                }

                InspectionEvidence(
                    targetTitle = pageTitle,
                    targetIdentifier = finalUrl,
                    targetKind = TargetKind.WEBSITE,
                    modeUsed = mode,
                    timestamp = System.currentTimeMillis(),
                    summaryMetrics = mapOf(
                        "Status" to "${response.code}",
                        "Latency" to "${elapsedMs}ms",
                        "Size" to formatBytes(bodyBytes.size.toLong()),
                        "Tokens" to "${designTokens.size}",
                        "Links" to "${endpoints.size}"
                    ),
                    headersOrMetadata = allHeaders,
                    designTokens = designTokens,
                    endpointsAndUrls = endpoints,
                    extractedStrings = headings + cssVars,
                    structureEntries = structureEntries,
                    dexSummary = null,
                    elfSummary = null,
                    entropyScore = entropy,
                    hexPreview = hexPreview,
                    cleanRoomBlockedTools = blockedTools,
                    rawPreviewText = if (mode == InspectionMode.DEEP) bodyText.take(4000) else visibleText,
                    evidenceDigestForAi = digest
                )
            }
        }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun stripTags(html: String): String {
        return html
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
