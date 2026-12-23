package com.herohan.uvcapp;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Serialized command admission and single terminal release receipt. Android-independent. */
final class CameraReleaseGate {
    interface Enqueue { boolean enqueue(); }
    interface Listener { void completed(CameraReleaseResult result); }
    interface Cleanup { void run() throws Exception; }
    interface FailureLog { void failed(String stage, Exception failure); }

    private boolean requested;
    private CameraReleaseResult result;
    private final List<Listener> listeners = new ArrayList<>();

    synchronized boolean isRequested() { return requested; }

    synchronized boolean enqueueIfOpen(Enqueue command) {
        return !requested && command.enqueue();
    }

    /** Reserve teardown exactly once. The winner must enqueue the release or finish a failure. */
    boolean request(Listener listener) {
        CameraReleaseResult previous;
        synchronized (this) {
            previous = result;
            if (previous == null) {
                if (listener != null) listeners.add(listener);
                if (requested) return false;
                requested = true;
                return true;
            }
        }
        if (listener != null) notifyListener(listener, previous);
        return false;
    }

    void finish(CameraReleaseResult terminal) {
        if (terminal == null) throw new NullPointerException("release result");
        List<Listener> callbacks;
        synchronized (this) {
            if (!requested) throw new IllegalStateException("release not requested");
            if (result != null) return;
            result = terminal;
            callbacks = new ArrayList<>(listeners);
            listeners.clear();
        }
        for (Listener callback : callbacks) notifyListener(callback, terminal);
    }

    private static void notifyListener(Listener listener, CameraReleaseResult terminal) {
        // One listener cannot prevent the remaining registered listeners from receiving a result.
        try { listener.completed(terminal); } catch (RuntimeException ignored) {}
    }

    static boolean cleanupBoth(Cleanup camera, Cleanup connection, FailureLog log) {
        boolean ok = true;
        try { camera.run(); }
        catch (Exception failure) { ok = false; report(log, "releaseCamera", failure); }
        try { connection.run(); }
        catch (Exception failure) { ok = false; report(log, "releaseConnection", failure); }
        return ok;
    }

    private static void report(FailureLog log, String stage, Exception error) {
        if (log != null) try { log.failed(stage, error); } catch (RuntimeException ignored) {}
    }

    static CameraReleaseResult awaitWorker(Thread worker,
            AtomicReference<CameraReleaseResult> cleanup, long timeoutMs) {
        if (timeoutMs <= 0) throw new IllegalArgumentException("positive timeout required");
        try {
            worker.join(timeoutMs);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return CameraReleaseResult.WAITER_INTERRUPTED;
        }
        if (worker.isAlive()) return CameraReleaseResult.WORKER_TIMED_OUT;
        CameraReleaseResult outcome = cleanup.get();
        return outcome == null ? CameraReleaseResult.CLEANUP_FAILED : outcome;
    }
}
