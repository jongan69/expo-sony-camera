# expo-sony-camera — Sony camera control for Expo and React Native

Build a mobile app that talks to a Sony camera with Expo and React Native. This Expo
native module provides Sony camera control, tethered shooting, remote shutter capture,
native JPEG live view, and captured-image transfer for Android and iOS apps.
It also provides direct Android USB Video Class (UVC) preview for cameras such as the
Sony a6700 in **USB Streaming** mode.

It is designed for developers building a Sony Alpha camera app, Sony remote-camera
workflow, mobile product-photography tool, camera monitor, remote shutter, or camera
capture integration without writing the Android Kotlin and iOS Swift bridge from
scratch. The package uses Sony Camera Remote Command-compatible PTP transports and
Sony ScalarWebAPI where the active camera advertises those capabilities.

This package is experimental (`0.x`). It contains native protocol work for:

- Android USB Camera Control PTP2
- Android direct USB UVC/MJPEG streaming
- Android Sony ScalarWebAPI over Wi-Fi Direct
- iOS wired Camera Control PTP2 through ImageCaptureCore
- iOS external-camera streaming through AVFoundation (source implementation; physical
  a6700 certification pending)

Tested protocol terminology and camera families include Sony A7 III (`ILCE-7M3`), Sony
a6700 (`ILCE-6700`), Camera Control PTP2, PTP/IP, PTP3, ScalarWebAPI, USB PTP camera,
Wi-Fi Direct camera, Sony Alpha live view, remote shutter, and JPEG capture. PTP3 is
documented as a roadmap adapter, not a supported `0.1.x` transport.

Support is capability-driven. A camera model name alone is not treated as proof of
protocol support, and a successful package build is not hardware certification.

**Building a commercial camera-connected mobile app?** If your team needs help with
an Expo native-module integration, Android USB/UVC preview, Sony remote capture,
or a compatibility investigation, you can [contact Jonathan Gan about paid engineering
work](mailto:jongan.engineering@outlook.com?subject=Camera%20integration%20inquiry). Include your camera model and firmware, host
phone/OS, Expo version, target transport, and the intended workflow. Scope and
hardware validation are agreed before implementation. The library remains MIT;
no paid support is required for using it. For public bugs or documentation issues,
use the [GitHub issue tracker](https://github.com/jongan69/expo-sony-camera/issues).

## What works today

| Capability                      | Android USB PTP2              | Android ScalarWebAPI                                     | iOS wired PTP2                       |
| ------------------------------- | ----------------------------- | -------------------------------------------------------- | ------------------------------------ |
| Detect/connect                  | Implemented                   | Implemented for known Wi-Fi Direct addresses             | Implemented through ImageCaptureCore |
| Native JPEG live view           | Implemented                   | Implemented                                              | Implemented                          |
| App-triggered still capture     | Implemented                   | Implemented when `actTakePicture` is advertised          | Implemented                          |
| Transfer captured JPEG          | Implemented                   | Implemented                                              | Implemented                          |
| Camera-body shutter import      | Implemented by polling `D215` | Not implemented                                          | Implemented by polling `D215`        |
| Half-press/focus before capture | Implemented                   | Implemented when advertised                              | Implemented                          |
| Coordinate tap-to-focus         | Not implemented               | Implemented only when `setTouchAFPosition` is advertised | Not implemented                      |
| Automatic reconnect             | Experimental                  | Bounded reconnect implemented                            | Experimental                         |

“Implemented” means the code path exists. It does not mean every camera, firmware,
phone, cable, or network path is certified. See the
[support matrix](./docs/SUPPORT_MATRIX.md) for evidence and limitations.

## Who should use this

This package is for an Expo or React Native developer who needs to:

- connect an Android phone to a Sony camera over USB and Camera Control PTP2;
- use Sony ScalarWebAPI over a camera's Wi-Fi Direct network;
- render a Sony camera live view inside a native mobile app;
- trigger a Sony camera shutter from a phone;
- transfer Sony camera JPEGs into a React Native or Expo photo workflow;
- build a Sony Alpha tethered-shooting, remote-monitor, product-photography, or camera
  control app with a reusable native module.

It is not a browser camera API or a promise of universal Sony camera compatibility.
UVC streaming and remote camera control are separate module surfaces because USB
Streaming mode does not expose the PTP remote-control interface.

## Installation

```bash
npx expo install expo-sony-camera
```

Then add the package to the app's Expo plugins:

```json
{
  "expo": {
    "plugins": ["expo-sony-camera"]
  }
}
```

Create a development build after installing because this package contains native code.

## Example

The [`example/`](./example) directory is a small Expo app that exercises connection,
live view, and still capture. To run it on Android, start in the repository root with a connected device or emulator.

```bash
npm ci
npm run build
cd example
npm ci
npx expo run:android
```

The example is intentionally not a full camera application. It demonstrates the module
surface that another Expo app can build on top of.

## JavaScript API

```tsx
import SonyCamera, { SonyCameraView } from 'expo-sony-camera';

const state = SonyCamera?.getState();
await SonyCamera?.connect();
await SonyCamera?.startLiveView();
const photo = await SonyCamera?.capturePhoto();
await SonyCamera?.stopLiveView();
await SonyCamera?.disconnect();

<SonyCameraView active style={{ flex: 1 }} />;
```

Direct USB streaming uses the separate UVC surface:

```tsx
import { SonyUsbStreaming, SonyUsbStreamingView } from 'expo-sony-camera';

await SonyUsbStreaming?.startStreaming();
<SonyUsbStreamingView active style={{ flex: 1 }} />;
```

On a Sony a6700, select `USB Connection Mode > USB Streaming`, set `USB Power Supply`
to `Off`, connect directly with a data-capable USB-C cable, and wait for the camera to
show `Streaming: Output`. See [USB streaming](./docs/USB_STREAMING.md).

The module emits `onStateChanged`, `onDeviceAttached`, and `onPhotoCaptured` events.
On web, the module is unavailable and the view renders nothing.

`focusAt(x, y, viewWidth, viewHeight)` currently exists only on Android and succeeds
only when the active ScalarWebAPI camera advertises coordinate touch focus. Callers
must handle `unsupported`; the module does not pretend that center-focus is coordinate
focus. `SonyConnectOptions` and the candidate/capability types reserve the future
protocol-selection contract. Android now applies transport/protocol preference hints
when they are requested; iOS remains USB PTP2-only in this release and rejects
unsupported transport/protocol preferences explicitly.

## Documentation

- [Public API](./docs/API.md)
- [Architecture](./docs/ARCHITECTURE.md)
- [Camera Core adapter and migration](./docs/CAMERA_CORE_ADAPTER.md)
- [Protocol findings and design constraints](./docs/PROTOCOL_FINDINGS.md)
- [Support matrix and evidence levels](./docs/SUPPORT_MATRIX.md)
- [Capability and PTP3 roadmap](./docs/ROADMAP.md)
- [Physical hardware validation](./docs/HARDWARE_VALIDATION.md)
- [Releasing to NPM](./docs/RELEASING.md)
- [USB streaming setup, architecture, and evidence](./docs/USB_STREAMING.md)
- [Production readiness gates](./docs/PRODUCTION_READINESS.md)

## Camera setup

For USB PTP2, enable the camera's PC Remote mode, return to the normal shooting screen,
and use a data-capable USB connection. Android requires USB host support and camera
permission. iOS requires the host app to be open and ImageCaptureCore to expose PTP
command pass-through for the attached camera.

For ScalarWebAPI, connect the phone to the camera's Wi-Fi Direct network before opening
the example app. The camera must expose the documented ScalarWebAPI descriptor and live
view endpoint. Android discovery uses SSDP multicast (`urn:schemas-sony-com:service:ScalarWebAPI:1`)
and falls back to the fixed Wi-Fi Direct addresses `192.168.122.1` and `192.168.0.1`.

> **Android cleartext traffic:** The library manifest sets `android:usesCleartextTraffic="true"`.
> This is required because Sony camera Wi-Fi networks do not provide HTTPS. The setting is
> scoped to the library; it does not affect other network traffic in the host app.

## Development

Use Node.js 22 and npm. The package and example each have a lockfile. Run the
following from the repository root to check both dependency trees.

```bash
npm ci
npm run sync-version:check
npm run build
npm run lint
npm run format:check
npm test
npm --prefix example ci
npm --prefix example run typecheck
npm run test:fingerprint
npm pack --dry-run
```

The package tests check build and test process failures as well as the
JavaScript API. The fingerprint regression check requires both installs.
The packaging command lists the files that would ship without publishing.

For the Android codec tests, install JDK 17 and configure the Android SDK.
From the repository root, run the Gradle wrapper in the example project.

```bash
cd example/android
./gradlew --no-daemon :expo-sony-camera:testDebugUnitTest
```

On Windows, use `gradlew.bat` in place of `./gradlew`.

The Android unit tests cover the PTP container and JPEG codec. Sustained live view,
capture, reconnect, camera power-off, cable removal, and permission recovery require
physical-device tests and are not claimed by the automated suite.

## Scope and limitations

- Wireless PTP3 is not implemented yet.
- iOS wireless transports are not implemented yet.
- Camera property control, movie control, and media browsing are not part of the first
  public API.
- PTP live view and UVC streaming are independent paths. PTP provides camera control;
  UVC provides a continuous video feed while the camera is in USB Streaming mode.
- Android UVC is physically proven on one arm64 Samsung/a6700 combination. Other ABIs,
  phones, firmware versions, USB audio capture, encoding, and network publishing remain
  explicit release gates.
- The module cannot add a control that a camera/firmware/mode does not advertise.
- The module does not bypass pairing, network permissions, camera licensing, or Sony's
  per-model command compatibility.
- Sony SDK binaries and proprietary sample code are not bundled.
- Sony announced in Camera Remote Command 2.02.00 that Camera Control PTP2 commands may
  become unavailable on some models from 2027 and are not recommended for new support
  without checking the supplied compatibility materials. See
  [Sony Camera Remote Command](https://support.d-imaging.sony.co.jp/app/cameraremotecommand/en/index.html).
- Review Sony's current documentation, model/firmware compatibility, application
  process, and license terms before shipping a product built on this module.

## License

MIT. See [LICENSE](./LICENSE).
