import base64
import subprocess
import unittest

from publish import CHECKS, MAGIC, payload, sign, verifier_passed


class PublishTest(unittest.TestCase):
    versions = {"codex": "0.177.3", "antigravity": "2.40.0", "grok": "1.0.106"}

    def test_verifier_requires_exact_request_and_all_capabilities(self):
        request = {"protocol": MAGIC, "revision": 42, "adapter_commit": "a" * 40, "versions": self.versions}
        report = {"request": request, "checks": {name: dict.fromkeys(CHECKS, True) for name in self.versions}}
        self.assertTrue(verifier_passed(report, request))
        self.assertFalse(verifier_passed(report, dict(request, revision=43)))
        report["checks"]["grok"]["stream"] = False
        self.assertFalse(verifier_passed(report, request))
        report["checks"]["grok"]["stream"] = 1
        self.assertFalse(verifier_passed(report, request))

    def test_payload_rejects_non_versions_and_additional_providers(self):
        self.assertEqual(payload(42, self.versions), b"CLMA-PROVIDER-COMPAT/1\n42\n0.177.3\n2.40.0\n1.0.106\n")
        for changed in (dict(self.versions, grok="1.2.3\ninjected"), dict(self.versions, extra="1.2.3")):
            with self.assertRaises(ValueError):
                payload(42, changed)

    def test_sign_requires_matching_pin(self):
        private = subprocess.check_output(["openssl", "genpkey", "-algorithm", "EC",
                                            "-pkeyopt", "ec_paramgen_curve:P-256"])
        public = subprocess.check_output(["openssl", "pkey", "-pubout", "-outform", "DER"], input=private)
        data = payload(42, self.versions)
        pin = base64.b64encode(public).decode("ascii")
        self.assertTrue(sign(data, private.decode("ascii"), pin).startswith(data))
        with self.assertRaises(ValueError):
            sign(data, private.decode("ascii"), "wrong")
