# Vendored UVC provenance and security qualification

Status: evidence for [issue #2](https://github.com/jongan69/expo-sony-camera/issues/2), not a security closure or production release approval.

## Exact source inventory

The compared repository snapshot is [25cb2d77f0a93d2d9230fa8eb69abafea8da100d](https://github.com/jongan69/expo-sony-camera/tree/25cb2d77f0a93d2d9230fa8eb69abafea8da100d). Its `third_party/UVCAndroid/UPSTREAM_COMMIT` names the official [UVCAndroid parent fcdae5f9a194e2111d57019176b53470a120415b](https://github.com/shiyinghan/UVCAndroid/tree/fcdae5f9a194e2111d57019176b53470a120415b), Apache-2.0. UVCAndroid's vendored Gradle file declares library version 1.0.13. Compare the complete Git blob and subtree identities below, rooted at `libuvccamera/src/main/jni` in the parent and `third_party/UVCAndroid/libuvccamera/src/main/jni` here. Both recursive tree responses were complete (not truncated).

| Component | Version declared in source | Tracked blobs | Parent subtree | Local subtree | License evidence |
|---|---|---:|---|---|---|
| libuvc | 0.0.6 | 41 | `c6cb41fba097ab2bca2fffab16282c82fde3bd8f` | `1dad5f4422dde5d3d7a3e1c78d4261b595daa259` | BSD-3-Clause text: LICENSE.txt |
| libusb | 1.0.25 (nano 11692) | 204 | `d32f0860d3da0316bfbd4c2c3c041e2289782984` | `d32f0860d3da0316bfbd4c2c3c041e2289782984` | LGPL-2.1 text: COPYING; AUTHORS |
| libjpeg-turbo | 2.1.2 | 519 | `03863b6a0813a54ad90cb97d6c86298f64178d4a` | `03863b6a0813a54ad90cb97d6c86298f64178d4a` | IJG, BSD-3-Clause and zlib: LICENSE.md; README.ijg |
| libyuv | 1840 | 98 | `b0ae177444ab6f818c4848180362308c3e8cfa9c` | `b0ae177444ab6f818c4848180362308c3e8cfa9c` | BSD-style notice and PATENTS reference in headers; standalone LICENSE/PATENTS/AUTHORS absent in vendor parent |
| rapidjson | 0.1 (header comment) | 151 | `b3eb1b5a591b65f9df3b2d2020916bf138896588` | `b3eb1b5a591b65f9df3b2d2020916bf138896588` | MIT notice: license.txt; bundled test dependencies have separate texts |

For libuvc all 41 paths match and exactly one blob differs: `libuvc/src/stream.c`, the documented Sony MJPEG bulk-framing modification. The other four component tree SHAs and each of their included blob SHAs match the upstream UVCAndroid parent exactly. These are precise identities of the shipped **vendored snapshot**; the independent upstream component commit IDs have not been established. A version string alone must not be represented as proof of the component's upstream revision.

Version evidence is in the following files relative to each component: `libuvc/CMakeLists.txt`; `libusb/libusb/version.h; libusb/version_nano.h`; `libjpeg-turbo/CMakeLists.txt`; `libyuv/include/libyuv/version.h`; `rapidjson/include/rapidjson/rapidjson.h`. The actual Android Gradle build uses `externalNativeBuild.ndkBuild`, whose top-level `Android.mk` includes libjpeg-turbo, libyuv, libusb and libuvc; `UVCCamera/Android.mk` includes RapidJSON headers and links those four native libraries. This is evidence of the build configuration, not an independent binary SBOM.

The shipping multi-ABI AAR remains pinned by `android/libs/SHA256SUMS` to `4f12863b00c3410c766e22bcd98d6cf38c145998aff8d43a7cab1f05d0d162d9`. The separately certified arm64 artifact is `9ba6f5607eefa6f6bd51bdec775959cd6849bb06834ea6acb853f10a62beaeca`. These are existing recorded digests, not a new independent AAR rebuild or verification. Neither binary is modified by this inventory.

## Remaining release and security gates

- Identify each independent component upstream commit using reproducible source comparison and record any modifications. Do not infer commit equality from versions or reuse a newer tree's license notices without checking source provenance. In particular recover the historical libyuv license, patent grant, attribution and exact component revision; the matching UVCAndroid parent also omits those standalone files.
- Review the currently reported vendored CodeQL findings and upstream security fixes on the exact component snapshots. Do not dismiss new or existing alerts on the basis of this inventory.
- Refresh or replace the vendor bundle through one reviewed candidate preserving the Sony framing fix and applicable notices, with a complete component SBOM, reproducible hashes and all four ABI builds. Review the actual binary link/dependency graph, not only the source tree.
- Rerun relevant parser and USB lifecycle regressions, sanitizer checks and CodeQL review against the candidate. The existing unpromoted UVC source candidates are useful regression evidence but do not demonstrate the full refresh or in-device behavior.
- Promote a rebuilt AAR only after actual physical Sony/DJI Android tests: permission denial/recovery, preview and frame cadence, stream start, repeated disconnect/replug, teardown/restart and thermal stability. Record exact device/OS/camera/firmware and binary hash. No hardware qualification is claimed here.

Issue #2 remains open until its full criteria are met.
