package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CombatCapturePolicyTest {

    private final UUID attacker = UUID.randomUUID();
    private final UUID victim = UUID.randomUUID();

    @Test
    void onPlayerAttackRaisesTheAttackersHostilityTowardTheVictim() {
        EventCaptureSettings.Combat settings = combat(true, 2, 8, "protection", 1);
        List<LedgerChange> changes = CombatCapturePolicy.onPlayerAttack(attacker, victim, settings);
        assertEquals(1, changes.size());
        LedgerChange change = changes.get(0);
        assertEquals(attacker, change.actor());
        assertEquals(ReputationTarget.player(victim), change.target());
        assertEquals("hostility", change.categoryId());
        assertEquals(2, change.delta());
    }

    @Test
    void onPlayerKillIsAdditiveToTheAttackDelta() {
        EventCaptureSettings.Combat settings = combat(true, 2, 8, "protection", 1);
        LedgerChange change = CombatCapturePolicy.onPlayerKill(attacker, victim, settings).get(0);
        assertEquals(8, change.delta());
        assertTrue(change.cause().contains("kill"));
    }

    @Test
    void producesNoChangesWhenDisabled() {
        EventCaptureSettings.Combat settings = combat(false, 2, 8, "protection", 1);
        assertEquals(0, CombatCapturePolicy.onPlayerAttack(attacker, victim, settings).size());
        assertEquals(0, CombatCapturePolicy.onPlayerKill(attacker, victim, settings).size());
        assertEquals(0, CombatCapturePolicy.onDefendSettlement(attacker, "riverside", settings).size());
    }

    @Test
    void onDefendSettlementRaisesProtectionTowardTheSettlement() {
        EventCaptureSettings.Combat settings = combat(true, 2, 8, "protection", 3);
        LedgerChange change = CombatCapturePolicy.onDefendSettlement(attacker, "riverside", settings).get(0);
        assertEquals(ReputationTarget.settlement("riverside"), change.target());
        assertEquals("protection", change.categoryId());
        assertEquals(3, change.delta());
    }

    private static EventCaptureSettings.Combat combat(boolean enabled, int attackDelta, int killDelta,
            String defendCategory, int defendDelta) {
        return new EventCaptureSettings.Combat(enabled, "hostility", attackDelta, killDelta, defendCategory,
                defendDelta);
    }
}
