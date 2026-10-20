#!/usr/bin/env python3
"""Run every backend test against a disposable, loopback-only MongoDB."""

import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
MONGO_PROPERTIES = (
    "group.patient.mongoUri", "members.report.mongoUri", "patients.report.mongoUri",
    "trips.report.mongoUri", "pharmacy.mongoUri", "backend.mongoUri",
)


def run():
    env = os.environ.copy()
    if not env.get("JAVA_HOME"):
        for candidate in ("/usr/lib/jvm/java-11-openjdk-amd64", "/usr/lib/jvm/java-11-openjdk"):
            if Path(candidate, "bin/java").is_file():
                env["JAVA_HOME"] = candidate
                break
    java = str(Path(env["JAVA_HOME"], "bin/java")) if env.get("JAVA_HOME") else shutil.which("java")
    if not java:
        raise RuntimeError("Install JDK 11 and set JAVA_HOME.")
    version = subprocess.run([java, "-version"], capture_output=True, text=True, check=True)
    if 'version "11.' not in version.stderr + version.stdout:
        raise RuntimeError("This project's Lombok compiler requires JDK 11; set JAVA_HOME to JDK 11.")
    if env.get("JAVA_HOME"):
        env["PATH"] = str(Path(env["JAVA_HOME"], "bin")) + os.pathsep + env.get("PATH", "")
    mongod = shutil.which(env.get("MONGOD_BIN", "mongod"))
    if not mongod:
        raise RuntimeError("Install mongod or set MONGOD_BIN to its executable path.")
    maven = shutil.which("mvn") or str(ROOT / "mvnw")

    with tempfile.TemporaryDirectory(prefix="jahadi-backend-tests-") as temp:
        temp = Path(temp)
        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        log = temp / "mongo.log"
        with (temp / "startup.log").open("w") as startup:
            mongo = subprocess.Popen([
                mongod, "--dbpath", str(temp), "--bind_ip", "127.0.0.1",
                "--port", str(port), "--nounixsocket", "--logpath", str(log),
            ], stdout=startup, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 30
            while True:
                if mongo.poll() is not None:
                    details = log.read_text() if log.exists() else (temp / "startup.log").read_text()
                    raise RuntimeError("Temporary MongoDB failed to start:\n" + details[-6000:])
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=0.2):
                        break
                except OSError:
                    if time.monotonic() >= deadline:
                        raise RuntimeError("Temporary MongoDB did not become ready within 30 seconds.")
                    time.sleep(0.1)
            uri = f"mongodb://127.0.0.1:{port}"
            print(f"Running backend tests with JDK 11 and disposable MongoDB on port {port}.", flush=True)
            command = [maven, "-B", "-ntp", "clean", "test", *sys.argv[1:]]
            command.extend(f"-D{prop}={uri}" for prop in MONGO_PROPERTIES)
            result = subprocess.run(command, cwd=ROOT, env=env)
            if result.returncode:
                return result.returncode
            reports = list((ROOT / "target/surefire-reports").glob("TEST-*.xml"))
            if not reports:
                raise RuntimeError("No Surefire test reports were generated.")
            totals = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
            for report in reports:
                suite = ET.parse(report).getroot()
                for key in totals:
                    totals[key] += int(suite.get(key, "0"))
            print("Backend results: " + ", ".join(f"{value} {key}" for key, value in totals.items()), flush=True)
            if totals["tests"] == 0 or any(totals[key] for key in ("failures", "errors", "skipped")):
                raise RuntimeError("The full backend run requires passing tests with no skipped suites.")
            return 0
        finally:
            if mongo.poll() is None:
                mongo.terminate()
                try:
                    mongo.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    mongo.kill()
                    mongo.wait()


if __name__ == "__main__":
    try:
        sys.exit(run())
    except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f"Backend test setup failed: {error}", file=sys.stderr)
        sys.exit(1)
