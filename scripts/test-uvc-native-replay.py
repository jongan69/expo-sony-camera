#!/usr/bin/env python3
"""Compile the candidate source's actual parser/control boundaries under sanitizers."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "third_party/UVCAndroid/libuvccamera/src/main/jni/libuvc/src/stream.c"
INTERNAL_HEADER = ROOT / "third_party/UVCAndroid/libuvccamera/src/main/jni/libuvc/include/libuvc/libuvc_internal.h"
EXPECTED_HEADER_SHA = "26cba4112278613978381f62dd7185f5e6982359f27de5b0257cf5db2307bd2c"
EXPECTED_SOURCE_SHA = "69d741b6bd5cddd1c6a54782c205ea331dd16a6d08b9155261a1c5cdb3001b46"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--fixture-size", choices=("1280x720", "1920x1080"), default="1280x720")
    args = parser.parse_args()
    if hashlib.sha256(INTERNAL_HEADER.read_bytes()).hexdigest() != EXPECTED_HEADER_SHA:
        raise SystemExit("Native internal header changed; independently qualify its exact hash.")
    raw = SOURCE.read_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    if digest != EXPECTED_SOURCE_SHA:
        raise SystemExit("Native replay source changed; independently qualify and update its exact hash.")
    source = raw.decode().replace("\r\n", "\n")
    names = ("uvc_error_t uvc_stream_ctrl(", "static int _uvc_stream_params_negotiated(",
             "uvc_error_t uvc_probe_stream_ctrl(", "static int _uvc_use_sony_bulk_mjpeg_fragments(",
             "static void _uvc_discard_standard_mjpeg(", "static void _uvc_standard_mjpeg_transfer_lost(",
             "static uint32_t _uvc_mjpeg_le32(",
             "static void _uvc_process_standard_mjpeg_payload(", "void _uvc_process_payload(")
    functions = "\n\n".join(source[source.index(n):source.index("\n}\n", source.index(n))+3] for n in names)
    print("Candidate source SHA-256", digest, "synthetic fixture", args.fixture_size, flush=True)
    with tempfile.TemporaryDirectory(prefix="uvc-native-replay-") as tmp:
        d = Path(tmp)
        (d / "pinned-functions.inc").write_text(functions)
        fixture = d / "fixture.jpg"
        subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-f", "lavfi", "-i",
            f"testsrc2=size={args.fixture_size}:rate=30", "-frames:v", "1", "-c:v", "mjpeg",
            "-q:v", "3", "-threads", "1", str(fixture)], check=True, timeout=30)
        binary = d / "replay"
        subprocess.run(["cc", "-std=c11", "-g", "-O1", "-Wall", "-Wextra", "-Werror",
            "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-no-pie",
            "-I", str(d), str(ROOT / "scripts/uvc-native-replay.c"), "-o", str(binary)],
            check=True, timeout=45)
        subprocess.run([str(binary), str(fixture)], check=True, timeout=15)


if __name__ == "__main__":
    main()
