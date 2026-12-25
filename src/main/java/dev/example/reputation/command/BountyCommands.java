package dev.example.reputation.command;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.WantedSettings;
import dev.example.reputation.listener.Exemptions;
import dev.example.worldcore.api.Commands;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** {@code /reputation wanted}, {@code bounty <player> <emeralds>}, {@code bounty cancel <player>}, {@code forgive <player>}. */
final class BountyCommands {

    private static final int LIST_LENGTH = 10;

    private final ReputationPlugin plugin;

    BountyCommands(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    void wanted(CommandSender sender) {
        if (!Commands.allowed(sender, "reputation.view")) {
            return;
        }
        List<UUID> wanted = plugin.wanted().all();
        if (wanted.isEmpty()) {
            Commands.info(sender, "Nobody is Wanted.");
            return;
        }
        wanted.stream().sorted(Comparator.comparingInt((UUID id) -> plugin.bounties().total(id)).reversed())
                .limit(LIST_LENGTH)
                .forEach(id -> Commands.info(sender, plugin.worldLink().nameOf(id) + ": bounty "
                        + plugin.bounties().total(id) + " emerald(s)"));
        if (wanted.size() > LIST_LENGTH) {
            Commands.info(sender, "...and " + (wanted.size() - LIST_LENGTH) + " more.");
        }
    }

    void bounty(CommandSender sender, String[] args) {
        Player player = Commands.player(sender, "reputation.bounty");
        if (player == null) {
            return;
        }
        WantedSettings settings = plugin.settings().wanted();
        if (args.length == 3 && args[1].equalsIgnoreCase("cancel")) {
            cancel(player, args[2]);
            return;
        }
        if (!settings.enabled() || settings.maxBounty() == 0) {
            Commands.error(player, "Bounties are turned off.");
            return;
        }
        if (args.length != 3) {
            Commands.error(player, "Usage: /reputation bounty <player> <emeralds>, or /reputation bounty cancel <player>");
            return;
        }
        UUID targetId = ReputationCommand.knownPlayer(player, plugin.worldLink(), args[1]);
        if (targetId == null) {
            return;
        }
        int emeralds;
        try {
            emeralds = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            Commands.error(player, args[2] + " is not a whole number.");
            return;
        }
        int room = settings.maxBounty() - plugin.bounties().placedBy(targetId, player.getUniqueId());
        if (emeralds < 1 || emeralds > room) {
            Commands.error(player, room < 1 ? "You have already put the most you can on " + plugin.worldLink().nameOf(targetId) + "."
                    : "The bounty must be between 1 and " + room + " emeralds.");
            return;
        }
        if (!plugin.wanted().isWanted(targetId)) {
            Commands.error(player, plugin.worldLink().nameOf(targetId) + " is not Wanted.");
            return;
        }
        if (hostilityToward(targetId, player) <= 0) {
            Commands.error(player, "Only players " + plugin.worldLink().nameOf(targetId) + " has attacked can put a bounty on them.");
            return;
        }
        if (Exemptions.hasFreeItems(player)) {
            Commands.error(player, "You can't place a bounty in creative mode.");
            return;
        }
        if (!Emeralds.take(player, emeralds)) {
            Commands.error(player, "You don't have " + emeralds + " emeralds in your inventory.");
            return;
        }
        plugin.bounties().add(targetId, player.getUniqueId(), emeralds);
        player.saveData(); // as promptly as the bounty, or a crash could double the emeralds
        plugin.saveBounties();
        Component news = Component.text("The bounty on " + plugin.worldLink().nameOf(targetId) + " is now "
                + plugin.bounties().total(targetId) + " emerald(s).", NamedTextColor.GOLD);
        plugin.worldLink().publish((settings.announce()
                ? Notice.newsForEveryone().about(player.getUniqueId(), targetId)
                : Notice.answer(player)).chat(news));
    }

    private void cancel(Player player, String targetName) {
        UUID targetId = ReputationCommand.knownPlayer(player, plugin.worldLink(), targetName);
        if (targetId == null) {
            return;
        }
        int refund = plugin.bounties().cancel(targetId, player.getUniqueId());
        if (refund == 0) {
            Commands.error(player, "You have no bounty on " + plugin.worldLink().nameOf(targetId) + ".");
            return;
        }
        plugin.saveBounties();
        Emeralds.give(player, refund);
        player.saveData();
        plugin.wanted().refresh(targetId);
        Commands.success(player, "Cancelled. You got " + refund + " emerald(s) back.");
    }

    void forgive(CommandSender sender, String[] args) {
        Player player = Commands.player(sender, "reputation.bounty");
        if (player == null) {
            return;
        }
        if (args.length != 2) {
            Commands.error(player, "Usage: /reputation forgive <player>");
            return;
        }
        UUID offender = ReputationCommand.knownPlayer(player, plugin.worldLink(), args[1]);
        if (offender == null) {
            return;
        }
        int hostility = hostilityToward(offender, player);
        if (hostility <= 0) {
            Commands.info(player, plugin.worldLink().nameOf(offender) + " has done nothing to you that needs forgiving.");
            return;
        }
        plugin.service().redeem(offender, ReputationTarget.player(player.getUniqueId()),
                plugin.settings().eventCapture().combat().attackCategory(), hostility, "forgiven",
                System.currentTimeMillis());
        Commands.success(player, "You forgave " + plugin.worldLink().nameOf(offender) + ". A bounty you placed stays until you cancel it.");
    }

    private int hostilityToward(UUID offender, Player victim) {
        return plugin.service().settle(offender, ReputationTarget.player(victim.getUniqueId()),
                plugin.settings().eventCapture().combat().attackCategory(), System.currentTimeMillis());
    }
}
