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
import dev.example.reputation.domain.SchedulingSettings;
import dev.example.reputation.domain.StandingSettings;
import dev.example.reputation.domain.VillagerTrustSettings;
import dev.example.reputation.domain.WantedSettings;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;

import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
        List<String> errors = new ArrayList<>();

        List<ReputationCategory> categories = readCategories(root.getConfigurationSection("categories"), errors);
        categories.forEach(c -> checkLength("categories." + c.id(), "display name", c.displayName(), errors));
        if (!errors.isEmpty()) {
            throw new ConfigException(errors);
        }

        CategoryRegistry categoryRegistry;
        try {
            categoryRegistry = new CategoryRegistry(categories);
        } catch (IllegalArgumentException e) {
            errors.add("categories: " + e.getMessage());
            throw new ConfigException(errors);
        }

        EventCaptureSettings eventCapture = readEventCapture(root, categoryRegistry, errors, warnings);
        VillagerTrustSettings villagerTrust = readVillagerTrust(root, categoryRegistry, errors);
        SchedulingSettings scheduling = readScheduling(root, errors);
        int scoreLimit = root.getInt("score-limit", 100);
        if (scoreLimit < 0) {
            errors.add("score-limit: must not be negative");
        }
        CaptureLimits limits = readLimits(root, errors);
        StandingSettings standing = readStanding(root, categoryRegistry, errors, warnings);
        ConsequenceSettings consequences = readConsequences(root, errors);
        RedemptionSettings redemption = readRedemption(root, categoryRegistry, errors, warnings);
        WantedSettings wanted = readWanted(root, errors);
        warnAboutUnknownItems("event-capture.theft.protected-blocks", eventCapture.theft().protectedBlocks(),
                warnings);
        warnAboutUnknownItems("redemption.donation.items", redemption.donation().itemsPerPoint().keySet(), warnings);

        if (!errors.isEmpty()) {
            throw new ConfigException(errors);
        }

        return new ReputationSettings(categoryRegistry, eventCapture, villagerTrust, scheduling,
                scoreLimit, limits, standing, consequences, redemption, wanted,
                root.getBoolean("display.sidebar", false));
    }

    private static void checkLength(String path, String what, String text, List<String> errors) {
        if (text.length() > MAX_NAME_LENGTH) {
            errors.add(path + ": " + what + " must not be longer than " + MAX_NAME_LENGTH + " characters");
        }
    }

    private static List<ReputationCategory> readCategories(ConfigurationSection section, List<String> errors) {
        List<ReputationCategory> categories = new ArrayList<>();
        if (section == null) {
            errors.add("categories: missing section");
            return categories;
        }

        Set<String> seen = new LinkedHashSet<>();
        for (String id : section.getKeys(false)) {
            if (!id.matches(ID_PATTERN)) {
                errors.add("categories." + id + ": id must match " + ID_PATTERN);
                continue;
            }
            if (!seen.add(id)) {
                errors.add("categories." + id + ": duplicate category id");
                continue;
            }
            if (section.isConfigurationSection(id)) {
                readDetailedCategory(section.getConfigurationSection(id), id, categories, errors);
            } else {
                String displayName = section.getString(id);
                if (displayName == null || displayName.isBlank()) {
                    errors.add("categories." + id + ": display name must not be blank");
                    continue;
                }
                categories.add(new ReputationCategory(id, displayName));
            }
        }

        if (categories.isEmpty() && errors.isEmpty()) {
            errors.add("categories: at least one category must be configured");
        }
        return categories;
    }

    /** A category given as a map instead of a plain string also configures decay and recovery floor. */
    private static void readDetailedCategory(ConfigurationSection section, String id,
            List<ReputationCategory> categories, List<String> errors) {
        String displayName = section.getString("display-name");
        if (displayName == null || displayName.isBlank()) {
            errors.add("categories." + id + ".display-name: must not be blank");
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
            errors.add("categories." + id + ": " + e.getMessage());
        }
    }

    private static EventCaptureSettings readEventCapture(ConfigurationSection root, CategoryRegistry categories,
            List<String> errors, List<String> warnings) {
        ConfigurationSection section = root.getConfigurationSection("event-capture");
        ConfigurationSection combatSection = section == null ? null : section.getConfigurationSection("combat");
        ConfigurationSection theftSection = section == null ? null : section.getConfigurationSection("theft");
        ConfigurationSection tradeSection = section == null ? null : section.getConfigurationSection("trade");
        return new EventCaptureSettings(readCombat(combatSection, categories, errors),
                readTheft(theftSection, categories, errors), readTrade(tradeSection, categories, errors),
                readVillagerAggression(root, categories, errors, warnings),
                readExploration(root, categories, errors, warnings),
                readRescue(root, categories, errors, warnings),
                readGolemAggression(root, categories, errors, warnings),
                readPlayerAggression(root, categories, errors, warnings));
    }

    private static EventCaptureSettings.Combat readCombat(ConfigurationSection section, CategoryRegistry categories,
            List<String> errors) {
        if (section == null) {
            return new EventCaptureSettings.Combat(false, "hostility", 0, 0, "protection", 0);
        }
        boolean enabled = section.getBoolean("enabled", true);
        String attackCategory = requireCategory(section, "attack-category", "hostility", categories,
                "event-capture.combat", errors);
        int attackDelta = section.getInt("attack-delta", 2);
        int killDelta = section.getInt("kill-delta", 8);
        String defendCategory = requireCategory(section, "defend-category", "protection", categories,
                "event-capture.combat", errors);
        int defendDelta = section.getInt("defend-delta", 1);
        return new EventCaptureSettings.Combat(enabled, attackCategory, attackDelta, killDelta, defendCategory,
                defendDelta);
    }

    private static EventCaptureSettings.Theft readTheft(ConfigurationSection section, CategoryRegistry categories,
            List<String> errors) {
        if (section == null) {
            return new EventCaptureSettings.Theft(false, "hostility", 0, "trust", 0, Set.of(), false, false);
        }
        boolean enabled = section.getBoolean("enabled", true);
        String hostilityCategory = requireCategory(section, "hostility-category", "hostility", categories,
                "event-capture.theft", errors);
        int hostilityDelta = section.getInt("hostility-delta", 5);
        String trustCategory = requireCategory(section, "trust-category", "trust", categories,
                "event-capture.theft", errors);
        int trustDelta = section.getInt("trust-delta", -3);
        Set<String> protectedBlocks = new LinkedHashSet<>();
        section.getStringList("protected-blocks").forEach(name -> protectedBlocks.add(name.toUpperCase(Locale.ROOT)));
        return new EventCaptureSettings.Theft(enabled, hostilityCategory, hostilityDelta, trustCategory, trustDelta,
                protectedBlocks, section.getBoolean("containers", true),
                section.getBoolean("player-containers", false));
    }

    // The sections below were added after the first config.yml, so a file without them must
    // still load: every key has a default, and a default category the administrator has
    // removed only turns that section off (with a warning) instead of failing the load.

    private static EventCaptureSettings.VillagerAggression readVillagerAggression(ConfigurationSection root,
            CategoryRegistry categories, List<String> errors, List<String> warnings) {
        String path = "event-capture.villager-aggression";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        String hostility = root.getString(path + ".hostility-category", "hostility");
        String trust = root.getString(path + ".trust-category", "trust");
        enabled = categoryUsable(root, path, "hostility-category", hostility, enabled, categories, errors, warnings)
                & categoryUsable(root, path, "trust-category", trust, enabled, categories, errors, warnings);
        return new EventCaptureSettings.VillagerAggression(enabled, hostility,
                root.getInt(path + ".attack-hostility-delta", 2), root.getInt(path + ".kill-hostility-delta", 10),
                trust, root.getInt(path + ".attack-trust-delta", -1), root.getInt(path + ".kill-trust-delta", -5));
    }

    private static EventCaptureSettings.GolemAggression readGolemAggression(ConfigurationSection root,
            CategoryRegistry categories, List<String> errors, List<String> warnings) {
        String path = "event-capture.golem-aggression";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        String hostility = root.getString(path + ".hostility-category", "hostility");
        String trust = root.getString(path + ".trust-category", "trust");
        enabled = categoryUsable(root, path, "hostility-category", hostility, enabled, categories, errors, warnings)
                & categoryUsable(root, path, "trust-category", trust, enabled, categories, errors, warnings);
        return new EventCaptureSettings.GolemAggression(enabled, hostility,
                root.getInt(path + ".kill-hostility-delta", 10), trust, root.getInt(path + ".kill-trust-delta", -5));
    }

    private static EventCaptureSettings.PlayerAggression readPlayerAggression(ConfigurationSection root,
            CategoryRegistry categories, List<String> errors, List<String> warnings) {
        String path = "event-capture.player-aggression";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        String hostility = root.getString(path + ".hostility-category", "hostility");
        String trust = root.getString(path + ".trust-category", "trust");
        enabled = categoryUsable(root, path, "hostility-category", hostility, enabled, categories, errors, warnings)
                & categoryUsable(root, path, "trust-category", trust, enabled, categories, errors, warnings);
        return new EventCaptureSettings.PlayerAggression(enabled, hostility,
                root.getInt(path + ".attack-hostility-delta", 1), root.getInt(path + ".kill-hostility-delta", 10),
                trust, root.getInt(path + ".attack-trust-delta", 0), root.getInt(path + ".kill-trust-delta", -5));
    }

    private static WantedSettings readWanted(ConfigurationSection root, List<String> errors) {
        try {
            return new WantedSettings(root.getBoolean("wanted.enabled", true), root.getInt("wanted.threshold", 40),
                    root.getInt("wanted.max-bounty", 256), root.getBoolean("wanted.announce", true));
        } catch (IllegalArgumentException e) {
            errors.add("wanted: " + e.getMessage());
            return new WantedSettings(false, 1, 0, false);
        }
    }

    private static void warnAboutUnknownItems(String path, Set<String> names, List<String> warnings) {
        for (String name : names) {
            if (Material.getMaterial(name) == null) {
                warnings.add(path + ": unknown block or item '" + name + "' is ignored");
            }
        }
    }

    private static EventCaptureSettings.Exploration readExploration(ConfigurationSection root,
            CategoryRegistry categories, List<String> errors, List<String> warnings) {
        String path = "event-capture.exploration";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        String category = root.getString(path + ".category", "exploration");
        enabled = categoryUsable(root, path, "category", category, enabled, categories, errors, warnings);
        return new EventCaptureSettings.Exploration(enabled, category, root.getInt(path + ".delta", 5));
    }

    private static EventCaptureSettings.Rescue readRescue(ConfigurationSection root, CategoryRegistry categories,
            List<String> errors, List<String> warnings) {
        String path = "event-capture.rescue";
        boolean enabled = root.getBoolean(path + ".enabled", true);
        String protection = root.getString(path + ".protection-category", "protection");
        String trust = root.getString(path + ".trust-category", "trust");
        enabled = categoryUsable(root, path, "protection-category", protection, enabled, categories, errors, warnings)
                & categoryUsable(root, path, "trust-category", trust, enabled, categories, errors, warnings);
        int protectionDelta = root.getInt(path + ".protection-delta", 3);
        int trustDelta = root.getInt(path + ".trust-delta", 1);
        long windowSeconds = root.getLong(path + ".window-seconds", 15);
        long cooldownMinutes = root.getLong(path + ".cooldown-minutes", 60);
        try {
            return new EventCaptureSettings.Rescue(enabled, protection, protectionDelta, trust, trustDelta,
                    windowSeconds * 1000L, cooldownMinutes * 60_000L);
        } catch (IllegalArgumentException e) {
            errors.add(path + ": " + e.getMessage());
            return new EventCaptureSettings.Rescue(false, protection, 0, trust, 0, 1, 0);
        }
    }

    private static CaptureLimits readLimits(ConfigurationSection root, List<String> errors) {
        try {
            return new CaptureLimits(root.getInt("event-capture.trade.daily-limit", 5),
                    root.getInt("event-capture.combat.defend-daily-limit", 5),
                    root.getLong("event-capture.combat.self-defense-seconds", 60) * 1000L);
        } catch (IllegalArgumentException e) {
            errors.add("event-capture: " + e.getMessage());
            return new CaptureLimits(0, 0, 0);
        }
    }

    private static StandingSettings readStanding(ConfigurationSection root, CategoryRegistry categories,
            List<String> errors, List<String> warnings) {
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
            if (root.isSet("standing.crime-category")) {
                errors.add("standing.crime-category: unknown category '" + crimes + "'");
            }
            crimes = "";
        }
        try {
            return new StandingSettings(weights, crimes, root.getInt("standing.tiers.outlaw", -20),
                    root.getInt("standing.tiers.distrusted", -8), root.getInt("standing.tiers.trusted", 30),
                    root.getInt("standing.tiers.honored", 100), root.getBoolean("standing.announce", true));
        } catch (IllegalArgumentException e) {
            errors.add("standing.tiers: " + e.getMessage());
            return new StandingSettings(Map.of(), "", -2, -1, 1, 2, false);
        }
    }

    private static ConsequenceSettings readConsequences(ConfigurationSection root, List<String> errors) {
        String path = "consequences.";
        ConsequenceSettings.Prices prices;
        try {
            prices = new ConsequenceSettings.Prices(root.getBoolean(path + "prices.enabled", true),
                    root.getInt(path + "prices.outlaw-percent", 50),
                    root.getInt(path + "prices.distrusted-percent", 25),
                    root.getInt(path + "prices.trusted-percent", -10),
                    root.getInt(path + "prices.honored-percent", -20));
        } catch (IllegalArgumentException e) {
            errors.add(path + "prices: " + e.getMessage());
            prices = new ConsequenceSettings.Prices(false, 0, 0, 0, 0);
        }
        ConsequenceSettings.Golems golems;
        try {
            golems = new ConsequenceSettings.Golems(root.getBoolean(path + "golems.enabled", true),
                    root.getInt(path + "golems.range", 16));
        } catch (IllegalArgumentException e) {
            errors.add(path + "golems: " + e.getMessage());
            golems = new ConsequenceSettings.Golems(false, 1);
        }
        return new ConsequenceSettings(root.getBoolean(path + "refuse-outlaws", true), prices, golems,
                root.getBoolean(path + "block-hoppers", true));
    }

    private static RedemptionSettings readRedemption(ConfigurationSection root, CategoryRegistry categories,
            List<String> errors, List<String> warnings) {
        String path = "redemption";
        String hostility = root.getString(path + ".hostility-category", "hostility");
        boolean usable = categoryUsable(root, path, "hostility-category", hostility, true, categories, errors,
                warnings);
        boolean donations = usable && root.getBoolean(path + ".donation.enabled", true);
        String trust = root.getString(path + ".donation.trust-category", "trust");
        donations = categoryUsable(root, path + ".donation", "trust-category", trust, donations, categories, errors,
                warnings);

        Map<String, Integer> items = new HashMap<>(Map.of("EMERALD", 2, "IRON_INGOT", 8, "BREAD", 16));
        if (root.isSet(path + ".donation.items") && root.isConfigurationSection(path + ".donation.items")) {
            items.clear();
            ConfigurationSection section = root.getConfigurationSection(path + ".donation.items");
            for (String item : section.getKeys(false)) {
                items.put(item.toUpperCase(Locale.ROOT), section.getInt(item));
            }
        }
        AmendsSettings amends = readAmends(root, errors);
        try {
            return new RedemptionSettings(hostility, usable ? root.getInt(path + ".defend-points", 1) : 0,
                    new RedemptionSettings.Fine(usable && root.getBoolean(path + ".fine.enabled", true),
                            root.getInt(path + ".fine.emeralds-per-point", 2)),
                    new RedemptionSettings.Donation(donations, trust,
                            root.getInt(path + ".donation.daily-limit", 5), items),
                    amends);
        } catch (IllegalArgumentException e) {
            errors.add(path + ": " + e.getMessage());
            return new RedemptionSettings(hostility, 0, new RedemptionSettings.Fine(false, 1),
                    new RedemptionSettings.Donation(false, trust, 0, Map.of()), amends);
        }
    }

    private static AmendsSettings readAmends(ConfigurationSection root, List<String> errors) {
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
            errors.add(path + ": " + e.getMessage());
            return new AmendsSettings(false, 1, Map.of());
        }
    }

    /** @return whether the section can be enabled; an unknown category is an error only if set explicitly */
    private static boolean categoryUsable(ConfigurationSection root, String path, String key, String category,
            boolean enabled, CategoryRegistry categories, List<String> errors, List<String> warnings) {
        if (categories.contains(category)) {
            return enabled;
        }
        if (root.isSet(path + "." + key)) {
            errors.add(path + "." + key + ": unknown category '" + category + "'");
        } else if (enabled) {
            warnings.add(path + " is off because category '" + category + "' does not exist; set "
                    + path + "." + key + " to use another one");
        }
        return false;
    }

    private static EventCaptureSettings.Trade readTrade(ConfigurationSection section, CategoryRegistry categories,
            List<String> errors) {
        if (section == null) {
            return new EventCaptureSettings.Trade(false, "commerce", 0, "trust", 0);
        }
        boolean enabled = section.getBoolean("enabled", true);
        String commerceCategory = requireCategory(section, "commerce-category", "commerce", categories,
                "event-capture.trade", errors);
        int commerceDelta = section.getInt("commerce-delta", 1);
        String trustCategory = requireCategory(section, "trust-category", "trust", categories,
                "event-capture.trade", errors);
        int trustDelta = section.getInt("trust-delta", 1);
        return new EventCaptureSettings.Trade(enabled, commerceCategory, commerceDelta, trustCategory, trustDelta);
    }

    private static VillagerTrustSettings readVillagerTrust(ConfigurationSection root, CategoryRegistry categories,
            List<String> errors) {
        ConfigurationSection section = root.getConfigurationSection("villager-trust");
        if (section == null) {
            return new VillagerTrustSettings(false, "hostility", 20, "The villager refuses to trade with you.");
        }
        boolean enabled = section.getBoolean("enabled", true);
        String category = requireCategory(section, "category", "hostility", categories, "villager-trust", errors);
        int threshold = section.getInt("threshold", 20);
        String message = section.getString("message", "The villager refuses to trade with you.");
        try {
            return new VillagerTrustSettings(enabled, category, threshold, message);
        } catch (IllegalArgumentException e) {
            errors.add(e.getMessage());
            return new VillagerTrustSettings(false, "hostility", 20, "The villager refuses to trade with you.");
        }
    }

    private static SchedulingSettings readScheduling(ConfigurationSection root, List<String> errors) {
        ConfigurationSection section = root.getConfigurationSection("scheduling");
        long decayInterval = section == null ? 300 : section.getLong("decay-interval-seconds", 300);
        int decayBatch = section == null ? 200 : section.getInt("decay-batch-size", 200);
        long flushInterval = section == null ? 120 : section.getLong("flush-interval-seconds", 120);
        try {
            return new SchedulingSettings(decayInterval, decayBatch, flushInterval);
        } catch (IllegalArgumentException e) {
            errors.add("scheduling: " + e.getMessage());
            return new SchedulingSettings(300, 200, 120);
        }
    }

    private static String requireCategory(ConfigurationSection section, String key, String defaultValue,
            CategoryRegistry categories, String path, List<String> errors) {
        String id = section.getString(key, defaultValue);
        if (!categories.contains(id)) {
            errors.add(path + "." + key + ": unknown category '" + id + "'");
        }
        return id;
    }
}
