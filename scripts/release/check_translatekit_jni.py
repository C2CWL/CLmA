"""Check the JNI-facing TranslateKit result constructor in the shipping APK."""
import argparse
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

RESULT_CLASS = "Lcom/duckduckgo/translatekit/TranslationResult;"
MODEL_CLASS = "Lcom/duckduckgo/translatekit/TranslationModel;"
CLASS_DESCRIPTOR = re.compile(r"^\s*Class descriptor\s*:\s*'([^']+)'", re.M)


def has_method(dump, owner, name):
    classes = list(CLASS_DESCRIPTOR.finditer(dump))
    for index, match in enumerate(classes):
        if match[1] != owner:
            continue
        end = classes[index + 1].start() if index + 1 < len(classes) else len(dump)
        body = dump[match.end():end]
        return re.search(r"^\s*name\s*:\s*'" + re.escape(name) + r"'\s*$", body, re.M) is not None
    return False


def verify(apk, dexdump):
    with zipfile.ZipFile(apk) as archive, tempfile.TemporaryDirectory() as directory:
        if not any(entry.endswith("/libtranslate-kit.so") for entry in archive.namelist()):
            return False
        found_model = found_result = False
        dex_path = Path(directory) / "classes.dex"
        for name in archive.namelist():
            if not re.fullmatch(r"classes(?:\d+)?\.dex", name):
                continue
            dex_path.write_bytes(archive.read(name))
            # dexdump can emit modified UTF-8 from unrelated DEX strings.
            # Match the ASCII descriptors and names without decoding those bytes as UTF-8.
            dump = subprocess.check_output([dexdump, str(dex_path)]).decode("latin-1")
            found_model |= has_method(dump, MODEL_CLASS, "nativeTranslate")
            found_result |= has_method(dump, RESULT_CLASS, "<init>")
            if found_model and found_result:
                print(f"{apk}: TranslateKit JNI entry and result constructor retained")
                return True
        raise SystemExit(f"{apk}: TranslateKit JNI declaration or result constructor missing")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--dexdump", required=True)
    parser.add_argument("apks", nargs="+")
    options = parser.parse_args()
    verified = [verify(apk, options.dexdump) for apk in options.apks]
    if not any(verified):
        raise SystemExit("No shipping APK with libtranslate-kit.so found")
