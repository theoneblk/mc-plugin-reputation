package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SchedulingSettingsTest {

    @Test
    void acceptsPositiveIntervalsUpToTheTickLimit() {
        assertDoesNotThrow(() -> new SchedulingSettings(1, 1, 1));
        assertDoesNotThrow(() -> new SchedulingSettings(
                SchedulingSettings.MAX_INTERVAL_SECONDS, 200, SchedulingSettings.MAX_INTERVAL_SECONDS));
    }

    @Test
    void rejectsNonPositiveIntervals() {
        assertThrows(IllegalArgumentException.class, () -> new SchedulingSettings(0, 200, 120));
        assertThrows(IllegalArgumentException.class, () -> new SchedulingSettings(300, 200, -1));
    }

    @Test
    void rejectsIntervalsThatWouldOverflowWhenConvertedToTicks() {
        long tooBig = SchedulingSettings.MAX_INTERVAL_SECONDS + 1;
        assertThrows(IllegalArgumentException.class, () -> new SchedulingSettings(tooBig, 200, 120));
        assertThrows(IllegalArgumentException.class, () -> new SchedulingSettings(300, 200, Long.MAX_VALUE));
    }

    @Test
    void rejectsNonPositiveBatchSize() {
        assertThrows(IllegalArgumentException.class, () -> new SchedulingSettings(300, 0, 120));
    }
}
