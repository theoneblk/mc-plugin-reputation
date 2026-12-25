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
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, 5, -3,
                Set.of("CHEST"), true);

        List<LedgerChange> changes = TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", List.of(), settings);

        assertEquals(2, changes.size());
        assertTrue(changes.stream().anyMatch(c -> c.categoryId().equals("hostility") && c.delta() == 5));
        assertTrue(changes.stream().anyMatch(c -> c.categoryId().equals("trust") && c.delta() == -3));
        assertEquals(ReputationTarget.settlement("riverside"), changes.get(0).target());
    }

    @Test
    void ignoresAnUnprotectedBlock() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, 5, -3,
                Set.of("CHEST"), true);
        assertFalse(TheftCapturePolicy.protectsBlock(false, "DIRT", settings));
        assertTrue(TheftCapturePolicy.protectsBlock(false, "CHEST", settings));
        assertTrue(TheftCapturePolicy.protectsBlock(true, "HOPPER", settings), "every container");
    }

    @Test
    void producesNoChangesWhenDisabled() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(false, 5, -3,
                Set.of("CHEST"), true);
        assertEquals(0,
                TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", List.of(), settings).size());
    }

    @Test
    void robbingAContainerCostsTheSameAsBreakingIt() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, 5, -3,
                Set.of("CHEST"), true);
        assertTrue(TheftCapturePolicy.watchesContainers(settings));

        List<LedgerChange> changes = TheftCapturePolicy.onContainerRobbed(actor, "riverside", List.of(), settings);
        assertEquals(List.of(5, -3), changes.stream().map(LedgerChange::delta).toList());
        assertEquals("container-theft", changes.get(0).cause());
    }

    @Test
    void robbingAPlayerAlsoRaisesHostilityTowardThemOnce() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, 5, -3,
                Set.of(), true);
        UUID owner = UUID.randomUUID();

        for (List<LedgerChange> changes : List.of(
                TheftCapturePolicy.onContainerRobbed(actor, "riverside", List.of(owner, actor), settings),
                TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", List.of(owner, owner), settings))) {
            assertEquals(3, changes.size());
            assertEquals(ReputationTarget.player(owner), changes.get(2).target());
            assertEquals("hostility", changes.get(2).categoryId());
            assertEquals(5, changes.get(2).delta());
        }
    }

    @Test
    void containerTheftCanBeDisabledOnItsOwn() {
        EventCaptureSettings.Theft settings = new EventCaptureSettings.Theft(true, 5, -3,
                Set.of("CHEST"), false);
        assertFalse(TheftCapturePolicy.watchesContainers(settings));
        assertEquals(List.of(), TheftCapturePolicy.onContainerRobbed(actor, "riverside", List.of(), settings));
        assertEquals(2, TheftCapturePolicy.onProtectedBlockBroken(actor, "riverside", List.of(), settings).size());
    }
}
