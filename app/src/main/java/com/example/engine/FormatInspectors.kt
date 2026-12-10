package com.example.engine

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.model.PcapAnalysisResult
import com.example.model.PcapPacketSummary
import com.example.model.SqliteAnalysisResult
import com.example.model.SqliteTableInfo
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

object FormatInspectors {

    fun parseSqlite(context: Context, fileName: String, bytes: ByteArray): SqliteAnalysisResult? {
        if (bytes.size < 100) return null
        val header = String(bytes.copyOfRange(0, 15), Charsets.US_ASCII)
        if (header != "SQLite format 3") return null

        val pageSizeRaw = ByteBuffer.wrap(bytes, 16, 2).order(ByteOrder.BIG_ENDIAN).getShort().toInt() and 0xFFFF
        val pageSize = if (pageSizeRaw == 1) 65536 else pageSizeRaw

        val tempFile = File.createTempFile("craft_inspect_", ".db", context.cacheDir)
        return try {
            tempFile.writeBytes(bytes)
            SQLiteDatabase.openDatabase(
                tempFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { db ->
                val tableNames = mutableListOf<String>()
                db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                    null
                ).use { cursor ->
                    while (cursor.moveToNext() && tableNames.size < 40) {
                        tableNames.add(cursor.getString(0))
                    }
                }

                val tables = tableNames.map { tableName ->
                    val safeName = tableName.replace("\"", "\"\"")
                    val columns = mutableListOf<String>()
                    db.rawQuery("PRAGMA table_info(\"$safeName\")", null).use { c ->
                        val nameIdx = c.getColumnIndex("name")
                        val typeIdx = c.getColumnIndex("type")
                        while (c.moveToNext()) {
                            val colName = if (nameIdx >= 0) c.getString(nameIdx) else "?"
                            val colType = if (typeIdx >= 0) c.getString(typeIdx).ifBlank { "ANY" } else "ANY"
                            columns.add("$colName:$colType")
                        }
                    }

                    var rowCount = 0L
                    runCatching {
                        db.rawQuery("SELECT COUNT(*) FROM \"$safeName\"", null).use { c ->
                            if (c.moveToFirst()) rowCount = c.getLong(0)
                        }
                    }

                    val sampleRows = mutableListOf<String>()
                    runCatching {
                        db.rawQuery("SELECT * FROM \"$safeName\" LIMIT 5", null).use { c ->
                            while (c.moveToNext()) {
                                val rowVals = (0 until c.columnCount).map { idx ->
                                    val col = c.getColumnName(idx)
                                    val valStr = when (c.getType(idx)) {
                                        android.database.Cursor.FIELD_TYPE_NULL -> "NULL"
                                        android.database.Cursor.FIELD_TYPE_INTEGER -> c.getLong(idx).toString()
                                        android.database.Cursor.FIELD_TYPE_FLOAT -> c.getDouble(idx).toString()
                                        android.database.Cursor.FIELD_TYPE_BLOB -> "<BLOB ${c.getBlob(idx).size}B>"
                                        else -> c.getString(idx).orEmpty().take(48)
                                    }
                                    "$col=$valStr"
                                }
                                sampleRows.add(rowVals.joinToString(" | "))
                            }
                        }
                    }

                    SqliteTableInfo(
                        name = tableName,
                        rowCount = rowCount,
                        columns = columns,
                        sampleRows = sampleRows
                    )
                }

                SqliteAnalysisResult(
                    fileName = fileName,
                    pageSize = pageSize,
                    tableCount = tables.size,
                    tables = tables
                )
            }
        } catch (_: Exception) {
            null
        } finally {
            tempFile.delete()
        }
    }

    fun parsePcapOrHar(fileName: String, bytes: ByteArray): PcapAnalysisResult? {
        if (bytes.size < 24) return null

        // Check classic PCAP magic
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        val isLittle = (b0 == 0xD4 && b1 == 0xC3 && b2 == 0xB2 && b3 == 0xA1)
        val isBig = (b0 == 0xA1 && b1 == 0xB2 && b2 == 0xC3 && b3 == 0xD4)
        if (isLittle || isBig) {
            val order = if (isLittle) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val buf = ByteBuffer.wrap(bytes).order(order)
            var pos = 24
            var index = 1
            val packets = mutableListOf<PcapPacketSummary>()
            val protoCounts = LinkedHashMap<String, Int>()

            while (pos + 16 <= bytes.size && packets.size < 120) {
                val tsSec = buf.getInt(pos).toLong() and 0xFFFFFFFFL
                val tsUsec = buf.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                val inclLen = buf.getInt(pos + 8)
                val origLen = buf.getInt(pos + 12)
                pos += 16
                if (inclLen <= 0 || pos + inclLen > bytes.size) break

                val pktStart = pos
                val summary = decodeEthernetPacket(
                    index = index++,
                    ts = "$tsSec.${String.format("%06d", tsUsec)}",
                    bytes = bytes,
                    start = pktStart,
                    len = inclLen,
                    origLen = origLen
                )
                packets.add(summary)
                protoCounts[summary.protocol] = (protoCounts[summary.protocol] ?: 0) + 1
                pos += inclLen
            }

            return PcapAnalysisResult(
                formatName = "Libpcap (${if (isLittle) "Little-Endian" else "Big-Endian"})",
                totalPackets = packets.size,
                protocolsDetected = protoCounts,
                packets = packets
            )
        }

        // Check PCAPNG Section Header Block (0x0A 0x0D 0x0D 0x0A)
        if (b0 == 0x0A && b1 == 0x0D && b2 == 0x0D && b3 == 0x0A && bytes.size >= 28) {
            val isLittle = (bytes[8].toInt() and 0xFF) == 0x4D &&
                (bytes[9].toInt() and 0xFF) == 0x3C &&
                (bytes[10].toInt() and 0xFF) == 0x2B &&
                (bytes[11].toInt() and 0xFF) == 0x1A
            val order = if (isLittle) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val buf = ByteBuffer.wrap(bytes).order(order)
            var pos = 0
            var index = 1
            val packets = mutableListOf<PcapPacketSummary>()
            val protoCounts = LinkedHashMap<String, Int>()

            while (pos + 12 <= bytes.size && packets.size < 120) {
                val blockType = buf.getInt(pos)
                val blockLen = buf.getInt(pos + 4)
                if (blockLen < 12 || blockLen.toLong() + pos > bytes.size) break

                when (blockType) {
                    0x00000006 -> { // Enhanced Packet Block
                        if (pos + 32 <= bytes.size && blockLen >= 32) {
                            val tsHigh = buf.getInt(pos + 12).toLong() and 0xFFFFFFFFL
                            val tsLow = buf.getInt(pos + 16).toLong() and 0xFFFFFFFFL
                            val capLen = buf.getInt(pos + 20)
                            val origLen = buf.getInt(pos + 24)
                            val dataStart = pos + 28
                            if (capLen > 0 && dataStart + capLen <= pos + blockLen) {
                                val tsMicros = (tsHigh shl 32) or tsLow
                                val sec = tsMicros / 1_000_000L
                                val rem = tsMicros % 1_000_000L
                                val summary = decodeEthernetPacket(
                                    index = index++,
                                    ts = "$sec.${String.format("%06d", rem)}",
                                    bytes = bytes,
                                    start = dataStart,
                                    len = capLen,
                                    origLen = origLen
                                )
                                packets.add(summary)
                                protoCounts[summary.protocol] = (protoCounts[summary.protocol] ?: 0) + 1
                            }
                        }
                    }
                    0x00000003 -> { // Simple Packet Block
                        if (pos + 16 <= bytes.size && blockLen >= 16) {
                            val origLen = buf.getInt(pos + 8)
                            val dataStart = pos + 12
                            val capLen = (blockLen - 16).coerceAtMost(origLen.coerceAtLeast(0))
                            if (capLen > 0 && dataStart + capLen <= pos + blockLen) {
                                val summary = decodeEthernetPacket(
                                    index = index++,
                                    ts = "0.000000",
                                    bytes = bytes,
                                    start = dataStart,
                                    len = capLen,
                                    origLen = origLen
                                )
                                packets.add(summary)
                                protoCounts[summary.protocol] = (protoCounts[summary.protocol] ?: 0) + 1
                            }
                        }
                    }
                }
                pos += blockLen
            }

            return PcapAnalysisResult(
                formatName = "PCAPNG (${if (isLittle) "Little-Endian" else "Big-Endian"})",
                totalPackets = packets.size,
                protocolsDetected = protoCounts,
                packets = packets
            )
        }

        // Check HAR JSON archive
        if (fileName.endsWith(".har", ignoreCase = true) ||
            (bytes.size < 2_000_000 && String(bytes.copyOfRange(0, minOf(bytes.size, 512)), Charsets.UTF_8).contains("\"entries\""))
        ) {
            return runCatching {
                val json = JSONObject(String(bytes, Charsets.UTF_8))
                val entries = json.getJSONObject("log").getJSONArray("entries")
                val packets = mutableListOf<PcapPacketSummary>()
                val protoCounts = LinkedHashMap<String, Int>()
                val count = minOf(entries.length(), 100)
                for (i in 0 until count) {
                    val e = entries.getJSONObject(i)
                    val req = e.optJSONObject("request") ?: JSONObject()
                    val res = e.optJSONObject("response") ?: JSONObject()
                    val method = req.optString("method", "GET")
                    val url = req.optString("url", "")
                    val status = res.optInt("status", 0)
                    val proto = if (url.startsWith("https")) "HTTPS" else "HTTP"
                    protoCounts[proto] = (protoCounts[proto] ?: 0) + 1
                    packets.add(
                        PcapPacketSummary(
                            index = i + 1,
                            timestampSec = e.optString("startedDateTime").take(19),
                            protocol = proto,
                            source = method,
                            destination = url.substringAfter("://").substringBefore("/"),
                            lengthBytes = res.optInt("bodySize", 0).coerceAtLeast(0),
                            info = "$method $url -> HTTP $status"
                        )
                    )
                }
                PcapAnalysisResult(
                    formatName = "HAR HTTP Archive",
                    totalPackets = entries.length(),
                    protocolsDetected = protoCounts,
                    packets = packets
                )
            }.getOrNull()
        }

        return null
    }

    private fun decodeEthernetPacket(
        index: Int,
        ts: String,
        bytes: ByteArray,
        start: Int,
        len: Int,
        origLen: Int
    ): PcapPacketSummary {
        if (len >= 34) {
            val etherType = ((bytes[start + 12].toInt() and 0xFF) shl 8) or (bytes[start + 13].toInt() and 0xFF)
            if (etherType == 0x0800) {
                val ipStart = start + 14
                val ihl = (bytes[ipStart].toInt() and 0x0F) * 4
                val protoNum = bytes[ipStart + 9].toInt() and 0xFF
                val srcIp = "${bytes[ipStart + 12].toInt() and 0xFF}.${bytes[ipStart + 13].toInt() and 0xFF}.${bytes[ipStart + 14].toInt() and 0xFF}.${bytes[ipStart + 15].toInt() and 0xFF}"
                val dstIp = "${bytes[ipStart + 16].toInt() and 0xFF}.${bytes[ipStart + 17].toInt() and 0xFF}.${bytes[ipStart + 18].toInt() and 0xFF}.${bytes[ipStart + 19].toInt() and 0xFF}"
                val l4Start = ipStart + ihl
                val ports = if (l4Start + 4 <= start + len && (protoNum == 6 || protoNum == 17)) {
                    val sp = ((bytes[l4Start].toInt() and 0xFF) shl 8) or (bytes[l4Start + 1].toInt() and 0xFF)
                    val dp = ((bytes[l4Start + 2].toInt() and 0xFF) shl 8) or (bytes[l4Start + 3].toInt() and 0xFF)
                    ":$sp -> :$dp"
                } else {
                    ""
                }
                val protoName = when (protoNum) {
                    1 -> "ICMP"
                    6 -> "TCP"
                    17 -> "UDP"
                    else -> "IP($protoNum)"
                }
                return PcapPacketSummary(
                    index = index,
                    timestampSec = ts,
                    protocol = protoName,
                    source = srcIp,
                    destination = dstIp,
                    lengthBytes = origLen,
                    info = "$protoName $srcIp$ports ($origLen bytes)"
                )
            }
        }
        return PcapPacketSummary(
            index = index,
            timestampSec = ts,
            protocol = "RAW",
            source = "frame",
            destination = "wire",
            lengthBytes = origLen,
            info = "Frame #$index ($origLen bytes)"
        )
    }
}
