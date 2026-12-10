package com.example.engine

import com.example.model.TargetKind
import com.example.model.ToolDefinition

object ToolCatalog {
    val allTools: List<ToolDefinition> = listOf(
        // Core Engine Tools
        ToolDefinition(
            id = "core_evidence_show",
            name = "core_evidence_show",
            category = "Core Engine",
            description = "Displays structured evidence ledger collected for the active target.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE, TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "core_evidence_export",
            name = "core_evidence_export",
            category = "Core Engine",
            description = "Exports full investigation dossier (Markdown + JSON) for sharing or external agents.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE, TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "core_feature_find",
            name = "core_feature_find",
            category = "Core Engine",
            description = "Searches across strings, classes, SQLite schemas, PCAP flows, and DOM nodes for any feature.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE, TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "core_unknown_verify",
            name = "core_unknown_verify",
            category = "Core Engine",
            description = "Tracks and verifies open architectural hypotheses against observed evidence.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE, TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        // Web Surface & Deep
        ToolDefinition(
            id = "web_http_probe",
            name = "web_http_probe",
            category = "Web Surface",
            description = "Captures status codes, redirect chain, protocol, and public response headers.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE)
        ),
        ToolDefinition(
            id = "web_dom_surface",
            name = "web_dom_surface",
            category = "Web Surface",
            description = "Extracts visible text, title, meta tags, headings, forms, and navigation links.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE)
        ),
        ToolDefinition(
            id = "web_breakpoint_probe",
            name = "web_breakpoint_probe",
            category = "Web Surface",
            description = "Renders live page across Mobile (375px), Tablet (768px), and Desktop (1280px) viewports.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE)
        ),
        ToolDefinition(
            id = "design_token_harvester",
            name = "design_token_harvester",
            category = "Web Surface",
            description = "Collects declared hex colors, CSS variables, and font-family references.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.WEBSITE)
        ),
        ToolDefinition(
            id = "web_script_bundle_probe",
            name = "web_script_bundle_probe",
            category = "Web Deep",
            description = "Extracts script bundle URLs, embedded API paths, and raw HTML/JS payload metrics.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.WEBSITE)
        ),
        // Android & Native Programs
        ToolDefinition(
            id = "app_public_manifest_probe",
            name = "app_public_manifest_probe",
            category = "Android Surface",
            description = "Reads launcher label, package ID, version, and SDK targets without opening APK internals.",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.ANDROID_APP)
        ),
        ToolDefinition(
            id = "apk_archive_walker",
            name = "apk_archive_walker",
            category = "Archive & Package",
            description = "Enumerates APK/ZIP entries, compression ratios, DEX slices, SQLite DBs, assets, and ABIs.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "axml_string_decoder",
            name = "axml_string_decoder",
            category = "Android Deep",
            description = "Decodes binary AndroidManifest.xml string pools to surface permissions and components.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "dex_bytecode_inspector",
            name = "dex_bytecode_inspector",
            category = "Disassembler",
            description = "Parses Dalvik DEX headers, class defs, methods, and disassembles Dalvik bytecode opcodes.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "native_function_study",
            name = "native_function_study",
            category = "Decompiler / AI",
            description = "Decompiles and explains selected DEX methods or native functions using evidence + AI.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "elf_native_probe",
            name = "elf_native_probe",
            category = "Binary & Native",
            description = "Parses ELF headers, sections (.text/.dynsym), dynamic symbols, and instruction hex.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        // Databases, Captures, WASM, Binary
        ToolDefinition(
            id = "sqlite_schema_probe",
            name = "sqlite_schema_probe",
            category = "Database",
            description = "Inspects SQLite databases: lists tables, columns, row counts, and sample records.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "pcap_network_probe",
            name = "pcap_network_probe",
            category = "Packet Capture",
            description = "Parses .pcap/.pcapng captures and .har logs to decode protocols, IPs, ports, and flows.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "wasm_module_probe",
            name = "wasm_module_probe",
            category = "WebAssembly",
            description = "Decodes WebAssembly (.wasm) sections, exports, imports, and code segment layout.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "magic_signature_probe",
            name = "magic_signature_probe",
            category = "Binary & Native",
            description = "Detects file signatures (ZIP/APK, DEX, ELF, PE/MZ, Mach-O, PCAP, SQLite, WASM, PDF).",
            requiresDeepMode = false,
            supportedTargets = setOf(TargetKind.LOCAL_FILE)
        ),
        ToolDefinition(
            id = "entropy_hex_dumper",
            name = "entropy_hex_dumper",
            category = "Binary & Native",
            description = "Measures byte entropy (0-8 bits) to spot encryption/packing and renders hex/ASCII rows.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE, TargetKind.WEBSITE)
        ),
        ToolDefinition(
            id = "printable_strings_harvester",
            name = "printable_strings_harvester",
            category = "Binary & Native",
            description = "Scans raw bytes for ASCII/UTF-8 strings, URLs, endpoints, and identifiers.",
            requiresDeepMode = true,
            supportedTargets = setOf(TargetKind.ANDROID_APP, TargetKind.LOCAL_FILE)
        )
    )
}
