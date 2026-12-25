package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.ScoreState;
import dev.example.reputation.domain.KnownSettlements;
import dev.example.reputation.domain.StandingSettings;
import dev.example.reputation.domain.StandingTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReputationServiceTest {

    private final UUID actor = UUID.randomUUID();

    private ReputationService newService() {
        CategoryRegistry categories = CategoryRegistry.defaults();
        KnownSettlements settlements = new KnownSettlements("riverside");
        return new ReputationService(categories, settlements, new ReputationLedger(), new HistoryService());
    }

    @Test
    void getSetAndAdjustRoundTripForARegisteredSettlement() {
        ReputationService service = newService();
        ReputationTarget target = ReputationTarget.settlement("riverside");

        assertEquals(0, service.get(actor, target, "trust"));
        assertEquals(10, service.set(actor, target, "trust", 10, "admin-set"));
        assertEquals(15, service.adjust(actor, target, "trust", 5, "admin-adjust"));
        assertEquals(15, service.get(actor, target, "trust"));
    }

    @Test
    void adjustRecordsHistoryOnlyWhenTheScoreActuallyChanges() {
        ReputationService service = newService();
        ReputationTarget target = ReputationTarget.settlement("riverside");

        service.adjust(actor, target, "trust", 5, "trade");
        assertEquals(1, service.history().drainPending().size());

        service.adjust(actor, target, "trust", 0, "no-op");
        assertEquals(0, service.history().drainPending().size());
    }

    @Test
    void playerCounterpartsNeedNoRegistration() {
        ReputationService service = newService();
        ReputationTarget other = ReputationTarget.player(UUID.randomUUID());
        assertEquals(3, service.adjust(actor, other, "hostility", 3, "pvp-attack"));
    }

    @Test
    void rejectsAnUnknownCategory() {
        ReputationService service = newService();
        ReputationTarget target = ReputationTarget.settlement("riverside");
        assertThrows(IllegalArgumentException.class, () -> service.get(actor, target, "nonexistent"));
    }

    @Test
    void rejectsAnUnregisteredSettlement() {
        ReputationService service = newService();
        ReputationTarget target = ReputationTarget.settlement("nonexistent");
        assertThrows(IllegalArgumentException.class, () -> service.get(actor, target, "trust"));
    }


    @Test
    void updateCategoriesReplacesWhatIsValid() {
        ReputationService service = newService();
        ReputationTarget target = ReputationTarget.settlement("riverside");
        assertThrows(IllegalArgumentException.class, () -> service.get(actor, target, "honour"));

        service.updateCategories(new CategoryRegistry(List.of(new ReputationCategory("honour", "Honour"))));

        assertEquals(0, service.get(actor, target, "honour"));
    }

    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;

    /** A service where hostility decays by one point a day and trust does not decay. */
    private ReputationService decayingService(StandingSettings standing) {
        CategoryRegistry categories = new CategoryRegistry(List.of(
                new ReputationCategory("trust", "Trust"),
                new ReputationCategory("hostility", "Hostility", new ReputationCategory.Decay(1, 0, 0, 0))));
        ReputationService service = new ReputationService(categories,
                new KnownSettlements("riverside"),
                new ReputationLedger(), new HistoryService());
        service.updateRules(standing, 0);
        return service;
    }

    @Test
    void readsApplyDecayThatIsDueEvenBeforeTheDecayTaskRuns() {
        ReputationService service = decayingService(null);
        ReputationTarget target = ReputationTarget.settlement("riverside");
        service.set(actor, target, "hostility", 50, "admin-set", System.currentTimeMillis() - 10 * DAY_MILLIS);

        assertEquals(40, service.get(actor, target, "hostility", System.currentTimeMillis()));
    }

    @Test
    void standingTierUsesDecayedScores() {
        StandingSettings standing = new StandingSettings(Map.of("hostility", -1.0), "hostility",
                -20, -8, 30, 100, false);
        ReputationService service = decayingService(standing);
        ReputationTarget target = ReputationTarget.settlement("riverside");
        service.set(actor, target, "hostility", 30, "admin-set", System.currentTimeMillis() - 15 * DAY_MILLIS);

        assertEquals(StandingTier.DISTRUSTED, service.tier(actor, "riverside", System.currentTimeMillis()));
    }

    @Test
    void setRecordsTheChangeFromTheDecayedScore() {
        ReputationService service = decayingService(null);
        ReputationTarget target = ReputationTarget.settlement("riverside");
        service.set(actor, target, "hostility", 50, "admin-set", System.currentTimeMillis() - 10 * DAY_MILLIS);
        service.history().drainPending();

        service.set(actor, target, "hostility", 40, "admin-set");

        assertEquals(0, service.history().drainPending().size());
    }

    @Test
    void hostilityTowardPlayersAppliesDecay() {
        ReputationService service = decayingService(null);
        ReputationTarget victim = ReputationTarget.player(UUID.randomUUID());
        service.set(actor, victim, "hostility", 50, "admin-set", System.currentTimeMillis() - 20 * DAY_MILLIS);

        assertEquals(30, service.hostilityTowardPlayers(actor, "hostility", System.currentTimeMillis()));
    }

    @Test
    void roomToRiseCountsDecayThatIsDue() {
        CategoryRegistry categories = new CategoryRegistry(List.of(
                new ReputationCategory("trust", "Trust", new ReputationCategory.Decay(1, 0, 0, 0))));
        ReputationService service = new ReputationService(categories,
                new KnownSettlements("riverside"),
                new ReputationLedger(), new HistoryService());
        service.updateRules(null, 100);
        ReputationTarget target = ReputationTarget.settlement("riverside");
        long now = System.currentTimeMillis();
        service.set(actor, target, "trust", 80, "admin-set", now - 10 * DAY_MILLIS);

        assertEquals(30, service.roomToRise(actor, target, "trust", now));
    }

    @Test
    void aTierChangeCausedByDecayIsReportedWhenItIsStored() {
        ReputationService service = decayingService(new StandingSettings(Map.of("hostility", -1.0), "hostility",
                -20, -8, 30, 100, false));
        ReputationTarget target = ReputationTarget.settlement("riverside");
        long now = System.currentTimeMillis();
        service.set(actor, target, "hostility", 30, "admin-set", now - 15 * DAY_MILLIS);
        List<StandingTier> reported = new ArrayList<>();
        service.observe(new ReputationObserver() {
            @Override
            public void scoreChanged(UUID player, ReputationTarget changed, String categoryId, int oldScore,
                    int newScore, String cause) {
            }

            @Override
            public void tierChanged(UUID player, String settlementId, StandingTier from, StandingTier to) {
                reported.add(from);
                reported.add(to);
            }
        });

        service.applyDecay(actor, target, "hostility", new ScoreState(15, now, 0, 0));

        assertEquals(List.of(StandingTier.OUTLAW, StandingTier.DISTRUSTED), reported);
    }

    /** Another plugin may answer a ReputationChangeEvent by changing the same score again. */
    @Test
    void tiersAreReportedOnceAndInOrderWhenAnObserverChangesTheScoreAgain() {
        ReputationService service = decayingService(new StandingSettings(Map.of("hostility", -1.0), "hostility",
                -20, -8, 30, 100, false));
        ReputationTarget target = ReputationTarget.settlement("riverside");
        List<String> reported = new ArrayList<>();
        service.observe(new ReputationObserver() {
            @Override
            public void scoreChanged(UUID player, ReputationTarget changed, String categoryId, int oldScore,
                    int newScore, String cause) {
                if (cause.equals("theft")) {
                    service.adjust(player, changed, categoryId, 10, "answer");
                }
            }

            @Override
            public void tierChanged(UUID player, String settlementId, StandingTier from, StandingTier to) {
                reported.add(from + ">" + to);
            }
        });

        service.adjust(actor, target, "hostility", 10, "theft");

        assertEquals(List.of("NEUTRAL>DISTRUSTED", "DISTRUSTED>OUTLAW"), reported);
    }
}
