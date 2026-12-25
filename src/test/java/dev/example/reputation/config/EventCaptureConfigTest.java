package dev.example.reputation.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.EventCaptureSettings;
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
        config.set("event-capture.theft.containers", null);
        config.set("event-capture.trade.daily-limit", null);
        config.set("event-capture.combat.defend-daily-limit", null);
        config.set("event-capture.combat.self-defense-seconds", null);
        for (String path : List.of("wanted", "event-capture.player-aggression", "event-capture.golem-aggression",
                "event-capture.theft.player-containers", "score-limit", "standing", "consequences", "redemption")) {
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
    void misspelledNamesAndOptionsAreWarnedAbout() throws ConfigException {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        assertEquals(List.of(), warningsOf(config));

        config.set("standing.weights.hostilty", -5);
        config.set("redemption.donation.items.EMERLAD", 1);
        config.set("event-capture.theft.protected-blocks", List.of("CHESTT"));
        config.set("consequences.golem.range", 5);
        config.set("categories.trust.decay-per-dya", 5);
        List<String> warnings = warningsOf(config);
        for (String typo : List.of("hostilty", "EMERLAD", "CHESTT", "consequences.golem", "decay-per-dya")) {
            assertTrue(warnings.stream().anyMatch(w -> w.contains(typo)), typo + " in " + warnings);
        }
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
    void invalidStandingAndRedemptionValuesAreErrors() {
        shipped.set("standing.tiers.trusted", 170);
        shipped.set("redemption.fine.emeralds-per-point", 0);
        shipped.set("consequences.golems.range", 0);
        ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(shipped));
        assertEquals(3, e.errors().size());
    }

    @Test
    void withoutAHostilityCategoryRedemptionTurnsOffWithAWarning() throws ConfigException {
        YamlConfiguration config = older();
        config.set("categories.hostility", null);
        config.set("event-capture.combat.attack-category", "trust");
        config.set("event-capture.theft.hostility-category", "trust");
        config.set("event-capture.villager-aggression.hostility-category", "trust");
        config.set("event-capture.golem-aggression.hostility-category", "trust");
        config.set("event-capture.player-aggression.hostility-category", "trust");
        config.set("villager-trust.category", "trust");
        ReputationSettings settings = ConfigLoader.load(config, warnings);
        assertFalse(settings.redemption().fine().enabled());
        assertFalse(settings.redemption().donation().enabled());
        assertEquals(0, settings.redemption().defendPoints());
        assertEquals(1, warnings.size());
    }

    @Test
    void aRemovedCategoryOnlyTurnsOffTheSectionThatNeedsIt() throws ConfigException {
        YamlConfiguration config = older();
        config.set("categories.exploration", null);
        config.setDefaults(shipped); // as JavaPlugin#getConfig does
        config.getDefaults().set("categories.exploration", null);

        EventCaptureSettings settings = ConfigLoader.load(config, warnings).eventCapture();

        assertFalse(settings.exploration().enabled());
        assertTrue(settings.rescue().enabled());
        assertEquals(1, warnings.size());
    }

    @Test
    void anExplicitUnknownCategoryOrInvalidNumberIsAnError() {
        shipped.set("event-capture.exploration.category", "nope");
        shipped.set("event-capture.rescue.window-seconds", 0);
        ConfigException e = assertThrows(ConfigException.class, () -> ConfigLoader.load(shipped));
        assertEquals(2, e.errors().size());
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
