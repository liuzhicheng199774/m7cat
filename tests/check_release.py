"""Verify the distributable APK against its sources. Run after python build.py."""
from pathlib import Path
import subprocess
import sys
from xml.etree import ElementTree as ET
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build import APK, JDK, MANIFEST, ROOT, SRC, TOOLS, VERSION, sha


def require(value, reason):
    if not value:
        raise SystemExit("FAIL " + reason)


def audit():
    manifest = ET.parse(MANIFEST).getroot()
    package = manifest.attrib["package"]
    code = manifest.attrib["{http://schemas.android.com/apk/res/android}versionCode"]
    aapt = TOOLS / "aapt.exe"
    permissions = subprocess.check_output([aapt, "dump", "permissions", APK]).decode("utf8")
    require(permissions.strip() == "package: " + package, "review unexpected permissions")
    info = subprocess.check_output([aapt, "dump", "badging", APK]).decode("utf8")
    require(f"name='{package}' versionCode='{code}' versionName='{VERSION}'" in info, "version mismatch")
    require("application-debuggable" not in info, "debugging enabled")
    subprocess.run([JDK / "bin/java.exe", "-jar", TOOLS / "lib/apksigner.jar",
                    "verify", "--print-certs", APK], check=True)
    subprocess.run([TOOLS / "zipalign.exe", "-c", "4", APK], check=True)
    expected = {
        "assets/LICENSE.txt": ROOT / "LICENSE",
        "assets/NOTICE.txt": ROOT / "NOTICE",
        "assets/PRIVACY.txt": ROOT / "PRIVACY.txt",
        "assets/sample.txt": SRC / "assets/sample.txt",
    }
    with ZipFile(APK) as apk:
        names = apk.namelist()
        require(len(names) == len(set(names)), "duplicate archive entries")
        for name, path in expected.items():
            require(apk.read(name) == path.read_bytes(), "missing or modified " + name)
        require({f for f in names if f.startswith("assets/")} == set(expected), "review new assets")
        require("res/xml/data_extraction_rules.xml" in names, "missing backup exclusions")
        require(not any(f.lower().endswith((".jks", ".p12", ".keystore", ".pem", ".key", ".so", ".jar"))
                        or Path(f).name in {"password", ".env"} for f in names), "unexpected packaged file")
    print(f"PASS {package} v{VERSION} ({code}), no declared permissions, signed, aligned, assets verified")
    print(f"SHA-256 {sha(APK)}  {APK.name}")


if __name__ == "__main__":
    audit()
