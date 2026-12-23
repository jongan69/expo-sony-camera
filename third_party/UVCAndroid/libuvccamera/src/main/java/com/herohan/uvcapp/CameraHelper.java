package com.herohan.uvcapp;

import static com.herohan.uvcapp.ImageCapture.ERROR_CAMERA_CLOSED;
import static com.herohan.uvcapp.ImageCapture.ERROR_UNKNOWN;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import com.herohan.uvcapp.utils.Watchdog;
import com.serenegiant.usb.Format;
import com.serenegiant.usb.IButtonCallback;
import com.serenegiant.usb.IFrameCallback;
import com.serenegiant.usb.Size;
import com.serenegiant.usb.UVCControl;
import com.serenegiant.usb.UVCParam;
import com.serenegiant.utils.UVCUtils;
import com.serenegiant.uvccamera.BuildConfig;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class CameraHelper implements ICameraHelper {
    private static final boolean DEBUG = BuildConfig.DEBUG;
    private static final String TAG = CameraHelper.class.getSimpleName();

    protected final WeakReference<Context> mWeakContext;

    private HandlerThread mAsyncHandlerThread;
    private Handler mAsyncHandler;
    private final CameraReleaseGate mReleaseGate = new CameraReleaseGate();
    private static final long RELEASE_TIMEOUT_MS = 10_000L;

    private Handler mMainHandler = new Handler(Looper.getMainLooper());

    protected ICameraConnection mService;
    protected StateCallback mCallbackWrapper;

    private UsbDevice mUsbDevice;
    private final WeakHashMap<UsbDevice, Object> mDetachedDeviceMap = new WeakHashMap<>();

    private CameraPreviewConfig mCameraPreviewConfig = new CameraPreviewConfig();
    private ImageCaptureConfig mImageCaptureConfig = new ImageCaptureConfig();
    private VideoCaptureConfig mVideoCaptureConfig = new VideoCaptureConfig();

    public CameraHelper() {
        if (DEBUG) Log.d(TAG, "Constructor:");
        mWeakContext = new WeakReference<Context>(UVCUtils.getApplication());

        mAsyncHandlerThread = new HandlerThread(TAG);
        mAsyncHandlerThread.start();
        mAsyncHandler = new Handler(mAsyncHandlerThread.getLooper());
//        Watchdog.getInstance().addThread(mAsyncHandler);

        mService = CameraConnectionService.getInstance().newConnection();
    }

    @Override
    public void setStateCallback(StateCallback callback) {
        if (mReleaseGate.isRequested()) return;
        if (callback != null) {
            mCallbackWrapper = new StateCallbackWrapper(callback);
            registerCallback();
        } else {
            unregisterCallback();
            mCallbackWrapper = null;
        }
    }

    @Override
    public List<UsbDevice> getDeviceList() {
        if (DEBUG) Log.d(TAG, "getDeviceList:");
        if (mService != null) {
            try {
                return mService.getDeviceList();
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "getDeviceList:", e);
            }
        }
        return null;
    }

    private boolean isDetached(UsbDevice usbDevice) {
        synchronized (mDetachedDeviceMap) {
            return mDetachedDeviceMap.containsKey(usbDevice);
        }
    }

    private boolean postIfOpen(Runnable command) {
        return mReleaseGate.enqueueIfOpen(() -> mAsyncHandler.post(command));
    }

    @Override
    public void selectDevice(final UsbDevice device) {
        if (DEBUG)
            Log.d(TAG, "selectDevice:device=" + (device != null ? device.getDeviceName() : null) + " " + this);
        postIfOpen(() -> {
            if (mService != null && !isDetached(device)) {
                mUsbDevice = device;
                try {
                    mService.selectDevice(device);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "selectDevice:", e);
                }
            }
        });
    }

    @Override
    public List<Format> getSupportedFormatList() {
        if (DEBUG) Log.d(TAG, "getSupportedFormatList:");
        if (mService != null && mUsbDevice != null) {
            try {
                return mService.getSupportedFormatList(mUsbDevice);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "getSupportedFormatList:", e);
            }
        }
        return null;
    }

    @Override
    public List<Size> getSupportedSizeList() {
        if (DEBUG) Log.d(TAG, "getSupportedSizeList:");
        if (mService != null && mUsbDevice != null) {
            try {
                return mService.getSupportedSizeList(mUsbDevice);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "getSupportedSizeList:", e);
            }
        }
        return null;
    }

    @Override
    public Size getPreviewSize() {
        if (DEBUG) Log.d(TAG, "getPreviewSize:");
        if (mService != null && mUsbDevice != null) {
            try {
                return mService.getPreviewSize(mUsbDevice);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "getPreviewSize:", e);
            }
        }
        return null;
    }

    @Override
    public void setPreviewSize(final Size size) {
        if (DEBUG) Log.d(TAG, "setPreviewSize:" + size);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.setPreviewSize(mUsbDevice, size);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "setPreviewSize:", e);
                }
            }
        });
    }

    private Object fetchSurface(final Object surface) {
        // check surface is valid or not
        Object sur;
        if (surface instanceof SurfaceView) {
            SurfaceView surfaceView = (SurfaceView) surface;
            sur = surfaceView.getHolder().getSurface();
        } else if (surface instanceof SurfaceHolder) {
            SurfaceHolder holder = (SurfaceHolder) surface;
            sur = holder.getSurface();
        } else if (surface instanceof Surface || surface instanceof SurfaceTexture) {
            sur = surface;
        } else {
            throw new java.lang.UnsupportedOperationException(
                    "addSurface() can only be called with an instance of " +
                            "Surface, SurfaceView, SurfaceTexture or SurfaceHolder at the moment.");
        }
        if (sur == null) {
            throw new java.lang.UnsupportedOperationException(
                    "surface is null.");
        }

        return sur;
    }

    @Override
    public void addSurface(final Object surface, final boolean isRecordable) {
        if (DEBUG) Log.d(TAG, "addSurface:surface=" + surface + ",isRecordable=" + isRecordable);
        postIfOpen(() -> {
            Object sur = fetchSurface(surface);
            if (sur != null) {
                if (mService != null && mUsbDevice != null) {
                    try {
                        mService.addSurface(mUsbDevice, sur, isRecordable);
                    } catch (final Exception e) {
                        if (DEBUG) Log.e(TAG, "addSurface:", e);
                    }
                }
            }
        });
    }

    @Override
    public void removeSurface(final Object surface) {
        if (DEBUG) Log.d(TAG, "removeSurface:surface=" + surface);
        postIfOpen(() -> {
            Object sur = fetchSurface(surface);
            if (sur != null) {
                if (mService != null && mUsbDevice != null) {
                    try {
                        mService.removeSurface(mUsbDevice, sur);
                    } catch (final Exception e) {
                        if (DEBUG) Log.e(TAG, "handleRemoveSurface:", e);
                    }
                }
            }
        });
    }

    @Override
    public void setButtonCallback(IButtonCallback callback) {
        if (DEBUG) Log.d(TAG, "setButtonCallback:" + callback);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.setButtonCallback(mUsbDevice, callback);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "setButtonCallback:", e);
                }
            }
        });
    }

    @Override
    public void setFrameCallback(IFrameCallback callback, int pixelFormat) {
        if (DEBUG) Log.d(TAG, "setFrameCallback:" + pixelFormat);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.setFrameCallback(mUsbDevice, callback, pixelFormat);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "setFrameCallback:", e);
                }
            }
        });
    }

    @Override
    public void openCamera() {
        openCamera(new UVCParam());
    }

    @Override
    public void openCamera(Size size) {
        openCamera(new UVCParam(size, 0));
    }

    @Override
    public void openCamera(UVCParam param) {
        if (DEBUG) Log.d(TAG, "openCamera: " + this);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null && !isDetached(mUsbDevice)) {
                try {
                    if (!mService.isCameraOpened(mUsbDevice)) {
                        mService.openCamera(mUsbDevice, param,
                                mCameraPreviewConfig,
                                mImageCaptureConfig,
                                mVideoCaptureConfig);
                    } else {
//                        mCallbackWrapper.onCameraOpen(mUsbDevice);
                    }
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "openCamera:", e);
                }
            }
        });
    }

    @Override
    public void closeCamera() {
        if (DEBUG) Log.d(TAG, "closeCamera: " + this);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    if (mService.isCameraOpened(mUsbDevice)) {
                        mService.closeCamera(mUsbDevice);
                    } else {
//                        mCallbackWrapper.onCameraClose(mUsbDevice);
                    }
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "closeCamera:", e);
                }
            }
        });
    }

    @Override
    public void startPreview() {
        if (DEBUG) Log.d(TAG, "startPreview: " + this);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.startPreview(mUsbDevice);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "startPreview:", e);
                }
            }
        });
    }

    @Override
    public void stopPreview() {
        if (DEBUG) Log.d(TAG, "stopPreview: " + this);
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.stopPreview(mUsbDevice);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "stopPreview:", e);
                }
            }
        });
    }

    @Override
    public UVCControl getUVCControl() {
        if (DEBUG) Log.d(TAG, "getUVCControl:");
        if (mService != null && mUsbDevice != null) {
            try {
                return mService.getUVCControl(mUsbDevice);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "getUVCControl:", e);
            }
        }
        return null;
    }

    @Override
    public void takePicture(ImageCapture.OutputFileOptions options, ImageCapture.OnImageCaptureCallback callback) {
        if (DEBUG) Log.d(TAG, "takePicture");
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.takePicture(mUsbDevice, options, callback);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "takePicture", e);
                    String message = e.getMessage();
                    if (message == null) {
                        message = "takePicture failed with an unknown exception";
                    }
                    callback.onError(ERROR_UNKNOWN, message, e);
                }
            } else {
                String message = "Camera is released";
                callback.onError(ERROR_CAMERA_CLOSED, message, new IllegalStateException(message));
            }
        });
    }

    @Override
    public boolean isRecording() {
        if (DEBUG) Log.d(TAG, "isRecording:");
        if (mService != null && mUsbDevice != null) {
            try {
                return mService.isRecording(mUsbDevice);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "isRecording:", e);
            }
        }
        return false;
    }

    @Override
    public void startRecording(VideoCapture.OutputFileOptions options, VideoCapture.OnVideoCaptureCallback callback) {
        if (DEBUG) Log.d(TAG, "startRecording");
        postIfOpen(() -> {
            if (mService != null && mUsbDevice != null) {
                try {
                    mService.startRecording(mUsbDevice, options, callback);
                } catch (final Exception e) {
                    if (DEBUG) Log.e(TAG, "startRecording", e);
                }
            }
        });
    }

    @Override
    public void stopRecording() {
        if (DEBUG) Log.d(TAG, "stopRecording:");
        postIfOpen(() -> {
            if (isRecording()) {
                if (mService != null && mUsbDevice != null) {
                    try {
                        mService.stopRecording(mUsbDevice);
                    } catch (final Exception e) {
                        if (DEBUG) Log.e(TAG, "stopRecording:", e);
                    }
                }
            }
        });
    }

    @Override
    public boolean isCameraOpened() {
        if (DEBUG) Log.d(TAG, "isCameraOpened:");
        if (mService != null && mUsbDevice != null) {
            try {
                return mService.isCameraOpened(mUsbDevice);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "isCameraOpened:", e);
            }
        }
        return false;
    }

    /** Receives a terminal Java teardown result on the main thread, once per registration. */
    public interface ReleaseCallback {
        void onReleased(CameraReleaseResult result);
    }

    @Override
    public void release() {
        requestRelease(false, null);
    }

    /**
     * Non-blocking, idempotent release of this helper. No new worker commands are
     * accepted after the first request. A COMPLETE receipt is delivered only after
     * both release operations return and the helper command worker exits. Timeout
     * or any cleanup failure is terminal and must not authorize another USB open.
     */
    public void releaseWithCompletion(ReleaseCallback callback) {
        if (callback == null) throw new NullPointerException("release callback");
        requestRelease(false, callback);
    }

    @Override
    public void releaseAll() {
        requestRelease(true, null);
    }

    private void requestRelease(boolean all, ReleaseCallback callback) {
        // The first request owns the release flavor; repeated selected-release
        // callbacks observe the same terminal receipt, never a duplicate cleanup.
        CameraReleaseGate.Listener listener = callback == null ? null :
            result -> mMainHandler.post(() -> callback.onReleased(result));
        if (!mReleaseGate.request(listener)) return;
        AtomicReference<CameraReleaseResult> cleanup = new AtomicReference<>();
        boolean accepted;
        try { accepted = mAsyncHandler.post(() -> cleanup.set(performRelease(all))); }
        catch (RuntimeException rejected) { accepted = false; }
        if (!accepted) {
            mReleaseGate.finish(CameraReleaseResult.WORKER_REJECTED);
            return;
        }
        Thread waiter = new Thread(() -> mReleaseGate.finish(CameraReleaseGate.awaitWorker(
            mAsyncHandlerThread, cleanup, RELEASE_TIMEOUT_MS)), "Camera-release-receipt");
        try { waiter.start(); }
        catch (RuntimeException unavailable) { mReleaseGate.finish(CameraReleaseResult.CLEANUP_FAILED); }
    }

    private CameraReleaseResult performRelease(boolean all) {
        boolean ok = true;
        ICameraConnection service = mService;
        if (service != null) {
            // A camera cleanup exception must not skip USB monitor/service cleanup.
            ok = CameraReleaseGate.cleanupBoth(() -> {
                if (all) service.releaseAllCamera();
                else if (mUsbDevice != null) service.releaseCamera(mUsbDevice);
            }, service::release, (stage, failure) -> {
                if (DEBUG) Log.e(TAG, stage, failure);
            });
        } else ok = false;
        mCallbackWrapper = null;
        mService = null;
        mUsbDevice = null;
        synchronized (mDetachedDeviceMap) { mDetachedDeviceMap.clear(); }
        if (!mAsyncHandlerThread.quitSafely()) ok = false;
        return ok ? CameraReleaseResult.COMPLETE : CameraReleaseResult.CLEANUP_FAILED;
    }

    /**
     * Returns the current preview settings for this Camera.
     * If modifications are made to the returned Config, they must be passed
     * to {@link #setPreviewConfig(CameraPreviewConfig)} to take effect.
     */
    @Override
    public CameraPreviewConfig getPreviewConfig() {
        return mCameraPreviewConfig;
    }

    /**
     * Changes the preview settings for this Camera.
     *
     * @param config the Parameters to use for this Camera
     */
    @Override
    public void setPreviewConfig(CameraPreviewConfig config) {
        if (DEBUG) Log.d(TAG, "setCameraPreviewConfig:");
        mCameraPreviewConfig = config;
        postIfOpen(() -> {
            if (isCameraOpened()) {
                if (mService != null && mUsbDevice != null) {
                    try {
                        mService.setPreviewConfig(mUsbDevice, mCameraPreviewConfig);
                    } catch (final Exception e) {
                        if (DEBUG) Log.e(TAG, "setCameraPreviewConfig:", e);
                    }
                }
            }
        });
    }

    /**
     * Returns the current ImageCapture settings for this Camera.
     * If modifications are made to the returned Config, they must be passed
     * to {@link #setImageCaptureConfig(ImageCaptureConfig)} to take effect.
     */
    @Override
    public ImageCaptureConfig getImageCaptureConfig() {
        return mImageCaptureConfig;
    }

    /**
     * Changes the ImageCapture settings for this Camera.
     *
     * @param config the Parameters to use for this Camera
     */
    @Override
    public void setImageCaptureConfig(ImageCaptureConfig config) {
        if (DEBUG) Log.d(TAG, "setImageCaptureConfig:");
        mImageCaptureConfig = config;
        postIfOpen(() -> {
            if (isCameraOpened()) {
                if (mService != null && mUsbDevice != null) {
                    try {
                        mService.setImageCaptureConfig(mUsbDevice, mImageCaptureConfig);
                    } catch (final Exception e) {
                        if (DEBUG) Log.e(TAG, "setImageCaptureConfig:", e);
                    }
                }
            }
        });
    }

    /**
     * Returns the current VideoCapture settings for this Camera.
     * If modifications are made to the returned Config, they must be passed
     * to {@link #setVideoCaptureConfig(VideoCaptureConfig)} to take effect.
     */
    @Override
    public VideoCaptureConfig getVideoCaptureConfig() {
        return mVideoCaptureConfig;
    }

    /**
     * Changes the VideoCapture settings for this Camera.
     *
     * @param config the Parameters to use for this Camera
     */
    @Override
    public void setVideoCaptureConfig(VideoCaptureConfig config) {
        if (DEBUG) Log.d(TAG, "setVideoCaptureConfig:");
        mVideoCaptureConfig = config;
        postIfOpen(() -> {
            if (isCameraOpened()) {
                if (mService != null && mUsbDevice != null) {
                    try {
                        mService.setVideoCaptureConfig(mUsbDevice, mVideoCaptureConfig);
                    } catch (final Exception e) {
                        if (DEBUG) Log.e(TAG, "setVideoCaptureConfig:", e);
                    }
                }
            }
        });
    }

    public void registerCallback() {
        if (DEBUG) Log.d(TAG, "registerCallback:");
        if (!mReleaseGate.isRequested() && mService != null) {
            try {
                mService.register(mCallbackWrapper);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "registerCallback:", e);
            }
        }
    }

    public void unregisterCallback() {
        if (DEBUG) Log.d(TAG, "unregisterCallback:");
        if (mService != null) {
            try {
                mService.unregister(mCallbackWrapper);
            } catch (final Exception e) {
                if (DEBUG) Log.e(TAG, "unregisterCallback:", e);
            }
        }
    }

    final class StateCallbackWrapper implements StateCallback {
        private StateCallback mCallback;

        StateCallbackWrapper(StateCallback callback) {
            mCallback = callback;
        }

        @Override
        public void onAttach(UsbDevice device) {
            if (DEBUG) Log.d(TAG, "onAttach:");
            synchronized (mDetachedDeviceMap) {
                mDetachedDeviceMap.remove(device);
            }
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onAttach(device); });
        }

        @Override
        public void onDeviceOpen(UsbDevice device, boolean isFirstOpen) {
            if (DEBUG) Log.d(TAG, "onDeviceOpen:");
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onDeviceOpen(device, isFirstOpen); });
        }

        @Override
        public void onCameraOpen(UsbDevice device) {
            if (DEBUG) Log.d(TAG, "onCameraOpen:");
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onCameraOpen(device); });
        }

        @Override
        public void onCameraClose(UsbDevice device) {
            if (DEBUG) Log.d(TAG, "onCameraClose:");
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onCameraClose(device); });
        }

        @Override
        public void onDeviceClose(UsbDevice device) {
            if (DEBUG) Log.d(TAG, "onDeviceClose:");
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onDeviceClose(device); });
        }

        @Override
        public void onDetach(UsbDevice device) {
            if (DEBUG) Log.d(TAG, "onDetach:");
            synchronized (mDetachedDeviceMap) {
                mDetachedDeviceMap.put(device, null);
            }
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onDetach(device); });
        }

        @Override
        public void onCancel(UsbDevice device) {
            if (DEBUG) Log.d(TAG, "onCancel:");
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onCancel(device); });
        }

        @Override
        public void onError(UsbDevice device, CameraException e) {
            if (DEBUG) Log.d(TAG, "onError:");
            mMainHandler.post(() -> { if (!mReleaseGate.isRequested()) mCallback.onError(device, e); });
        }
    }
}
