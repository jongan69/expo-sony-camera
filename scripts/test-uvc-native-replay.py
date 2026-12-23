#!/usr/bin/env python3
"""Compile the candidate source's actual parser/control boundaries under sanitizers."""
import hashlib
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "third_party/UVCAndroid/libuvccamera/src/main/jni/libuvc/src/stream.c"
EXPECTED_SOURCE_SHA = "6c96fe17f8edf825f1fb72dffe976955e4a049c90d60ca9eaf6cb1521b6d469c"


def main():
    raw = SOURCE.read_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    if digest != EXPECTED_SOURCE_SHA:
        raise SystemExit("Native replay source changed; independently qualify and update its exact hash.")
    source = raw.decode().replace("\r\n", "\n")
    names = ("uvc_error_t uvc_stream_ctrl(", "static int _uvc_stream_params_negotiated(",
             "uvc_error_t uvc_probe_stream_ctrl(", "void _uvc_process_payload(")
    functions = "\n\n".join(source[source.index(n):source.index("\n}\n", source.index(n))+3] for n in names)
    print("Candidate source SHA-256", digest, flush=True)
    with tempfile.TemporaryDirectory(prefix="uvc-native-replay-") as tmp:
        d = Path(tmp)
        (d / "pinned-functions.inc").write_text(functions)
        fixture = d / "fixture.jpg"
        subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-f", "lavfi", "-i",
            "testsrc2=size=1280x720:rate=30", "-frames:v", "1", "-c:v", "mjpeg",
            "-q:v", "3", "-threads", "1", str(fixture)], check=True, timeout=30)
        binary = d / "replay"
        subprocess.run(["cc", "-std=c11", "-g", "-O1", "-Wall", "-Wextra", "-Werror",
            "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-no-pie",
            "-I", str(d), str(ROOT / "scripts/uvc-native-replay.c"), "-o", str(binary)],
            check=True, timeout=45)
        subprocess.run([str(binary), str(fixture)], check=True, timeout=15)


if __name__ == "__main__":
    main()
