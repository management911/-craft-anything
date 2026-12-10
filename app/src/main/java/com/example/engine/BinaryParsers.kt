package com.example.engine

import com.example.model.BinaryHeaderInfo
import com.example.model.DexAnalysisResult
import com.example.model.DexMethodInfo
import com.example.model.ElfAnalysisResult
import com.example.model.ElfSectionInfo
import com.example.model.WasmAnalysisResult
import com.example.model.WasmSectionInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln

object BinaryParsers {

    fun detectMagicFormat(bytes: ByteArray, fileNameHint: String = ""): String {
        if (bytes.isEmpty()) return "Empty (0 bytes)"
        if (bytes.size >= 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF

            if (b0 == 0x50 && b1 == 0x4B && (b2 == 0x03 || b2 == 0x05 || b2 == 0x07)) {
                return when {
                    fileNameHint.endsWith(".apk", ignoreCase = true) -> "Android Package (APK / ZIP Archive)"
                    fileNameHint.endsWith(".jar", ignoreCase = true) -> "Java Archive (JAR / ZIP)"
                    fileNameHint.endsWith(".ipa", ignoreCase = true) -> "Apple iOS Package (IPA / ZIP)"
                    else -> "ZIP / Archive Container (PK)"
                }
            }
            if (b0 == 0x7F && b1 == 0x45 && b2 == 0x4C && b3 == 0x46) {
                return "ELF Native Binary / Shared Library (.so)"
            }
            if (b0 == 0x4D && b1 == 0x5A) {
                return "Windows PE / .NET Executable (MZ)"
            }
            if ((b0 == 0xFE && b1 == 0xED && b2 == 0xFA && (b3 == 0xCE || b3 == 0xCF)) ||
                (b0 == 0xCF && b1 == 0xFA && b2 == 0xED && b3 == 0xFE) ||
                (b0 == 0xCE && b1 == 0xFA && b2 == 0xED && b3 == 0xFE)
            ) {
                return "Apple Mach-O Binary"
            }
            if (b0 == 0x64 && b1 == 0x65 && b2 == 0x78 && b3 == 0x0A) {
                return "Android Dalvik Executable (DEX)"
            }
            if (b0 == 0x00 && b1 == 0x61 && b2 == 0x73 && b3 == 0x6D) {
                return "WebAssembly Module (.wasm)"
            }
            if ((b0 == 0xD4 && b1 == 0xC3 && b2 == 0xB2 && b3 == 0xA1) ||
                (b0 == 0xA1 && b1 == 0xB2 && b2 == 0xC3 && b3 == 0xD4) ||
                (b0 == 0x0A && b1 == 0x0D && b2 == 0x0D && b3 == 0x0A)
            ) {
                return "PCAP / PCAPNG Packet Capture"
            }
            if (b0 == 0x25 && b1 == 0x50 && b2 == 0x44 && b3 == 0x46) {
                return "PDF Document (%PDF)"
            }
            if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) {
                return "PNG Raster Image"
            }
            if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) {
                return "JPEG Image"
            }
            if (b0 == 0x03 && b1 == 0x00 && b2 == 0x08 && b3 == 0x00) {
                return "Android Binary XML (AXML)"
            }
            if (bytes.size >= 16 && String(bytes.copyOfRange(0, 15), Charsets.US_ASCII) == "SQLite format 3") {
                return "SQLite 3 Database"
            }
        }
        val sampleLen = minOf(bytes.size, 2048)
        var printable = 0
        for (i in 0 until sampleLen) {
            val c = bytes[i].toInt() and 0xFF
            if (c in 0x20..0x7E || c == 0x09 || c == 0x0A || c == 0x0D || c >= 0xC2) {
                printable++
            }
        }
        val ratio = printable.toDouble() / sampleLen
        return if (ratio > 0.85) {
            val preview = String(bytes.copyOfRange(0, minOf(bytes.size, 1024)), Charsets.UTF_8).trimStart()
            when {
                preview.startsWith("{") && preview.contains("\"log\"") && preview.contains("\"entries\"") ->
                    "HAR HTTP Archive (JSON)"
                preview.startsWith("{") || preview.startsWith("[") -> "JSON / Structured Text"
                preview.startsWith("<!DOCTYPE", ignoreCase = true) || preview.startsWith("<html", ignoreCase = true) ->
                    "HTML Document"
                preview.startsWith("<?xml", ignoreCase = true) || preview.startsWith("<") -> "XML / Markup Text"
                else -> "UTF-8 Source / Plain Text"
            }
        } else {
            "Opaque Binary / Firmware Data"
        }
    }

    fun calculateShannonEntropy(bytes: ByteArray): Double {
        if (bytes.isEmpty()) return 0.0
        val counts = IntArray(256)
        val limit = minOf(bytes.size, 256 * 1024)
        for (i in 0 until limit) {
            counts[bytes[i].toInt() and 0xFF]++
        }
        var entropy = 0.0
        val total = limit.toDouble()
        for (c in counts) {
            if (c > 0) {
                val p = c / total
                entropy -= p * (ln(p) / ln(2.0))
            }
        }
        return entropy
    }

    fun buildHexPreview(bytes: ByteArray, maxRows: Int = 32, startOffset: Int = 0): List<String> {
        if (bytes.isEmpty() || startOffset >= bytes.size) return emptyList()
        val rows = mutableListOf<String>()
        val limit = minOf(bytes.size, startOffset + maxRows * 16)
        var offset = startOffset
        while (offset < limit) {
            val end = minOf(offset + 16, limit)
            val hexPart = StringBuilder()
            val asciiPart = StringBuilder()
            for (i in 0 until 16) {
                if (offset + i < end) {
                    val b = bytes[offset + i].toInt() and 0xFF
                    hexPart.append(String.format("%02X ", b))
                    asciiPart.append(if (b in 0x20..0x7E) b.toChar() else '.')
                } else {
                    hexPart.append("   ")
                    asciiPart.append(' ')
                }
            }
            rows.add(String.format("%06X  %s |%s|", offset, hexPart.toString(), asciiPart.toString()))
            offset += 16
        }
        return rows
    }

    fun extractPrintableStrings(
        bytes: ByteArray,
        minLength: Int = 6,
        maxResults: Int = 200
    ): List<String> {
        if (bytes.isEmpty()) return emptyList()
        val results = LinkedHashSet<String>()
        val scanLimit = minOf(bytes.size, 512 * 1024)
        val current = StringBuilder()
        for (i in 0 until scanLimit) {
            val b = bytes[i].toInt() and 0xFF
            if (b in 0x20..0x7E) {
                current.append(b.toChar())
            } else {
                if (current.length >= minLength) {
                    val s = current.toString().trim()
                    if (s.length >= minLength && s.any { it.isLetterOrDigit() }) {
                        results.add(s)
                        if (results.size >= maxResults) break
                    }
                }
                current.clear()
            }
        }
        if (current.length >= minLength && results.size < maxResults) {
            val s = current.toString().trim()
            if (s.length >= minLength && s.any { it.isLetterOrDigit() }) {
                results.add(s)
            }
        }
        return results.toList()
    }

    fun parseDex(entryName: String, bytes: ByteArray): DexAnalysisResult? {
        return DexDisassembler.parseAndDisassemble(entryName, bytes)
    }

    fun parseElf(entryName: String, bytes: ByteArray): ElfAnalysisResult? {
        if (bytes.size < 24) return null
        if (bytes[0] != 0x7F.toByte() || bytes[1] != 0x45.toByte() ||
            bytes[2] != 0x4C.toByte() || bytes[3] != 0x46.toByte()
        ) {
            return null
        }
        val elfClass = bytes[4].toInt() and 0xFF
        val is64 = elfClass == 2
        val bitness = when (elfClass) {
            1 -> "32-bit (ELF32)"
            2 -> "64-bit (ELF64)"
            else -> "Unknown"
        }
        val isLittleEndian = (bytes[5].toInt() and 0xFF) == 1
        val endianness = if (isLittleEndian) "Little-Endian" else "Big-Endian"
        val buf = ByteBuffer.wrap(bytes).order(
            if (isLittleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        )
        val typeCode = buf.getShort(16).toInt() and 0xFFFF
        val elfType = when (typeCode) {
            1 -> "Relocatable (ET_REL)"
            2 -> "Executable (ET_EXEC)"
            3 -> "Shared Object (ET_DYN)"
            4 -> "Core File (ET_CORE)"
            else -> "Type 0x${typeCode.toString(16)}"
        }
        val machineCode = buf.getShort(18).toInt() and 0xFFFF
        val arch = when (machineCode) {
            0x03 -> "x86"
            0x28 -> "ARM (32-bit)"
            0x3E -> "x86_64"
            0xB7 -> "AArch64 (ARM64)"
            0xF3 -> "RISC-V"
            else -> "Machine 0x${machineCode.toString(16)}"
        }

        val sections = mutableListOf<ElfSectionInfo>()
        var textOffset = -1L
        var textSize = 0L
        var dynStrOffset = -1L
        var dynStrSize = 0L

        if (is64 && bytes.size >= 64) {
            val eShOff = buf.getLong(40)
            val eShEntSize = buf.getShort(58).toInt() and 0xFFFF
            val eShNum = buf.getShort(60).toInt() and 0xFFFF
            val eShStrNdx = buf.getShort(62).toInt() and 0xFFFF

            if (eShOff > 0 && eShEntSize >= 64 && eShNum in 1..256 &&
                eShOff + eShNum.toLong() * eShEntSize <= bytes.size
            ) {
                var shStrOff = -1L
                var shStrSize = 0L
                if (eShStrNdx < eShNum) {
                    val strHdr = (eShOff + eShStrNdx.toLong() * eShEntSize).toInt()
                    shStrOff = buf.getLong(strHdr + 24)
                    shStrSize = buf.getLong(strHdr + 32)
                }

                for (i in 0 until eShNum) {
                    val hdr = (eShOff + i.toLong() * eShEntSize).toInt()
                    val nameIdx = buf.getInt(hdr)
                    val shType = buf.getInt(hdr + 4)
                    val shOffset = buf.getLong(hdr + 24)
                    val shSize = buf.getLong(hdr + 32)
                    val secName = if (shStrOff in 0 until bytes.size.toLong() && shStrSize > 0) {
                        readCString(bytes, (shStrOff + nameIdx).toInt())
                    } else {
                        "sec_$i"
                    }
                    val typeName = when (shType) {
                        1 -> "PROGBITS"
                        2 -> "SYMTAB"
                        3 -> "STRTAB"
                        4 -> "RELA"
                        6 -> "DYNAMIC"
                        8 -> "NOBITS"
                        11 -> "DYNSYM"
                        else -> "0x${shType.toString(16)}"
                    }
                    sections.add(
                        ElfSectionInfo(
                            name = secName.ifBlank { "<null>" },
                            type = typeName,
                            offsetHex = "0x${shOffset.toString(16)}",
                            sizeBytes = shSize
                        )
                    )
                    if (secName == ".text") {
                        textOffset = shOffset
                        textSize = shSize
                    } else if (secName == ".dynstr") {
                        dynStrOffset = shOffset
                        dynStrSize = shSize
                    }
                }
            }
        }

        val dynSymbols = mutableListOf<String>()
        if (dynStrOffset > 0 && dynStrOffset < bytes.size && dynStrSize > 0) {
            val end = minOf(bytes.size.toLong(), dynStrOffset + dynStrSize).toInt()
            var pos = dynStrOffset.toInt() + 1
            while (pos < end && dynSymbols.size < 80) {
                val sym = readCString(bytes, pos)
                if (sym.length >= 3) {
                    dynSymbols.add(sym)
                }
                pos += sym.length + 1
            }
        }

        val disasmPreview = if (textOffset > 0 && textOffset + 64 <= bytes.size && textSize > 0) {
            decodeArm64OrHexInstructions(bytes, textOffset.toInt(), minOf(64, textSize.toInt()), machineCode == 0xB7)
        } else {
            emptyList()
        }

        return ElfAnalysisResult(
            entryName = entryName,
            bitness = bitness,
            endianness = endianness,
            elfType = elfType,
            architecture = arch,
            sections = sections,
            dynamicSymbols = dynSymbols,
            disassemblyPreview = disasmPreview
        )
    }

    private fun decodeArm64OrHexInstructions(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        isArm64: Boolean
    ): List<String> {
        val out = mutableListOf<String>()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = offset
        val limit = minOf(bytes.size - 4, offset + length)
        while (pos <= limit && out.size < 16) {
            val insn = buf.getInt(pos)
            val addr = String.format("0x%06X", pos)
            val hexWord = String.format("%08X", insn)
            val mnem = if (isArm64) decodeArm64Hint(insn) else "raw_insn"
            out.add("$addr:  $hexWord   $mnem")
            pos += 4
        }
        return out
    }

    private fun decodeArm64Hint(insn: Int): String {
        val opTop = (insn ushr 24) and 0xFF
        return when {
            insn == 0xD65F03C0.toInt() -> "RET"
            insn == 0xD503201F.toInt() -> "NOP"
            (insn and 0xFC000000.toInt()) == 0x94000000.toInt() -> "BL <offset>"
            (insn and 0xFC000000.toInt()) == 0x14000000.toInt() -> "B <offset>"
            (insn and 0x7F800000) == 0x52800000 -> "MOVZ Wd, #imm"
            (insn and 0x7F800000) == 0x11000000 -> "ADD imm"
            (insn and 0x7F800000) == 0x51000000 -> "SUB imm"
            (opTop and 0xFC) == 0xA8 -> "STP / LDP (pair)"
            (opTop and 0xFC) == 0xF8 -> "LDR / STR"
            else -> "INSN (op=0x${opTop.toString(16)})"
        }
    }

    fun parseWasm(fileName: String, bytes: ByteArray): WasmAnalysisResult? {
        if (bytes.size < 8) return null
        if (bytes[0] != 0x00.toByte() || bytes[1] != 0x61.toByte() ||
            bytes[2] != 0x73.toByte() || bytes[3] != 0x6D.toByte()
        ) {
            return null
        }
        val version = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()
        val sections = mutableListOf<WasmSectionInfo>()
        val exports = mutableListOf<String>()
        var pos = 8
        while (pos < bytes.size && sections.size < 64) {
            val secId = bytes[pos++].toInt() and 0xFF
            val (secSize, nextPos) = readLeb128(bytes, pos)
            pos = nextPos
            if (secSize < 0 || pos + secSize > bytes.size) break
            val secName = when (secId) {
                0 -> "Custom"
                1 -> "Type"
                2 -> "Import"
                3 -> "Function"
                4 -> "Table"
                5 -> "Memory"
                6 -> "Global"
                7 -> "Export"
                8 -> "Start"
                9 -> "Element"
                10 -> "Code"
                11 -> "Data"
                12 -> "DataCount"
                else -> "Section($secId)"
            }
            sections.add(WasmSectionInfo(secId, secName, secSize))
            if (secId == 7 && secSize > 1) {
                extractPrintableStrings(bytes.copyOfRange(pos, pos + secSize), minLength = 2, maxResults = 30)
                    .forEach { exports.add(it) }
            }
            pos += secSize
        }
        return WasmAnalysisResult(
            fileName = fileName,
            version = version,
            sections = sections,
            exportedNames = exports.distinct()
        )
    }

    private fun readLeb128(bytes: ByteArray, start: Int): Pair<Int, Int> {
        var result = 0
        var shift = 0
        var pos = start
        while (pos < bytes.size && shift < 35) {
            val b = bytes[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to pos
    }

    private fun readCString(bytes: ByteArray, offset: Int): String {
        if (offset < 0 || offset >= bytes.size) return ""
        var end = offset
        while (end < bytes.size && bytes[end] != 0.toByte() && (end - offset) < 160) {
            end++
        }
        return String(bytes, offset, end - offset, Charsets.UTF_8)
    }

    fun extractAxmlStrings(bytes: ByteArray, maxStrings: Int = 180): List<String> {
        if (bytes.size < 36) return emptyList()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileMagic = buf.getShort(0).toInt() and 0xFFFF
        if (fileMagic != 0x0003) return emptyList()
        val spType = buf.getShort(8).toInt() and 0xFFFF
        if (spType != 0x0001) return emptyList()
        val spHeaderSize = buf.getShort(10).toInt() and 0xFFFF
        val spChunkSize = buf.getInt(12)
        val stringCount = buf.getInt(16)
        val flags = buf.getInt(24)
        val stringsStart = buf.getInt(28)
        val isUtf8 = (flags and (1 shl 8)) != 0
        val poolBase = 8 + stringsStart
        val offsetsTableStart = 8 + spHeaderSize

        val results = mutableListOf<String>()
        val safeCount = minOf(stringCount, 600)
        for (i in 0 until safeCount) {
            val idxPos = offsetsTableStart + i * 4
            if (idxPos + 4 > bytes.size) break
            val strRelOff = buf.getInt(idxPos)
            val absOff = poolBase + strRelOff
            if (absOff < 0 || absOff >= bytes.size || absOff >= 8 + spChunkSize) continue

            val parsed = if (isUtf8) {
                var p = absOff
                for (skip in 0 until 2) {
                    if (p < bytes.size && (bytes[p].toInt() and 0x80) != 0) p += 2 else p += 1
                }
                val start = p
                while (p < bytes.size && bytes[p] != 0.toByte() && (p - start) < 220) p++
                String(bytes, start, p - start, Charsets.UTF_8)
            } else {
                if (absOff + 2 > bytes.size) continue
                var charLen = buf.getShort(absOff).toInt() and 0xFFFF
                var dataStart = absOff + 2
                if ((charLen and 0x8000) != 0 && absOff + 4 <= bytes.size) {
                    charLen = ((charLen and 0x7FFF) shl 16) or (buf.getShort(absOff + 2).toInt() and 0xFFFF)
                    dataStart = absOff + 4
                }
                val byteLen = minOf(charLen * 2, bytes.size - dataStart, 400)
                if (byteLen <= 0) "" else String(bytes, dataStart, byteLen, Charsets.UTF_16LE)
            }

            if (parsed.isNotBlank() && parsed.length >= 2) {
                results.add(parsed)
                if (results.size >= maxStrings) break
            }
        }
        return results.distinct()
    }

    fun parsePeOrMachO(bytes: ByteArray): BinaryHeaderInfo? {
        if (bytes.size < 32) return null

        // 1. Windows PE / .NET (MZ + PE\0\0)
        if (bytes[0] == 0x4D.toByte() && bytes[1] == 0x5A.toByte() && bytes.size >= 0x40) {
            val leBuf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val lfanew = leBuf.getInt(0x3C)
            if (lfanew in 0x40..(bytes.size - 24) &&
                bytes[lfanew] == 0x50.toByte() &&
                bytes[lfanew + 1] == 0x45.toByte() &&
                bytes[lfanew + 2] == 0x00.toByte() &&
                bytes[lfanew + 3] == 0x00.toByte()
            ) {
                val machine = leBuf.getShort(lfanew + 4).toInt() and 0xFFFF
                val arch = when (machine) {
                    0x014C -> "x86 (i386)"
                    0x8664 -> "x86_64 (AMD64)"
                    0xAA64 -> "ARM64 (AArch64)"
                    0x01C4 -> "ARM Thumb-2"
                    else -> "Machine 0x${machine.toString(16)}"
                }
                val numSections = (leBuf.getShort(lfanew + 6).toInt() and 0xFFFF).coerceAtMost(64)
                val optSize = leBuf.getShort(lfanew + 20).toInt() and 0xFFFF
                val optStart = lfanew + 24

                var bitness = "PE"
                var subsystem = "Windows PE"
                var isDotNet = false
                val notes = mutableListOf<String>()

                if (optSize >= 2 && optStart + 2 <= bytes.size) {
                    val optMagic = leBuf.getShort(optStart).toInt() and 0xFFFF
                    val isPe32Plus = optMagic == 0x020B
                    bitness = when (optMagic) {
                        0x010B -> "32-bit (PE32)"
                        0x020B -> "64-bit (PE32+)"
                        else -> "Optional Magic 0x${optMagic.toString(16)}"
                    }
                    if (optStart + 70 <= bytes.size) {
                        val subCode = leBuf.getShort(optStart + 68).toInt() and 0xFFFF
                        subsystem = when (subCode) {
                            1 -> "Native Driver"
                            2 -> "Windows GUI"
                            3 -> "Windows Console / CLI"
                            else -> "Subsystem $subCode"
                        }
                    }
                    val clrDirOffset = if (isPe32Plus) optStart + 224 else optStart + 208
                    if (optSize >= (if (isPe32Plus) 232 else 216) && clrDirOffset + 8 <= bytes.size) {
                        val clrRva = leBuf.getInt(clrDirOffset)
                        val clrSize = leBuf.getInt(clrDirOffset + 4)
                        if (clrRva != 0 && clrSize > 0) {
                            isDotNet = true
                            notes.add(".NET CLR Metadata Header RVA=0x${clrRva.toString(16)} (${clrSize}B)")
                        }
                    }
                }

                val sections = mutableListOf<String>()
                val secTableStart = optStart + optSize
                for (i in 0 until numSections) {
                    val off = secTableStart + i * 40
                    if (off + 40 > bytes.size) break
                    val rawName = String(bytes, off, 8, Charsets.US_ASCII).trimEnd('\u0000')
                    val rawSize = leBuf.getInt(off + 16).toLong() and 0xFFFFFFFFL
                    val name = rawName.ifBlank { "sec_$i" }
                    sections.add("$name (${rawSize}B)")
                }

                return BinaryHeaderInfo(
                    formatFamily = if (isDotNet) "PE / .NET CLR" else "Windows PE",
                    architecture = arch,
                    bitness = bitness,
                    subsystemOrFileType = subsystem,
                    isDotNetClr = isDotNet,
                    sectionCount = sections.size,
                    sections = sections,
                    importedOrCommandNotes = notes
                )
            }
        }

        // 2. Apple Mach-O (32-bit / 64-bit LE & BE)
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isMachOBe32 = b0 == 0xFE && b1 == 0xED && b2 == 0xFA && b3 == 0xCE
        val isMachOLe32 = b0 == 0xCE && b1 == 0xFA && b2 == 0xED && b3 == 0xFE
        val isMachOBe64 = b0 == 0xFE && b1 == 0xED && b2 == 0xFA && b3 == 0xCF
        val isMachOLe64 = b0 == 0xCF && b1 == 0xFA && b2 == 0xED && b3 == 0xFE

        if (isMachOBe32 || isMachOLe32 || isMachOBe64 || isMachOLe64) {
            val is64 = isMachOBe64 || isMachOLe64
            val isLittle = isMachOLe32 || isMachOLe64
            val buf = ByteBuffer.wrap(bytes).order(if (isLittle) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
            val cpuType = buf.getInt(4)
            val fileType = buf.getInt(12)
            val ncmds = buf.getInt(16).coerceIn(0, 64)

            val arch = when (cpuType) {
                0x01000007 -> "x86_64"
                0x0100000C -> "ARM64 (Apple Silicon / iOS)"
                7 -> "x86"
                12 -> "ARM (32-bit)"
                else -> "CPU 0x${cpuType.toString(16)}"
            }
            val fTypeLabel = when (fileType) {
                1 -> "MH_OBJECT"
                2 -> "MH_EXECUTE"
                6 -> "MH_DYLIB"
                8 -> "MH_BUNDLE"
                else -> "FileType $fileType"
            }

            val segments = mutableListOf<String>()
            val notes = mutableListOf<String>()
            var pos = if (is64) 32 else 28
            for (i in 0 until ncmds) {
                if (pos + 8 > bytes.size) break
                val cmd = buf.getInt(pos)
                val cmdSize = buf.getInt(pos + 4)
                if (cmdSize < 8 || pos + cmdSize > bytes.size) break
                when (cmd) {
                    0x1, 0x19 -> { // LC_SEGMENT / LC_SEGMENT_64
                        if (pos + 24 <= bytes.size) {
                            val segName = String(bytes, pos + 8, 16, Charsets.US_ASCII).trimEnd('\u0000')
                            if (segName.isNotBlank()) segments.add(segName)
                        }
                    }
                    0xC, 0x80000018.toInt() -> { // LC_LOAD_DYLIB / LC_RPATH
                        if (pos + 16 <= bytes.size) {
                            val strOff = buf.getInt(pos + 8)
                            if (strOff in 8 until cmdSize) {
                                val dylib = readCString(bytes, pos + strOff)
                                if (dylib.isNotBlank()) notes.add("LC_DYLIB: $dylib")
                            }
                        }
                    }
                }
                pos += cmdSize
            }

            return BinaryHeaderInfo(
                formatFamily = "Apple Mach-O",
                architecture = arch,
                bitness = if (is64) "64-bit" else "32-bit",
                subsystemOrFileType = "$fTypeLabel ($ncmds load cmds)",
                isDotNetClr = false,
                sectionCount = segments.size,
                sections = segments,
                importedOrCommandNotes = notes
            )
        }

        return null
    }
}
