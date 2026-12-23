# Sony UVCAndroid fork

This vendored tree is derived from UVCAndroid commit
fcdae5f9a194e2111d57019176b53470a120415b.

## Local modification

libuvccamera/src/main/jni/libuvc/src/stream.c contains the Sony MJPEG framing fix
physically proven with an ILCE-6700 on Android. Android USB Host splits large bulk
payloads into 16,384-byte reads. The modified parser:

- synchronizes MJPEG assembly on JPEG SOI (FF D8);
- discards bytes until a complete frame begins;
- treats subsequent USB reads as continuation bytes while a JPEG is active;
- ignores premature UVC EOF flags for an active split MJPEG frame;
- publishes only when JPEG EOI (FF D9) is present.

The original upstream source, history identity, and Apache-2.0 license are preserved in
this directory. UPSTREAM_COMMIT records the exact base revision.

Use npm run build:uvc-aar from the package root. The script builds every Android ABI,
verifies the result, installs the AAR consumed by the Expo module, and regenerates
android/libs/SHA256SUMS.

## Source-only recovery and standard payload candidate

This draft changes source, not the shipping AAR. It checks both PROBE transfer
results, preserves the physically observed Sony USB2 high-speed bulk 720p MJPEG
raw-fragment path using an explicit VID/transfer/mode/link selector, and handles
proper generic UVC MJPEG payload boundaries separately. In the standard path,
each negotiated bulk transfer or isochronous packet starts with its own header;
FID changes discard incomplete samples, valid EOF and exact SOI/EOI are required,
and malformed/error/lost/overflow payloads invalidate that sample. No generic
header is guessed from JPEG entropy. A failed cached descriptor lookup defaults
to standard framing; no product ID is fabricated.

Run `python3 scripts/test-uvc-native-replay.py` and
`python3 scripts/test-uvc-native-replay.py --fixture-size 1920x1080` from the
repository root (FFmpeg, cc, ASan/UBSan). Exact source and internal header hashes
are checked. Both generated JPEG dimensions exercise identical native
control and framing cases; neither is a camera descriptor or claimed DJI codec.
The harness mocks the publication and control transport boundaries; it does
not exercise actual libusb completion ordering, cameras/firmware, Android
USB roles, media decoding, or a real broadcast. Candidate NDK build and
physical Sony/DJI private receiver tests are mandatory before replacing the AAR.
