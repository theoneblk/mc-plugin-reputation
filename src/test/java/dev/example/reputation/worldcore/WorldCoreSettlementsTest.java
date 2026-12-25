package dev.example.reputation.worldcore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.Settlement;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.WorldCore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

class WorldCoreSettlementsTest {

    private final LinkFixture f = new LinkFixture();
    private final WorldCoreSettlements settlements = new WorldCoreSettlements(f.core);

    @Test
    void everySettlementCountsWhoeverMadeItAndOnlyVillagesAreDiscovered() {
        Region village = f.settlement("Ashford", Region.OWNER_WORLDCORE, 0);
        Region camp = f.settlement("Camp", Region.OWNER_ADMIN, 100);

        assertEquals(List.of(new Settlement(village.id().toString(), "Ashford", true),
                new Settlement(camp.id().toString(), "Camp", false)), settlements.all());
    }

    @Test
    void findsTheSettlementAtALocation() {
        Region camp = f.settlement("Camp", Region.OWNER_ADMIN, 0);

        assertEquals(Optional.of(camp.id().toString()), settlements.at(f.at(5, 5, 5)).map(Settlement::id));
        assertEquals(Optional.empty(), settlements.at(f.at(500, 5, 500)));
        assertEquals(Optional.empty(), settlements.at(new Location(null, 5, 5, 5)));
    }

    @Test
    void aRenameShowsAtOnce() {
        Region camp = f.settlement("Camp", Region.OWNER_ADMIN, 0);
        f.core.putRegion(new Region(camp.id(), f.world, true, "Harbour", WorldCore.SETTLEMENT, camp.owner(),
                camp.bounds(), 0, 0L));

        assertEquals("Harbour", settlements.byId(camp.id().toString()).orElseThrow().displayName());
    }

    @Test
    void idsOfOtherThingsAreNotSettlements() {
        Region base = f.base();

        assertFalse(settlements.contains(base.id().toString()), "a base region");
        assertFalse(settlements.contains(UUID.randomUUID().toString()), "unknown");
        assertFalse(settlements.contains("riverside"), "an id from an old config.yml");
        assertTrue(settlements.all().isEmpty());
    }
}
