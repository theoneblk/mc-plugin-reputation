package dev.example.reputation.storage;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The one thread that uses the database while the server runs. Work happens
 * in the order it was submitted, so an older save can't overwrite a newer one,
 * and {@link #finish} lets shutdown wait for what is still under way.
 */
public final class StorageThread {

    private final Logger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("Reputation storage").daemon().factory());

    public StorageThread(Logger logger) {
        this.logger = logger;
    }

    public void submit(Runnable work) {
        executor.execute(() -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "Unexpected error while using the database", e);
            }
        });
    }

    /** Takes no more work and waits for the rest. @return whether everything finished in time */
    public boolean finish(long timeoutSeconds) {
        executor.shutdown();
        try {
            return executor.awaitTermination(timeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
