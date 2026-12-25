package dev.example.reputation.command;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.WantedSettings;
import dev.example.reputation.listener.Exemptions;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.worldcore.api.Commands;
import dev.example.worldcore.api.Economy;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** {@code /reputation wanted}, {@code bounty <player> <amount> [emeralds|money]}, {@code bounty cancel <player>}, {@code forgive <player>}. */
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
        wanted.stream().sorted(Comparator.comparingLong((UUID id) -> plugin.bounties().total(id).money())
                        .thenComparingInt(id -> plugin.bounties().total(id).emeralds()).reversed())
                .limit(LIST_LENGTH)
                .forEach(id -> Commands.info(sender, plugin.worldLink().nameOf(id) + ": bounty "
                        + describe(plugin.bounties().total(id))));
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
        if (!settings.enabled() || (settings.maxBountyEmeralds() == 0 && settings.maxBountyMoney() == 0)) {
            Commands.error(player, "Bounties are turned off.");
            return;
        }
        boolean money = args.length == 4 && args[3].equalsIgnoreCase("money");
        if (args.length != 3 && !money && !(args.length == 4 && args[3].equalsIgnoreCase("emeralds"))) {
            Commands.error(player, "Usage: /reputation bounty <player> <amount> [emeralds|money], or /reputation bounty cancel <player>");
            return;
        }
        Economy economy = money ? plugin.worldLink().economy().orElse(null) : null;
        if (money ? economy == null || settings.maxBountyMoney() == 0 : settings.maxBountyEmeralds() == 0) {
            Commands.error(player, money ? "Bounties can't be paid in money here."
                    : "Bounties can't be paid in emeralds here. Add \"money\" after the amount.");
            return;
        }
        UUID targetId = Commands.knownPlayer(player, args[1], plugin.worldLink()::playerId);
        if (targetId == null) {
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            Commands.error(player, args[2] + " is not a whole number.");
            return;
        }
        Reward placed = plugin.bounties().placedBy(targetId, player.getUniqueId());
        long room = money ? settings.maxBountyMoney() - placed.money()
                : settings.maxBountyEmeralds() - placed.emeralds();
        if (amount < 1 || amount > room) {
            Commands.error(player, room < 1 ? "You have already put the most you can on " + plugin.worldLink().nameOf(targetId) + "."
                    : "The bounty must be between 1 and " + (money ? economy.format(BigDecimal.valueOf(room)) : room + " emeralds") + ".");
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
        if (!money && Exemptions.hasFreeItems(player)) {
            Commands.error(player, "You can't pay a bounty in emeralds in creative mode.");
            return;
        }
        if (money ? !economy.take(player, BigDecimal.valueOf(amount)) : !Emeralds.take(player, amount)) {
            Commands.error(player, "You don't have " + (money ? economy.format(BigDecimal.valueOf(amount)) + "."
                    : amount + " emeralds in your inventory."));
            return;
        }
        plugin.bounties().add(targetId, player.getUniqueId(),
                money ? new Reward(0, amount) : new Reward(amount, 0));
        player.saveData(); // as promptly as the bounty, or a crash could double the emeralds
        plugin.saveBounties();
        Component news = Component.text("The bounty on " + plugin.worldLink().nameOf(targetId) + " is now "
                + describe(plugin.bounties().total(targetId)) + ".", NamedTextColor.GOLD);
        plugin.worldLink().publish((settings.announce()
                ? Notice.newsForEveryone().about(player.getUniqueId(), targetId)
                : Notice.answer(player)).chat(news));
    }

    private void cancel(Player player, String targetName) {
        UUID targetId = Commands.knownPlayer(player, targetName, plugin.worldLink()::playerId);
        if (targetId == null) {
            return;
        }
        Reward placed = plugin.bounties().placedBy(targetId, player.getUniqueId());
        if (placed.isEmpty()) {
            Commands.error(player, "You have no bounty on " + plugin.worldLink().nameOf(targetId) + ".");
            return;
        }
        boolean moneyPaid = Money.give(player, placed.money(), plugin.worldLink());
        Reward refund = plugin.bounties().cancel(targetId, player.getUniqueId(), moneyPaid);
        plugin.saveBounties();
        Emeralds.give(player, refund.emeralds());
        player.saveData();
        plugin.wanted().refresh(targetId);
        if (!refund.isEmpty()) {
            Commands.success(player, "Cancelled. You got " + describe(refund) + " back.");
        }
        if (!moneyPaid) {
            Commands.error(player, "The economy could not pay " + describe(new Reward(0, placed.money()))
                    + " back, so it is still on " + plugin.worldLink().nameOf(targetId) + ". Try again later.");
        }
    }

    private String describe(Reward reward) {
        return Money.describe(reward, plugin.worldLink());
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
        UUID offender = Commands.knownPlayer(player, args[1], plugin.worldLink()::playerId);
        if (offender == null) {
            return;
        }
        int hostility = hostilityToward(offender, player);
        if (hostility <= 0) {
            Commands.info(player, plugin.worldLink().nameOf(offender) + " has done nothing to you that needs forgiving.");
            return;
        }
        plugin.service().redeem(offender, ReputationTarget.player(player.getUniqueId()),
                ReputationCategory.HOSTILITY, hostility, "forgiven",
                System.currentTimeMillis());
        Commands.success(player, "You forgave " + plugin.worldLink().nameOf(offender) + ". A bounty you placed stays until you cancel it.");
    }

    private int hostilityToward(UUID offender, Player victim) {
        return plugin.service().settle(offender, ReputationTarget.player(victim.getUniqueId()),
                ReputationCategory.HOSTILITY, System.currentTimeMillis());
    }
}
