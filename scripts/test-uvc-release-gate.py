#!/usr/bin/env python3
"""Compile and test the exact CameraHelper release gate (no Android or hardware)."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "third_party/UVCAndroid/libuvccamera/src/main/java/com/herohan/uvcapp"
with tempfile.TemporaryDirectory(prefix="uvc-release-gate-") as build:
    subprocess.run(["javac", "--release", "8", "-d", build,
                    str(SRC / "CameraReleaseResult.java"),
                    str(SRC / "CameraReleaseGate.java"),
                    str(ROOT / "scripts/CameraReleaseGateTest.java")], check=True)
    subprocess.run(["java", "-ea", "-cp", build, "com.herohan.uvcapp.CameraReleaseGateTest"],
                   check=True, timeout=30)
