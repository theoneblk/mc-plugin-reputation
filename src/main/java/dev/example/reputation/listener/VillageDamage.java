package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.VillageDamagePolicy;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Counts what players destroy of the buildings that discovered villages were generated with. What players placed
 * there is not the village's, and containers with a known owner are {@link TheftCaptureListener}'s.
 */
public final class VillageDamage {

    private record Culprit(UUID player, String settlementId) {
    }

    private final ReputationPlugin plugin;
    private final VillageBuildings buildings;
    /** Blocks destroyed since the last offense, always fewer than make up one. */
    private final Map<Culprit, Integer> uncounted = new HashMap<>();

    public VillageDamage(ReputationPlugin plugin) {
        this(plugin, new VillageBuildings());
    }

    VillageDamage(ReputationPlugin plugin, VillageBuildings buildings) {
        this.plugin = plugin;
        this.buildings = buildings;
    }

    /** Whether a block that a player places here must be remembered, to tell it from the village's own. */
    public boolean mustRemember(Block placed) {
        return villageAt(placed).isPresent() && buildings.contains(placed);
    }

    /** Must be called while the blocks are still there. */
    void destroyed(Player player, Collection<Block> blocks) {
        EventCaptureSettings.VillageDamage settings = plugin.settings().eventCapture().villageDamage();
        if (!settings.enabled() || Exemptions.isExempt(player)) {
            return;
        }
        Set<Block> whole = new LinkedHashSet<>();
        blocks.forEach(block -> whole.add(placedHalf(block)));
        Map<String, Integer> bySettlement = new HashMap<>();
        for (Block block : whole) {
            villageAt(block).filter(village -> isVillages(block))
                    .ifPresent(village -> bySettlement.merge(village.id(), 1, Integer::sum));
        }
        bySettlement.forEach((settlementId, count) -> {
            Culprit culprit = new Culprit(player.getUniqueId(), settlementId);
            int total = uncounted.getOrDefault(culprit, 0) + count;
            uncounted.put(culprit, total % VillageDamagePolicy.BLOCKS_PER_OFFENSE);
            CaptureApplier.apply(plugin.service(), VillageDamagePolicy.onDamage(player.getUniqueId(), settlementId,
                    total / VillageDamagePolicy.BLOCKS_PER_OFFENSE, settings), plugin.getLogger());
        });
    }

    private Optional<Settlement> villageAt(Block block) {
        return plugin.locator().at(block.getLocation()).filter(Settlement::discovered);
    }

    private boolean isVillages(Block block) {
        return buildings.contains(block) && !plugin.worldLink().isPlaced(block)
                && plugin.worldLink().containers().owner(block).isEmpty()
                && !plugin.worldLink().isLawless(block.getLocation());
    }

    /** Doors and beds are two blocks but one thing, and only the half that was placed is remembered. */
    private static Block placedHalf(Block block) {
        BlockData data = block.getBlockData();
        if (data instanceof Door door && door.getHalf() == Bisected.Half.TOP) {
            return block.getRelative(BlockFace.DOWN);
        }
        if (data instanceof Bed bed && bed.getPart() == Bed.Part.HEAD) {
            return block.getRelative(bed.getFacing().getOppositeFace());
        }
        return block;
    }
}
