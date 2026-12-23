package com.herohan.uvcapp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Host test of the exact Android-independent gate linked into CameraHelper. */
public final class CameraReleaseGateTest {
    private static int cases;
    private static void assertTrue(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
    private static void same(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError("expected " + expected + ", got " + actual);
    }
    private static void await(CountDownLatch latch) {
        try { if (!latch.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("latch timeout"); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
    }

    private static void oneReceiptAndLateRegistration() {
        CameraReleaseGate gate = new CameraReleaseGate();
        List<CameraReleaseResult> observed = new ArrayList<>();
        assertTrue(gate.enqueueIfOpen(() -> true), "initial command");
        assertTrue(gate.request(observed::add), "first release");
        assertTrue(!gate.request(observed::add), "duplicate cannot enqueue release");
        assertTrue(!gate.enqueueIfOpen(() -> { throw new AssertionError("closed gate enqueued"); }), "post-close command");
        same(0, observed.size());
        gate.finish(CameraReleaseResult.COMPLETE);
        gate.finish(CameraReleaseResult.CLEANUP_FAILED);
        assertTrue(!gate.request(observed::add), "late listener cannot enqueue release");
        same(Arrays.asList(CameraReleaseResult.COMPLETE, CameraReleaseResult.COMPLETE,
            CameraReleaseResult.COMPLETE), observed);
        cases++;
    }

    private static void commandAndReleaseOrdering() throws Exception {
        CameraReleaseGate gate = new CameraReleaseGate();
        List<String> order = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch commandEntered = new CountDownLatch(1);
        CountDownLatch allowCommand = new CountDownLatch(1);
        CountDownLatch releaseAttempting = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread command = new Thread(() -> {
            try { assertTrue(gate.enqueueIfOpen(() -> {
                commandEntered.countDown();
                await(allowCommand);
                order.add("command-queued");
                return true;
            }), "admit first command"); }
            catch (Throwable error) { failure.set(error); }
        });
        Thread release = new Thread(() -> {
            try {
                releaseAttempting.countDown();
                assertTrue(gate.request(null), "release wins only after queue reservation");
                order.add("release-queued");
            } catch (Throwable error) { failure.set(error); }
        });
        command.start(); await(commandEntered);
        release.start(); await(releaseAttempting);
        allowCommand.countDown();
        command.join(5000); release.join(5000);
        assertTrue(!command.isAlive() && !release.isAlive(), "threads terminated");
        same(null, failure.get());
        same(Arrays.asList("command-queued", "release-queued"), order);
        assertTrue(!gate.enqueueIfOpen(() -> true), "no commands after release reservation");
        cases++;
    }

    private static void callbackFailureCannotHideReceipt() {
        CameraReleaseGate gate = new CameraReleaseGate();
        List<CameraReleaseResult> observed = new ArrayList<>();
        assertTrue(gate.request(result -> { throw new IllegalStateException("listener failure"); }), "release");
        gate.request(observed::add);
        gate.finish(CameraReleaseResult.WORKER_REJECTED);
        gate.request(observed::add);
        same(Arrays.asList(CameraReleaseResult.WORKER_REJECTED, CameraReleaseResult.WORKER_REJECTED), observed);
        cases++;
    }

    private static void terminationRequiredEvenIfCleanupReturns() throws Exception {
        AtomicReference<CameraReleaseResult> cleanup = new AtomicReference<>(CameraReleaseResult.COMPLETE);
        CountDownLatch active = new CountDownLatch(1);
        CountDownLatch allowExit = new CountDownLatch(1);
        Thread worker = new Thread(() -> { active.countDown(); await(allowExit); });
        worker.start(); await(active);
        try {
            same(CameraReleaseResult.WORKER_TIMED_OUT, CameraReleaseGate.awaitWorker(worker, cleanup, 5));
        } finally { allowExit.countDown(); worker.join(5000); }
        assertTrue(!worker.isAlive(), "worker terminated");
        same(CameraReleaseResult.COMPLETE, CameraReleaseGate.awaitWorker(worker, cleanup, 100));
        cleanup.set(CameraReleaseResult.CLEANUP_FAILED);
        same(CameraReleaseResult.CLEANUP_FAILED, CameraReleaseGate.awaitWorker(worker, cleanup, 100));
        cleanup.set(null);
        same(CameraReleaseResult.CLEANUP_FAILED, CameraReleaseGate.awaitWorker(worker, cleanup, 100));
        cases++;
    }

    private static void cleanupFailuresStillReleaseConnection() {
        List<String> calls = new ArrayList<>();
        boolean ok = CameraReleaseGate.cleanupBoth(() -> {
            calls.add("camera");
            throw new IllegalStateException("camera release failed");
        }, () -> { calls.add("connection"); },
            (stage, error) -> { calls.add(stage); throw new IllegalStateException("log failed"); });
        assertTrue(!ok, "camera cleanup failure remains failure");
        same(Arrays.asList("camera", "releaseCamera", "connection"), calls);
        calls.clear();
        ok = CameraReleaseGate.cleanupBoth(() -> calls.add("camera"),
            () -> { calls.add("connection"); throw new IllegalStateException("monitor release failed"); },
            (stage, error) -> calls.add(stage));
        assertTrue(!ok, "connection cleanup failure remains failure");
        same(Arrays.asList("camera", "connection", "releaseConnection"), calls);
        assertTrue(CameraReleaseGate.cleanupBoth(() -> {}, () -> {}, null), "both cleanup operations returned");
        cases++;
    }

    private static void timeoutCannotBeUpgradedLater() {
        CameraReleaseGate gate = new CameraReleaseGate();
        List<CameraReleaseResult> observed = new ArrayList<>();
        gate.request(observed::add);
        gate.finish(CameraReleaseResult.WORKER_TIMED_OUT);
        gate.finish(CameraReleaseResult.COMPLETE);
        gate.request(observed::add);
        same(Arrays.asList(CameraReleaseResult.WORKER_TIMED_OUT, CameraReleaseResult.WORKER_TIMED_OUT), observed);
        assertTrue(!gate.enqueueIfOpen(() -> true), "timed-out helper cannot reopen");
        cases++;
    }

    private static void interruptedWaiterNeverClaimsCompletion() throws Exception {
        CountDownLatch active = new CountDownLatch(1);
        CountDownLatch allowExit = new CountDownLatch(1);
        Thread worker = new Thread(() -> { active.countDown(); await(allowExit); });
        AtomicReference<CameraReleaseResult> outcome = new AtomicReference<>();
        AtomicBoolean restored = new AtomicBoolean();
        worker.start(); await(active);
        try {
            Thread waiter = new Thread(() -> {
                Thread.currentThread().interrupt();
                outcome.set(CameraReleaseGate.awaitWorker(worker, new AtomicReference<>(CameraReleaseResult.COMPLETE), 1000));
                restored.set(Thread.currentThread().isInterrupted());
            });
            waiter.start(); waiter.join(5000);
            assertTrue(!waiter.isAlive(), "waiter terminated");
            same(CameraReleaseResult.WAITER_INTERRUPTED, outcome.get());
            assertTrue(restored.get(), "interrupt status restored");
        } finally { allowExit.countDown(); worker.join(5000); }
        cases++;
    }

    public static void main(String[] args) throws Exception {
        oneReceiptAndLateRegistration();
        commandAndReleaseOrdering();
        callbackFailureCannotHideReceipt();
        terminationRequiredEvenIfCleanupReturns();
        cleanupFailuresStillReleaseConnection();
        timeoutCannotBeUpgradedLater();
        interruptedWaiterNeverClaimsCompletion();
        System.out.println("PASS: " + cases + " exact release gate and worker termination cases");
    }
}
