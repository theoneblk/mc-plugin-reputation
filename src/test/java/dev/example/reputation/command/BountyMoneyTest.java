package dev.example.reputation.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.WantedSettings;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.worldcore.WorldLink;
import dev.example.worldcore.api.Economy;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BountyMoneyTest {

    private final UUID victim = UUID.randomUUID();
    private final UUID outlaw = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final WorldLink link = mock(WorldLink.class);
    private final Economy economy = mock(Economy.class);
    private final BountyBook book = new BountyBook();
    private final ReputationPlugin plugin = mock(ReputationPlugin.class, RETURNS_DEEP_STUBS);

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(victim);
        when(player.hasPermission(anyString())).thenReturn(true);
        when(economy.format(any())).thenAnswer(call -> "$" + call.getArgument(0));
        when(plugin.bounties()).thenReturn(book);
        when(plugin.settings().wanted()).thenReturn(new WantedSettings(true, 40, 256, 1000, false));
        when(plugin.wanted().isWanted(outlaw)).thenReturn(true);
        when(plugin.service().settle(any(), any(), any(), anyLong())).thenReturn(5);
        when(plugin.worldLink()).thenReturn(link);
        when(link.economy()).thenReturn(Optional.of(economy));
        when(link.playerId(anyString())).thenReturn(Optional.of(outlaw));
        when(link.nameOf(any())).thenReturn("Outlaw");
    }

    private void run(String... args) {
        new BountyCommands(plugin).bounty(player, args);
    }

    @Test
    void moneyIsTakenBeforeItIsPutOnAPlayer() {
        when(economy.take(player, BigDecimal.valueOf(200))).thenReturn(true);
        run("bounty", "Outlaw", "200", "money");
        assertEquals(new Reward(0, 200), book.total(outlaw));

        when(economy.take(player, BigDecimal.valueOf(300))).thenReturn(false);
        run("bounty", "Outlaw", "300", "money");
        run("bounty", "Outlaw", "801", "money"); // more than the limit
        run("bounty", "Outlaw", "5", "gold");
        assertEquals(new Reward(0, 200), book.total(outlaw));
        verify(economy, never()).take(player, BigDecimal.valueOf(801));
    }

    @Test
    void moneyStaysOnThePlayerUntilTheEconomyPaysItBack() {
        book.add(outlaw, victim, new Reward(0, 200));
        when(economy.give(player, BigDecimal.valueOf(200))).thenReturn(false);
        run("bounty", "cancel", "Outlaw");
        assertEquals(new Reward(0, 200), book.total(outlaw));

        when(economy.give(player, BigDecimal.valueOf(200))).thenReturn(true);
        run("bounty", "cancel", "Outlaw");
        assertTrue(book.total(outlaw).isEmpty());
    }

    @Test
    void eachCurrencyCanBeTurnedOffOnItsOwn() {
        when(economy.take(any(), any())).thenReturn(true);
        when(plugin.settings().wanted()).thenReturn(new WantedSettings(true, 40, 256, 0, false));
        run("bounty", "Outlaw", "200", "money");
        assertTrue(book.total(outlaw).isEmpty());

        when(plugin.settings().wanted()).thenReturn(new WantedSettings(true, 40, 0, 1000, false));
        run("bounty", "Outlaw", "20");
        assertTrue(book.total(outlaw).isEmpty());
        verify(player, never()).getInventory();
        run("bounty", "Outlaw", "200", "money");
        assertEquals(new Reward(0, 200), book.total(outlaw));
    }

    @Test
    void withoutAnEconomyOnlyEmeraldsWork() {
        when(link.economy()).thenReturn(Optional.empty());
        run("bounty", "Outlaw", "200", "money");

        assertTrue(book.total(outlaw).isEmpty());
        assertFalse(Money.give(player, 5, link));
        assertTrue(Money.give(player, 0, link));
        assertEquals("3 emerald(s) and 5 money", Money.describe(new Reward(3, 5), link));
    }
}
