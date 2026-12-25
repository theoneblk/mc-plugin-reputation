package dev.example.reputation.worldcore;

import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * What the WorldCore link needs from the plugin. It names no WorldCore type, so the plugin can hold it
 * without loading WorldCore.
 */
public interface SettlementHost {

    /** Runs a task on the main thread at the next tick. */
    void runNextTick(Runnable task);

    /** Where the player is, or empty if the player is not online. Main thread only. */
    Optional<org.bukkit.Location> locationOf(UUID player);

    /**
     * Gives a player who has just arrived somewhere the first-visit rule, at their location now. Does
     * nothing if the player is no longer online. Main thread only.
     */
    void playerArrived(UUID player);

    /**
     * The standing line for a settlement: the coloured tier name, or empty if there is no such
     * settlement or standing is not announced. In memory only. Main thread only.
     */
    Optional<net.kyori.adventure.text.Component> standingLine(UUID player, String settlementId);

    /** Gives loaded villagers and golems without a home the settlement they stand in. Main thread only. */
    void claimResidents();

    Logger logger();
}
