package dev.example.reputation.worldcore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.example.reputation.domain.Settlement;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.SettlementType;
import dev.example.worldcore.api.WorldCore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;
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
    void onlyVillagesCountAmongTheStructuresWorldCoreSettles() {
        Region village = f.settlement("Ashford", Region.OWNER_WORLDCORE, 0);
        f.core.putStructure(village.id(), "minecraft:village_plains");
        Region packVillage = f.settlement("Elmwick", Region.OWNER_WORLDCORE, 100);
        f.core.putStructure(packVillage.id(), "alpha:large_village");
        Region wreck = f.settlement("Saltford", Region.OWNER_WORLDCORE, 200);
        f.core.putStructure(wreck.id(), "minecraft:shipwreck");

        assertEquals(List.of("Ashford", "Elmwick"), settlements.all().stream().map(Settlement::displayName).toList());
        assertFalse(settlements.contains(wreck.id().toString()));
        assertEquals(Optional.empty(), settlements.at(f.at(205, 5, 5)));
    }

    @Test
    void playersClaimsDoNotCountButAVillageUnderOneDoes() {
        Region claim = f.settlement("Steve's Claim", Region.OWNER_ADMIN, 0);
        f.core.putSettlementType(claim.id(), SettlementType.PLAYER_CLAIM);
        assertEquals(List.of(), settlements.all());
        assertFalse(settlements.contains(claim.id().toString()));
        assertEquals(Optional.empty(), settlements.at(f.at(5, 5, 5)));

        f.settlement("Ashford", Region.OWNER_WORLDCORE, 0);
        assertEquals(Optional.of("Ashford"), settlements.at(f.at(5, 5, 5)).map(Settlement::displayName));
    }

    @Test
    void aPlaceIsLawlessIfAnyRegionThereHasTheTag() {
        Region village = f.settlement("Ashford", Region.OWNER_WORLDCORE, 0);
        Region base = f.base();
        WorldLink link = f.connect(f);
        Key lawless = new Key("reputation", "lawless");
        assertFalse(link.isLawless(f.at(5, 5, 5)));

        f.core.setTag(village.id(), lawless, true);
        assertTrue(link.isLawless(f.at(5, 5, 5)));
        assertFalse(link.isLawless(f.at(5, 500, 5)));

        f.core.setTag(village.id(), lawless, false);
        f.core.setTag(base.id(), lawless, true);
        assertTrue(link.isLawless(f.at(5, 5, 5)));
    }

    @Test
    void aTownIsFoundUnderAStructureThatLiesAboveIt() {
        Region town = f.settlement("Harbour", "towns", 0);
        f.core.claim(townsPlugin());
        Region wreck = new Region(UUID.randomUUID(), f.world, true, "Saltford", WorldCore.SETTLEMENT,
                Region.OWNER_WORLDCORE, town.bounds(), 5, 0L);
        f.core.putRegion(wreck);
        f.core.putStructure(wreck.id(), "minecraft:shipwreck");

        assertEquals(Optional.of("Harbour"), settlements.at(f.at(5, 5, 5)).map(Settlement::displayName));
    }

    private static Plugin townsPlugin() {
        Plugin towns = mock(Plugin.class);
        when(towns.getName()).thenReturn("Towns");
        when(towns.isEnabled()).thenReturn(true);
        return towns;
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
