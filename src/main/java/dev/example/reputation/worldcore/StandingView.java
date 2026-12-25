package dev.example.reputation.worldcore;

import dev.example.worldcore.api.EntryFragment;
import dev.example.worldcore.api.FailureLog;
import dev.example.worldcore.api.Region;
import java.util.UUID;
import net.kyori.adventure.text.Component;

/**
 * The line Reputation adds to WorldCore's entry message: the player's standing in a settlement. Only in-memory
 * lookups, since it runs on the main thread while a player moves. Main thread only.
 */
final class StandingView implements EntryFragment {

    private final SettlementHost host;
    private final FailureLog failures;

    StandingView(SettlementHost host, FailureLog failures) {
        this.host = host;
        this.failures = failures;
    }

    @Override
    public Component describe(UUID player, Region region) {
        return failures.get("show the standing in the entry message", () -> host.standingLine(player, region.id().toString()).orElse(null),
                null);
    }
}
