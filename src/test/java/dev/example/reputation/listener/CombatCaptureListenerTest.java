package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.command.Emeralds;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.service.ReputationService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class CombatCaptureListenerTest {

    @Test
    void hurtingAPlayerOutsideAnySettlementWithStandingsCountsTowardThatPlayerOnly() {
        ReputationPlugin plugin = mock(ReputationPlugin.class, RETURNS_DEEP_STUBS);
        ReputationService service = mock(ReputationService.class);
        Player attacker = player();
        Player victim = player();
        UUID attackerId = attacker.getUniqueId();
        UUID victimId = victim.getUniqueId();
        EntityDamageEvent hit = mock(EntityDamageEvent.class);
        when(hit.getEntity()).thenReturn(victim);
        when(hit.getFinalDamage()).thenReturn(5.0);
        when(plugin.service()).thenReturn(service);
        when(plugin.attackers().responsible(hit)).thenReturn(attacker);
        when(plugin.settings().eventCapture().combat()).thenReturn(
                new EventCaptureSettings.Combat(true, 2, 8, 1));
        when(plugin.locator().at(any())).thenReturn(Optional.empty()); // such as in a player's claim

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            CombatCaptureListener listener = new CombatCaptureListener(plugin);
            when(plugin.worldLink().isLawless(any())).thenReturn(true);
            listener.onHit(hit);
            verify(service, never()).adjust(any(), any(), anyString(), anyInt(), anyString(), anyLong());
            when(plugin.worldLink().isLawless(any())).thenReturn(false);
            listener.onHit(hit);
        }

        verify(service).adjust(eq(attackerId), eq(ReputationTarget.player(victimId)),
                eq("hostility"), eq(2), anyString(), anyLong());
        verify(service, times(1)).adjust(any(), any(), anyString(), anyInt(), anyString(), anyLong());
    }

    @Test
    void aKillerGetsTheEmeraldsButTheMoneyStaysWhenThereIsNoEconomyToPayIt() {
        ReputationPlugin plugin = mock(ReputationPlugin.class, RETURNS_DEEP_STUBS);
        Player killer = player();
        Player victim = player();
        UUID outlaw = victim.getUniqueId();
        when(killer.getName()).thenReturn("Alex");
        when(killer.isConnected()).thenReturn(true);
        Server server = mock(Server.class, RETURNS_DEEP_STUBS);
        when(server.getServicesManager().getKnownServices()).thenReturn(List.of());
        when(killer.getServer()).thenReturn(server);
        when(plugin.getServer()).thenReturn(server);
        BountyBook book = new BountyBook();
        book.add(outlaw, UUID.randomUUID(), new Reward(3, 200));
        when(plugin.bounties()).thenReturn(book);
        when(plugin.wanted().isWanted(outlaw)).thenReturn(true);
        when(plugin.attackers().killerOf(victim)).thenReturn(killer);
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(victim);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
                MockedStatic<Emeralds> emeralds = mockStatic(Emeralds.class)) {
            new CombatCaptureListener(plugin).onPlayerDeath(death);
            emeralds.verify(() -> Emeralds.give(killer, 3));
        }

        assertEquals(new Reward(0, 200), book.total(outlaw));
        verify(plugin).saveBounties();
    }

    private static Player player() {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        return player;
    }
}
