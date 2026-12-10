package com.example

import com.example.engine.BinaryParsers
import com.example.engine.FormatInspectors
import com.example.engine.ToolCatalog
import com.example.engine.ToolExecutor
import com.example.model.InspectionEvidence
import com.example.model.InspectionMode
import com.example.model.TargetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BinaryParsersTest {

    @Test
    fun detectMagicFormat_identifiesElfDexZipPeMachOWasmPcap() {
        val elfBytes = byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1)
        assertTrue(BinaryParsers.detectMagicFormat(elfBytes).contains("ELF"))

        val dexBytes = byteArrayOf('d'.code.toByte(), 'e'.code.toByte(), 'x'.code.toByte(), 0x0A)
        assertTrue(BinaryParsers.detectMagicFormat(dexBytes).contains("DEX"))

        val zipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        assertTrue(BinaryParsers.detectMagicFormat(zipBytes, "sample.apk").contains("APK"))

        val peBytes = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00)
        assertTrue(BinaryParsers.detectMagicFormat(peBytes).contains("Windows PE"))

        val machoBytes = byteArrayOf(0xCF.toByte(), 0xFA.toByte(), 0xED.toByte(), 0xFE.toByte())
        assertTrue(BinaryParsers.detectMagicFormat(machoBytes).contains("Mach-O"))
    }

    @Test
    fun parseElf_extractsArm64SharedObject() {
        val elf = ByteArray(64)
        elf[0] = 0x7F
        elf[1] = 'E'.code.toByte()
        elf[2] = 'L'.code.toByte()
        elf[3] = 'F'.code.toByte()
        elf[4] = 2
        elf[5] = 1
        val buf = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(16, 3.toShort())
        buf.putShort(18, 0xB7.toShort())

        val parsed = BinaryParsers.parseElf("lib/arm64-v8a/libcore.so", elf)
        assertNotNull(parsed)
        assertEquals("64-bit (ELF64)", parsed!!.bitness)
        assertEquals("Little-Endian", parsed.endianness)
        assertEquals("Shared Object (ET_DYN)", parsed.elfType)
        assertEquals("AArch64 (ARM64)", parsed.architecture)
    }

    @Test
    fun parseDex_readsHeaderCounts() {
        val dex = ByteArray(128)
        "dex\n039\u0000".toByteArray(Charsets.US_ASCII).copyInto(dex, 0)
        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(32, 128)
        buf.putInt(56, 42)
        buf.putInt(64, 15)
        buf.putInt(88, 99)
        buf.putInt(96, 8)

        val parsed = BinaryParsers.parseDex("classes.dex", dex)
        assertNotNull(parsed)
        assertEquals("DEX 039", parsed!!.dexVersion)
        assertEquals(42, parsed.stringCount)
        assertEquals(15, parsed.typeCount)
        assertEquals(99, parsed.methodCount)
        assertEquals(8, parsed.classDefCount)
    }

    @Test
    fun parseWasm_readsSections() {
        val wasm = byteArrayOf(
            0x00, 0x61, 0x73, 0x6D, // \0asm
            0x01, 0x00, 0x00, 0x00, // version 1
            0x01, 0x04, 0x01, 0x60, 0x00, 0x00, // Type section (4 bytes)
            0x07, 0x06, 0x01, 0x03, 'r'.code.toByte(), 'u'.code.toByte(), 'n'.code.toByte(), 0x00 // Export section
        )
        val parsed = BinaryParsers.parseWasm("module.wasm", wasm)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.version)
        assertEquals(2, parsed.sections.size)
        assertEquals("Type", parsed.sections[0].name)
        assertEquals("Export", parsed.sections[1].name)
        assertTrue(parsed.exportedNames.any { it.contains("run") })
    }

    @Test
    fun parsePcap_readsIpv4TcpPacket() {
        val frameLen = 40
        val pcap = ByteArray(24 + 16 + frameLen)
        val buf = ByteBuffer.wrap(pcap).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0, 0xA1B2C3D4.toInt())
        buf.putInt(24, 1700000000)
        buf.putInt(28, 123456)
        buf.putInt(32, frameLen)
        buf.putInt(36, frameLen)
        pcap[40 + 12] = 0x08
        pcap[40 + 13] = 0x00
        val ip = 40 + 14
        pcap[ip] = 0x45
        pcap[ip + 9] = 6
        pcap[ip + 12] = 10; pcap[ip + 13] = 0; pcap[ip + 14] = 0; pcap[ip + 15] = 1
        pcap[ip + 16] = 1; pcap[ip + 17] = 1; pcap[ip + 18] = 1; pcap[ip + 19] = 1

        val parsed = FormatInspectors.parsePcapOrHar("capture.pcap", pcap)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.totalPackets)
        assertEquals("TCP", parsed.packets[0].protocol)
        assertEquals("10.0.0.1", parsed.packets[0].source)
        assertEquals("1.1.1.1", parsed.packets[0].destination)
    }

    @Test
    fun parsePcapng_readsEnhancedPacketBlock() {
        // SHB (28 bytes) + EPB (32 + 40 = 72 bytes)
        val frameLen = 40
        val epbLen = 32 + frameLen
        val pcapng = ByteArray(28 + epbLen)
        val buf = ByteBuffer.wrap(pcapng).order(ByteOrder.LITTLE_ENDIAN)
        // SHB
        buf.putInt(0, 0x0A0D0D0A)
        buf.putInt(4, 28)
        buf.putInt(8, 0x1A2B3C4D)
        buf.putInt(24, 28)
        // EPB
        val epbStart = 28
        buf.putInt(epbStart, 0x00000006)
        buf.putInt(epbStart + 4, epbLen)
        buf.putInt(epbStart + 20, frameLen)
        buf.putInt(epbStart + 24, frameLen)
        val pkt = epbStart + 28
        pcapng[pkt + 12] = 0x08
        pcapng[pkt + 13] = 0x00
        val ip = pkt + 14
        pcapng[ip] = 0x45
        pcapng[ip + 9] = 17 // UDP
        pcapng[ip + 12] = 192.toByte(); pcapng[ip + 13] = 168.toByte(); pcapng[ip + 14] = 1; pcapng[ip + 15] = 2
        pcapng[ip + 16] = 8; pcapng[ip + 17] = 8; pcapng[ip + 18] = 8; pcapng[ip + 19] = 8

        val parsed = FormatInspectors.parsePcapOrHar("trace.pcapng", pcapng)
        assertNotNull(parsed)
        assertTrue(parsed!!.formatName.contains("PCAPNG"))
        assertEquals(1, parsed.totalPackets)
        assertEquals("UDP", parsed.packets[0].protocol)
        assertEquals("192.168.1.2", parsed.packets[0].source)
        assertEquals("8.8.8.8", parsed.packets[0].destination)
    }

    @Test
    fun parsePeAndMachO_extractsArchitectureAndSections() {
        // Minimal 64-bit PE (.NET CLR)
        val lfanew = 0x80
        val optSize = 240
        val pe = ByteArray(lfanew + 24 + optSize + 40)
        val le = ByteBuffer.wrap(pe).order(ByteOrder.LITTLE_ENDIAN)
        pe[0] = 0x4D; pe[1] = 0x5A
        le.putInt(0x3C, lfanew)
        pe[lfanew] = 'P'.code.toByte(); pe[lfanew + 1] = 'E'.code.toByte()
        le.putShort(lfanew + 4, 0x8664.toShort()) // AMD64
        le.putShort(lfanew + 6, 1.toShort())
        le.putShort(lfanew + 20, optSize.toShort())
        val optStart = lfanew + 24
        le.putShort(optStart, 0x020B.toShort()) // PE32+
        le.putShort(optStart + 68, 3.toShort()) // Console
        le.putInt(optStart + 224, 0x2000) // CLR header RVA
        le.putInt(optStart + 228, 72)
        val secStart = optStart + optSize
        ".text\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII).copyInto(pe, secStart)
        le.putInt(secStart + 16, 4096)

        val parsedPe = BinaryParsers.parsePeOrMachO(pe)
        assertNotNull(parsedPe)
        assertEquals("PE / .NET CLR", parsedPe!!.formatFamily)
        assertEquals("x86_64 (AMD64)", parsedPe.architecture)
        assertTrue(parsedPe.isDotNetClr)
        assertEquals(".text (4096B)", parsedPe.sections.first())

        // Minimal 64-bit Mach-O ARM64
        val macho = ByteArray(64)
        val mb = ByteBuffer.wrap(macho).order(ByteOrder.LITTLE_ENDIAN)
        mb.putInt(0, 0xFEEDFACF.toInt())
        mb.putInt(4, 0x0100000C) // ARM64
        mb.putInt(12, 2) // MH_EXECUTE
        mb.putInt(16, 1) // 1 load cmd
        mb.putInt(32, 0x19) // LC_SEGMENT_64
        mb.putInt(36, 24)
        "__TEXT".toByteArray(Charsets.US_ASCII).copyInto(macho, 40)

        val parsedMacho = BinaryParsers.parsePeOrMachO(macho)
        assertNotNull(parsedMacho)
        assertEquals("Apple Mach-O", parsedMacho!!.formatFamily)
        assertTrue(parsedMacho.architecture.contains("ARM64"))
        assertTrue(parsedMacho.sections.contains("__TEXT"))
    }

    @Test
    fun toolExecutor_enforcesCleanRoomGuardAndRunsTools() {
        val sampleEvidence = InspectionEvidence(
            targetTitle = "Example Site",
            targetIdentifier = "https://example.com",
            targetKind = TargetKind.WEBSITE,
            modeUsed = InspectionMode.CLEAN_ROOM,
            timestamp = 1L,
            summaryMetrics = mapOf("Status" to "200"),
            headersOrMetadata = listOf("HTTP Status" to "200 OK"),
            designTokens = listOf("Color #38BDF8"),
            endpointsAndUrls = listOf("/api/v1/health"),
            extractedStrings = listOf("Example Domain"),
            structureEntries = emptyList(),
            dexSummary = null,
            elfSummary = null,
            entropyScore = 0.0,
            hexPreview = emptyList(),
            cleanRoomBlockedTools = listOf("web_script_bundle_probe"),
            rawPreviewText = "Example Domain",
            evidenceDigestForAi = "DIGEST"
        )

        val blocked = ToolExecutor.execute(
            toolId = "web_script_bundle_probe",
            evidence = sampleEvidence,
            mode = InspectionMode.CLEAN_ROOM
        )
        assertTrue(blocked.isError)
        assertTrue(blocked.output.contains("Clean-Room Guard"))

        val allowed = ToolExecutor.execute(
            toolId = "core_feature_find",
            evidence = sampleEvidence,
            mode = InspectionMode.CLEAN_ROOM,
            query = "health"
        )
        assertFalse(allowed.isError)
        assertTrue(allowed.output.contains("/api/v1/health"))

        assertEquals(21, ToolCatalog.allTools.size)
    }

    @Test
    fun entropyAndStrings_behavesAccurately() {
        val uniform = ByteArray(256) { it.toByte() }
        val entropy = BinaryParsers.calculateShannonEntropy(uniform)
        assertEquals(8.0, entropy, 0.01)

        val payload = "\u0000\u0001https://api.craft.dev/v1/inspect\u0000\u0002hello_world\u0000".toByteArray(Charsets.US_ASCII)
        val strings = BinaryParsers.extractPrintableStrings(payload, minLength = 6)
        assertTrue(strings.contains("https://api.craft.dev/v1/inspect"))
        assertTrue(strings.contains("hello_world"))

        val hexRows = BinaryParsers.buildHexPreview(payload, maxRows = 4)
        assertTrue(hexRows.isNotEmpty())
    }
}
