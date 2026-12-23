# UVC helper teardown receipt (source-only candidate)

The existing CameraHelper release call only posts work to a private HandlerThread. It is not a completion signal. A fixed 750 ms retry delay is therefore not evidence that a busy/stalled camera helper has retired, and a new helper or a reused compositor SurfaceTexture may compete with the retiring session. This dependent candidate extends the source-only MJPEG/PROBE fixes in PR #14. It changes neither the shipped AAR nor the pinned shipping checksum.

The concrete CameraHelper now exposes releaseWithCompletion(ReleaseCallback). The initial release request seals queued-command admission; existing admitted commands precede teardown. State callback delivery is suppressed after the reservation. One release worker attempts both selected-camera cleanup and connection/USB monitor cleanup independently. A separate bounded waiter joins that exact helper command thread, not the UI thread. COMPLETE means both Java cleanup calls returned without observed exceptions, quitSafely was accepted and the command thread exited. Other terminal outcomes distinguish cleanup failure, a rejected Worker Handler, a 10-second worker timeout and interruption. No result is upgraded after timeout. Repeated release registrations observe one immutable result; they do not enqueue a second cleanup. The first release request owns whether the helper releases its selected camera or its whole connection.

This is not a guarantee that physical USB firmware, electrical role, native libusb transfers or separate renderer/listener threads have recovered. The client must keep a retired producer/surface fenced until a COMPLETE receipt, then use fresh attempt identity, fresh surface, current attachment and permission; it must refuse automatic reopen on any other result or absent receipt. A timed-out worker may still be running. The existing public streaming path is not switched here.

Host qualification:
`python3 scripts/test-uvc-release-gate.py` compiles the exact Android-independent Java classes linked by CameraHelper and runs deterministic queue ordering, duplicate/late listeners, exception isolation, two-step cleanup, actual worker join/timeout/failure, interruption and no late-success upgrade cases. CI also preserves all strict two-resolution native replay tests and builds the actual candidate Android AAR, verifies ABI/class contents and reports its digest without publishing/installing it.

Required remaining physical qualification before a new shipping AAR or reconnect route:
- exact integrated candidate installed on the private Moto/Sony hub and DJI camera combination, repeated real MJPEG first frames, teardown receipts and camera replacement on a new SurfaceTexture;
- detach while private receiver remains connected, no stale old-generation frame, monotonic packet timestamps, slate continuity and bounded failed recovery;
- explicit audio routing, permission loss, Stop during open/teardown, stuck worker timeout, repeat reconnect and device heat/battery endurance.

The host tests exercise ordering and observed Java teardown semantics, not the physical USB or renderer timing gates.
