package com.clma.app.data.ai.local.opensource

/** Official Firefox Release / Release Android base-memory model bundles. */
internal val bergamotAdditionalPacks = listOf(
    BergamotPack(
        source = "en",
        target = "ja",
        remoteDirectory = "models/en-ja/llmaat_finetune10M_qe8_f2_ApiGGQIwTKuF9i_k3n9Q2Q/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.enja.intgemm.alphas.bin.gz", 33_052_218, 43_849_787,
                "59ae659f9bb63e4f81f474fe3c03d3f4499434b5f9e779fab7c12a45f31fd562"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.enja.s2t.bin.gz", 2_341_409, 4_128_360,
                "edfb7eb47b98a2689b804ab3614c31b24f1257aa54b1154da3d85e1ae8152d9f"),
        vocabs = listOf(
            BergamotArtifact("source.spm", "srcvocab.enja.spm.gz", 404_352, 796_275,
                "970c98d174fc01e0339fbabbf45af36a4be3f26f819ec1a5ea1189f71e091889"),
            BergamotArtifact("target.spm", "trgvocab.enja.spm.gz", 431_278, 827_144,
                "3b3d9f8f3a034d98d0a476f1794fa79c01e4e98a967ceb6777a66ba2d03ec1e1"),
        ),
    ),
    BergamotPack(
        source = "ja",
        target = "en",
        remoteDirectory = "models/ja-en/cjk_retrain_base-memory_NLRJLD_pQFyrvgKtbie2nA/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.jaen.intgemm.alphas.bin.gz", 32_577_435, 43_977_787,
                "3a603e20bfe1be86071913f9e23ab5129075bc0a8490151020ac4821e4f17302"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.jaen.s2t.bin.gz", 4_819_610, 9_348_172,
                "525f412f0d210536c2933c78ae395fa0bf2b5ee6cc5dda61ebc2e79410ebaee4"),
        vocabs = listOf(
            BergamotArtifact("shared.spm", "vocab.jaen.spm.gz", 746_616, 1_443_222,
                "5cb217758bae05877bb3f0c2f612e4e7c1e4cb03c10db11f4a47098d7ae62919"),
        ),
    ),
    BergamotPack(
        source = "en",
        target = "ko",
        remoteDirectory = "models/en-ko/cjk_retrain_base-memory_GP50C3MpQ9apCWZOW-f3PA/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.enko.intgemm.alphas.bin.gz", 33_738_001, 43_849_787,
                "ffe5ef2ce3f2e944055e35310bab186f6a70d533a0ee4394adf716a0e383afbb"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.enko.s2t.bin.gz", 3_471_311, 6_449_612,
                "96efba97d4bb93ab362e5569bea0f115184d2f68d63b67305ee663c18e32fbeb"),
        vocabs = listOf(
            BergamotArtifact("source.spm", "srcvocab.enko.spm.gz", 402_480, 791_280,
                "8d4e3141868efd410eb86c2b60d41aa6bc6b46e4c4b2c0b85e3792493c69d802"),
            BergamotArtifact("target.spm", "trgvocab.enko.spm.gz", 412_614, 815_353,
                "2ece21b28dd7022d36127d17423a74dabf544787dfc1cf614f7b565f93a4a1d3"),
        ),
    ),
    BergamotPack(
        source = "ko",
        target = "en",
        remoteDirectory = "models/ko-en/cjk_retrain_base-memory_QgYNtG3BTzKBFSV1wl06Pg/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.koen.intgemm.alphas.bin.gz", 32_152_814, 43_977_787,
                "7cb30cbc0a86e242084756445268a2346136771c92b884d9b4ebb077f67d5507"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.koen.s2t.bin.gz", 4_381_854, 8_617_516,
                "b26291f063ce216a74239275f0485534a38111203e59d42a2a56ba62d6eeb196"),
        vocabs = listOf(
            BergamotArtifact("shared.spm", "vocab.koen.spm.gz", 706_864, 1_410_063,
                "1c72b740ab793cdc3a8f16913dd6b4e806c77421077dd2d85edeb7be38418598"),
        ),
    ),
    BergamotPack(
        source = "en",
        target = "de",
        remoteDirectory = "models/en-de/retrain_hr_fix_names_SCgGhxUPQ2WAECHLRtzrMg/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.ende.intgemm.alphas.bin.gz", 22_992_073, 31_561_787,
                "8df29d9494d19f47fd5d97c6a73474c6f657e9f81c1a607c431d02befdf3810f"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.ende.s2t.bin.gz", 2_314_750, 4_347_672,
                "7ed39f1cffbd68a27ddf05bbfe068de2060f1d7e69f1a20e27ae923551dd7393"),
        vocabs = listOf(
            BergamotArtifact("shared.spm", "vocab.ende.spm.gz", 413_879, 810_073,
                "69f730becafa48e3bb2c244eab66456877c08959a02f2bd5519b5a3088b62f9c"),
        ),
    ),
    BergamotPack(
        source = "de",
        target = "en",
        remoteDirectory = "models/de-en/retrain_hr2_WZOW24i4QJmIib61LeHfwg/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.deen.intgemm.alphas.bin.gz", 22_403_755, 31_561_787,
                "3e6f7c2c2425d10824797270b382bee718ff34af2cab9308841c82ca46dc6f20"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.deen.s2t.bin.gz", 2_626_658, 4_945_796,
                "113b98460468360cca68c042e1cddf49c4e1931cbb975ed04349c9a3bd607010"),
        vocabs = listOf(
            BergamotArtifact("shared.spm", "vocab.deen.spm.gz", 413_879, 810_073,
                "69f730becafa48e3bb2c244eab66456877c08959a02f2bd5519b5a3088b62f9c"),
        ),
    ),
)
