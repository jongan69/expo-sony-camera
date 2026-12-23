package com.herohan.uvcapp;

/**
 * Outcome of the helper's Java teardown barrier. COMPLETE confirms that its
 * release calls returned and its own command thread terminated; it does not
 * certify electrical disconnect, camera firmware reset, or renderer timing.
 */
public enum CameraReleaseResult {
    COMPLETE,
    CLEANUP_FAILED,
    WORKER_REJECTED,
    WORKER_TIMED_OUT,
    WAITER_INTERRUPTED
}
