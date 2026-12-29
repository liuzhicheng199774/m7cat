"""Verify the distributable APK against its sources. Run after python build.py."""
import argparse
from pathlib import Path
import re
import subprocess
import sys
from xml.etree import ElementTree as ET
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build import APK, JDK, MANIFEST, ROOT, SRC, TOOLS, VERSION, sha


def require(value, reason):
    if not value:
        raise SystemExit("FAIL " + reason)


# Public certificate used for upgrades from the published APKs. Never use a private key in CI.
OFFICIAL_CERT = "975f4a439c4804f54c9662ca77338548de10dc65924e089d30214b9049d2b5a2"


def check_signer(certs, official):
    digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]+)\s*$", certs, re.M)
    require(len(digests) == 1, "expected a single signing certificate")
    if official:
        require(digests == [OFFICIAL_CERT], "unexpected release signing certificate")
    return digests[0]


def audit(path=APK, *, official=False):
    manifest = ET.parse(MANIFEST).getroot()
    package = manifest.attrib["package"]
    code = manifest.attrib["{http://schemas.android.com/apk/res/android}versionCode"]
    aapt = TOOLS / "aapt.exe"
    permissions = subprocess.check_output([aapt, "dump", "permissions", path]).decode("utf8")
    require(permissions.strip() == "package: " + package, "review unexpected permissions")
    info = subprocess.check_output([aapt, "dump", "badging", path]).decode("utf8")
    require(f"name='{package}' versionCode='{code}' versionName='{VERSION}'" in info, "version mismatch")
    require("application-debuggable" not in info, "debugging enabled")
    certs = subprocess.check_output([JDK / "bin/java.exe", "-jar", TOOLS / "lib/apksigner.jar",
                                     "verify", "--print-certs", path]).decode("utf8")
    print(certs.rstrip())
    digest = check_signer(certs, official)
    subprocess.run([TOOLS / "zipalign.exe", "-c", "4", path], check=True)
    expected = {
        "assets/LICENSE.txt": ROOT / "LICENSE",
        "assets/NOTICE.txt": ROOT / "NOTICE",
        "assets/PRIVACY.txt": ROOT / "PRIVACY.txt",
        "assets/sample.txt": SRC / "assets/sample.txt",
    }
    with ZipFile(path) as apk:
        names = apk.namelist()
        require(len(names) == len(set(names)), "duplicate archive entries")
        for name, source in expected.items():
            require(apk.read(name) == source.read_bytes(), "missing or modified " + name)
        require({f for f in names if f.startswith("assets/")} == set(expected), "review new assets")
        require("res/xml/data_extraction_rules.xml" in names, "missing backup exclusions")
        require(not any(f.lower().endswith((".jks", ".p12", ".keystore", ".pem", ".key", ".so", ".jar"))
                        or Path(f).name in {"password", ".env"} for f in names), "unexpected packaged file")
    print(f"PASS {package} v{VERSION} ({code}), no declared permissions, signed, aligned, assets verified")
    print(f"SHA-256 {sha(path)}  {path.name}")
    return digest


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--official", action="store_true", help="require the public release certificate")
    parser.add_argument("--apk", type=Path, default=APK, help="verify a downloaded copy instead of dist/")
    args = parser.parse_args()
    audit(args.apk, official=args.official)
