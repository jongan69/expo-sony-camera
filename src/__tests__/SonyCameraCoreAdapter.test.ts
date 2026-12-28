import type { SonyCameraState, SonyPhoto } from '../SonyCamera.types';
import {
  createSonyCameraCorePlugin,
  mapSonyCapabilities,
  mapSonyState,
  normalizeSonyError,
} from '../camera-core/SonyCameraCoreAdapter';
import type { SonyCameraNativePort } from '../camera-core/SonyCameraCoreAdapter';

describe('Sony Camera Core adapter', () => {
  it('maps native lifecycle states without exposing protocol states', () => {
    expect(mapSonyState('streaming')).toBe('previewing');
    expect(mapSonyState('discovering')).toBe('connecting');
    expect(mapSonyState('reconnecting')).toBe('reconnecting');
    expect(mapSonyState('unsupported')).toBe('error');
  });

  it('does not promote advertised but unimplemented native APIs', () => {
    const capabilities = mapSonyCapabilities(
      {
        protocols: ['sony_camera_control_ptp2'],
        transports: ['usb'],
        connectionModes: ['usb'],
        categories: ['live_view', 'still_capture', 'movie', 'media'],
        features: {
          liveView: true,
          stillCapture: true,
          halfPress: true,
          touchFocus: true,
          properties: true,
          movieRecording: true,
          mediaBrowser: true,
        },
      },
      false
    );

    expect(capabilities.preview.supported).toBe(true);
    expect(capabilities.preview.touchFocus).toBe(false);
    expect(capabilities.stillCapture.supported).toBe(true);
    expect(capabilities.stillCapture.halfPress).toBe(true);
    expect(capabilities.video.supported).toBe(false);
    expect(capabilities.properties.readable).toBe(false);
    expect(capabilities.media.browse).toBe(false);
  });

  it('marks an uncertain capture timeout as retryable with unknown operation state', () => {
    expect(normalizeSonyError(new Error('capture timeout'), 'capture_photo')).toMatchObject({
      code: 'operation_timeout',
      retryable: true,
      operationStateKnown: false,
    });
  });
});

describe('Sony Camera Core command admission and results', () => {
  const state: SonyCameraState = {
    state: 'ready',
    device: {
      vendorId: 1356,
      productId: 1,
      deviceName: 'test-camera',
      model: 'test-camera',
      protocol: 'sony_camera_control_ptp2',
      transport: 'usb',
    },
  };
  const photo: SonyPhoto = {
    uri: 'file:///test.jpg',
    fileName: 'test.jpg',
    width: 100,
    height: 100,
    mimeType: 'image/jpeg',
  };
  async function setup() {
    const port: SonyCameraNativePort = {
      getState: jest.fn(() => state),
      connect: jest.fn(async () => state),
      disconnect: jest.fn(async () => ({ state: 'disconnected' as const })),
      startLiveView: jest.fn(async () => state),
      stopLiveView: jest.fn(async () => state),
      capturePhoto: jest.fn(async () => photo),
      capturePreviewFrame: jest.fn(async () => photo),
      focusAt: jest.fn(async () => ({ status: 'focused' as const })),
      getDiagnostics: jest.fn(() => ({ entries: [] })),
      clearDiagnostics: jest.fn(),
      addListener: jest.fn(() => ({ remove: jest.fn() })),
    };
    const session = await createSonyCameraCorePlugin(port).connect();
    return { port, session };
  }

  it.each(['capture_photo', 'capture_preview_frame'] as const)(
    'normalizes asynchronous rejection and emits exactly one failure for %s',
    async (type) => {
      const { port, session } = await setup();
      const nativeCapture = type === 'capture_photo' ? port.capturePhoto : port.capturePreviewFrame;
      jest.mocked(nativeCapture).mockRejectedValueOnce(new Error('capture timeout'));
      const observer = jest.fn();
      session.subscribe(observer);
      await expect(session.execute({ type, operationId: 'test-op' })).resolves.toMatchObject({
        ok: false,
        commandType: type,
        error: { code: 'operation_timeout', operationStateKnown: type !== 'capture_photo' },
      });
      expect(observer).toHaveBeenCalledTimes(1);
      expect(observer).toHaveBeenCalledWith(
        expect.objectContaining({ eventType: 'camera.operation.failed.v1', operationId: 'test-op' })
      );
      expect(nativeCapture).toHaveBeenCalledTimes(1);
    }
  );

  it.each([NaN, Infinity, -Infinity, -0.01, 1.01])(
    'rejects invalid focus coordinate %p without calling native',
    async (x) => {
      const { port, session } = await setup();
      await expect(
        session.execute({
          type: 'focus',
          operationId: 'focus',
          point: { x, y: 0.5 },
          mode: 'auto',
        })
      ).resolves.toMatchObject({ ok: false });
      expect(port.focusAt).not.toHaveBeenCalled();
    }
  );

  it('does not misreport successful capture when an observer throws', async () => {
    const { port, session } = await setup();
    const warning = jest.spyOn(console, 'warn').mockImplementation(() => {});
    const next = jest.fn();
    session.subscribe(() => {
      throw new Error('application observer');
    });
    session.subscribe(next);
    try {
      await expect(
        session.execute({ type: 'capture_photo', operationId: 'real-shutter' })
      ).resolves.toMatchObject({ ok: true, asset: { localUri: photo.uri } });
      expect(port.capturePhoto).toHaveBeenCalledTimes(1);
      expect(next).toHaveBeenCalledTimes(1);
      expect(next).toHaveBeenCalledWith(
        expect.objectContaining({
          eventType: 'camera.capture.completed.v1',
        })
      );
      expect(warning).toHaveBeenCalledTimes(1);
    } finally {
      warning.mockRestore();
    }
  });
});
