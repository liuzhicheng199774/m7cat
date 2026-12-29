"""Local and CI entry point. Never use the maintainer's keystore or dist/."""
import argparse
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(ROOT / "tests"))

import build
import check_project
import check_release


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--quick", action="store_true", help="repository and JVM tests only")
    mode.add_argument("--setup", action="store_true", help="download missing Windows tools and run all checks")
    args = parser.parse_args()

    check_project.audit()
    subprocess.run([sys.executable, "-m", "unittest", "discover", "-s", "tests", "-p", "test_*.py"],
                   cwd=ROOT, check=True)
    if not args.quick:
        build.prepare_tools(args.setup)
    subprocess.run([sys.executable, ROOT / "tests/run.py"], cwd=ROOT, check=True)
    if args.quick:
        print("PASS quick checks (APK skipped)")
        return

    with TemporaryDirectory(prefix="verify-", dir=ROOT / "build") as directory:
        temp = Path(directory)
        apk = temp / "OfflineReader-test.apk"
        build.build_apk(temp / "apk", apk, temp / "signing")
        if check_release.audit(apk) == check_release.OFFICIAL_CERT:
            raise SystemExit("FAIL expected a disposable signing certificate")
    print("PASS repository, tests and disposable APK (no device tests)")


if __name__ == "__main__":
    main()
