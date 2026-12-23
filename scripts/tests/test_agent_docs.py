"""Exercise APK command lookup and request examples without contacting a device."""
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"


class AgentDocs(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.home = Path(tmp.name)
        (self.home / "docs").symlink_to(ASSETS / "docs")
        shutil.copy(ASSETS / "agents/DSH-MOBILE.md", self.home)
        self.bin = self.home / "bin"
        self.bin.mkdir()
        for name in ("docs", "native", "media", "vol"):
            shutil.copy(ASSETS / "gates" / name, self.bin)
        # Replace only the HTTP transport. Capture verb, path and serialized body.
        (self.bin / "_dsh_http.sh").write_text(
            """dsh_http() { printf '%s %s %s\\n' "$1" "$2" "$3"; }\n"""
        )

    def gate(self, command, *args, rc=0):
        result = subprocess.run(["bash", self.bin / command, *args], capture_output=True,
                                text=True, timeout=5, env={**os.environ, "_DSH_REEXEC": "1",
                                "DSH_HOME": str(self.home)})
        self.assertEqual(result.returncode, rc, (args, result.stderr))
        return result.stderr if rc else result.stdout

    def test_all_recommended_sections_resolve(self):
        for path in [*ASSETS.glob("agents/*.md"), *ASSETS.glob("docs/*.md")]:
            for heading, doc in re.findall(r'docs --section "([^"]+)" ([\w.-]+)', path.read_text()):
                with self.subTest(path=path.name, heading=heading):
                    body = self.gate("docs", "--section", heading, doc)
                    self.assertIn(heading.lower(), body.splitlines()[0].lower())
        self.assertIn("### Accessibility readiness", self.gate("docs", "--toc", "DSH-MOBILE"))
        self.assertIn("POST /alarm/set", self.gate("docs", "--section", "Android powers"))
        self.assertIn("docs --toc", self.gate("docs", "--section", "no-such-topic", rc=1))

    def test_section_boundaries(self):
        (self.home / "fixture.md").write_text(
            "## Parent\n### A.1 (nested)\n```sh\n## comment\n```\n#### Child\ncontent\n### End\n"
        )
        self.assertIn("content", self.gate("docs", "--section", "parent", "fixture"))
        nested = self.gate("docs", "--section", "a.1 (nested)", "fixture")
        self.assertIn("content", nested)
        self.assertNotIn("### End", nested)

    def test_alarm_discovery(self):
        self.assertIn("DSH-MOBILE", self.gate("docs"))
        self.assertIn("POST /alarm/set", self.gate("docs", "--grep", "-i", "alarm|闹钟"))
        self.assertIn("no matches", self.gate("docs", "--grep", "-i", r"闹钟\|alarm", rc=1))
        self.assertIn("grep error", self.gate("docs", "--grep", "[", rc=2))
        self.assertIn("POST /alarm/set", self.gate("docs", "--section", "设置闹钟"))
        self.assertIn("POST /alarm/set", self.gate("native", "--help"))

    def test_native_help_coverage(self):
        help_text = self.gate("native", "--help")
        for group in re.findall(r"^  ([a-z][a-z|-]*)\)$", (self.bin / "native").read_text(), re.M):
            for command in group.split("|"):
                self.assertIn("native " + command, help_text)

    def test_examples(self):
        for args, endpoint, fields in [
            (["native", "alarm", "--hour", "14", "--minute", "5", "--skip-ui"],
             "/alarm/set", {"hour": 14, "minute": 5, "skip_ui": True}),
            (["vol", "ui", "55%", "alarm"], "/volume", {"viaUi": True, "stream": "alarm", "percent": 55}),
            (["vol", "set", "40%", "music"], "/volume", {"stream": "music", "percent": 40}),
            (["media", "play", "song.mp3"], "/media/play", {"source": "song.mp3"}),
            (["native", "share", "a.pdf"], "/open/share", {"path": "a.pdf"}),
            (["native", "share-text", "hello"], "/share/text", {"text": "hello"}),
        ]:
            with self.subTest(args=args):
                method, path, body = self.gate(*args).split(" ", 2)
                self.assertEqual((method, path), ("POST", endpoint))
                self.assertLessEqual(fields.items(), json.loads(body).items())
