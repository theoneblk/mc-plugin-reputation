package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.config.ConfigLoader;
import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.KnownSettlements;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.domain.TheftCapturePolicy;
import dev.example.worldcore.api.ConfigException;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Making up for offenses under the shipped configuration. */
class AmendsTest {

    private static final long NOW = 1_000_000;
    private static final long EXPIRES = NOW + 1_000;
    private static final AmendsKind ITEMS = AmendsKind.RETURNED_ITEMS;

    private final UUID thief = UUID.randomUUID();
    private final ReputationTarget riverside = ReputationTarget.settlement("riverside");
    private final AmendsBook book = new AmendsBook(TextThings.INSTANCE, problem -> {
    });
    private final YamlConfiguration config =
            YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
    private final ReputationSettings settings;
    private final ReputationService service;
    private final List<LedgerChange> theft;

    AmendsTest() throws ConfigException {
        settings = ConfigLoader.load(config);
        service = new ReputationService(settings.categories(),
                new KnownSettlements("riverside"),
                new ReputationLedger(), new HistoryService());
        service.updateRules(settings.standing(), settings.scoreLimit());
        theft = TheftCapturePolicy.onContainerRobbed(thief, "riverside", List.of(), settings.eventCapture().theft());
    }

    private void steal(Map<String, Integer> items) {
        book.owe(thief, "riverside", ITEMS, items, theft, NOW, EXPIRES);
    }

    private AmendsBook.Repayment giveBack(Map<String, Integer> items) {
        return book.repay(thief, "riverside", ITEMS, items, NOW);
    }

    @Test
    void settledOnceEverythingIsBackEvenInParts() {
        steal(Map.of("bread", 10, "diamond", 1));
        assertEquals(List.of(), giveBack(Map.of("bread", 10)).settled());
        assertEquals(Map.of("diamond", 1), book.owed(thief, "riverside", NOW).getFirst().missing());
        assertEquals(List.of(theft), giveBack(Map.of("diamond", 64)).settled());
        assertFalse(giveBack(Map.of("diamond", 1)).accepted());
    }

    @Test
    void oneItemDoesNotPayForTwoThefts() {
        steal(Map.of("diamond", 1));
        steal(Map.of("diamond", 1));
        assertEquals(1, giveBack(Map.of("diamond", 1)).settled().size());
        assertEquals(1, giveBack(Map.of("diamond", 1)).settled().size());
    }

    @Test
    void onlyTheThiefInTheSamePlaceWithTheRightThingInTime() {
        steal(Map.of("diamond", 1));
        Map<String, Integer> diamond = Map.of("diamond", 1);
        assertFalse(giveBack(Map.of("dirt", 64)).accepted());
        assertFalse(book.repay(UUID.randomUUID(), "riverside", ITEMS, diamond, NOW).accepted());
        assertFalse(book.repay(thief, "hilltop", ITEMS, diamond, NOW).accepted());
        assertFalse(book.repay(thief, "riverside", AmendsKind.REBUILT_GOLEM, diamond, NOW).accepted());
        assertFalse(book.repay(thief, "riverside", ITEMS, diamond, EXPIRES).accepted());
    }

    @Test
    void anOffenseThatCostNothingIsNotRemembered() {
        book.owe(thief, "riverside", ITEMS, Map.of("diamond", 1), List.of(), NOW, EXPIRES);
        assertEquals(List.of(), book.owed(thief, "riverside", NOW));
    }

    @Test
    void returningOneTheftMakesADistrustedPlayerNeutralButNotInnocent() {
        commit();
        assertEquals(StandingTier.DISTRUSTED, service.tier(thief, "riverside"));
        refund();
        assertEquals(2, service.get(thief, riverside, "hostility"));
        assertEquals(-1, service.get(thief, riverside, "trust"));
        assertEquals(StandingTier.NEUTRAL, service.tier(thief, "riverside"));
    }

    @Test
    void whileTrustIsLockedOnlyHostilityIsGivenBack() {
        commit();
        commit();
        commit();
        refund();
        assertEquals(12, service.get(thief, riverside, "hostility"));
        assertEquals(-9, service.get(thief, riverside, "trust"));
    }

    @Test
    void invalidPercentagesAndHoursAreErrors() {
        config.set("redemption.amends.returned-items-percent", 101);
        assertTrue(assertThrows(ConfigException.class, () -> ConfigLoader.load(config)).errors().getFirst()
                .contains("returned-items-percent"));
        config.set("redemption.amends.returned-items-percent", 100);
        config.set("redemption.amends.hours", 0);
        assertThrows(ConfigException.class, () -> ConfigLoader.load(config));
    }

    private void commit() {
        theft.forEach(c -> service.adjust(c.actor(), c.target(), c.categoryId(), c.delta(), c.cause(), NOW));
    }

    private void refund() {
        int percent = settings.redemption().amends().percent(ITEMS);
        theft.forEach(change -> service.refund(change, percent, ITEMS.id(), NOW));
    }
}
