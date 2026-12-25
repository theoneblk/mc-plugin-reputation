package dev.example.reputation.worldcore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.domain.StandingTier;
import dev.example.worldcore.api.FailureLog;
import dev.example.worldcore.api.HistoryEvent;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.event.PlayerRegionChangeEvent;
import dev.example.worldcore.api.event.SettlementChangeEvent;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The entry fragment, WorldCore history, arrivals, residents, and failures. */
class WorldCoreRulesTest {

    private final LinkFixture f = new LinkFixture();
    private final UUID player = UUID.randomUUID();
    private final Player online = mock(Player.class);
    private Region camp;

    @BeforeEach
    void setUp() {
        camp = f.settlement("Camp", Region.OWNER_ADMIN, 0);
        when(online.getUniqueId()).thenReturn(player);
    }

    private long recorded(Key type) {
        return f.core.history(camp.id(), 10).join().stream().filter(e -> e.type().equals(type)).count();
    }

    private PlayerRegionChangeEvent arrival() {
        return new PlayerRegionChangeEvent(online, new Location(null, 0, 0, 0), List.of(), List.of());
    }

    // ----- entry fragment -----

    @Test
    void fragmentGivesTheLineOfThatSettlementOnly() {
        Component line = Component.text("Trusted");
        f.lines.put(camp.id().toString(), line);
        StandingView view = new StandingView(f, new FailureLog(f.logger));

        assertSame(line, view.describe(player, camp));
        assertNull(view.describe(player, f.base()));
    }

    @Test
    void aFailingFragmentIsGuardedAndLoggedOnce() {
        SettlementHost failing = mock(SettlementHost.class, delegatesTo(f));
        doThrow(new IllegalStateException("bad")).when(failing).standingLine(any(), any());
        StandingView view = new StandingView(failing, new FailureLog(f.logger));

        assertNull(view.describe(player, camp));
        assertNull(view.describe(player, camp));

        verify(f.logger, times(1)).log(any(Level.class), contains("entry message"), any(Throwable.class));
    }

    // ----- history -----

    @Test
    void tierChangeIsRecordedOnTheSettlementForAnOnlinePlayerOnly() {
        StandingHistory history = new StandingHistory(f.core, f.namespace, f, new FailureLog(f.logger));
        String id = camp.id().toString();

        f.core.putPlayer(player, "Ann");
        history.tierChanged(player, id, StandingTier.TRUSTED, StandingTier.NEUTRAL);
        assertEquals(0, recorded(StandingHistory.STANDING_CHANGED), "offline: nothing");

        f.locations.put(player, f.at(1, 1, 1));
        history.tierChanged(player, id, StandingTier.NEUTRAL, StandingTier.TRUSTED);
        assertEquals(1, recorded(StandingHistory.STANDING_CHANGED));
        HistoryEvent event = f.core.history(camp.id(), 10).join().get(0);
        assertEquals("Ann: Neutral to Trusted", event.detail());
    }

    @Test
    void wantedIsRecordedOnTheSettlementAtTheLocationAndNothingOutside() {
        StandingHistory history = new StandingHistory(f.core, f.namespace, f, new FailureLog(f.logger));

        history.wanted(player);
        assertEquals(0, recorded(StandingHistory.WANTED), "offline: nothing");
        f.locations.put(player, f.at(500, 5, 500));
        history.wanted(player);
        assertEquals(0, recorded(StandingHistory.WANTED), "no region there: nothing");
        f.locations.put(player, f.at(5, 5, 5));
        history.wanted(player);
        assertEquals(1, recorded(StandingHistory.WANTED));
    }

    @Test
    void aFailingHistoryWriteIsGuardedAndLoggedOnce() {
        f.locations.put(player, f.at(1, 1, 1));
        Namespace broken = mock(Namespace.class, delegatesTo(f.namespace));
        doThrow(new IllegalStateException("gone")).when(broken).record(any());
        StandingHistory history = new StandingHistory(f.core, broken, f, new FailureLog(f.logger));

        history.tierChanged(player, camp.id().toString(), StandingTier.NEUTRAL, StandingTier.TRUSTED);
        history.tierChanged(player, camp.id().toString(), StandingTier.NEUTRAL, StandingTier.TRUSTED);
        history.wanted(player);

        verify(f.logger, times(1)).log(any(Level.class), contains("standing change"), any(Throwable.class));
        verify(f.logger, times(1)).log(any(Level.class), contains("Wanted"), any(Throwable.class));
    }

    // ----- arrivals -----

    @Test
    void aRegionChangeGivesOneArrivalOneTickLaterAndNothingBeforeIt() {
        f.connect(f).onRegionChange(arrival());
        assertTrue(f.arrivals.isEmpty(), "not before the tick");
        f.runTicks();
        assertEquals(List.of(player), f.arrivals);
    }

    @Test
    void aFailingArrivalIsGuardedAndLoggedOnce() {
        SettlementHost failing = mock(SettlementHost.class, delegatesTo(f));
        doThrow(new IllegalStateException("boom")).when(failing).playerArrived(any());
        WorldLink link = f.connect(failing);

        link.onRegionChange(arrival());
        link.onRegionChange(arrival());
        f.runTicks();

        verify(f.logger, times(1)).log(any(Level.class), contains("arrival"), any(Throwable.class));
    }

    // ----- residents -----

    @Test
    void newSettlementsClaimTheirResidentsOnceATick() {
        WorldLink link = f.connect(f);
        link.onSettlementChange(new SettlementChangeEvent(null, camp));
        link.onSettlementChange(new SettlementChangeEvent(camp, camp));
        f.runTicks();
        assertEquals(1, f.residentClaims, "one search for both changes");

        link.onSettlementChange(new SettlementChangeEvent(null, camp));
        f.runTicks();
        assertEquals(2, f.residentClaims, "a later change searches again");
    }

    @Test
    void aDeletedSettlementClaimsNobody() {
        f.connect(f).onSettlementChange(new SettlementChangeEvent(camp, null));
        f.runTicks();
        assertEquals(0, f.residentClaims);
    }
}
