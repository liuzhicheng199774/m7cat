"""Negative controls for the development and release checks."""
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from xml.etree import ElementTree

from check_project import MANIFEST, ROOT, SECRETS, audit, check_manifest, missing_links, private_file
from check_release import OFFICIAL_CERT, check_signer


class WorkflowTests(unittest.TestCase):
    def test_tracked_files(self):
        for name in [".signing/password", "keys/A.P12", ".env.local", "dist/a.apk", "build/private.md"]:
            self.assertTrue(private_file(name), name)
        self.assertFalse(private_file("build.py"))
        self.assertTrue(SECRETS.search(b"-----BEGIN " + b"PRIVATE KEY-----"))
        self.assertTrue(SECRETS.search(b"ghp_" + b"x" * 36))

    def test_markdown(self):
        md = "[home](../README.md#read) ![test](screens/one.png) [more](https://example.org/help)"
        files = {"README.md", "docs/screens/one.png"}
        self.assertEqual(list(missing_links("docs/test.md", md, files)), [])
        files.remove("docs/screens/one.png")
        self.assertEqual(list(missing_links("docs/test.md", md, files)), ["docs/screens/one.png"])

    def test_partial_staging(self):
        # A later edit of the working copy must not hide credentials in the index.
        clean_env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        with TemporaryDirectory() as folder, patch.dict(os.environ, clean_env, clear=True):
            repo = Path(folder)
            subprocess.run(["git", "init", "-q"], cwd=repo, check=True)
            manifest = repo / MANIFEST
            manifest.parent.mkdir(parents=True)
            manifest.write_bytes((ROOT / MANIFEST).read_bytes())
            note = repo / "note.md"
            note.write_bytes(b"ghp_" + b"x" * 36)
            subprocess.run(["git", "-c", "core.autocrlf=false", "add", "--", MANIFEST, note.name],
                           cwd=repo, check=True)
            note.write_bytes(b"clean")
            with self.assertRaisesRegex(SystemExit, "possible credential in staged note.md"):
                audit(repo)

    def test_permissions(self):
        manifest = ElementTree.parse(ROOT / MANIFEST).getroot()
        self.assertEqual(list(check_manifest(manifest)), [])
        ElementTree.SubElement(manifest, "uses-permission-sdk-23")
        self.assertIn("unexpected Android permission", list(check_manifest(manifest)))

    def test_official_signer(self):
        label = "Signer #1 certificate SHA-256 digest: "
        self.assertEqual(check_signer(label + OFFICIAL_CERT + "\r\n", True), OFFICIAL_CERT)
        for report in ["", label + "0" * 64, label + OFFICIAL_CERT + "\n" + label.replace("#1", "#2") + "0" * 64]:
            with self.assertRaises(SystemExit):
                check_signer(report, True)
