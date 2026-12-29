"""Check published paths, local Markdown references and offline Android defaults."""
from pathlib import Path, PurePosixPath
import posixpath
import re
import subprocess
from urllib.parse import unquote, urlsplit
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = "app/src/main/AndroidManifest.xml"
ANDROID = "{http://schemas.android.com/apk/res/android}"
PRIVATE = {".signing", ".toolchain", "build", "dist", ".env", "password", "local.properties",
           "keystore.properties", "signing.properties"}
SUFFIXES = {".jks", ".keystore", ".p12", ".pfx", ".bundle", ".apk", ".pem", ".key", ".idsig", ".der"}
SECRETS = re.compile(rb"-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----|gh[pousr]_[0-9A-Za-z]{36,}|github_pat_[0-9A-Za-z_]{40,}")


def private_file(name):
    path = PurePosixPath(name.lower())
    return bool(PRIVATE.intersection(path.parts) or path.suffix in SUFFIXES or path.name.startswith(".env."))


def check_manifest(manifest):
    if manifest.get("package") != "cn.moye.reader":
        yield "review change to the Android application ID"
    if any(tag.tag.startswith("uses-permission") for tag in manifest):
        yield "unexpected Android permission"
    app = manifest.find("application")
    for key in ("allowBackup", "fullBackupContent", "usesCleartextTraffic"):
        if app is None or app.get(ANDROID + key) != "false":
            yield f"expected android:{key} to remain false"


def missing_links(name, content, files):
    # Inline links and screenshots used by this project. No network or anchor checks.
    for url in re.findall(r"\]\(([^()\s]+)\)", content):
        link = urlsplit(url)
        if link.scheme or link.netloc or not link.path:
            continue
        target = posixpath.normpath(posixpath.join(posixpath.dirname(name), unquote(link.path)))
        if target not in files and not any(f.startswith(target + "/") for f in files):
            yield target


def audit():
    names = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode("utf-8")
    files = set(names.rstrip("\0").split("\0"))
    errors = list(check_manifest(ElementTree.parse(ROOT / MANIFEST).getroot()))
    for name in sorted(files):
        path = ROOT / name
        if private_file(name):
            errors.append(f"private or generated path tracked: {name}")
            continue
        if not path.is_file() or path.is_symlink():
            errors.append(f"missing or non-regular file: {name}")
            continue
        data = path.read_bytes()
        if SECRETS.search(data):
            errors.append(f"possible credential in {name}")
        if name.endswith(".md"):
            content = data.decode("utf-8")
            errors.extend(f"{name}: untracked link target {target}" for target in missing_links(name, content, files))
            if name.startswith(".agents/skills/") and name.endswith("/SKILL.md"):
                skill = path.parent.name
                if not content.startswith(f"---\nname: {skill}\ndescription: ") or "\n---\n" not in content:
                    errors.append(f"check skill metadata: {name}")
    if errors:
        raise SystemExit("\n".join("FAIL " + message for message in errors))
    print(f"PASS project checks ({len(files)} tracked files)", flush=True)


if __name__ == "__main__":
    audit()
