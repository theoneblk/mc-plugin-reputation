package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.api.ReputationChangeEvent;
import dev.example.reputation.api.StandingTierChangeEvent;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.ReputationObserver;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Shows players their reputation changing, and tells other plugins. One
 * action can cause several changes, so messages are combined and sent on
 * the next tick.
 */
public final class StandingNotifier implements ReputationObserver {

    private record Standing(UUID player, String settlementId) {
    }

    private final ReputationPlugin plugin;
    /** Summed score changes since the last message, by player, target, and category. */
    private final Map<UUID, Map<ReputationTarget, Map<String, Integer>>> scores = new HashMap<>();
    /** The tier each player had before the changes not yet announced. */
    private final Map<Standing, StandingTier> tiersBefore = new LinkedHashMap<>();
    private boolean scheduled;

    public StandingNotifier(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    public static NamedTextColor color(StandingTier tier) {
        return switch (tier) {
            case OUTLAW -> NamedTextColor.DARK_RED;
            case DISTRUSTED -> NamedTextColor.RED;
            case NEUTRAL -> NamedTextColor.GRAY;
            case TRUSTED -> NamedTextColor.GREEN;
            case HONORED -> NamedTextColor.GOLD;
        };
    }

    @Override
    public void scoreChanged(UUID actor, ReputationTarget target, String categoryId, int oldScore, int newScore,
            String cause) {
        scores.computeIfAbsent(actor, id -> new LinkedHashMap<>())
                .computeIfAbsent(target, t -> new LinkedHashMap<>())
                .merge(categoryId, newScore - oldScore, Integer::sum);
        schedule();
        if (target.type() == TargetType.PLAYER) {
            plugin.wanted().refresh(actor);
        }
        new ReputationChangeEvent(actor, target, categoryId, oldScore, newScore, cause).callEvent();
    }

    @Override
    public void tierChanged(UUID actor, String settlementId, StandingTier oldTier, StandingTier newTier) {
        tiersBefore.putIfAbsent(new Standing(actor, settlementId), oldTier);
        schedule();
        plugin.worldLink().tierChanged(actor, settlementId, oldTier, newTier);
        new StandingTierChangeEvent(actor, settlementId, oldTier, newTier).callEvent();
    }

    private void schedule() {
        if (!scheduled && plugin.isEnabled()) {
            scheduled = true;
            plugin.getServer().getScheduler().runTask(plugin, this::announce);
        }
    }

    private void announce() {
        scheduled = false;
        if (plugin.settings().standing().announce()) {
            scores.forEach(this::announceScores);
            tiersBefore.forEach(this::announceTier);
        }
        scores.clear();
        tiersBefore.clear();
    }

    private void announceScores(UUID playerId, Map<ReputationTarget, Map<String, Integer>> changes) {
        Player player = plugin.getServer().getPlayer(playerId);
        if (player == null) {
            return;
        }
        changes.values().forEach(scores -> scores.values().removeIf(delta -> delta == 0));
        String text = changes.entrySet().stream()
                .filter(change -> !change.getValue().isEmpty())
                .map(change -> nameOf(change.getKey()) + ": " + change.getValue().entrySet().stream()
                        .map(score -> (score.getValue() > 0 ? "+" : "") + score.getValue() + " "
                                + categoryName(score.getKey()))
                        .collect(Collectors.joining(", ")))
                .collect(Collectors.joining(" | "));
        if (text.isEmpty()) {
            return; // it all evened out
        }
        plugin.worldLink().showScores(player, Component.text(text, NamedTextColor.YELLOW));
    }

    private void announceTier(Standing standing, StandingTier before) {
        Player player = plugin.getServer().getPlayer(standing.player());
        StandingTier now = plugin.service()
                .tier(standing.player(), standing.settlementId(), System.currentTimeMillis());
        if (player == null || now == before) {
            return;
        }
        plugin.worldLink().publish(Notice.news(List.of(player)).chat(Component.text(
                        nameOf(ReputationTarget.settlement(standing.settlementId())) + " now considers you ", NamedTextColor.GRAY)
                .append(Component.text(now.displayName(), color(now)))
                .append(Component.text(". See /reputation me.", NamedTextColor.GRAY))));
    }

    private String nameOf(ReputationTarget target) {
        if (target.type() == TargetType.SETTLEMENT) {
            return plugin.service().settlements().byId(target.id()).map(Settlement::displayName).orElse(target.id());
        }
        return plugin.worldLink().nameOf(UUID.fromString(target.id()));
    }

    private String categoryName(String id) {
        return plugin.service().categories().byId(id).map(ReputationCategory::displayName).orElse(id);
    }

}
