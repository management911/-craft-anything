package com.example.engine

import com.example.model.DexAnalysisResult
import com.example.model.DexMethodInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder

object DexDisassembler {

    fun parseAndDisassemble(entryName: String, bytes: ByteArray): DexAnalysisResult? {
        if (bytes.size < 112) return null
        if (bytes[0] != 0x64.toByte() || bytes[1] != 0x65.toByte() ||
            bytes[2] != 0x78.toByte() || bytes[3] != 0x0A.toByte()
        ) {
            return null
        }

        val version = String(bytes.copyOfRange(4, 7), Charsets.US_ASCII)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileSize = buf.getInt(32)
        val stringIdsSize = buf.getInt(56)
        val stringIdsOff = buf.getInt(60)
        val typeIdsSize = buf.getInt(64)
        val typeIdsOff = buf.getInt(68)
        val protoIdsSize = buf.getInt(72)
        val protoIdsOff = buf.getInt(76)
        val fieldIdsSize = buf.getInt(80)
        val methodIdsSize = buf.getInt(88)
        val methodIdsOff = buf.getInt(92)
        val classDefsSize = buf.getInt(96)
        val classDefsOff = buf.getInt(100)

        fun getString(idx: Int): String? {
            if (idx !in 0 until stringIdsSize) return null
            val ptr = stringIdsOff + idx * 4
            if (ptr < 0 || ptr + 4 > bytes.size) return null
            val strDataOff = buf.getInt(ptr)
            return readMutf8(bytes, strDataOff)
        }

        fun getTypeName(typeIdx: Int): String? {
            if (typeIdx !in 0 until typeIdsSize) return null
            val ptr = typeIdsOff + typeIdx * 4
            if (ptr < 0 || ptr + 4 > bytes.size) return null
            val strIdx = buf.getInt(ptr)
            return getString(strIdx)
        }

        val sampleStrings = mutableListOf<String>()
        val maxReadStrings = minOf(stringIdsSize, 4000)
        for (i in 0 until maxReadStrings) {
            val s = getString(i) ?: continue
            if (sampleStrings.size < 90 && s.length in 5..140 &&
                (s.startsWith("http") || s.contains("/") || s.contains("."))
            ) {
                sampleStrings.add(s)
            }
        }

        val sampleClasses = mutableListOf<String>()
        val maxTypes = minOf(typeIdsSize, 1800)
        for (i in 0 until maxTypes) {
            val desc = getTypeName(i) ?: continue
            if (desc.startsWith("L") && desc.endsWith(";") &&
                !desc.startsWith("Ljava/") && !desc.startsWith("Landroidx/") &&
                !desc.startsWith("Landroid/") && !desc.startsWith("Lkotlin/")
            ) {
                sampleClasses.add(desc.substring(1, desc.length - 1).replace('/', '.'))
                if (sampleClasses.size >= 50) break
            }
        }
        if (sampleClasses.isEmpty()) {
            for (i in 0 until minOf(typeIdsSize, 200)) {
                val desc = getTypeName(i) ?: continue
                if (desc.startsWith("L") && desc.endsWith(";")) {
                    sampleClasses.add(desc.substring(1, desc.length - 1).replace('/', '.'))
                    if (sampleClasses.size >= 30) break
                }
            }
        }

        // Extract method table + disassemble bytecode from class_data_item if present
        val sampleMethods = mutableListOf<DexMethodInfo>()
        val maxClassDefs = minOf(classDefsSize, 60)
        if (classDefsOff > 0 && classDefsOff + maxClassDefs * 32 <= bytes.size) {
            for (c in 0 until maxClassDefs) {
                if (sampleMethods.size >= 30) break
                val defOff = classDefsOff + c * 32
                val classTypeIdx = buf.getInt(defOff)
                val classDesc = getTypeName(classTypeIdx) ?: continue
                if (classDesc.startsWith("Landroid/") || classDesc.startsWith("Landroidx/") ||
                    classDesc.startsWith("Lkotlin/") || classDesc.startsWith("Ljava/")
                ) {
                    continue
                }
                val prettyClass = classDesc.removePrefix("L").removeSuffix(";").replace('/', '.')
                val classDataOff = buf.getInt(defOff + 24)
                if (classDataOff <= 0 || classDataOff >= bytes.size) continue

                parseClassDataMethods(
                    bytes = bytes,
                    buf = buf,
                    classDataOff = classDataOff,
                    prettyClass = prettyClass,
                    methodIdsSize = methodIdsSize,
                    methodIdsOff = methodIdsOff,
                    protoIdsSize = protoIdsSize,
                    protoIdsOff = protoIdsOff,
                    getString = ::getString,
                    getTypeName = ::getTypeName,
                    out = sampleMethods
                )
            }
        }

        // Fallback to method_ids table if class_data wasn't in the sampled slice
        if (sampleMethods.isEmpty() && methodIdsOff > 0) {
            val maxM = minOf(methodIdsSize, 80)
            for (m in 0 until maxM) {
                val mPtr = methodIdsOff + m * 8
                if (mPtr + 8 > bytes.size) break
                val classIdx = buf.getShort(mPtr).toInt() and 0xFFFF
                val protoIdx = buf.getShort(mPtr + 2).toInt() and 0xFFFF
                val nameIdx = buf.getInt(mPtr + 4)
                val cls = getTypeName(classIdx)?.removePrefix("L")?.removeSuffix(";")?.replace('/', '.') ?: continue
                if (cls.startsWith("java.") || cls.startsWith("android.") || cls.startsWith("androidx.")) continue
                val mName = getString(nameIdx) ?: continue
                val retType = getProtoReturnType(buf, protoIdsSize, protoIdsOff, protoIdx, ::getTypeName) ?: "V"
                sampleMethods.add(
                    DexMethodInfo(
                        className = cls,
                        methodName = mName,
                        signature = "() -> $retType",
                        codeSizeBytes = 0,
                        disassembly = listOf("// Bytecode located beyond sampled DEX slice")
                    )
                )
                if (sampleMethods.size >= 25) break
            }
        }

        return DexAnalysisResult(
            entryName = entryName,
            dexVersion = "DEX $version",
            fileSizeBytes = fileSize,
            stringCount = stringIdsSize,
            typeCount = typeIdsSize,
            protoCount = protoIdsSize,
            fieldCount = fieldIdsSize,
            methodCount = methodIdsSize,
            classDefCount = classDefsSize,
            sampleClasses = sampleClasses.distinct(),
            sampleStrings = sampleStrings.distinct(),
            sampleMethods = sampleMethods
        )
    }

    private fun parseClassDataMethods(
        bytes: ByteArray,
        buf: ByteBuffer,
        classDataOff: Int,
        prettyClass: String,
        methodIdsSize: Int,
        methodIdsOff: Int,
        protoIdsSize: Int,
        protoIdsOff: Int,
        getString: (Int) -> String?,
        getTypeName: (Int) -> String?,
        out: MutableList<DexMethodInfo>
    ) {
        var pos = classDataOff
        val (staticFields, p1) = readUleb128(bytes, pos); pos = p1
        val (instanceFields, p2) = readUleb128(bytes, pos); pos = p2
        val (directMethods, p3) = readUleb128(bytes, pos); pos = p3
        val (virtualMethods, p4) = readUleb128(bytes, pos); pos = p4

        // Skip encoded_field entries (2 uleb128 each)
        repeat(minOf(staticFields + instanceFields, 500)) {
            val (_, pa) = readUleb128(bytes, pos); pos = pa
            val (_, pb) = readUleb128(bytes, pos); pos = pb
        }

        var methodIdx = 0
        repeat(minOf(directMethods + virtualMethods, 40)) { idx ->
            if (idx == directMethods) methodIdx = 0
            if (pos >= bytes.size || out.size >= 30) return
            val (diff, pa) = readUleb128(bytes, pos); pos = pa
            val (_, pb) = readUleb128(bytes, pos); pos = pb // access_flags
            val (codeOff, pc) = readUleb128(bytes, pos); pos = pc
            methodIdx += diff

            if (methodIdx in 0 until methodIdsSize && methodIdsOff + methodIdx * 8 + 8 <= bytes.size) {
                val mPtr = methodIdsOff + methodIdx * 8
                val protoIdx = buf.getShort(mPtr + 2).toInt() and 0xFFFF
                val nameIdx = buf.getInt(mPtr + 4)
                val mName = getString(nameIdx) ?: "method_$methodIdx"
                val ret = getProtoReturnType(buf, protoIdsSize, protoIdsOff, protoIdx, getTypeName) ?: "V"
                val disasm = if (codeOff > 0 && codeOff + 16 < bytes.size) {
                    disassembleCodeItem(bytes, buf, codeOff, methodIdsSize, methodIdsOff, getString, getTypeName)
                } else {
                    listOf("// Abstract / Native method (no Dalvik code_item)")
                }
                val insnsSize = if (codeOff > 0 && codeOff + 16 <= bytes.size) {
                    buf.getInt(codeOff + 12) * 2
                } else {
                    0
                }
                out.add(
                    DexMethodInfo(
                        className = prettyClass,
                        methodName = mName,
                        signature = "() -> $ret",
                        codeSizeBytes = insnsSize,
                        disassembly = disasm
                    )
                )
            }
        }
    }

    private fun disassembleCodeItem(
        bytes: ByteArray,
        buf: ByteBuffer,
        codeOff: Int,
        methodIdsSize: Int,
        methodIdsOff: Int,
        getString: (Int) -> String?,
        getTypeName: (Int) -> String?
    ): List<String> {
        val insnsCountUnits = buf.getInt(codeOff + 12)
        val insnsStart = codeOff + 16
        if (insnsCountUnits <= 0 || insnsStart >= bytes.size) return emptyList()

        val result = mutableListOf<String>()
        var unitIdx = 0
        val safeUnits = minOf(insnsCountUnits, 48, (bytes.size - insnsStart) / 2)
        while (unitIdx < safeUnits && result.size < 20) {
            val bytePos = insnsStart + unitIdx * 2
            val codeUnit = buf.getShort(bytePos).toInt() and 0xFFFF
            val opcode = codeUnit and 0xFF
            val opReg = (codeUnit ushr 8) and 0xFF
            val pcStr = String.format("%04X", unitIdx * 2)

            val (mnemonic, stepUnits) = when (opcode) {
                0x00 -> "nop" to 1
                0x01 -> "move v${opReg and 0xF}, v${opReg ushr 4}" to 1
                0x0A -> "move-result v$opReg" to 1
                0x0C -> "move-result-object v$opReg" to 1
                0x0E -> "return-void" to 1
                0x0F -> "return v$opReg" to 1
                0x11 -> "return-object v$opReg" to 1
                0x12 -> "const/4 v${opReg and 0xF}, #${opReg ushr 4}" to 1
                0x1A -> {
                    val strIdx = if (bytePos + 4 <= bytes.size) buf.getShort(bytePos + 2).toInt() and 0xFFFF else 0
                    val s = getString(strIdx)?.take(40) ?: "str@$strIdx"
                    "const-string v$opReg, \"$s\"" to 2
                }
                0x22 -> {
                    val typeIdx = if (bytePos + 4 <= bytes.size) buf.getShort(bytePos + 2).toInt() and 0xFFFF else 0
                    val t = getTypeName(typeIdx) ?: "type@$typeIdx"
                    "new-instance v$opReg, $t" to 2
                }
                0x28 -> "goto +${opReg.toByte()}" to 1
                0x6E, 0x6F, 0x70, 0x71, 0x72 -> {
                    val mIdx = if (bytePos + 4 <= bytes.size) buf.getShort(bytePos + 2).toInt() and 0xFFFF else -1
                    val kind = when (opcode) {
                        0x6E -> "invoke-virtual"
                        0x6F -> "invoke-super"
                        0x70 -> "invoke-direct"
                        0x71 -> "invoke-static"
                        else -> "invoke-interface"
                    }
                    val target = resolveMethodName(buf, mIdx, methodIdsSize, methodIdsOff, getString, getTypeName)
                    "$kind $target" to 3
                }
                0x52, 0x54, 0x59, 0x5B -> "iget/iput field" to 2
                0x60, 0x62, 0x67, 0x69 -> "sget/sput static" to 2
                0x38, 0x39 -> "if-eqz/if-nez v$opReg" to 2
                0x27 -> "throw v$opReg" to 1
                else -> String.format("op_0x%02X (arg=0x%02X)", opcode, opReg) to 1
            }
            result.add("$pcStr: $mnemonic")
            unitIdx += stepUnits
        }
        return result
    }

    private fun resolveMethodName(
        buf: ByteBuffer,
        mIdx: Int,
        methodIdsSize: Int,
        methodIdsOff: Int,
        getString: (Int) -> String?,
        getTypeName: (Int) -> String?
    ): String {
        if (mIdx !in 0 until methodIdsSize || methodIdsOff + mIdx * 8 + 8 > buf.capacity()) {
            return "method@$mIdx"
        }
        val ptr = methodIdsOff + mIdx * 8
        val clsIdx = buf.getShort(ptr).toInt() and 0xFFFF
        val nameIdx = buf.getInt(ptr + 4)
        val cls = getTypeName(clsIdx)?.substringAfterLast('/')?.removeSuffix(";") ?: "?"
        val name = getString(nameIdx) ?: "?"
        return "$cls->$name()"
    }

    private fun getProtoReturnType(
        buf: ByteBuffer,
        protoIdsSize: Int,
        protoIdsOff: Int,
        protoIdx: Int,
        getTypeName: (Int) -> String?
    ): String? {
        if (protoIdx !in 0 until protoIdsSize || protoIdsOff + protoIdx * 12 + 12 > buf.capacity()) return null
        val retTypeIdx = buf.getInt(protoIdsOff + protoIdx * 12 + 4)
        return getTypeName(retTypeIdx)
    }

    private fun readUleb128(bytes: ByteArray, start: Int): Pair<Int, Int> {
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

    private fun readMutf8(bytes: ByteArray, offset: Int): String? {
        if (offset < 0 || offset >= bytes.size) return null
        var pos = offset
        for (step in 0 until 5) {
            if (pos >= bytes.size) return null
            val b = bytes[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
        }
        val start = pos
        while (pos < bytes.size && bytes[pos] != 0.toByte() && (pos - start) < 256) {
            pos++
        }
        return runCatching { String(bytes, start, pos - start, Charsets.UTF_8) }.getOrNull()
    }
}
