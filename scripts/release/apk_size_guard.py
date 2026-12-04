#!/usr/bin/env python3
"""Measure CLmA APK payloads and catch release-size regressions before upload."""

from __future__ import annotations

import argparse
import re
import sys
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from zipfile import BadZipFile, ZipFile

MIB = 1024 * 1024
# Measured on the signed v6.0 arm64 release: 42.34 MiB overall; llama.cpp is
# 3.59 MiB compressed / 9.56 MiB uncompressed. Allow normal additions, but
# fail on packaging another architecture into the phone split or unstripped JNI.
ARM64_APK_MAX = 48 * MIB
ENGINE_COMPRESSED_MAX = 6 * MIB
ENGINE_EXPANDED_MAX = 18 * MIB

NATIVE_FILE = re.compile(r"lib/([^/]+)/([^/]+\.so)\Z")
LLAMA_FILE = re.compile(r"lib(?:llama|ggml|mtmd)[a-z0-9_-]*\.so\Z")


@dataclass(frozen=True)
class Sizes:
    compressed: int = 0
    expanded: int = 0

    def __add__(self, other: Sizes) -> Sizes:
        return Sizes(self.compressed + other.compressed, self.expanded + other.expanded)


@dataclass(frozen=True)
class Apk:
    path: Path
    size: int
    groups: dict[str, Sizes]
    native: dict[str, Sizes]
    engine: dict[str, Sizes]
    jni_abis: set[str]

    @property
    def arm64_only(self) -> bool:
        return set(self.native) == {"arm64-v8a"}


def inspect_apk(path: Path) -> Apk:
    groups: dict[str, Sizes] = defaultdict(Sizes)
    native: dict[str, Sizes] = defaultdict(Sizes)
    engine: dict[str, Sizes] = defaultdict(Sizes)
    jni_abis = set()
    with ZipFile(path) as apk:
        for item in apk.infolist():
            if item.is_dir():
                continue
            size = Sizes(item.compress_size, item.file_size)
            name = item.filename
            lib = NATIVE_FILE.fullmatch(name)
            if lib:
                abi, basename = lib.groups()
                native[abi] += size
                if LLAMA_FILE.fullmatch(basename):
                    engine[abi] += size
                if basename == "libllamajni.so":
                    jni_abis.add(abi)
                group = "lib"
            elif re.fullmatch(r"classes(?:\d+)?\.dex", name):
                group = "classes*.dex"
            elif name.startswith("assets/"):
                group = "/".join(name.split("/", 2)[:2])
            else:
                group = name.split("/", 1)[0]
            groups[group] += size
    return Apk(path, path.stat().st_size, dict(groups), dict(native), dict(engine), jni_abis)


def report(apk: Apk) -> str:
    lines = [
        f"{apk.path.name}: {apk.size:,} bytes ({apk.size / MIB:.2f} MiB)",
        "  payload                              compressed    expanded",
    ]
    for group, size in sorted(apk.groups.items(), key=lambda pair: (-pair[1].compressed, pair[0]))[:12]:
        lines.append(f"  {group:<36} {size.compressed / MIB:>6.2f} MiB  {size.expanded / MIB:>6.2f} MiB")
    for abi, size in sorted(apk.native.items()):
        runtime = apk.engine.get(abi, Sizes())
        lines.append(
            f"  {abi}: native {size.compressed / MIB:.2f} MiB; "
            f"llama.cpp {runtime.compressed / MIB:.2f} MiB compressed / {runtime.expanded / MIB:.2f} MiB expanded"
        )
    return "\n".join(lines)


def budget_failures(apks: list[Apk]) -> list[str]:
    problems = []
    if not any(apk.arm64_only for apk in apks):
        problems.append("No arm64-only APK. Verify ABI-split configuration before uploading artifacts.")
    for apk in apks:
        if apk.arm64_only and apk.size > ARM64_APK_MAX:
            problems.append(f"{apk.path.name}: arm64 download exceeds {ARM64_APK_MAX // MIB} MiB")
        for abi in sorted(apk.native):
            if abi not in apk.jni_abis:
                problems.append(f"{apk.path.name} {abi}: packaged llama JNI library is missing")
            # Only ARM64 has a measured public baseline. Don't impose those
            # thresholds on x86_64, whose CPU kernels and packing differ.
            if abi != "arm64-v8a":
                continue
            runtime = apk.engine.get(abi, Sizes())
            if runtime.compressed > ENGINE_COMPRESSED_MAX:
                problems.append(f"{apk.path.name} {abi}: compressed llama.cpp exceeds {ENGINE_COMPRESSED_MAX // MIB} MiB")
            if runtime.expanded > ENGINE_EXPANDED_MAX:
                problems.append(f"{apk.path.name} {abi}: expanded llama.cpp exceeds {ENGINE_EXPANDED_MAX // MIB} MiB")
    return problems


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="also enforce current shipping APK budgets")
    parser.add_argument("apk", type=Path, nargs="+")
    args = parser.parse_args(argv)
    try:
        apks = [inspect_apk(path) for path in args.apk]
    except (OSError, BadZipFile, ValueError) as error:
        print(f"Cannot inspect APK: {error}", file=sys.stderr)
        return 1
    for apk in apks:
        print(report(apk))
    if args.check:
        failures = budget_failures(apks)
        for failure in failures:
            print(f"APK size guard: {failure}", file=sys.stderr)
        if failures:
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
