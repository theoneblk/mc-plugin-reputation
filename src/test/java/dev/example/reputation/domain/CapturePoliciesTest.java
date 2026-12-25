package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CapturePoliciesTest {

    private final UUID actor = UUID.randomUUID();

    @Test
    void hurtingAndKillingAVillagerAffectsItsSettlement() {
        var settings = new EventCaptureSettings.VillagerAggression(true, "hostility", 2, 10, "trust", -1, -5);
        ReputationTarget target = ReputationTarget.settlement("riverside");
        assertEquals(List.of(new LedgerChange(actor, target, "hostility", 2, "villager-attack"),
                        new LedgerChange(actor, target, "trust", -1, "villager-attack")),
                VillagerAggressionPolicy.onVillagerHurt(actor, "riverside", settings));
        assertEquals(List.of(new LedgerChange(actor, target, "hostility", 10, "villager-kill"),
                        new LedgerChange(actor, target, "trust", -5, "villager-kill")),
                VillagerAggressionPolicy.onVillagerKilled(actor, "riverside", settings));
    }

    @Test
    void firstVisitRaisesExploration() {
        assertEquals(List.of(new LedgerChange(actor, ReputationTarget.settlement("riverside"), "exploration", 5,
                        "first-visit")),
                ExplorationCapturePolicy.onFirstVisit(actor, "riverside",
                        new EventCaptureSettings.Exploration(true, "exploration", 5)));
    }

    @Test
    void rescueRaisesStandingWithEveryRescuedPlayer() {
        List<LedgerChange> changes = RescueCapturePolicy.onRescue(actor,
                Set.of(UUID.randomUUID(), UUID.randomUUID()), rescue(true));
        assertEquals(4, changes.size());
        assertEquals(8, changes.stream().mapToInt(LedgerChange::delta).sum());
    }

    @Test
    void disabledSectionsProduceNothing() {
        var villager = new EventCaptureSettings.VillagerAggression(false, "hostility", 2, 10, "trust", -1, -5);
        assertEquals(List.of(), VillagerAggressionPolicy.onVillagerHurt(actor, "riverside", villager));
        assertEquals(List.of(), VillagerAggressionPolicy.onVillagerKilled(actor, "riverside", villager));
        assertEquals(List.of(), ExplorationCapturePolicy.onFirstVisit(actor, "riverside",
                new EventCaptureSettings.Exploration(false, "exploration", 5)));
        assertEquals(List.of(), RescueCapturePolicy.onRescue(actor, Set.of(UUID.randomUUID()), rescue(false)));
    }

    @Test
    void hittingYourselfWithYourOwnProjectileIsIgnored() {
        var combat = new EventCaptureSettings.Combat(true, "hostility", 2, 8, "protection", 1);
        assertEquals(List.of(), CombatCapturePolicy.onPlayerAttack(actor, actor, combat));
        assertEquals(List.of(), CombatCapturePolicy.onPlayerKill(actor, actor, combat));
    }

    private static EventCaptureSettings.Rescue rescue(boolean enabled) {
        return new EventCaptureSettings.Rescue(enabled, "protection", 3, "trust", 1, 15_000, 3_600_000);
    }
}
