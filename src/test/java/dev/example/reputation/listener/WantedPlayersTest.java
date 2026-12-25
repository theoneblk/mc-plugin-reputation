package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.WantedSettings;
import dev.example.reputation.service.BountyBook;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WantedPlayersTest {

    private static final UUID PLAYER = UUID.randomUUID();

    private final ReputationPlugin plugin = mock(ReputationPlugin.class, RETURNS_DEEP_STUBS);
    private final WantedPlayers wanted = new WantedPlayers(plugin);

    private void hostility(int score) {
        when(plugin.service().hostilityTowardPlayers(eq(PLAYER), any(), anyLong())).thenReturn(score);
    }

    /** Decay changes a score without telling anyone, so only the repeating check can notice it. */
    @Test
    void theRepeatingCheckClearsAndAnnouncesSomeoneWhoseHostilityDecayed() {
        when(plugin.settings().wanted()).thenReturn(new WantedSettings(true, 40, 256, 10000, true));
        when(plugin.bounties()).thenReturn(new BountyBook());
        hostility(40);
        wanted.refresh(PLAYER);
        assertEquals(List.of(PLAYER), wanted.all());

        hostility(39);
        wanted.run();
        wanted.run();

        assertEquals(List.of(), wanted.all());
        verify(plugin.worldLink(), times(2)).publish(any());

        hostility(40);
        wanted.refresh(PLAYER);
        assertEquals(List.of(PLAYER), wanted.all());
        verify(plugin.worldLink(), times(3)).publish(any());
    }
}
