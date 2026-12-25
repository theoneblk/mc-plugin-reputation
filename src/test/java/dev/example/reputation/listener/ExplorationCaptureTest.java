package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.service.VisitTracker;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class ExplorationCaptureTest {

    private final ReputationPlugin plugin = mock(ReputationPlugin.class);
    private final ReputationService service = mock(ReputationService.class);
    private final Player player = mock(Player.class);
    private final Location outside = new Location(mock(World.class), 50, 64, 50);
    private final Location inside = new Location(mock(World.class), 5, 64, 5);
    private ExplorationCapture exploration;

    @BeforeEach
    void setUp() {
        ReputationSettings settings = mock(ReputationSettings.class);
        EventCaptureSettings capture = mock(EventCaptureSettings.class);
        when(capture.exploration()).thenReturn(new EventCaptureSettings.Exploration(true, "trust", 5));
        when(settings.eventCapture()).thenReturn(capture);
        SettlementLocator locator = mock(SettlementLocator.class);
        when(locator.at(outside)).thenReturn(Optional.empty());
        when(locator.at(inside)).thenReturn(Optional.of(new Settlement("camp", "Camp", false)));
        when(player.getUniqueId()).thenReturn(new UUID(0, 42));
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(plugin.settings()).thenReturn(settings);
        when(plugin.service()).thenReturn(service);
        when(plugin.visits()).thenReturn(new VisitTracker());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(plugin.locator()).thenReturn(locator);
        exploration = new ExplorationCapture(plugin);
    }

    @Test
    void onlyTheFirstVisitIsRewarded() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) { // called while a change event is made
            exploration.visit(player, inside);
            exploration.visit(player, inside);
        }
        verify(service, times(1)).adjust(eq(new UUID(0, 42)), any(), eq("trust"), eq(5), anyString(), anyLong());
    }

    @Test
    void nothingHappensOutsideASettlement() {
        exploration.visit(player, outside);
        verify(service, never()).adjust(any(), any(), anyString(), anyInt(), anyString(), anyLong());
        assertEquals(List.of(), plugin.visits().drainPending());
    }
}
