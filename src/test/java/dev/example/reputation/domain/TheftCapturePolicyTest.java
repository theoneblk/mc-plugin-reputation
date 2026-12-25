package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TheftCapturePolicyTest {

    private final UUID actor = UUID.randomUUID();

    @Test
    void breakingAProtectedBlockRaisesHostilityAndLowersTrust() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, "hostility", 5, "trust", -3,
                Set.of("CHEST"), true, false);

        List<LedgerChange> changes = TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", "CHEST",
                settings);

        assertEquals(2, changes.size());
        assertTrue(changes.stream().anyMatch(c -> c.categoryId().equals("hostility") && c.delta() == 5));
        assertTrue(changes.stream().anyMatch(c -> c.categoryId().equals("trust") && c.delta() == -3));
        assertEquals(ReputationTarget.settlement("riverside"), changes.get(0).target());
    }

    @Test
    void ignoresAnUnprotectedBlock() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, "hostility", 5, "trust", -3,
                Set.of("CHEST"), true, false);
        assertEquals(0,
                TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", "DIRT", settings).size());
    }

    @Test
    void producesNoChangesWhenDisabled() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(false, "hostility", 5, "trust", -3,
                Set.of("CHEST"), true, false);
        assertEquals(0,
                TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", "CHEST", settings).size());
    }

    @Test
    void robbingAContainerCostsTheSameAsBreakingIt() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, "hostility", 5, "trust", -3,
                Set.of("CHEST"), true, false);
        assertTrue(TheftCapturePolicy.watchesContainer("CHEST", settings));
        assertFalse(TheftCapturePolicy.watchesContainer("FURNACE", settings));

        List<LedgerChange> changes = TheftCapturePolicy.onContainerRobbed(actor, "riverside", settings);
        assertEquals(List.of(5, -3), changes.stream().map(LedgerChange::delta).toList());
        assertEquals("container-theft", changes.get(0).cause());
    }

    @Test
    void containerTheftCanBeDisabledOnItsOwn() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, "hostility", 5, "trust", -3,
                Set.of("CHEST"), false, false);
        assertFalse(TheftCapturePolicy.watchesContainer("CHEST", settings));
        assertEquals(List.of(), TheftCapturePolicy.onContainerRobbed(actor, "riverside", settings));
        assertEquals(2, TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", "CHEST", settings).size());
    }
}
