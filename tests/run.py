"""Run the offline Java checks in a clean, disposable library under build/."""

import os
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory

from fixtures import BUILD, FIXTURES, generate


ROOT = BUILD.parent
SOURCE = ROOT / "app" / "src" / "main" / "java"


def jdk_bin():
    exe = "javac.exe" if os.name == "nt" else "javac"
    for jdk in sorted((ROOT / ".toolchain").glob("jdk*")):
        if (jdk / "bin" / exe).is_file():
            return jdk / "bin"
    if os.environ.get("JAVA_HOME"):
        return Path(os.environ["JAVA_HOME"]) / "bin"
    javac = shutil.which("javac")
    if javac:
        return Path(javac).parent
    raise SystemExit("A JDK is required. Set JAVA_HOME or use the project build first.")


if __name__ == "__main__":
    generate()
    tools = jdk_bin()
    with TemporaryDirectory(dir=BUILD) as tmp:
        subprocess.run([tools / "javac", "-J-Dfile.encoding=UTF-8", "--release", "8", "-encoding", "UTF-8",
                        "-d", tmp, "-sourcepath", SOURCE, ROOT / "tests" / "ImportTests.java",
                        ROOT / "tests" / "GestureTests.java", ROOT / "tests" / "ScrollTests.java"],
                       check=True)
        subprocess.run([tools / "java", "-cp", tmp, "cn.moye.reader.GestureTests"], check=True)
        subprocess.run([tools / "java", "-cp", tmp, "cn.moye.reader.ScrollTests"], check=True)
        subprocess.run([tools / "java", "-Xmx96m", "-Dfile.encoding=UTF-8", "-cp", tmp,
                        "cn.moye.reader.ImportTests", FIXTURES, tmp], check=True)
