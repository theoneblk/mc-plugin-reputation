package dev.example.reputation.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class EventCaptureConfigTest {

    private final YamlConfiguration shipped =
            YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
    private final List<String> warnings = new ArrayList<>();

    /** The shipped file minus everything added after the first config.yml. */
    private YamlConfiguration older() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(
                new File("src/main/resources/config.yml"));
        config.set("event-capture.villager-aggression", null);
        config.set("event-capture.exploration", null);
        config.set("event-capture.rescue", null);
        config.set("event-capture.village-damage", null);
        config.set("event-capture.theft.containers", null);
        config.set("event-capture.trade.daily-limit", null);
        config.set("event-capture.combat.defend-daily-limit", null);
        config.set("event-capture.combat.self-defense-seconds", null);
        for (String path : List.of("wanted", "event-capture.player-aggression", "event-capture.golem-aggression",
                "score-limit", "standing", "consequences", "redemption")) {
            config.set(path, null);
        }
        return config;
    }

    @Test
    void aConfigWithoutTheNewKeysGetsTheShippedDefaults() throws ConfigException {
        assertEquals(ConfigLoader.load(shipped).eventCapture(),
                ConfigLoader.load(older(), warnings).eventCapture());
        assertEquals(List.of(), warnings);
        ReputationSettings fresh = ConfigLoader.load(shipped);
        ReputationSettings upgraded = ConfigLoader.load(older());
        assertEquals(fresh.scoreLimit(), upgraded.scoreLimit());
        assertEquals(fresh.limits(), upgraded.limits());
        assertEquals(fresh.standing(), upgraded.standing());
        assertEquals(fresh.consequences(), upgraded.consequences());
        assertEquals(fresh.redemption().amends(), upgraded.redemption().amends());
        assertEquals(fresh.redemption(), upgraded.redemption());
        assertEquals(fresh.wanted(), upgraded.wanted());
    }

    @Test
    void misspelledOptionsAreWarnedAbout() throws ConfigException {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        assertEquals(List.of(), warningsOf(config));

        config.set("standing.weights.hostilty", -5);
        config.set("consequences.golem.range", 5);
        config.set("categories.trust.decay-per-dya", 5);
        config.set("event-capture.combat.attack-delta", 5);
        List<String> warnings = warningsOf(config);
        for (String typo : List.of("hostilty", "consequences.golem", "decay-per-dya",
                "event-capture.combat.attack-delta")) {
            assertTrue(warnings.stream().anyMatch(w -> w.contains(typo)), typo + " in " + warnings);
        }
    }

    @Test
    void unknownBlocksAndItemsAreRefused() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        config.set("redemption.donation.items.EMERLAD", 1);
        config.set("event-capture.theft.protected-blocks", List.of("CHESTT"));
        assertEquals(List.of("event-capture.theft.protected-blocks has an unknown material: CHESTT",
                        "redemption.donation.items has an unknown material: EMERLAD"),
                assertThrows(ConfigException.class, () -> warningsOf(config)).errors());
    }

    /** Reads the file as the plugin does. */
    private List<String> warningsOf(YamlConfiguration config) throws ConfigException {
        return ConfigFile.parse(config.saveToString(), shipped.saveToString(), ConfigLoader::example,
                ConfigLoader::load).warnings();
    }

    @Test
    void valuesOfTheWrongTypeAreErrors() {
        YamlConfiguration config = older();
        config.set("wanted.threshold", "many");
        config.set("categories.hostility.decay-per-day", "fast");
        config.set("standing.weights.trust", "high");
        assertEquals(3, assertThrows(ConfigException.class, () -> warningsOf(config)).errors().size());
    }

    @Test
    void aNegativeScoreLimitIsAnError() {
        shipped.set("score-limit", -1);
        assertEquals(List.of("score-limit must be a whole number, 0 or higher"),
                assertThrows(ConfigException.class, () -> ConfigLoader.load(shipped)).errors());
    }

    @Test
    void invalidStandingAndRedemptionValuesAreErrors() {
        shipped.set("standing.tiers.trusted", 170);
        shipped.set("redemption.fine.emeralds-per-point", 0);
        shipped.set("consequences.golems.range", 0);
        ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(shipped));
        assertEquals(3, e.errors().size());
    }

    @Test
    void builtInCategoriesExistEvenIfTheFileLeavesThemOut() throws ConfigException {
        List<ReputationCategory> bundled = ConfigLoader.load(shipped).categories().all();
        assertEquals(CategoryRegistry.defaults().all(), bundled);

        shipped.set("categories", null);
        assertEquals(bundled, ConfigLoader.load(shipped, warnings).categories().all());

        shipped.set("categories.honor", "Honor");
        shipped.set("categories.hostility", "Crime");
        ReputationSettings settings = ConfigLoader.load(shipped, warnings);
        assertEquals(6, settings.categories().size());
        assertEquals("Crime", settings.categories().byId("hostility").orElseThrow().displayName());
        assertTrue(settings.eventCapture().combat().enabled());
        assertEquals(List.of(), warnings);
    }

    @Test
    void anInvalidNumberIsAnError() {
        shipped.set("event-capture.rescue.window-seconds", 0);
        ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(shipped));
        assertEquals(1, e.errors().size());
    }

    @Test
    void eachSectionCanBeDisabledIndependently() throws ConfigException {
        shipped.set("event-capture.villager-aggression.enabled", false);
        shipped.set("event-capture.theft.containers", false);
        EventCaptureSettings settings = ConfigLoader.load(shipped).eventCapture();
        assertFalse(settings.villagerAggression().enabled());
        assertFalse(settings.theft().containers());
        assertTrue(settings.theft().enabled());
        assertTrue(settings.exploration().enabled());
    }

    @Test
    void aBlankRefusalMessageIsAnError() {
        shipped.set("villager-trust.message", " ");
        ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(shipped));
        assertEquals(1, e.errors().size());
    }

    @Test
    void protectedBlocksMayBeWrittenInLowerCase() throws ConfigException {
        shipped.set("event-capture.theft.protected-blocks", List.of("chest", "BARREL"));
        assertEquals(Set.of("CHEST", "BARREL"),
                ConfigLoader.load(shipped, warnings).eventCapture().theft().protectedBlocks());
        assertEquals(List.of(), warnings);
    }
}
