package dev.example.reputation.worldcore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.api.actionbar.ActionBar;
import dev.example.worldcore.testing.FakeWorldCore;
import dev.example.worldcore.testing.RecordingActionBar;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorldLinkTest {

    private final Plugin plugin = mock(Plugin.class);
    private final Server server = mock(Server.class);
    private final ServicesManager services = mock(ServicesManager.class);
    private final Logger logger = mock(Logger.class);
    private final SettlementHost host = mock(SettlementHost.class);
    private final org.bukkit.plugin.PluginManager plugins = mock(org.bukkit.plugin.PluginManager.class);
    private final FakeWorldCore core = new FakeWorldCore();
    private final Player player = mock(Player.class);
    private final UUID playerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(plugin.getName()).thenReturn("Reputation");
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(logger);
        when(server.getServicesManager()).thenReturn(services);
        when(server.getPluginManager()).thenReturn(plugins);
        when(host.logger()).thenReturn(logger);
        when(player.getUniqueId()).thenReturn(playerId);
    }

    private void registered(WorldCore service) {
        when(services.load(WorldCore.class)).thenReturn(service);
    }

    @Test
    void connectsToACompatibleWorldCore() {
        registered(core);
        assertNotNull(WorldLink.connect(plugin, host));
    }

    @Test
    void refusesWhenWorldCoreIsNotRunning() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> WorldLink.connect(plugin, host));

        assertTrue(e.getMessage().contains("not running"));
    }

    @Test
    void refusesAnIncompatibleWorldCore() {
        WorldCore older = mock(WorldCore.class);
        when(older.apiVersion()).thenReturn("0.0.1");
        registered(older);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> WorldLink.connect(plugin, host));

        assertTrue(e.getMessage().contains("0.0.1"));
        verify(older, never()).claim(any());
    }

    @Test
    void refusesWhenTheNamespaceIsRefused() {
        WorldCore refusing = mock(WorldCore.class);
        when(refusing.apiVersion()).thenReturn(ApiVersion.CURRENT);
        when(refusing.claim(plugin)).thenThrow(new IllegalStateException("held by another plugin"));
        registered(refusing);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> WorldLink.connect(plugin, host));

        assertTrue(e.getMessage().contains("held by another plugin"));
    }

    @Test
    void scoreSummaryGoesToTheSharedActionBarAtLowPriority() {
        registered(core);
        WorldLink link = WorldLink.connect(plugin, host);
        Component text = Component.text("Riverside: +5 Trust");
        link.showScores(player, text);

        RecordingActionBar bar = core.actionBar();
        assertEquals(1, bar.shown().size());
        RecordingActionBar.Shown shown = bar.shown().get(0);
        assertEquals(new Key("reputation", "score"), shown.id());
        assertEquals(playerId, shown.player());
        assertEquals(text, shown.text());
        assertEquals(ActionBar.LOW, shown.priority());
        verify(player, never()).sendActionBar(any(Component.class));
    }

    @Test
    void aFailingActionBarIsLoggedOnceAndNeverThrows() {
        WorldCore broken = mock(WorldCore.class);
        when(broken.apiVersion()).thenReturn(ApiVersion.CURRENT);
        when(broken.claim(plugin)).thenReturn(mock(Namespace.class));
        ActionBar bar = mock(ActionBar.class);
        when(broken.actionBar()).thenReturn(bar);
        org.mockito.Mockito.doThrow(new IllegalStateException("gone"))
                .when(bar).show(any(), any(), any(), anyInt());
        registered(broken);

        WorldLink link = WorldLink.connect(plugin, host);
        link.showScores(player, Component.text("a"));
        link.showScores(player, Component.text("b"));
        verify(logger, times(1)).log(any(java.util.logging.Level.class), contains("show the score summary"),
                any(Throwable.class));
        verify(player, never()).sendActionBar(any(Component.class));
    }
}
