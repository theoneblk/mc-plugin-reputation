package dev.example.reputation.config;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.AmendsSettings;
import dev.example.reputation.domain.CaptureLimits;
import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.ConsequenceSettings;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.RedemptionSettings;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.reputation.domain.StandingSettings;
import dev.example.reputation.domain.VillagerTrustSettings;
import dev.example.reputation.domain.WantedSettings;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import dev.example.worldcore.api.ConfigReader;

import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Loads and validates config.yml, collecting every problem before failing. */
public final class ConfigLoader {

    /** What category and settlement ids look like. The length is what fits in the database. */
    public static final String ID_PATTERN = "[a-z0-9_-]{1,64}";

    private static final int MAX_NAME_LENGTH = 255;

    private ConfigLoader() {
    }

    /** Entries that admins name themselves: categories and items. */
    public static Object example(String path, Configuration bundled) {
        if (path.startsWith("categories.")) {
            // Either a display name or a section with the options that trust has.
            int option = path.indexOf('.', "categories.".length());
            return option < 0 ? ConfigFile.ANYTHING : bundled.get("categories.trust" + path.substring(option));
        }
        return path.startsWith("standing.weights.") || path.startsWith("redemption.donation.items.") ? 1 : null;
    }

    public static ReputationSettings load(ConfigurationSection root) throws ConfigException {
        return load(root, new ArrayList<>());
    }

    /** @param warnings receives problems that do not stop the configuration from being used */
    public static ReputationSettings load(ConfigurationSection root, List<String> warnings)
            throws ConfigException {
        ConfigReader in = new ConfigReader();

        List<ReputationCategory> categories = readCategories(root.getConfigurationSection("categories"), in);
        categories.forEach(c -> checkLength("categories." + c.id(), "display name", c.displayName(), in));
        if (!in.errors().isEmpty()) {
            throw new ConfigException(in.errors());
        }

        CategoryRegistry categoryRegistry;
        try {
            categoryRegistry = new CategoryRegistry(categories);
        } catch (IllegalArgumentException e) {
            in.error("categories:", e.getMessage());
            throw new ConfigException(in.errors());
        }

        EventCaptureSettings eventCapture = readEventCapture(root, in);
        VillagerTrustSettings villagerTrust = readVillagerTrust(root, in);
        int scoreLimit = in.integer(root, "score-limit", 100, 0);
        CaptureLimits limits = readLimits(root, in);
        StandingSettings standing = readStanding(root, categoryRegistry, in, warnings);
        ConsequenceSettings consequences = readConsequences(root, in);
        RedemptionSettings redemption = readRedemption(root, in);
        WantedSettings wanted = readWanted(root, in);
        if (!in.errors().isEmpty()) {
            throw new ConfigException(in.errors());
        }

        return new ReputationSettings(categoryRegistry, eventCapture, villagerTrust,
                scoreLimit, limits, standing, consequences, redemption, wanted,
                root.getBoolean("display.sidebar", false));
    }

    private static void checkLength(String path, String what, String text, ConfigReader in) {
        if (text.length() > MAX_NAME_LENGTH) {
            in.error(path + ":", what + " must not be longer than " + MAX_NAME_LENGTH + " characters");
        }
    }

    /** @return the configured categories, and the built-in ones that the file leaves out */
    private static List<ReputationCategory> readCategories(ConfigurationSection section, ConfigReader in) {
        List<ReputationCategory> categories = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String id : section == null ? Set.<String>of() : section.getKeys(false)) {
            if (!id.matches(ID_PATTERN)) {
                in.error("categories." + id + ":", "id must match " + ID_PATTERN);
                continue;
            }
            if (!seen.add(id)) {
                in.error("categories." + id + ":", "duplicate category id");
                continue;
            }
            if (section.isConfigurationSection(id)) {
                readDetailedCategory(section.getConfigurationSection(id), id, categories, in);
            } else {
                String displayName = section.getString(id);
                if (displayName == null || displayName.isBlank()) {
                    in.error("categories." + id + ":", "display name must not be blank");
                    continue;
                }
                categories.add(new ReputationCategory(id, displayName));
            }
        }

        for (ReputationCategory builtIn : CategoryRegistry.defaults().all()) {
            if (!seen.contains(builtIn.id())) {
                categories.add(builtIn);
            }
        }
        return categories;
    }

    /** A category given as a map instead of a plain string also configures decay and recovery floor. */
    private static void readDetailedCategory(ConfigurationSection section, String id,
            List<ReputationCategory> categories, ConfigReader in) {
        String displayName = section.getString("display-name");
        if (displayName == null || displayName.isBlank()) {
            in.error("categories." + id + ".display-name", "must not be blank");
            return;
        }
        double perDay = section.getDouble("decay-per-day", 0);
        int severeOffenseMagnitude = section.getInt("severe-offense-magnitude", 0);
        int streakThreshold = section.getInt("severe-offense-streak-threshold", 0);
        double recoveryFloorDays = section.getDouble("recovery-floor-days", 0);
        double memoryDays = section.getDouble("severe-offense-memory-days",
                ReputationCategory.Decay.DEFAULT_MEMORY_DAYS);
        try {
            ReputationCategory.Decay decay = new ReputationCategory.Decay(perDay, severeOffenseMagnitude,
                    streakThreshold, recoveryFloorDays, memoryDays);
            categories.add(new ReputationCategory(id, displayName, decay));
        } catch (IllegalArgumentException e) {
            in.error("categories." + id + ":", e.getMessage());
        }
    }

    private static EventCaptureSettings readEventCapture(ConfigurationSection root, ConfigReader in) {
        ConfigurationSection section = root.getConfigurationSection("event-capture");
        ConfigurationSection combatSection = section == null ? null : section.getConfigurationSection("combat");
        ConfigurationSection theftSection = section == null ? null : section.getConfigurationSection("theft");
        ConfigurationSection tradeSection = section == null ? null : section.getConfigurationSection("trade");
        return new EventCaptureSettings(readCombat(combatSection),
                readTheft(theftSection, in),
                readTrade(tradeSection),
                readVillagerAggression(root),
                readExploration(root),
                readRescue(root, in),
                readGolemAggression(root),
                readPlayerAggression(root),
                readVillageDamage(root));
    }

    private static EventCaptureSettings.Combat readCombat(ConfigurationSection section) {
        if (section == null) {
            return new EventCaptureSettings.Combat(false, 0, 0, 0);
        }
        boolean enabled = section.getBoolean("enabled", true);
        return new EventCaptureSettings.Combat(enabled, section.getInt("attack-hostility-delta", 2),
                section.getInt("kill-hostility-delta", 8), section.getInt("defend-delta", 1));
    }

    private static EventCaptureSettings.Theft readTheft(ConfigurationSection section, ConfigReader in) {
        if (section == null) {
            return new EventCaptureSettings.Theft(false, 0, 0, Set.of(), false);
        }
        boolean enabled = section.getBoolean("enabled", true);
        Set<String> protectedBlocks = new LinkedHashSet<>();
        for (String name : section.getStringList("protected-blocks")) {
            Material block = in.material("event-capture.theft.protected-blocks", name);
            if (block != null) {
                protectedBlocks.add(block.name());
            }
        }
        return new EventCaptureSettings.Theft(enabled, section.getInt("hostility-delta", 5),
                section.getInt("trust-delta", -3), protectedBlocks, section.getBoolean("containers", true));
    }

    // The sections below were added after the first config.yml, so a file without them must
    // still load: every key has a default.

    private static EventCaptureSettings.VillagerAggression readVillagerAggression(ConfigurationSection root) {
        String path = "event-capture.villager-aggression";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        return new EventCaptureSettings.VillagerAggression(enabled,
                root.getInt(path + ".attack-hostility-delta", 2), root.getInt(path + ".kill-hostility-delta", 10),
                root.getInt(path + ".attack-trust-delta", -1), root.getInt(path + ".kill-trust-delta", -5));
    }

    private static EventCaptureSettings.GolemAggression readGolemAggression(ConfigurationSection root) {
        String path = "event-capture.golem-aggression";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        return new EventCaptureSettings.GolemAggression(enabled,
                root.getInt(path + ".kill-hostility-delta", 10), root.getInt(path + ".kill-trust-delta", -5));
    }

    private static EventCaptureSettings.PlayerAggression readPlayerAggression(ConfigurationSection root) {
        String path = "event-capture.player-aggression";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        return new EventCaptureSettings.PlayerAggression(enabled,
                root.getInt(path + ".attack-hostility-delta", 1), root.getInt(path + ".kill-hostility-delta", 10),
                root.getInt(path + ".attack-trust-delta", 0), root.getInt(path + ".kill-trust-delta", -5));
    }

    private static EventCaptureSettings.VillageDamage readVillageDamage(ConfigurationSection root) {
        String path = "event-capture.village-damage";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        return new EventCaptureSettings.VillageDamage(enabled,
                root.getInt(path + ".hostility-delta", 2), root.getInt(path + ".trust-delta", -1));
    }

    private static WantedSettings readWanted(ConfigurationSection root, ConfigReader in) {
        try {
            return new WantedSettings(root.getBoolean("wanted.enabled", true), root.getInt("wanted.threshold", 40),
                    root.getInt("wanted.max-bounty-emeralds", 256), root.getInt("wanted.max-bounty-money", 10000),
                    root.getBoolean("wanted.announce", true));
        } catch (IllegalArgumentException e) {
            in.error("wanted:", e.getMessage());
            return new WantedSettings(false, 1, 0, 0, false);
        }
    }

    private static EventCaptureSettings.Exploration readExploration(ConfigurationSection root) {
        String path = "event-capture.exploration";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        return new EventCaptureSettings.Exploration(enabled, root.getInt(path + ".delta", 5));
    }

    private static EventCaptureSettings.Rescue readRescue(ConfigurationSection root, ConfigReader in) {
        String path = "event-capture.rescue";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        int protectionDelta = root.getInt(path + ".protection-delta", 3);
        int trustDelta = root.getInt(path + ".trust-delta", 1);
        long windowSeconds = root.getLong(path + ".window-seconds", 15);
        long cooldownMinutes = root.getLong(path + ".cooldown-minutes", 60);
        try {
            return new EventCaptureSettings.Rescue(enabled, protectionDelta, trustDelta,
                    windowSeconds * 1000L, cooldownMinutes * 60_000L);
        } catch (IllegalArgumentException e) {
            in.error(path + ":", e.getMessage());
            return new EventCaptureSettings.Rescue(false, 0, 0, 1, 0);
        }
    }

    private static CaptureLimits readLimits(ConfigurationSection root, ConfigReader in) {
        try {
            return new CaptureLimits(root.getInt("event-capture.trade.daily-limit", 5),
                    root.getInt("event-capture.combat.defend-daily-limit", 5),
                    root.getLong("event-capture.combat.self-defense-seconds", 60) * 1000L);
        } catch (IllegalArgumentException e) {
            in.error("event-capture:", e.getMessage());
            return new CaptureLimits(0, 0, 0);
        }
    }

    private static StandingSettings readStanding(ConfigurationSection root, CategoryRegistry categories,
            ConfigReader in, List<String> warnings) {
        Map<String, Double> defaults = Map.of("trust", 1.0, "commerce", 0.25, "protection", 0.5,
                "exploration", 0.5, "hostility", -1.0);
        Map<String, Double> weights = new HashMap<>();
        for (ReputationCategory category : categories.all()) {
            double weight = root.getDouble("standing.weights." + category.id(),
                    defaults.getOrDefault(category.id(), 0.0));
            if (weight != 0) {
                weights.put(category.id(), weight);
            }
        }
        if (root.isSet("standing.weights") && root.isConfigurationSection("standing.weights")) {
            for (String id : root.getConfigurationSection("standing.weights").getKeys(false)) {
                if (!categories.contains(id)) {
                    warnings.add("standing.weights." + id + ": unknown category is ignored");
                }
            }
        }
        String crimes = root.getString("standing.crime-category", "hostility");
        if (!crimes.isEmpty() && !categories.contains(crimes)) {
            in.error("standing.crime-category", "has an unknown category: " + crimes);
            crimes = "";
        }
        try {
            return new StandingSettings(weights, crimes, root.getInt("standing.tiers.outlaw", -20),
                    root.getInt("standing.tiers.distrusted", -8), root.getInt("standing.tiers.trusted", 30),
                    root.getInt("standing.tiers.honored", 100), root.getBoolean("standing.announce", true));
        } catch (IllegalArgumentException e) {
            in.error("standing.tiers:", e.getMessage());
            return new StandingSettings(Map.of(), "", -2, -1, 1, 2, false);
        }
    }

    private static ConsequenceSettings readConsequences(ConfigurationSection root, ConfigReader in) {
        String path = "consequences.";
        ConsequenceSettings.Prices prices;
        try {
            prices = new ConsequenceSettings.Prices(root.getBoolean(path + "prices.enabled", true),
                    root.getInt(path + "prices.outlaw-percent", 50),
                    root.getInt(path + "prices.distrusted-percent", 25),
                    root.getInt(path + "prices.trusted-percent", -10),
                    root.getInt(path + "prices.honored-percent", -20));
        } catch (IllegalArgumentException e) {
            in.error(path + "prices:", e.getMessage());
            prices = new ConsequenceSettings.Prices(false, 0, 0, 0, 0);
        }
        ConsequenceSettings.Golems golems;
        try {
            golems = new ConsequenceSettings.Golems(root.getBoolean(path + "golems.enabled", true),
                    root.getInt(path + "golems.range", 16));
        } catch (IllegalArgumentException e) {
            in.error(path + "golems:", e.getMessage());
            golems = new ConsequenceSettings.Golems(false, 1);
        }
        return new ConsequenceSettings(root.getBoolean(path + "refuse-outlaws", true), prices, golems);
    }

    private static RedemptionSettings readRedemption(ConfigurationSection root, ConfigReader in) {
        String path = "redemption";
        Map<String, Integer> items = new HashMap<>(Map.of("EMERALD", 2, "IRON_INGOT", 8, "BREAD", 16));
        if (root.isSet(path + ".donation.items") && root.isConfigurationSection(path + ".donation.items")) {
            items.clear();
            ConfigurationSection section = root.getConfigurationSection(path + ".donation.items");
            for (String name : section.getKeys(false)) {
                Material item = in.material(path + ".donation.items", name);
                if (item != null) {
                    items.put(item.name(), section.getInt(name));
                }
            }
        }
        AmendsSettings amends = readAmends(root, in);
        try {
            return new RedemptionSettings(root.getInt(path + ".defend-points", 1),
                    new RedemptionSettings.Fine(root.getBoolean(path + ".fine.enabled", true),
                            root.getInt(path + ".fine.emeralds-per-point", 2)),
                    new RedemptionSettings.Donation(root.getBoolean(path + ".donation.enabled", true),
                            root.getInt(path + ".donation.daily-limit", 5), items),
                    amends);
        } catch (IllegalArgumentException e) {
            in.error(path + ":", e.getMessage());
            return new RedemptionSettings(0, new RedemptionSettings.Fine(false, 1),
                    new RedemptionSettings.Donation(false, 0, Map.of()), amends);
        }
    }

    private static AmendsSettings readAmends(ConfigurationSection root, ConfigReader in) {
        String path = "redemption.amends";
        Map<AmendsKind, Integer> percents = new EnumMap<>(AmendsKind.class);
        for (AmendsKind kind : AmendsKind.values()) {
            int standard = switch (kind) {
                case RETURNED_ITEMS, REBUILT_GOLEM -> 75;
                case REPLACED_CONTAINER, CURED_VILLAGER -> 50;
            };
            percents.put(kind, root.getInt(path + "." + kind.id() + "-percent", standard));
        }
        try {
            return new AmendsSettings(root.getBoolean(path + ".enabled", true),
                    root.getLong(path + ".hours", 24) * 3_600_000L, percents);
        } catch (IllegalArgumentException e) {
            in.error(path + ":", e.getMessage());
            return new AmendsSettings(false, 1, Map.of());
        }
    }

    private static EventCaptureSettings.Trade readTrade(ConfigurationSection section) {
        if (section == null) {
            return new EventCaptureSettings.Trade(false, 0, 0);
        }
        boolean enabled = section.getBoolean("enabled", true);
        return new EventCaptureSettings.Trade(enabled, section.getInt("commerce-delta", 1),
                section.getInt("trust-delta", 1));
    }

    private static VillagerTrustSettings readVillagerTrust(ConfigurationSection root, ConfigReader in) {
        ConfigurationSection section = root.getConfigurationSection("villager-trust");
        if (section == null) {
            return new VillagerTrustSettings(false, 20, "The villager refuses to trade with you.");
        }
        boolean enabled = section.getBoolean("enabled", true);
        int threshold = section.getInt("threshold", 20);
        String message = section.getString("message", "The villager refuses to trade with you.");
        try {
            return new VillagerTrustSettings(enabled, threshold, message);
        } catch (IllegalArgumentException e) {
            in.error("villager-trust:", e.getMessage());
            return new VillagerTrustSettings(false, 20, "The villager refuses to trade with you.");
        }
    }
}
