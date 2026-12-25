package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.KnownSettlements;
import dev.example.reputation.domain.StandingSettings;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UnsavedChangesTest {

    private final UUID actor = UUID.randomUUID();
    private final ReputationTarget riverside = ReputationTarget.settlement("riverside");
    private final VisitTracker visits = new VisitTracker();
    private final DailyLimiter limiter = new DailyLimiter();
    private final AmendsBook amends = new AmendsBook(TextThings.INSTANCE, problem -> {
    });
    private final ReputationService service = new ReputationService(CategoryRegistry.defaults(),
            new KnownSettlements("riverside"), new ReputationLedger(),
            new HistoryService());

    private UnsavedChanges take() {
        return UnsavedChanges.take(service, visits, limiter, amends, 1L);
    }

    @Test
    void takesOnlyWhatChangedSinceTheLastTime() {
        service.adjust(actor, riverside, "trust", 5, "trade", 1L);
        service.adjust(actor, riverside, "commerce", 1, "trade", 1L);
        assertEquals(2, take().scores().size());
        assertTrue(take().isEmpty());

        service.adjust(actor, riverside, "trust", 2, "trade", 2L);
        List<LedgerEntry> scores = take().scores();
        assertEquals(1, scores.size());
        assertEquals(7, scores.getFirst().score());
    }

    @Test
    void loadedScoresAreNotUnsavedButOnesBroughtWithinTheLimitAre() {
        service.adjust(actor, riverside, "trust", 80, "trade", 1L);
        service.adjust(actor, riverside, "commerce", 10, "trade", 1L);
        service.ledger().load(service.ledger().entries());
        assertEquals(List.of(), take().scores());

        service.updateRules(new StandingSettings(Map.of(), "", -20, -8, 30, 100, false), 50);
        List<LedgerEntry> scores = take().scores();
        assertEquals(1, scores.size());
        assertEquals(50, scores.getFirst().score());
    }

    @Test
    void whatFailedToSaveIsSavedLaterInItsLatestStateAndInOrder() {
        service.adjust(actor, riverside, "trust", 5, "first", 1L);
        visits.recordVisit(actor, "riverside");
        UnsavedChanges failed = take();
        service.adjust(actor, riverside, "trust", 1, "second", 2L);

        failed.putBack(service, visits, limiter, amends);
        UnsavedChanges retried = take();

        assertEquals(1, retried.scores().size());
        assertEquals(6, retried.scores().getFirst().score());
        assertEquals(1, retried.visits().size());
        assertEquals(List.of("first", "second"), retried.history().stream().map(HistoryEntry::cause).toList());
    }

    @Test
    void dailyCountsSurviveARestartAndAFailedSaveButNotANewDay() {
        long day = 24L * 60 * 60 * 1000;
        limiter.use("trade", actor, "riverside", 3, 5 * day);
        UnsavedChanges failed = take();
        assertTrue(take().isEmpty());
        failed.putBack(service, visits, limiter, amends);
        List<DailyLimiter.Count> saved = take().dailyCounts();
        assertEquals(failed.dailyCounts(), saved);

        DailyLimiter restarted = new DailyLimiter();
        restarted.load(saved, 5 * day + 1);
        assertEquals(2, restarted.remaining("trade", actor, "riverside", 5, 5 * day + 1));
        restarted.load(saved, 6 * day);
        assertEquals(5, restarted.remaining("trade", actor, "riverside", 5, 6 * day));
        restarted.markChanged(saved);
        assertEquals(List.of(), restarted.drainChanged());
    }

    @Test
    void rankingListsTheBestRegardedFirstAndLeavesOutTheRest() {
        service.updateRules(new StandingSettings(Map.of("trust", 1.0, "hostility", -1.0), "hostility", -20, -8, 30,
                100, false), 0);
        long now = System.currentTimeMillis();
        UUID best = UUID.randomUUID();
        UUID criminal = UUID.randomUUID();
        service.set(actor, riverside, "trust", 10, "test", now);
        service.set(best, riverside, "trust", 40, "test", now);
        service.set(criminal, riverside, "hostility", 30, "test", now);
        service.set(criminal, ReputationTarget.player(best), "trust", 90, "test", now);

        assertEquals(List.of(best, actor),
                service.ranking("riverside", 10).stream().map(ReputationService.Ranked::player).toList());
        assertEquals(1, service.ranking("riverside", 1).size());
        assertEquals(StandingTier.TRUSTED, service.tier(best, "riverside"));
    }
}
