package dev.example.reputation.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class StorageThreadTest {

    @Test
    void finishWaitsForEverythingInOrderEvenAfterAFailure() {
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setUseParentHandlers(false);
        StorageThread thread = new StorageThread(quiet);
        List<Integer> done = Collections.synchronizedList(new ArrayList<>());
        thread.submit(() -> {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("broken");
        });
        IntStream.range(0, 100).forEach(i -> thread.submit(() -> done.add(i)));

        assertTrue(thread.finish(10));
        assertEquals(IntStream.range(0, 100).boxed().toList(), done);
    }
}
