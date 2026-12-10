package com.gathin.tvhome;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/**
 * The wallpaper timer can still fire once Home has shut its decoder down (seen on the Shield as a
 * RejectedExecutionException in showNextWallpaper). Handing work to a closed decoder must be a no-op.
 */
public class BackgroundTest {

    @Test
    public void runsWorkOnALiveExecutor() throws Exception {
        ExecutorService ex = Executors.newSingleThreadExecutor();
        CountDownLatch ran = new CountDownLatch(1);
        assertTrue(Background.run(ex, ran::countDown));
        assertTrue(ran.await(2, TimeUnit.SECONDS));
        ex.shutdownNow();
    }

    @Test
    public void shutDownExecutorIsANoOpNotACrash() {
        ExecutorService ex = Executors.newSingleThreadExecutor();
        ex.shutdownNow();
        boolean[] ran = {false};
        assertFalse(Background.run(ex, () -> ran[0] = true));
        assertFalse(ran[0]);
    }

    @Test
    public void rejectingExecutorIsANoOpNotACrash() {
        java.util.concurrent.Executor rejects = r -> {
            throw new java.util.concurrent.RejectedExecutionException("closed");
        };
        assertFalse(Background.run(rejects, () -> { }));
    }

    @Test
    public void missingExecutorIsANoOp() {
        assertFalse(Background.run(null, () -> { }));
    }
}
