package dev.example.reputation.config;

import dev.example.reputation.domain.OffensePolicy;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.reputation.domain.ScoreState;
import dev.example.worldcore.api.ConfigException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/** The config.yml shipped in the jar must pass the plugin's own validation. */
class DefaultConfigTest {

    private final YamlConfiguration config =
            YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));

    @Test
    void loads() {
        assertDoesNotThrow(() -> ConfigLoader.load(config));
    }

    @Test
    void repeatedTheftTriggersTheTrustRecoveryFloor() throws ConfigException {
        ReputationSettings settings = ConfigLoader.load(config);
        ReputationCategory trust = settings.categories().byId("trust").orElseThrow();
        int theft = settings.eventCapture().theft().trustDelta();
        ScoreState state = ScoreState.initial(0L);
        for (int i = 0; i < trust.decay().severeOffenseStreakThreshold(); i++) {
            assertFalse(state.lockedAt(1L));
            state = OffensePolicy.applyAdjustment(state, trust, theft, 1L);
        }
        assertTrue(state.lockedAt(1L));
    }
}
