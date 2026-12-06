#!/usr/bin/env python3
"""Read-only check of CLmA's provider identifiers against official release metadata."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
from html.parser import HTMLParser
import json
from pathlib import Path
import re
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parents[2]
SOURCE = Path("app/src/main/java/com/clma/app/data")
VERSION = r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"
MAX_BYTES = 6 * 1024 * 1024

PATTERNS = {
    "模型列表": r"model (?:list|catalog|discovery)|\bavailable models\b|/models\b",
    "流式回复": r"stream(?:ing)? (?:response|event|output|protocol)|\bSSE\b",
    "工具调用": r"tool call(?:ing|s)?|function call(?:ing|s)?",
    "认证": r"\bOAuth\b|\bauthentication\b|\btoken refresh\b|\bsign[- ]in\b",
}


@dataclass(frozen=True)
class Provider:
    name: str
    source: str
    identifier: str
    url: str
    info_url: str
    parser: str


PROVIDERS = {
    "codex": Provider("Codex", "codex/CodexProvider.kt", "CLIENT_VERSION",
                      "https://api.github.com/repos/openai/codex/releases/latest",
                      "https://github.com/openai/codex/releases/latest", "github"),
    "antigravity": Provider("反重力 Hub", "gemini/GeminiAccountRepository.kt", "ANTIGRAVITY_VERSION",
                            "https://antigravity.google/docs/changelog/?tab=hub",
                            "https://antigravity.google/docs/changelog/?tab=hub", "hub"),
    "grok": Provider("Grok Build", "grok/GrokOAuthManager.kt", "USER_AGENT",
                     "https://x.ai/cli/stable", "https://x.ai/cli/stable", "pointer"),
}


class MetadataRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        before, after = urlsplit(req.full_url), urlsplit(newurl)
        if after.scheme != "https" or before.netloc != after.netloc:
            raise ValueError("Unexpected metadata redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch(url):
    # No credentials; public HTTPS metadata only, never install or execute upstream files.
    request = Request(url, headers={"User-Agent": "CLmA-Upstream-Compatibility-Check/1",
                                    "Accept-Encoding": "identity"})
    with build_opener(MetadataRedirect()).open(request, timeout=15) as response:
        payload = response.read(MAX_BYTES + 1)
    if len(payload) > MAX_BYTES:
        raise ValueError("Metadata exceeds size limit")
    return payload.decode("utf-8-sig")


def local_version(provider, root):
    code = (root / SOURCE / provider.source).read_text(encoding="utf-8")
    matches = re.findall(r'(?m)^\s*(?:internal\s+)?const\s+val\s+' +
                         re.escape(provider.identifier) + r'\s*=\s*"([^"\r\n]+)"\s*$', code)
    if len(matches) != 1:
        raise ValueError("Expected one source version declaration")
    version = matches[0].removeprefix("grok-cli/") if provider.parser == "pointer" else matches[0]
    if not re.fullmatch(VERSION, version):
        raise ValueError("Unexpected source version")
    return version


class HubChangelog(HTMLParser):
    """Stable version headings in the Hub changelog, not nav or beta link text."""
    def __init__(self):
        super().__init__()
        self.ignored = []
        self.heading = None
        self.sections = []
        self.current = None

    def handle_starttag(self, tag, attrs):
        if tag in {"script", "style", "nav", "template"}:
            self.ignored.append(tag)
        if not self.ignored and tag in {"h2", "h3", "h4"}:
            self.heading = (tag, [])

    def handle_endtag(self, tag):
        if self.ignored and self.ignored[-1] == tag:
            self.ignored.pop()
            return
        if not self.ignored and self.heading and tag == self.heading[0]:
            heading = " ".join(self.heading[1]).strip()
            found = re.fullmatch(r"v?(" + VERSION + r")", heading)
            if found:
                self.current = (found.group(1), [])
                self.sections.append(self.current)
            self.heading = None

    def handle_data(self, data):
        if not self.ignored and data.strip():
            if self.heading:
                self.heading[1].append(data.strip())
            if self.current:
                self.current[1].append(data.strip())


def parse_upstream(mode, payload):
    if mode == "github":
        value = json.loads(payload)
        if not isinstance(value, dict) or value.get("draft") is not False or value.get("prerelease") is not False:
            raise ValueError("Not a published stable release")
        tag = value.get("tag_name")
        match = re.fullmatch(r"(?:rust-)?v(" + VERSION + r")", tag if isinstance(tag, str) else "")
        if not match:
            raise ValueError("Unexpected Codex release tag")
        notes = value.get("body")
        return match.group(1), notes if isinstance(notes, str) else ""
    if mode == "pointer":
        version = payload.strip()
        if not re.fullmatch(VERSION, version):
            raise ValueError("Unexpected Grok stable pointer")
        return version, ""
    if mode != "hub":
        raise ValueError("Unknown parser")
    page = HubChangelog()
    page.feed(payload)
    if not page.sections:
        raise ValueError("Hub changelog did not contain release headings")
    # The product-specific changelog publishes the newest release first.
    number, notes = page.sections[0]
    if len(page.sections) < 2 or version_tuple(number) <= version_tuple(page.sections[1][0]):
        raise ValueError("Hub changelog release order changed")
    return number, " ".join(notes)


def version_tuple(value):
    return tuple(map(int, value.split(".")))


def inspect(provider, root, get=fetch):
    result = {"name": provider.name, "source": provider.info_url, "current": None, "latest": None,
              "status": "检查失败", "areas": [], "release_notes": False,
              "compatibility": "未验证", "error": None}
    try:
        result["current"] = local_version(provider, root)
    except (OSError, ValueError):
        result["error"] = "无法从 CLmA 源码读取当前版本"
    try:
        result["latest"], notes = parse_upstream(provider.parser, get(provider.url))
        result["release_notes"] = bool(notes.strip())
        result["areas"] = [label for label, pattern in PATTERNS.items() if re.search(pattern, notes, re.I)]
    except HTTPError as error:
        result["error"] = f"上游 HTTP {error.code}" if not result["error"] else "本地版本与上游版本均未读取"
    except (URLError, TimeoutError, OSError, ValueError):
        result["error"] = "上游不可访问或元数据格式变化" if not result["error"] else "本地版本与上游版本均未读取"
    if result["error"]:
        return result
    current, latest = map(version_tuple, (result["current"], result["latest"]))
    result["status"] = "有新版，待验证" if latest > current else "版本相同" if latest == current else "本地版本较高"
    return result


def markdown(results):
    lines = ["## CLmA 上游兼容检查", "",
             "| 接入 | CLmA 标识 | 上游稳定版 | 版本状态 | 最新发行说明线索 |",
             "|---|---|---|---|---|"]
    for row in results:
        clues = "、".join(row["areas"]) or ("无关键词命中" if row["release_notes"] else "该来源无说明")
        lines.append(f"| [{row['name']}]({row['source']}) | {row['current'] or '未知'} | "
                     f"{row['latest'] or '未知'} | {row['error'] or row['status']} | {clues} |")
    lines += ["", "只检查公开版本元数据；关键词不是协议验证。所有接入的新版兼容性均未验证。",
              "回放既有样例也不能证明新版本或订阅账号可用。"]
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--provider", default="all", choices=("all", *PROVIDERS))
    parser.add_argument("--format", default="markdown", choices=("markdown", "json"))
    parser.add_argument("--summary", type=Path, help="Also append Markdown to a GitHub Actions job summary")
    args = parser.parse_args()
    providers = PROVIDERS.values() if args.provider == "all" else [PROVIDERS[args.provider]]
    with ThreadPoolExecutor(max_workers=3) as pool:
        results = list(pool.map(lambda provider: inspect(provider, ROOT), providers))
    report = markdown(results)
    if args.summary:
        with args.summary.open("a", encoding="utf-8") as summary:
            summary.write(report)
    print(json.dumps(results, ensure_ascii=False, indent=2) if args.format == "json" else report, end="\n")
    return int(any(row["error"] for row in results))


if __name__ == "__main__":
    sys.exit(main())
