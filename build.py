"""Build the signed standalone APK on Windows. Only the initial tool setup needs the network."""
import argparse
import hashlib
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import zipfile
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parent
TC = ROOT / ".toolchain"
JDK = TC / "jdk17.0.21_1"
TOOLS = TC / "android-14"
PLATFORM = TC / "android-34" / "android.jar"
SRC = ROOT / "app/src/main"
OUT = ROOT / "build/apk"
MANIFEST = SRC / "AndroidManifest.xml"
VERSION = ElementTree.parse(MANIFEST).getroot().attrib["{http://schemas.android.com/apk/res/android}versionName"]
APK = ROOT / f"dist/OfflineReader-{VERSION}.apk"
SIGN = ROOT / ".signing"


def run(*args, **kw):
    subprocess.run([str(arg) for arg in args], check=True, **kw)


def setup(url, digest, test):
    if test.is_file():
        return
    path = TC / url.split("/")[-1]
    if not path.exists():
        run("curl.exe", "-fSL", "--retry", "2", "-o", path, url)
    if sha(path).lower() != digest.lower():
        raise SystemExit(f"Incorrect tool download checksum. Remove {path} before retrying.")
    with zipfile.ZipFile(path) as z:
        z.extractall(TC)
    if not test.is_file():
        raise SystemExit(f"Tool missing after setup: {test}")


def sha(path):
    with path.open("rb") as src:
        h = hashlib.sha256()
        for chunk in iter(lambda: src.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def prepare_tools(download):
    TC.mkdir(exist_ok=True)
    if download:
        setup("https://corretto.aws/downloads/resources/17.0.21.1.2/amazon-corretto-17.0.21.1.2-windows-x64-jdk.zip",
              "2c8f079d861a42574718085186dccd0a15376dd6922f6abd395b4be436d780c2", JDK / "bin/java.exe")
        setup("https://dl.google.com/android/repository/platform-34-ext7_r03.zip",
              "16fdb74c55e59ae3ef52def135aec713508467bd56d7dabcd8c9be31fa8b20f3", PLATFORM)
        setup("https://dl.google.com/android/repository/build-tools_r34-windows.zip",
              "9be665ad74ef22bf0e489b37db465074484df79b95f26d759945d5c25a47b326", TOOLS / "aapt2.exe")
    if not PLATFORM.is_file() or not JDK.is_dir() or not TOOLS.is_dir():
        raise SystemExit("Run python scripts/check.py --setup to install the local tools first.")


def build_apk(out, apk_path, sign):
    java = JDK / "bin/java.exe"
    classes = out / "classes"
    classes.mkdir(parents=True)
    apk_path.parent.mkdir(exist_ok=True)
    run(TOOLS / "aapt2.exe", "compile", "--dir", SRC / "res", "-o", out / "res.zip")
    run(TOOLS / "aapt2.exe", "link", "-I", PLATFORM, "--manifest", MANIFEST,
        "-A", SRC / "assets", "-o", out / "base.apk", out / "res.zip")
    run(JDK / "bin/javac.exe", "-J-Dfile.encoding=UTF-8", "-encoding", "UTF-8", "-source", "8", "-target", "8",
        "-bootclasspath", os.pathsep.join([str(PLATFORM), str(TOOLS / "core-lambda-stubs.jar")]),
        "-d", classes, *sorted((SRC / "java").rglob("*.java")))
    with zipfile.ZipFile(out / "classes.jar", "w") as jar:
        for path in classes.rglob("*.class"):
            jar.write(path, path.relative_to(classes))
    run(java, "-cp", TOOLS / "lib/d8.jar", "com.android.tools.r8.D8", "--release", "--min-api", "23",
        "--lib", PLATFORM, "--output", out, out / "classes.jar")
    with zipfile.ZipFile(out / "base.apk", "a") as apk:
        apk.write(out / "classes.dex", "classes.dex", zipfile.ZIP_DEFLATED)
        for source, asset in [("LICENSE", "LICENSE.txt"), ("NOTICE", "NOTICE.txt"), ("PRIVACY.txt", "PRIVACY.txt")]:
            apk.write(ROOT / source, "assets/" + asset, zipfile.ZIP_DEFLATED)
    run(TOOLS / "zipalign.exe", "-f", "4", out / "base.apk", out / "aligned.apk")
    sign.mkdir(exist_ok=True)
    key, password = sign / "moye.p12", sign / "password"
    if not key.exists() and not password.exists():
        password.write_text(secrets.token_hex(32), encoding="ascii")
        run(JDK / "bin/keytool.exe", "-J-Dfile.encoding=UTF-8", "-genkeypair", "-alias", "moye", "-storetype", "PKCS12",
            "-keystore", key, "-storepass:file", password, "-keyalg", "RSA", "-keysize", "3072",
            "-validity", "12000", "-dname", "CN=Moye Local Reader")
    if not key.is_file() or not password.is_file():
        raise SystemExit("Incomplete signing directory. Restore the original local signing files.")
    signer = [java, "-jar", TOOLS / "lib/apksigner.jar"]
    run(*signer, "sign", "--ks", key, "--ks-pass", "file:" + str(password), "--v4-signing-enabled",
        "false", "--out", apk_path, out / "aligned.apk")
    run(*signer, "verify", "--verbose", apk_path)
    run(TOOLS / "aapt.exe", "dump", "permissions", apk_path)
    run(TOOLS / "zipalign.exe", "-c", "4", apk_path)
    print(f"{apk_path}\nSHA-256 {sha(apk_path)}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--setup", action="store_true", help="fetch missing Windows build tools")
    args = parser.parse_args()
    prepare_tools(args.setup)
    if OUT.exists():
        shutil.rmtree(OUT)
    build_apk(OUT, APK, SIGN)


if __name__ == "__main__":
    main()
