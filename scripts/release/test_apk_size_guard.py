from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from zipfile import ZIP_DEFLATED, ZipFile

from apk_size_guard import (
    ARM64_APK_MAX,
    ENGINE_COMPRESSED_MAX,
    ENGINE_EXPANDED_MAX,
    Apk,
    Sizes,
    budget_failures,
    inspect_apk,
    main,
    report,
)


class ApkSizeGuardTests(TestCase):
    def test_measures_physical_zip_payloads_per_abi_without_shared_stl_in_llama(self):
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / "app-arm64-v8a-clma-unsigned.apk"
            with ZipFile(path, "w", ZIP_DEFLATED) as archive:
                artifact = b"a" * 2000
                archive.writestr("lib/arm64-v8a/libllamajni.so", artifact)
                archive.writestr("lib/arm64-v8a/libllama-common.so", artifact)
                archive.writestr("lib/arm64-v8a/libggml-cpu.so", artifact)
                archive.writestr("lib/arm64-v8a/libmtmd.so", artifact)
                archive.writestr("lib/arm64-v8a/libc++_shared.so", artifact)
                archive.writestr("classes2.dex", artifact)
                archive.writestr("assets/simple_dict/jieba.dict.utf8", artifact)
            apk = inspect_apk(path)
            self.assertTrue(apk.arm64_only)
            self.assertEqual(path.stat().st_size, apk.size)
            self.assertEqual(8000, apk.engine["arm64-v8a"].expanded)
            self.assertLess(apk.engine["arm64-v8a"].compressed, 8000)
            self.assertEqual(10000, apk.native["arm64-v8a"].expanded)
            self.assertIn("classes*.dex", apk.groups)
            self.assertIn("assets/simple_dict", report(apk))
            self.assertEqual([], budget_failures([apk]))

    def test_budgets_reject_regressions_even_if_debug_payload_compresses(self):
        abi = "arm64-v8a"
        sizes = Sizes(ENGINE_COMPRESSED_MAX + 1, ENGINE_EXPANDED_MAX + 1)
        apk = Apk(Path("large.apk"), ARM64_APK_MAX + 1, {}, {abi: sizes}, {abi: sizes}, {abi})
        self.assertEqual(3, len(budget_failures([apk])))
        self.assertTrue(any("expanded" in reason for reason in budget_failures([apk])))

    def test_universal_alone_or_missing_jni_cannot_ship(self):
        x86, arm = "x86_64", "arm64-v8a"
        apk = Apk(Path("universal.apk"), 1234, {}, {x86: Sizes(), arm: Sizes()}, {}, {x86})
        result = budget_failures([apk])
        self.assertEqual(2, len(result))
        self.assertTrue(any("No arm64-only" in reason for reason in result))
        self.assertTrue(any("JNI library is missing" in reason for reason in result))

    def test_x86_runtime_is_reported_without_an_unmeasured_budget(self):
        arm, x86 = "arm64-v8a", "x86_64"
        normal = Apk(Path("arm.apk"), 1234, {}, {arm: Sizes()}, {}, {arm})
        large = Sizes(10 * ENGINE_COMPRESSED_MAX, 10 * ENGINE_EXPANDED_MAX)
        emulator = Apk(Path("emulator.apk"), 1234, {}, {x86: large}, {x86: large}, {x86})
        self.assertEqual([], budget_failures([normal, emulator]))
        self.assertIn("x86_64", report(emulator))

    def test_invalid_zip_is_an_error_even_in_report_only_mode(self):
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / "broken.apk"
            path.write_bytes(b"not a zip")
            self.assertEqual(1, main([str(path)]))
