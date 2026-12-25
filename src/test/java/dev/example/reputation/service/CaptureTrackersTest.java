package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.service.VisitTracker.Visit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CaptureTrackersTest {

    private static final long WINDOW = 15_000;
    private static final long COOLDOWN = 3_600_000;

    private final UUID mob = UUID.randomUUID();
    private final UUID victim = UUID.randomUUID();
    private final UUID killer = UUID.randomUUID();

    @Test
    void takingWhatWasNotDepositedIsTheft() {
        ContainerViewing<String> viewing = new ContainerViewing<>("riverside", java.util.Set.of(), Map.of());
        assertFalse(viewing.isTheft());
        viewing.deposited("dirt", 64);
        viewing.taken("diamond", 1);
        assertTrue(viewing.isTheft());
    }

    @Test
    void takingBackADepositIsNotTheftButTakingMoreIs() {
        ContainerViewing<String> viewing = new ContainerViewing<>("riverside", java.util.Set.of(), Map.of());
        viewing.deposited("bread", 10);
        viewing.taken("bread", 10);
        assertFalse(viewing.isTheft());
        viewing.taken("bread", 1);
        assertTrue(viewing.isTheft());
    }

    @Test
    void rearrangingOrPuttingItemsBackIsNotTheft() {
        ContainerViewing<String> viewing = new ContainerViewing<>("riverside", java.util.Set.of(), Map.of());
        viewing.taken("bread", 10);
        viewing.deposited("bread", 10);
        assertFalse(viewing.isTheft());
    }

    @Test
    void onlyAddedItemsThatAreReallyThereCount() {
        ContainerViewing<String> viewing = new ContainerViewing<>("riverside", java.util.Set.of(), Map.of("bread", 5));
        viewing.deposited("bread", 10);
        viewing.deposited("shulker box", 1);
        viewing.taken("diamond", 2);
        assertEquals(Map.of("diamond", 2), viewing.stolen());
        assertEquals(Map.of("bread", 10), viewing.added(Map.of("bread", 15)));
        assertEquals(Map.of("bread", 3), viewing.added(Map.of("bread", 8)));
        assertEquals(Map.of(), viewing.added(Map.of()));
    }

    @Test
    void killingAMobThatHurtSomeoneElseIsARescueOncePerCooldown() {
        RescueTracker tracker = new RescueTracker();
        assertEquals(List.of(victim), fight(tracker, 0, 1_000));
        assertEquals(List.of(), fight(tracker, 60_000, 61_000));
        assertEquals(List.of(victim), fight(tracker, COOLDOWN + 1_000, COOLDOWN + 2_000));
    }

    @Test
    void noRescueForYourselfAfterTheWindowOrWithoutDamage() {
        RescueTracker tracker = new RescueTracker();
        assertEquals(List.of(), tracker.mobKilled(mob, killer, 0, WINDOW, COOLDOWN));
        assertEquals(List.of(), fight(tracker, 0, WINDOW + 1));
        tracker.mobHurtPlayer(mob, killer, 0, WINDOW, COOLDOWN);
        assertEquals(List.of(), tracker.mobKilled(mob, killer, 1, WINDOW, COOLDOWN));
    }

    @Test
    void mobsThatNeverDieAreEventuallyForgotten() {
        RescueTracker tracker = new RescueTracker();
        tracker.mobHurtPlayer(mob, victim, 100_000, WINDOW, COOLDOWN);
        tracker.mobHurtPlayer(UUID.randomUUID(), victim, 200_000, WINDOW, COOLDOWN);
        assertEquals(1, tracker.trackedMobs());
    }

    @Test
    void aVisitCountsOnceEvenAfterAReload() {
        VisitTracker tracker = new VisitTracker();
        assertTrue(tracker.recordVisit(victim, "riverside"));
        assertFalse(tracker.recordVisit(victim, "riverside"));
        assertTrue(tracker.recordVisit(victim, "hilltop"));
        assertEquals(2, tracker.drainPending().size());
        assertEquals(List.of(), tracker.drainPending());

        VisitTracker restarted = new VisitTracker();
        restarted.load(List.of(new Visit(victim, "riverside")));
        assertFalse(restarted.recordVisit(victim, "riverside"));
        assertEquals(List.of(), restarted.drainPending());
    }

    private List<UUID> fight(RescueTracker tracker, long hurtAt, long killedAt) {
        tracker.mobHurtPlayer(mob, victim, hurtAt, WINDOW, COOLDOWN);
        return tracker.mobKilled(mob, killer, killedAt, WINDOW, COOLDOWN);
    }
}
