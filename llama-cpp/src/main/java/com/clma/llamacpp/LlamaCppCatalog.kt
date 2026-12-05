package com.clma.llamacpp

/** Immutable source and publisher-reported license for a curated download. */
data class LlamaCppArtifactPin(
    val revision: String,
    val sha256: String,
    val license: String,
) {
    init {
        require(revision.matches(Regex("[0-9a-f]{40}")))
        require(sha256.matches(Regex("[0-9a-f]{64}")))
    }
}

/** A curated GGUF the Settings -> Local · llama.cpp picker offers. */
data class LlamaCppCatalogEntry(
    val displayName: String, // e.g. "Qwen3 4B"
    val repo: String,        // HuggingFace repo path, e.g. "Qwen/Qwen3-4B-GGUF"
    val file: String,        // File inside the repo, e.g. "Qwen3-4B-Q4_K_M.gguf"
    val sizeBytes: Long,
    val minMemGb: Int,
    val tags: List<String> = emptyList(),
    val projectorFile: String? = null,
    val projectorSizeBytes: Long = 0,
    val pin: LlamaCppArtifactPin? = null,
    val presetTitle: String = displayName,
    val variantLabel: String? = null,
) {
    /** Pre-built download URL on HuggingFace's `resolve` path. Same format `ModelInstall`
     *  already normalises and validates. */
    fun projectorUrl(): String? = projectorFile?.let { "https://huggingface.co/$repo/resolve/main/$it" }

    fun resolveUrl(): String = "https://huggingface.co/$repo/resolve/${pin?.revision ?: "main"}/$file"
}

object LlamaCppCatalog {
    /**
     * Curated downloads only, not bundled weights or automatic model selection.
     * New pinned presets are text-only by default. A tool-capable model card does not
     * establish CLmA parser or agent compatibility.
     *
     * The original Qwen3 entries remain unchanged for existing installs. Qwen3
     * ships a tool-declaring template and optional thinking mode.
     * New pins were checked against Hugging Face model revision/LFS metadata on 2026-12-05;
     * the pinned CLmA llama.cpp dispatch supports llama, qwen35 and lfm2.
     * Architecture support is not an Android inference or behavior benchmark.
     *
     * The official `Qwen/Qwen3-0.6B-GGUF` and `Qwen/Qwen3-1.7B-GGUF` repos each publish a
     * single file, Q8_0, with no 4-bit variant. 0.6B at Q8_0 is small enough that the spec's
     * "unless a model is small enough that a higher-precision quant fits" escape clause covers
     * it. The 1.7B entry below instead uses `unsloth/Qwen3-1.7B-GGUF`'s Q4_K_M requant - a
     * deliberate choice, not an oversight: it is 727 MB smaller than the official Q8_0, and a
     * smaller weights file leaves more RAM for the KV cache.
     */
    val ENTRIES: List<LlamaCppCatalogEntry> = listOf(
        LlamaCppCatalogEntry(
            displayName = "Qwen3 0.6B",
            repo = "Qwen/Qwen3-0.6B-GGUF",
            file = "Qwen3-0.6B-Q8_0.gguf",
            sizeBytes = 639446688L,
            minMemGb = 4,
            tags = listOf("thinking", "tools"),
        ),
        LlamaCppCatalogEntry(
            displayName = "Qwen3 1.7B",
            // Community requant (see class doc above for why), not the official Qwen repo.
            repo = "unsloth/Qwen3-1.7B-GGUF",
            file = "Qwen3-1.7B-Q4_K_M.gguf",
            sizeBytes = 1107409472L,
            minMemGb = 4,
            tags = listOf("thinking", "tools"),
        ),
        LlamaCppCatalogEntry(
            displayName = "Qwen3 4B",
            repo = "Qwen/Qwen3-4B-GGUF",
            file = "Qwen3-4B-Q4_K_M.gguf",
            sizeBytes = 2497280256L,
            minMemGb = 8,
            tags = listOf("thinking", "tools"),
        ),
        // Experimental summarization fine-tune; full weights, NOT the 33 MB LoRA adapter.
        // File and size verified via HF API on 2026-11-17. Not selected automatically.
        LlamaCppCatalogEntry(
            displayName = "cogs-ingest 1.7B Q8 · compaction trial",
            repo = "lewisdog/qwen3-1.7b-cogs-ingest-GGUF",
            file = "qwen3-1.7b-cogs-ingest-Q8_0.gguf",
            sizeBytes = 1834426496L,
            minMemGb = 8,
            tags = listOf("compaction", "experimental", "non-thinking"),
        ),
        // Official file names and sizes verified via HF API on 2026-11-15.
        LlamaCppCatalogEntry(
            displayName = "Qwen3-VL 2B · Q8 + Q8 vision / video keyframes",
            repo = "Qwen/Qwen3-VL-2B-Instruct-GGUF",
            file = "Qwen3VL-2B-Instruct-Q8_0.gguf",
            sizeBytes = 1834427424L,
            minMemGb = 8,
            tags = listOf("vision", "tools"),
            projectorFile = "mmproj-Qwen3VL-2B-Instruct-Q8_0.gguf",
            projectorSizeBytes = 445053216L,
        ),
        LlamaCppCatalogEntry(
            displayName = "MiniCPM5 1B",
            repo = "openbmb/MiniCPM5-1B-GGUF",
            file = "MiniCPM5-1B-Q4_K_M.gguf",
            sizeBytes = 688065920L,
            minMemGb = 4,
            tags = listOf("thinking"),
            pin = LlamaCppArtifactPin(
                revision = "5385560dd3e232bcc3577fd9442c332cad2facbd",
                sha256 = "81b64d05a23b17b34c475f42b3e72fbde62d4b92cc34541f7a8031d0752deafa",
                license = "Apache-2.0",
            ),
        ),
        LlamaCppCatalogEntry(
            displayName = "MiniCPM5 1B Fable5 V2 · community fine-tune",
            repo = "GnLOLot/MiniCPM5-1B-Claude-Opus-Fable5-V2-Thinking-GGUF",
            file = "MiniCPM5-1B-Claude-Opus-Fable5-V2-Thinking-Q8_0.gguf",
            sizeBytes = 1153529184L,
            minMemGb = 4,
            tags = listOf("thinking", "experimental"),
            pin = LlamaCppArtifactPin(
                revision = "1c5821260e77c42e0b350f0248fabcf3c90ecade",
                sha256 = "fc3ee1eddd305c155f63b6bd7bb189daa4d5f226ca325ab219bd7acd3b00ec77",
                license = "Apache-2.0",
            ),
        ),
        LlamaCppCatalogEntry(
            displayName = "Qwen3.5 0.8B Heretic",
            repo = "darrellbest/Qwen3.5-0.8B-Heretic-GGUF",
            file = "Qwen3.5-0.8B-Heretic-Q4_K_M.gguf",
            sizeBytes = 541903328L,
            minMemGb = 4,
            tags = listOf("thinking", "experimental"),
            pin = LlamaCppArtifactPin(
                revision = "581faa65940cba7d679c2a04462ec49481560364",
                sha256 = "55e97573d138933d4c7c5a0ba1831cf6cb83ab9b33e1d7f78f28ed3ac5b1c166",
                license = "Apache-2.0",
            ),
        ),
        LlamaCppCatalogEntry(
            displayName = "Nexus TinyFunction 1.2B V2 · Standard",
            repo = "nexus-syntegra/Nexus-TinyFunction-1.2B-v2.0-GGUF",
            file = "Nexus-TinyFunction-1.2B-v2.0-Q4_K_M.gguf",
            sizeBytes = 730894720L,
            minMemGb = 4,
            tags = listOf("experimental"),
            pin = LlamaCppArtifactPin(
                revision = "1aeb934ed295e74666951bee4d2ab3368b051ca3",
                sha256 = "693d8cb743ef1857ea2461bee211d98a63cd9b73fa03e8ad2484d63236f3f32e",
                license = "Apache-2.0",
            ),
            presetTitle = "Nexus TinyFunction 1.2B V2",
            variantLabel = "Q4_K_M",
        ),
        LlamaCppCatalogEntry(
            displayName = "Nexus TinyFunction 1.2B V2 · IMatrix",
            repo = "nexus-syntegra/Nexus-TinyFunction-1.2B-v2.0-IMatrix-GGUF",
            file = "Nexus-TinyFunction-1.2B-v2.0-IMatrix-Q4_K_M.gguf",
            sizeBytes = 730894944L,
            minMemGb = 4,
            tags = listOf("experimental"),
            pin = LlamaCppArtifactPin(
                revision = "62d1f6572f5731648f6e9a248bb567ee33f2bf87",
                sha256 = "d0549a5f24619747bd0318a1f8f76393e24e501feedb3d8ad1dc9028b03970da",
                license = "Apache-2.0",
            ),
            presetTitle = "Nexus TinyFunction 1.2B V2",
            variantLabel = "IMatrix Q4_K_M",
        ),
    )

    val QUICK_START: LlamaCppCatalogEntry = ENTRIES.single { it.file == "MiniCPM5-1B-Q4_K_M.gguf" }

    val PRESET_GROUPS: List<List<LlamaCppCatalogEntry>> =
        ENTRIES.groupBy { it.presetTitle }.values.sortedBy { if (it.first() == QUICK_START) 0 else 1 }
}
