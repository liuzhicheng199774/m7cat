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


def file_errors(name, data, files, prefix=""):
    if SECRETS.search(data):
        yield f"possible credential in {prefix}{name}"
    if name == MANIFEST:
        yield from check_manifest(ElementTree.fromstring(data))
    if name.endswith(".md"):
        content = data.decode("utf-8")
        for target in missing_links(name, content, files):
            yield f"{prefix}{name}: untracked link target {target}"
        if name.startswith(".agents/skills/") and name.endswith("/SKILL.md"):
            skill = PurePosixPath(name).parent.name
            if not content.startswith(f"---\nname: {skill}\ndescription: ") or "\n---\n" not in content:
                yield f"check skill metadata: {prefix}{name}"


def audit(root=ROOT):
    def paths(*args):
        names = subprocess.check_output(["git", *args, "-z"], cwd=root).decode("utf-8")
        return set(filter(None, names.split("\0")))

    files = paths("ls-files")
    errors = [] if MANIFEST in files else ["missing tracked Android manifest"]
    # Inspect both versions of partially staged files before they reach a public remote.
    partial = paths("ls-files", "--modified") & paths("diff", "--cached", "--name-only", "--no-renames")
    for name in sorted(files):
        path = root / name
        if private_file(name):
            errors.append(f"private or generated path tracked: {name}")
            continue
        if not path.is_file() or path.is_symlink():
            errors.append(f"missing or non-regular file: {name}")
            continue
        errors.extend(file_errors(name, path.read_bytes(), files))
        if name in partial:
            staged = subprocess.check_output(["git", "cat-file", "blob", ":" + name], cwd=root)
            errors.extend(file_errors(name, staged, files, "staged "))
    if errors:
        raise SystemExit("\n".join("FAIL " + message for message in errors))
    print(f"PASS project checks ({len(files)} tracked files)", flush=True)


if __name__ == "__main__":
    audit()
