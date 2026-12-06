import json
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from urllib.error import HTTPError

from check import PROVIDERS, SOURCE, inspect, markdown, parse_upstream


def github(tag="rust-v0.174.0", draft=False, prerelease=False):
    return json.dumps(dict(tag_name=tag, draft=draft, prerelease=prerelease,
                           body="Change in model discovery and streaming events."))


class ParserTests(TestCase):
    def test_codex_stable(self):
        self.assertEqual(parse_upstream("github", github())[0], "0.174.0")

    def test_codex_rejects_prerelease_or_unrelated_tag(self):
        for payload in (github(prerelease=True), github(draft=True), github(tag="example-v1.2.3"), "[]"):
            with self.subTest(payload=payload), self.assertRaises(ValueError):
                parse_upstream("github", payload)

    def test_hub_uses_release_headings_not_navigation_or_other_notes(self):
        html = """
          <nav><h3>v9.0.0</h3></nav><script>v9.0.1</script>
          <h3><a href="#v2">v2.38.0</a></h3><span>Latest</span>
          <p>Model list update.</p><h4>Fixes</h4><p>Updates.</p>
          <h3>v2.37.0</h3><p>OAuth update in old release.</p>
        """
        version, notes = parse_upstream("hub", html)
        self.assertEqual(version, "2.38.0")
        self.assertIn("Model list update.", notes)
        self.assertNotIn("OAuth", notes)

    def test_hub_rejects_unrecognized_or_misordered_layout(self):
        for html in ("<a>v2.38.0</a>", "<h3>v2.37.0</h3><h3>v2.38.0</h3>"):
            with self.subTest(html=html), self.assertRaises(ValueError):
                parse_upstream("hub", html)

    def test_grok_pointer_requires_only_a_stable_version(self):
        self.assertEqual(parse_upstream("pointer", "  1.0.104\n"), ("1.0.104", ""))
        for value in ("<html>1.0.104</html>", "1.0.104-alpha", "1.0.104\n2.0.1"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                parse_upstream("pointer", value)

    def report(self, name, declaration, fetch):
        provider = PROVIDERS[name]
        with TemporaryDirectory() as root:
            root = Path(root)
            path = root / SOURCE / provider.source
            path.parent.mkdir(parents=True)
            if declaration is not None:
                path.write_text(declaration, encoding="utf-8")
            return inspect(provider, root, fetch)

    def test_newer_uses_numeric_order_and_keeps_compatibility_unverified(self):
        row = self.report("grok", 'const val USER_AGENT = "grok-cli/1.0.99"', lambda _: "1.0.104")
        self.assertEqual(row["current"], "1.0.99")
        self.assertEqual(row["status"], "有新版，待验证")
        self.assertEqual(row["compatibility"], "未验证")
        self.assertFalse(row["release_notes"])

    def test_matching_version_does_not_mark_compatible(self):
        row = self.report("codex", 'const val CLIENT_VERSION = "0.174.0"', lambda _: github())
        self.assertEqual(row["status"], "版本相同")
        self.assertEqual(row["compatibility"], "未验证")
        self.assertEqual(row["areas"], ["模型列表", "流式回复"])

    def test_http_error_does_not_erase_local_version(self):
        def unavailable(url):
            raise HTTPError(url, 429, "host error", {}, None)
        row = self.report("grok", 'const val USER_AGENT = "grok-cli/1.0.52"', unavailable)
        self.assertIn("1.0.52 | 未知 | 上游 HTTP 429", markdown([row]))
        self.assertEqual(row["status"], "检查失败")

    def test_duplicate_local_version_fails_without_hiding_upstream(self):
        decl = 'const val CLIENT_VERSION = "0.174.0"\nconst val CLIENT_VERSION = "0.175.0"'
        row = self.report("codex", decl, lambda _: github())
        self.assertIsNone(row["current"])
        self.assertEqual(row["latest"], "0.174.0")
        self.assertTrue(row["error"])
