"""Build and run a separate instrumentation APK on a dedicated Android emulator."""
from pathlib import Path
import sys
import zipfile
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1]))
from build import JDK, TOOLS, PLATFORM, SIGN, OUT, TC, APK, run

if len(sys.argv) != 2 or not sys.argv[1].startswith("emulator-"):
    raise SystemExit("Supply the serial of a dedicated test emulator, e.g. emulator-5572")
adb = str(TC / "platform-tools/adb.exe") if (TC / "platform-tools/adb.exe").exists() else "adb"
device = [adb, "-s", sys.argv[1]]
directory = OUT.parent / "instrument"
if directory.exists():
    shutil.rmtree(directory)
classes = directory / "classes"
classes.mkdir(parents=True)
java = JDK / "bin/java.exe"
run(TOOLS / "aapt2.exe", "link", "-I", PLATFORM, "--manifest", HERE / "AndroidManifest.xml",
    "-o", directory / "test.apk")
run(JDK / "bin/javac.exe", "-encoding", "UTF-8", "-source", "8", "-target", "8", "-bootclasspath",
    f"{PLATFORM};{TOOLS / 'core-lambda-stubs.jar'}", "-classpath", OUT / "classes.jar",
    "-d", classes, HERE / "Smoke.java")
with zipfile.ZipFile(directory / "test.jar", "w") as jar:
    for f in classes.rglob("*.class"):
        jar.write(f, f.relative_to(classes))
run(java, "-cp", TOOLS / "lib/d8.jar", "com.android.tools.r8.D8", "--min-api", "23",
    "--lib", PLATFORM, "--classpath", OUT / "classes.jar", "--output", directory, directory / "test.jar")
with zipfile.ZipFile(directory / "test.apk", "a") as apk:
    apk.write(directory / "classes.dex", "classes.dex")
run(java, "-jar", TOOLS / "lib/apksigner.jar", "sign", "--ks", SIGN / "moye.p12",
    "--ks-pass", "file:" + str(SIGN / "password"), directory / "test.apk")
run(*device, "install", "-r", APK)
run(*device, "install", "-r", directory / "test.apk")
output = subprocess.check_output([*device, "shell", "am", "instrument", "-w",
    "cn.moye.check/cn.moye.reader.Smoke"]).decode("utf-8", "replace")
print(output)
if "ALL CHECKS PASSED" not in output:
    raise SystemExit(1)
