package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.ScoreState;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReputationLedgerTest {

    private final UUID actor = UUID.randomUUID();
    private final ReputationTarget settlement = ReputationTarget.settlement("riverside");

    @Test
    void unknownScoreDefaultsToZero() {
        ReputationLedger ledger = new ReputationLedger();
        assertEquals(0, ledger.score(actor, settlement, "trust"));
    }

    @Test
    void setOverwritesRegardlessOfPriorValueAndResetsLockAndStreak() {
        ReputationLedger ledger = new ReputationLedger();
        ledger.apply(actor, settlement, "trust", new ScoreState(100, 1_000L, 5_000L, 3));

        ScoreState updated = ledger.set(actor, settlement, "trust", -10, 2_000L);

        assertEquals(-10, updated.score());
        assertEquals(0, updated.lockedUntilMillis());
        assertEquals(0, updated.severeStreak());
        assertEquals(-10, ledger.score(actor, settlement, "trust"));
    }

    @Test
    void categoriesAndTargetsAreIndependent() {
        ReputationLedger ledger = new ReputationLedger();
        ReputationTarget otherPlayer = ReputationTarget.player(UUID.randomUUID());
        ledger.set(actor, settlement, "trust", 10, 0L);
        ledger.set(actor, settlement, "commerce", 20, 0L);
        ledger.set(actor, otherPlayer, "trust", 30, 0L);

        assertEquals(10, ledger.score(actor, settlement, "trust"));
        assertEquals(20, ledger.score(actor, settlement, "commerce"));
        assertEquals(30, ledger.score(actor, otherPlayer, "trust"));
    }

    @Test
    void loadReplacesAllExistingEntries() {
        ReputationLedger ledger = new ReputationLedger();
        ledger.set(actor, settlement, "trust", 999, 0L);

        ledger.load(List.of(new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 7, 0L, 0L, 0)));

        assertEquals(7, ledger.score(actor, settlement, "trust"));
        assertEquals(1, ledger.size());
    }

    @Test
    void totalTowardPlayersCountsLoadedAndNewScoresOfThatPlayerOnly() {
        ReputationLedger ledger = new ReputationLedger();
        ledger.set(actor, ReputationTarget.player(UUID.randomUUID()), "hostility", 50, 0L);
        String victim = UUID.randomUUID().toString();
        ledger.load(List.of(
                new LedgerEntry(actor, TargetType.PLAYER, victim, "hostility", 7, 0L, 0L, 0),
                new LedgerEntry(actor, TargetType.PLAYER, victim, "trust", 9, 0L, 0L, 0),
                new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "hostility", 11, 0L, 0L, 0),
                new LedgerEntry(UUID.randomUUID(), TargetType.PLAYER, victim, "hostility", 13, 0L, 0L, 0)));
        assertEquals(7, ledger.totalTowardPlayers(actor, "hostility"));

        ledger.set(actor, ReputationTarget.player(UUID.randomUUID()), "hostility", 20, 0L);
        ledger.set(actor, ReputationTarget.player(UUID.randomUUID()), "hostility", -5, 0L);
        assertEquals(27, ledger.totalTowardPlayers(actor, "hostility"));

        ledger.limitScores(10);
        assertEquals(17, ledger.totalTowardPlayers(actor, "hostility"));
        assertEquals(0, ledger.totalTowardPlayers(UUID.randomUUID(), "hostility"));
    }

    @Test
    void entriesRoundTripThroughLoad() {
        ReputationLedger ledger = new ReputationLedger();
        ledger.set(actor, settlement, "trust", 7, 0L);
        List<LedgerEntry> entries = ledger.entries();

        ReputationLedger reloaded = new ReputationLedger();
        reloaded.load(entries);

        assertEquals(7, reloaded.score(actor, settlement, "trust"));
    }
}
