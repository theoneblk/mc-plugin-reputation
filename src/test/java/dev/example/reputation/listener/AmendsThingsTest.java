package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.listener.AmendsThings.Spot;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

/** Items need a running server to be read or written, so they are not covered here. */
class AmendsThingsTest {

    private final AmendsThings things = new AmendsThings();

    private void assertRoundTrips(AmendsKind kind, Object thing) {
        assertEquals(thing, things.read(kind, things.write(kind, thing)));
    }

    @Test
    void whatIsReadEqualsWhatWasWritten() {
        assertRoundTrips(AmendsKind.REPLACED_CONTAINER, new Spot("world", 1, 64, 2, Material.CHEST));
        assertRoundTrips(AmendsKind.REPLACED_CONTAINER,
                new Spot("My old wörld ", -30_000_000, -64, 29_999_999, Material.TRAPPED_CHEST));
        assertRoundTrips(AmendsKind.REBUILT_GOLEM, AmendsKind.REBUILT_GOLEM);
        assertRoundTrips(AmendsKind.CURED_VILLAGER, AmendsKind.CURED_VILLAGER);
    }
}
