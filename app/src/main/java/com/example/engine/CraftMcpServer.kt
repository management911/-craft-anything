package com.example.engine

import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.InvestigationUnknown
import com.example.model.McpServerStatus
import com.example.model.StudySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class CraftMcpServer(
    private val scope: CoroutineScope,
    private val activeEvidenceProvider: () -> InspectionEvidence?,
    private val modeProvider: () -> InspectionMode,
    private val unknownsProvider: () -> List<InvestigationUnknown>,
    private val studySpecProvider: () -> StudySpec?,
    private val savedTargetCountProvider: () -> Int
) {
    private val _status = MutableStateFlow(McpServerStatus())
    val status: StateFlow<McpServerStatus> = _status.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start(port: Int = 8765) {
        if (_status.value.isRunning) return
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                _status.update {
                    it.copy(
                        isRunning = true,
                        port = port,
                        endpointUrl = "http://127.0.0.1:$port/mcp",
                        recentLogs = (listOf("MCP JSON-RPC 2.0 server listening on 127.0.0.1:$port") + it.recentLogs).take(25)
                    )
                }
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) { handleClient(client) }
                }
            } catch (e: Exception) {
                _status.update {
                    it.copy(
                        isRunning = false,
                        recentLogs = (listOf("MCP start error: ${e.localizedMessage}") + it.recentLogs).take(25)
                    )
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        _status.update {
            it.copy(
                isRunning = false,
                recentLogs = (listOf("MCP server stopped.") + it.recentLogs).take(25)
            )
        }
    }

    fun executeJsonRpc(rawJson: String): String {
        val req = runCatching { JSONObject(rawJson) }.getOrElse {
            return JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", JSONObject.NULL)
                .put("error", JSONObject().put("code", -32700).put("message", "Parse error"))
                .toString(2)
        }
        val id = req.opt("id") ?: 1
        val method = req.optString("method", "")
        val params = req.optJSONObject("params") ?: JSONObject()

        val resultObj: Any = when (method) {
            "initialize" -> JSONObject()
                .put("protocolVersion", "2024-11-05")
                .put("serverInfo", JSONObject().put("name", "craft-anything-android").put("version", "1.0.0"))
                .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))

            "tools/list" -> JSONObject().put("tools", JSONArray().apply {
                ToolCatalog.allTools.forEach { t ->
                    put(
                        JSONObject()
                            .put("name", t.id)
                            .put("description", t.description)
                            .put("requiresDeepMode", t.requiresDeepMode)
                            .put(
                                "inputSchema",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject().put("query", JSONObject().put("type", "string"))
                                    )
                            )
                    )
                }
            })

            "tools/call" -> {
                val toolName = params.optString("name", "")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                val query = args.optString("query", "")
                val ev = activeEvidenceProvider()
                val result = if (toolName == "core_targets_list") {
                    val activeLine = ev?.let {
                        "Active: ${it.targetTitle} (${it.targetKind.displayName}, ${it.modeUsed.displayName})"
                    } ?: "No active target loaded."
                    ToolExecutionResult("Saved workspaces: ${savedTargetCountProvider()}\n$activeLine")
                } else {
                    ToolExecutor.execute(
                        toolId = toolName,
                        evidence = ev,
                        mode = modeProvider(),
                        query = query,
                        unknowns = unknownsProvider(),
                        studySpec = studySpecProvider()
                    )
                }
                JSONObject()
                    .put("isError", result.isError)
                    .put(
                        "content",
                        JSONArray().put(JSONObject().put("type", "text").put("text", result.output))
                    )
            }

            else -> return JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", id)
                .put("error", JSONObject().put("code", -32601).put("message", "Method not found: $method"))
                .toString(2)
        }

        _status.update {
            val detail = if (method == "tools/call") "RPC tools/call(${params.optString("name")}) -> OK" else "RPC $method -> OK"
            it.copy(
                requestCount = it.requestCount + 1,
                recentLogs = (listOf(detail) + it.recentLogs).take(25)
            )
        }

        return JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id)
            .put("result", resultObj)
            .toString(2)
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            if (requestLine.startsWith("OPTIONS")) {
                val preflight = "HTTP/1.1 204 No Content\r\n" +
                    "Access-Control-Allow-Origin: *\r\n" +
                    "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
                    "Access-Control-Allow-Headers: Content-Type\r\n" +
                    "Connection: close\r\n\r\n"
                s.getOutputStream().write(preflight.toByteArray(Charsets.US_ASCII))
                s.getOutputStream().flush()
                return
            }

            val body = if (contentLength > 0) {
                val chars = CharArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val r = reader.read(chars, readTotal, contentLength - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }
                String(chars, 0, readTotal)
            } else {
                ""
            }

            val responseJson = if (requestLine.startsWith("GET")) {
                JSONObject()
                    .put("status", "ok")
                    .put("server", "craft-anything-mcp-android")
                    .put("toolsCount", ToolCatalog.allTools.size)
                    .toString(2)
            } else {
                executeJsonRpc(body)
            }

            val bytes = responseJson.toByteArray(Charsets.UTF_8)
            val httpResp = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/json\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            s.getOutputStream().write(httpResp.toByteArray(Charsets.US_ASCII))
            s.getOutputStream().write(bytes)
            s.getOutputStream().flush()
        }
    }
}
