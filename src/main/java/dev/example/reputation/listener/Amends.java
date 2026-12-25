package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.AmendsSettings;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.listener.AmendsThings.Spot;
import dev.example.reputation.service.AmendsBook;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Player;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** Lets players make up for offenses against a settlement by undoing the damage in time. */
public final class Amends implements Listener {

    /** How far a golem can appear from the pumpkin that completed it, squared. */
    private static final double GOLEM_REACH_SQUARED = 16;

    private record PlacedPumpkin(UUID player, Location at, int tick) {
    }

    private final ReputationPlugin plugin;
    private final AmendsBook book;
    private PlacedPumpkin lastPumpkin;

    public Amends(ReputationPlugin plugin) {
        this.plugin = plugin;
        this.book = new AmendsBook(new AmendsThings(), problem -> plugin.getLogger().warning(problem));
    }

    public AmendsBook book() {
        return book;
    }

    /** @param cost what {@link CaptureApplier#apply} says the theft really changed */
    void itemsStolen(UUID player, String settlementId, Map<ItemStack, Integer> items, List<LedgerChange> cost) {
        owe(player, settlementId, AmendsKind.RETURNED_ITEMS, items, cost);
    }

    void itemsAdded(UUID player, String settlementId, Map<ItemStack, Integer> items) {
        repay(player, settlementId, AmendsKind.RETURNED_ITEMS, items);
    }

    /** Must be called while the blocks are still there. */
    void containersDestroyed(UUID player, String settlementId, Collection<Block> blocks, List<LedgerChange> cost) {
        owe(player, settlementId, AmendsKind.REPLACED_CONTAINER,
                blocks.stream().collect(Collectors.toMap(
                        block -> Spot.of(block, plugin.containers().playerOwner(block).orElse(null)), block -> 1, (a, b) -> a)), cost);
    }

    /** @return the container this one replaces, if the player destroyed it; its owner gets this one */
    Optional<Spot> containerPlaced(Player player, Block block) {
        Optional<Settlement> settlement = plugin.locator().at(block.getLocation());
        if (settlement.isEmpty()) {
            return Optional.empty();
        }
        String settlementId = settlement.get().id();
        Optional<Spot> replaced = book.owed(player.getUniqueId(), settlementId, System.currentTimeMillis()).stream()
                .filter(owed -> owed.kind() == AmendsKind.REPLACED_CONTAINER)
                .flatMap(owed -> owed.missing().keySet().stream()).map(Spot.class::cast)
                .filter(spot -> spot.isReplacedBy(block)).findFirst()
                .filter(spot -> repay(player.getUniqueId(), settlementId, AmendsKind.REPLACED_CONTAINER,
                        Map.of(spot, 1)));
        if (replaced.isEmpty()) {
            return replaced;
        }
        UUID owner = replaced.get().owner();
        plugin.worldLink().publish(Notice.answer(player).chat(Component.text(
                "This replaces what you destroyed, so it belongs to "
                        + (owner == null ? settlement.get().displayName() : plugin.worldLink().nameOf(owner)) + " now.",
                NamedTextColor.GRAY)));
        return replaced;
    }

    void golemKilled(UUID player, String settlementId, List<LedgerChange> cost) {
        owe(player, settlementId, AmendsKind.REBUILT_GOLEM, Map.of(AmendsKind.REBUILT_GOLEM, 1), cost);
    }

    void villagerKilled(UUID player, String settlementId, List<LedgerChange> cost) {
        owe(player, settlementId, AmendsKind.CURED_VILLAGER, Map.of(AmendsKind.CURED_VILLAGER, 1), cost);
    }

    /** The game doesn't say who built a golem, but it appears right after its pumpkin is placed. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Material type = event.getBlockPlaced().getType();
        if (type == Material.CARVED_PUMPKIN || type == Material.JACK_O_LANTERN) {
            lastPumpkin = new PlacedPumpkin(event.getPlayer().getUniqueId(), event.getBlockPlaced().getLocation(),
                    plugin.getServer().getCurrentTick());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGolemBuilt(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.BUILD_IRONGOLEM
                || !(event.getEntity() instanceof IronGolem) || lastPumpkin == null) {
            return;
        }
        PlacedPumpkin pumpkin = lastPumpkin;
        Location at = event.getLocation();
        if (pumpkin.tick() != plugin.getServer().getCurrentTick() || !pumpkin.at().getWorld().equals(at.getWorld())
                || pumpkin.at().toCenterLocation().distanceSquared(at) > GOLEM_REACH_SQUARED) {
            return;
        }
        lastPumpkin = null;
        plugin.locator().at(at).ifPresent(s -> repay(pumpkin.player(), s.id(), AmendsKind.REBUILT_GOLEM,
                Map.of(AmendsKind.REBUILT_GOLEM, 1)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCured(EntityTransformEvent event) {
        if (event.getTransformReason() != EntityTransformEvent.TransformReason.CURED
                || !(event.getEntity() instanceof ZombieVillager villager) || villager.getConversionPlayer() == null) {
            return;
        }
        UUID healer = villager.getConversionPlayer().getUniqueId();
        plugin.locator().at(villager.getLocation()).ifPresent(s -> repay(healer, s.id(), AmendsKind.CURED_VILLAGER,
                Map.of(AmendsKind.CURED_VILLAGER, 1)));
    }

    /** What the player can still do to make up for offenses against a settlement, as sentences. */
    public List<String> describe(UUID player, String settlementId) {
        long now = System.currentTimeMillis();
        List<String> result = new ArrayList<>();
        for (AmendsBook.Owed owed : book.owed(player, settlementId, now)) {
            if (plugin.settings().redemption().amends().percent(owed.kind()) == 0) {
                continue;
            }
            String what = switch (owed.kind()) {
                case RETURNED_ITEMS -> "put back " + owed.missing().entrySet().stream()
                        .map(e -> e.getValue() + " " + name(((ItemStack) e.getKey()).getType()))
                        .sorted().collect(Collectors.joining(", "));
                case REPLACED_CONTAINER -> "replace the " + owed.missing().keySet().stream().map(Spot.class::cast)
                        .map(s -> name(s.type()) + " at " + s.x() + " " + s.y() + " " + s.z())
                        .sorted().collect(Collectors.joining(", "));
                case REBUILT_GOLEM -> "build an iron golem there";
                case CURED_VILLAGER -> "cure a zombie villager there";
            };
            long hours = Math.ceilDiv(owed.expiresAt() - now, 3_600_000L);
            result.add("To make amends, " + what + " (within " + hours + "h).");
        }
        return result;
    }

    private static String name(Material type) {
        return type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private void owe(UUID player, String settlementId, AmendsKind kind, Map<?, Integer> missing,
            List<LedgerChange> cost) {
        AmendsSettings settings = plugin.settings().redemption().amends();
        if (settings.percent(kind) > 0) {
            long now = System.currentTimeMillis();
            book.owe(player, settlementId, kind, missing, cost, now, now + settings.windowMillis());
        }
    }

    /** @return whether any of it was owed */
    private boolean repay(UUID playerId, String settlementId, AmendsKind kind, Map<?, Integer> given) {
        int percent = plugin.settings().redemption().amends().percent(kind);
        Player player = plugin.getServer().getPlayer(playerId);
        if (percent == 0 || given.isEmpty() || (player != null && Exemptions.isExempt(player))) {
            return false;
        }
        long now = System.currentTimeMillis();
        AmendsBook.Repayment repayment = book.repay(playerId, settlementId, kind, given, now);
        for (List<LedgerChange> offense : repayment.settled()) {
            for (LedgerChange change : offense) {
                try {
                    plugin.service().refund(change, percent, kind.id(), now);
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Could not refund reputation (" + kind.id() + "): " + e.getMessage());
                }
            }
        }
        if (!repayment.settled().isEmpty() && player != null && plugin.settings().standing().announce()) {
            String name = plugin.service().settlements().byId(settlementId).map(Settlement::displayName)
                    .orElse(settlementId);
            plugin.worldLink().publish(Notice.answer(player)
                    .chat(Component.text(name + " accepts your amends.", NamedTextColor.GREEN)));
        }
        return repayment.accepted();
    }

    /** Counts what is in a container by kind of item. */
    static Map<ItemStack, Integer> count(ItemStack[] contents) {
        Map<ItemStack, Integer> counts = new HashMap<>();
        for (ItemStack stack : contents) {
            if (stack != null && !stack.isEmpty()) {
                counts.merge(stack.asOne(), stack.getAmount(), Integer::sum);
            }
        }
        return counts;
    }
}
