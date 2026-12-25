package dev.example.reputation.command;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.Settlements;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.storage.ReputationRepository;
import dev.example.reputation.worldcore.WorldLink;
import dev.example.worldcore.api.Commands;
import dev.example.worldcore.api.StorageException;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * {@code /reputation me|show|top|fine|donate} (see {@link StandingCommands}),
 * {@code /reputation wanted|bounty|forgive} (see {@link BountyCommands}),
 * {@code /reputation get|set <player> <player|settlement> <target> <category> [value]},
 * {@code /reputation history <player|settlement> <target> [actor] [limit]},
 * {@code /reputation reload}.
 */
public final class ReputationCommand implements CommandExecutor {

    private static final String USAGE =
            "Usage: /reputation me, /reputation show <player>, /reputation top [settlement], "
                    + "/reputation fine [settlement] [points], "
                    + "/reputation donate, /reputation wanted, "
                    + "/reputation bounty <player> <emeralds>, /reputation bounty cancel <player>, "
                    + "/reputation forgive <player>, "
                    + "/reputation get|set <player> <player|settlement> <target> <category> [value], "
                    + "/reputation history <player|settlement> <target> [actor] [limit], "
                    + "/reputation container settlement|<player>, or /reputation reload";

    private static final int MAX_HISTORY = 50;

    private final ReputationPlugin plugin;
    private final StandingCommands standing;
    private final BountyCommands bounties;

    public ReputationCommand(ReputationPlugin plugin) {
        this.plugin = plugin;
        this.standing = new StandingCommands(plugin);
        this.bounties = new BountyCommands(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "me" -> standing.me(sender);
            case "show" -> standing.show(sender, args);
            case "top" -> standing.top(sender, args);
            case "fine" -> standing.fine(sender, args);
            case "donate" -> standing.donate(sender);
            case "wanted" -> bounties.wanted(sender);
            case "bounty" -> bounties.bounty(sender, args);
            case "forgive" -> bounties.forgive(sender, args);
            case "get" -> get(sender, args);
            case "set" -> set(sender, args);
            case "history" -> history(sender, args);
            case "container" -> container(sender, args);
            case "reload" -> reload(sender);
            default -> Commands.error(sender, USAGE);
        }
        return true;
    }

    private void get(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "reputation.view")) {
            return;
        }
        if (args.length != 5) {
            Commands.error(sender, "Usage: /reputation get <player> <player|settlement> <target> <category>");
            return;
        }

        ReputationService service = plugin.service();
        UUID actor = knownPlayer(sender, plugin.worldLink(), args[1]);
        if (actor == null) {
            return;
        }
        ReputationTarget target = parseTarget(sender, args[2], args[3]);
        if (target == null) {
            return;
        }
        String categoryId = args[4];

        try {
            int score = service.settle(actor, target, categoryId, System.currentTimeMillis());
            Commands.success(sender, describe(actor, target, categoryId) + ": " + score);
        } catch (IllegalArgumentException e) {
            Commands.error(sender, e.getMessage());
        }
    }

    private void set(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "reputation.admin")) {
            return;
        }
        if (args.length != 6) {
            Commands.error(sender, "Usage: /reputation set <player> <player|settlement> <target> <category> <value>");
            return;
        }

        ReputationService service = plugin.service();
        UUID actor = knownPlayer(sender, plugin.worldLink(), args[1]);
        if (actor == null) {
            return;
        }
        ReputationTarget target = parseTarget(sender, args[2], args[3]);
        if (target == null) {
            return;
        }
        String categoryId = args[4];

        int value;
        try {
            value = Integer.parseInt(args[5]);
        } catch (NumberFormatException e) {
            Commands.error(sender, args[5] + " is not a whole number.");
            return;
        }

        try {
            int score = service.set(actor, target, categoryId, value, "admin-set");
            Commands.success(sender, describe(actor, target, categoryId) + " set to " + score);
        } catch (IllegalArgumentException e) {
            Commands.error(sender, e.getMessage());
        }
    }

    private void history(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "reputation.view")) {
            return;
        }
        if (args.length < 3) {
            Commands.error(sender, "Usage: /reputation history <player|settlement> <target> [actor] [limit]");
            return;
        }
        ReputationTarget target = parseTarget(sender, args[1], args[2]);
        if (target == null) {
            return;
        }
        UUID actorFilter = null;
        if (args.length >= 4) {
            actorFilter = knownPlayer(sender, plugin.worldLink(), args[3]);
            if (actorFilter == null) {
                return;
            }
        }
        int limit = 10;
        if (args.length >= 5) {
            try {
                limit = Integer.parseInt(args[4]);
            } catch (NumberFormatException e) {
                Commands.error(sender, args[4] + " is not a whole number.");
                return;
            }
            if (limit < 1 || limit > MAX_HISTORY) {
                Commands.error(sender, "Limit must be between 1 and " + MAX_HISTORY + ".");
                return;
            }
        }
        ReputationRepository repository = plugin.repository();

        TargetType targetType = target.type();
        String targetId = target.id();
        UUID finalActorFilter = actorFilter;
        int finalLimit = limit;
        // Not handed to storage yet. What was handed over before is written before the query below runs.
        List<HistoryEntry> recent = plugin.service().history().pending().stream()
                .filter(entry -> entry.targetType() == targetType && entry.targetId().equals(targetId)
                        && (finalActorFilter == null || finalActorFilter.equals(entry.actor())))
                .toList().reversed();
        plugin.storage().submit(() -> {
            List<HistoryEntry> entries;
            try {
                entries = Stream.concat(recent.stream(),
                        repository.loadRecentHistory(targetType, targetId, finalActorFilter, finalLimit).stream())
                        .limit(finalLimit).toList();
            } catch (StorageException e) {
                onMainThread(() -> Commands.error(sender, e.getMessage()));
                return;
            }
            onMainThread(() -> {
                if (entries.isEmpty()) {
                    Commands.warn(sender, "No history found.");
                    return;
                }
                for (HistoryEntry entry : entries) {
                    Commands.info(sender, describeHistory(entry));
                }
            });
        });
    }

    private void onMainThread(Runnable work) {
        if (plugin.isEnabled()) { // not while shutting down
            Bukkit.getScheduler().runTask(plugin, work);
        }
    }

    private void container(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "reputation.admin")) {
            return;
        }
        if (!(sender instanceof Player player) || args.length != 2) {
            Commands.error(sender, "Usage (in game, looking at a container): /reputation container settlement|<player>");
            return;
        }
        UUID owner = null;
        if (!args[1].equalsIgnoreCase("settlement")) {
            owner = knownPlayer(sender, plugin.worldLink(), args[1]);
            if (owner == null) {
                return;
            }
        }
        Block block = player.getTargetBlockExact(6);
        if (block == null || !(block.getState(false) instanceof Container container)) {
            Commands.error(sender, "Look at a container.");
            return;
        }
        for (Block part : plugin.containers().blocksOf(container.getInventory(), block)) {
            plugin.containers().setOwner(part, owner);
        }
        Commands.success(sender, "This container now belongs to "
                + (owner == null ? "the settlement." : args[1] + "."));
    }

    private void reload(CommandSender sender) {
        if (Commands.allowed(sender, "reputation.admin")) {
            Commands.reload(sender, plugin::reloadSettings);
        }
    }

    private ReputationTarget parseTarget(CommandSender sender, String targetType, String target) {
        String type = targetType.toLowerCase(Locale.ROOT);
        return switch (type) {
            case "player" -> {
                UUID player = knownPlayer(sender, plugin.worldLink(), target);
                yield player == null ? null : ReputationTarget.player(player);
            }
            case "settlement" -> {
                Settlement known = knownSettlement(sender, plugin.service().settlements(), target);
                yield known == null ? null : ReputationTarget.settlement(known.id());
            }
            default -> {
                Commands.error(sender, "Target type must be 'player' or 'settlement', not '" + targetType + "'.");
                yield null;
            }
        };
    }

    /** The settlement with this id or name, or null after telling the sender why there isn't one. */
    static Settlement knownSettlement(CommandSender sender, Settlements settlements, String text) {
        List<Settlement> found = named(settlements, text);
        if (found.size() == 1) {
            return found.getFirst();
        }
        Commands.error(sender, found.isEmpty() ? "Unknown settlement: " + text
                : "Several settlements are called " + text + ". Use an id: "
                        + found.stream().map(Settlement::id).collect(Collectors.joining(", ")));
        return null;
    }

    /** The settlement with this id, or else all with this name, where an underscore stands for a space. */
    static List<Settlement> named(Settlements settlements, String text) {
        return settlements.byId(text).map(List::of).orElseGet(() -> settlements.all().stream()
                .filter(settlement -> settlement.commandName().equalsIgnoreCase(text)).toList());
    }

    /** The id of a player this server has seen, or null after telling the sender there is none. */
    static UUID knownPlayer(CommandSender sender, WorldLink links, String name) {
        UUID player = links.playerId(name).orElse(null);
        if (player == null) {
            Commands.error(sender, "Unknown player: " + name);
        }
        return player;
    }

    private String describe(UUID actor, ReputationTarget target, String categoryId) {
        String targetName = target.type() == TargetType.PLAYER
                ? plugin.worldLink().nameOf(UUID.fromString(target.id()))
                : plugin.service().settlements().byId(target.id()).map(Settlement::displayName).orElse(target.id());
        return plugin.worldLink().nameOf(actor) + " -> " + target.type().name().toLowerCase(Locale.ROOT) + " " + targetName
                + " [" + categoryId + "]";
    }

    private String describeHistory(HistoryEntry entry) {
        String sign = entry.delta() >= 0 ? "+" : "";
        return Instant.ofEpochMilli(entry.timestampMillis()) + " " + plugin.worldLink().nameOf(entry.actor()) + " " + sign + entry.delta()
                + " " + entry.categoryId() + " (" + entry.cause() + ")";
    }
}
