package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.TheftCapturePolicy;
import dev.example.worldcore.api.Explosions;

import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Captures breaking a protected block inside a settlement's region, by hand or with an explosion, as theft, and
 * passes everything destroyed on to {@link VillageDamage}.
 */
public final class TheftCaptureListener implements Listener {

    private final ReputationPlugin plugin;
    private final VillageDamage villageDamage;

    public TheftCaptureListener(ReputationPlugin plugin, VillageDamage villageDamage) {
        this.plugin = plugin;
        this.villageDamage = villageDamage;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        destroyed(event.getPlayer(), List.of(event.getBlock()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (Explosions.destroyBlocks(event.getExplosionResult())
                && plugin.attackers().responsible(event.getEntity()) instanceof Player player) {
            destroyed(player, event.blockList());
        }
    }

    /** Beds and respawn anchors. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        Player player = plugin.attackers().whoSetOff(event.getBlock().getLocation());
        if (player != null && Explosions.destroyBlocks(event.getExplosionResult())) {
            destroyed(player, event.blockList());
        }
    }

    /** One explosion is at most one theft per settlement, however many containers it destroys. */
    private void destroyed(Player player, List<Block> blocks) {
        villageDamage.destroyed(player, blocks);
        EventCaptureSettings.Theft settings = plugin.settings().eventCapture().theft();
        UUID id = player.getUniqueId();
        Map<String, List<Block>> bySettlement = new LinkedHashMap<>();
        for (Block block : blocks) {
            if (TheftCapturePolicy.protectsBlock(block.getState(false) instanceof Container,
                    block.getType().name(), settings)) {
                plugin.locator().at(block.getLocation())
                        .filter(s -> plugin.containers().isProtectedFrom(id, block, s))
                        .ifPresent(s -> bySettlement.computeIfAbsent(s.id(), key -> new ArrayList<>()).add(block));
            }
        }
        bySettlement.forEach((settlementId, destroyed) -> {
            List<LedgerChange> cost = CaptureApplier.apply(plugin.service(),
                    TheftCapturePolicy.onProtectedBlockBroken(id, settlementId,
                            destroyed.stream().map(plugin.containers()::playerOwner).flatMap(Optional::stream)
                                    .toList(), settings), plugin.getLogger());
            plugin.amends().containersDestroyed(id, settlementId, destroyed, cost);
        });
    }
}
