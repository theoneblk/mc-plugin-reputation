package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.config.ConfigLoader;
import dev.example.reputation.domain.CombatCapturePolicy;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.PlayerAggressionPolicy;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.ScoreState;
import dev.example.reputation.domain.KnownSettlements;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.domain.VillagerAggressionPolicy;
import dev.example.worldcore.api.ConfigException;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Standing, limits, and redemption under the shipped configuration. */
class StandingServiceTest {

    private static final long DAY = 24L * 60 * 60 * 1000;

    private final UUID actor = UUID.randomUUID();
    private final ReputationTarget target = ReputationTarget.settlement("riverside");
    private final List<String> tierChanges = new ArrayList<>();
    private final KnownSettlements settlements = new KnownSettlements("riverside");
    private final ReputationSettings settings;
    private final ReputationService service;

    StandingServiceTest() throws ConfigException {
        settings = ConfigLoader.load(YamlConfiguration.loadConfiguration(
                new File("src/main/resources/config.yml")));
        service = new ReputationService(settings.categories(), settlements,
                new ReputationLedger(), new HistoryService());
        service.updateRules(settings.standing(), settings.scoreLimit());
        service.observe(new ReputationObserver() {
            @Override
            public void scoreChanged(UUID player, ReputationTarget changed, String categoryId, int oldScore,
                    int newScore, String cause) {
            }

            @Override
            public void tierChanged(UUID player, String settlementId, StandingTier from, StandingTier to) {
                tierChanges.add(from + ">" + to);
            }
        });
    }

    @Test
    void murderingOneVillagerMakesAStrangerAnOutlaw() {
        EventCaptureSettings.VillagerAggression aggression = settings.eventCapture().villagerAggression();
        List<LedgerChange> changes = new ArrayList<>();
        for (int hit = 0; hit < 4; hit++) { // an iron sword needs four
            changes.addAll(VillagerAggressionPolicy.onVillagerHurt(actor, "riverside", aggression));
        }
        changes.addAll(VillagerAggressionPolicy.onVillagerKilled(actor, "riverside", aggression));
        changes.forEach(c -> service.adjust(c.actor(), c.target(), c.categoryId(), c.delta(), c.cause(), 0));

        assertEquals(StandingTier.OUTLAW, service.tier(actor, "riverside"));
        assertEquals(List.of("NEUTRAL>DISTRUSTED", "DISTRUSTED>OUTLAW"), tierChanges);

        assertEquals(18, service.redeem(actor, target, "hostility", 50, "fine", 1));
        assertEquals(0, service.get(actor, target, "hostility"));
        assertEquals(StandingTier.DISTRUSTED, service.tier(actor, "riverside"));
    }

    @Test
    void twoMurdersMakeEvenTheMostHonoredPlayerAnOutlaw() {
        for (String category : List.of("trust", "commerce", "protection")) {
            service.set(actor, target, category, 100, "admin-set", 0);
        }
        assertEquals(StandingTier.HONORED, service.tier(actor, "riverside"));
        service.adjust(actor, target, "hostility", 18, "villager-kill", 0);
        assertEquals(StandingTier.DISTRUSTED, service.tier(actor, "riverside"));
        service.adjust(actor, target, "hostility", 18, "villager-kill", 0);
        assertEquals(StandingTier.OUTLAW, service.tier(actor, "riverside"));
    }

    @Test
    void honoredTakesMoreThanAWeekOfTradingAndDefending() {
        int day = 0;
        while (service.tier(actor, "riverside") != StandingTier.HONORED) {
            day++;
            for (int i = 0; i < settings.limits().tradesPerDay(); i++) {
                service.adjust(actor, target, "trust", 1, "trade", day * DAY);
                service.adjust(actor, target, "commerce", 1, "trade", day * DAY);
            }
            for (int i = 0; i < settings.limits().defendsPerDay(); i++) {
                service.adjust(actor, target, "protection", 1, "defend-settlement", day * DAY);
            }
        }
        assertTrue(day > 7 && day < 21, "took " + day + " days");
    }

    @Test
    void scoresFromBeforeTheLimitAreTrimmedQuietly() {
        service.ledger().apply(actor, target, "trust", new ScoreState(500, 0, 0, 0));
        service.updateRules(settings.standing(), settings.scoreLimit());
        assertEquals(100, service.get(actor, target, "trust"));
        service.adjust(actor, target, "trust", -3, "theft", 0);
        assertEquals(-3, service.history().drainPending().getLast().delta());
    }

    @Test
    void settlingFirstMeansNobodyPaysForDecayedPoints() {
        service.set(actor, target, "hostility", 10, "admin-set", 0);
        long later = DAY + 1;
        int owed = service.settle(actor, target, "hostility", later);
        assertEquals(9, owed);
        assertEquals(owed, service.redeem(actor, target, "hostility", owed, "fine", later));
    }

    /** Six hits and a kill, as an iron sword against no armor roughly needs. */
    private void killPlayer(UUID victim, long now) {
        for (int hit = 0; hit < 6; hit++) {
            apply(CombatCapturePolicy.onPlayerAttack(actor, victim, settings.eventCapture().combat()), now);
            apply(PlayerAggressionPolicy.onPlayerHurt(actor, "riverside",
                    settings.eventCapture().playerAggression()), now);
        }
        apply(CombatCapturePolicy.onPlayerKill(actor, victim, settings.eventCapture().combat()), now);
        apply(PlayerAggressionPolicy.onPlayerKilled(actor, "riverside",
                settings.eventCapture().playerAggression()), now);
    }

    private void apply(List<LedgerChange> changes, long now) {
        changes.forEach(c -> service.adjust(c.actor(), c.target(), c.categoryId(), c.delta(), c.cause(), now));
    }

    @Test
    void killingPlayersInASettlementMakesAnOutlawAndTheSecondKillMakesThemWanted() {
        UUID first = UUID.randomUUID();
        killPlayer(first, 0);
        assertEquals(StandingTier.OUTLAW, service.tier(actor, "riverside"));
        assertTrue(service.ledger().totalTowardPlayers(actor, "hostility") < settings.wanted().threshold());

        killPlayer(UUID.randomUUID(), 0);
        assertEquals(40, service.ledger().totalTowardPlayers(actor, "hostility"));
        assertEquals(40, settings.wanted().threshold());
        assertEquals(0, service.ledger().totalTowardPlayers(first, "hostility"));

        service.redeem(actor, ReputationTarget.player(first), "hostility", 100, "forgiven", 0);
        assertEquals(20, service.ledger().totalTowardPlayers(actor, "hostility"));
    }

    @Test
    void bountiesAddUpAndArePaidOrRefundedExactlyOnce() {
        UUID other = UUID.randomUUID();
        UUID placer = UUID.randomUUID();
        BountyBook book = new BountyBook();
        book.add(actor, placer, new BountyBook.Reward(10, 0));
        book.add(actor, placer, new BountyBook.Reward(5, 100));
        book.add(actor, other, new BountyBook.Reward(20, 0));
        assertEquals(new BountyBook.Reward(15, 100), book.placedBy(actor, placer));
        assertEquals(new BountyBook.Reward(35, 100), book.total(actor));
        assertEquals(List.of(new BountyBook.Bounty(actor, placer, new BountyBook.Reward(15, 100))), book.placedBy(placer));
        assertEquals(List.of(), book.placedBy(actor));

        BountyBook restarted = new BountyBook();
        restarted.load(book.all());
        assertEquals(new BountyBook.Reward(15, 0), restarted.cancel(actor, placer, false), "the money could not be paid");
        assertEquals(new BountyBook.Reward(0, 100), restarted.cancel(actor, placer, true));
        assertEquals(BountyBook.Reward.NONE, restarted.cancel(actor, placer, true));
        restarted.add(actor, placer, new BountyBook.Reward(0, 30));
        assertEquals(new BountyBook.Reward(20, 0), restarted.claim(actor, false));
        assertEquals(new BountyBook.Reward(0, 30), restarted.claim(actor, true));
        assertEquals(BountyBook.Reward.NONE, restarted.claim(actor, true));
        assertEquals(List.of(), restarted.all());
        assertEquals(List.of(), restarted.targets());
    }

    @Test
    void scoresStopAtTheLimitAndHistoryRecordsWhatWasApplied() {
        service.adjust(actor, target, "hostility", 95, "x", 0);
        assertEquals(100, service.adjust(actor, target, "hostility", 10, "x", 0));
        List<HistoryEntry> history = service.history().drainPending();
        assertEquals(5, history.getLast().delta());
        assertEquals(-100, service.set(actor, target, "trust", -5000, "admin-set", 0));
    }

    @Test
    void regularTradingDoesNotPostponeDecay() {
        // 10 trades over 90 days at 0.1 per day: the 9 points due are taken off.
        for (int i = 0; i <= 9; i++) {
            service.adjust(actor, target, "trust", 1, "trade", i * 10 * DAY);
        }
        assertEquals(1, service.get(actor, target, "trust"));
    }

    @Test
    void redeemingNeverGoesPastZero() {
        assertEquals(0, service.redeem(actor, target, "hostility", 5, "fine", 0));
        service.set(actor, target, "trust", -5, "admin-set", 0);
        assertEquals(0, service.redeem(actor, target, "trust", 5, "fine", 0));
        assertEquals(-5, service.get(actor, target, "trust"));
    }

    @Test
    void thereIsNoRoomToRiseWhileLockedOrAtTheLimit() {
        assertEquals(100, service.roomToRise(actor, target, "trust", 0));
        for (int i = 0; i < 3; i++) {
            service.adjust(actor, target, "trust", -3, "theft", 0);
        }
        assertEquals(0, service.roomToRise(actor, target, "trust", 1));
        assertEquals(109, service.roomToRise(actor, target, "trust", 4 * DAY));
    }

    @Test
    void dailyLimitsArePerSettlementAndResetTheNextDay() {
        DailyLimiter limiter = new DailyLimiter();
        assertTrue(limiter.tryUse("trade", actor, "riverside", 1, 0));
        assertFalse(limiter.tryUse("trade", actor, "riverside", 1, DAY - 1));
        assertTrue(limiter.tryUse("trade", actor, "hilltop", 1, DAY - 1));
        assertTrue(limiter.tryUse("defend", actor, "riverside", 1, DAY - 1));
        assertTrue(limiter.tryUse("trade", actor, "riverside", 1, DAY));
        assertTrue(limiter.tryUse("trade", actor, "riverside", 0, DAY));
    }

    @Test
    void hittingBackIsSelfDefenseButTheAggressorIsAlwaysToBlame() {
        UUID victim = UUID.randomUUID();
        ProvocationTracker tracker = new ProvocationTracker();
        assertFalse(tracker.hit(actor, victim, 0, 60_000));
        assertTrue(tracker.hit(victim, actor, 1_000, 60_000));
        assertFalse(tracker.hit(actor, victim, 2_000, 60_000));
        assertTrue(tracker.isSelfDefense(victim, actor, 62_000, 60_000));
        assertFalse(tracker.hit(victim, actor, 62_001, 60_000));
        assertFalse(new ProvocationTracker().hit(actor, victim, 0, 0));
    }

    @Test
    void scoresWithARemovedSettlementStillDecayButNobodyIsToldAboutTiersThere() {
        service.set(actor, target, "hostility", 30, "test", 0L);
        tierChanges.clear();
        settlements.clear();

        service.applyDecay(actor, target, "hostility", new ScoreState(0, DAY, 0, 0));

        assertEquals(0, service.ledger().score(actor, target, "hostility"));
        assertEquals(List.of(), tierChanges);
    }
}
