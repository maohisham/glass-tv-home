package com.gathin.tvhome;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/** Hands work to a background executor that may already be shut down (Home closing). */
final class Background {
    private Background() {
    }

    /** Runs {@code work} on {@code worker}; false, and nothing run, when it is missing or closed. */
    static boolean run(Executor worker, Runnable work) {
        if (worker == null) return false;
        if (worker instanceof ExecutorService && ((ExecutorService) worker).isShutdown()) return false;
        try {
            worker.execute(work);
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }
}
