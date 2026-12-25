package dev.example.reputation.command;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ConsequenceSettings;
import dev.example.reputation.domain.DonationPolicy;
import dev.example.reputation.domain.RedemptionSettings;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.listener.Exemptions;
import dev.example.reputation.listener.StandingNotifier;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.ReputationService;
import dev.example.worldcore.api.Commands;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** {@code /reputation me}, {@code show <player>}, {@code top [settlement]}, {@code fine [settlement] [points]}, and {@code donate}: what players use themselves. */
final class StandingCommands {

    private static final int TOP_LENGTH = 10;

    private final ReputationPlugin plugin;

    StandingCommands(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    void me(CommandSender sender) {
        Player player = Commands.player(sender, "reputation.view");
        if (player == null) {
            return;
        }
        ReputationService service = plugin.service();
        UUID id = player.getUniqueId();
        String here = plugin.locator().at(player.getLocation()).map(Settlement::id).orElse(null);
        if (plugin.wanted().isWanted(id)) {
            int bounty = plugin.bounties().total(id);
            Commands.error(player, "You are Wanted: anyone may attack you without consequences."
                    + (bounty > 0 ? " There is a bounty of " + bounty + " emerald(s) on your head, until someone"
                            + " collects it or it is cancelled." : ""));
        }
        int aggression = plugin.wanted().hostility(id);
        if (aggression > 0) {
            Commands.info(player, "Hostility toward other players: " + aggression + (plugin.settings().wanted().enabled()
                    ? " (Wanted at " + plugin.settings().wanted().threshold() + ")." : ".")
                    + " It fades with time, or when they /reputation forgive you.");
        }
        for (BountyBook.Bounty bounty : plugin.bounties().placedBy(id)) {
            String target = plugin.worldLink().nameOf(bounty.target());
            Commands.info(player, "You put " + bounty.emeralds() + " emerald(s) on " + target
                    + ". Take them back with /reputation bounty cancel " + target + ".");
        }
        long now = System.currentTimeMillis();
        boolean any = false;
        for (Settlement settlement : service.settlements().all()) {
            if (!showScores(player, id, settlement, settlement.id().equals(here), now)) {
                continue;
            }
            any = true;
            int standing = service.standing(id, settlement.id(), now);
            StandingTier tier = service.tier(id, settlement.id(), now);
            effects(tier).forEach(effect -> Commands.info(player, "  " + effect));
            int crimes = service.crimesHoldingBack(id, settlement.id(), now);
            if (crimes > 0) {
                Commands.info(player, "  Your crimes hold you back: work off " + crimes + " hostility to improve.");
            } else {
                plugin.settings().standing().nextTierAt(tier).ifPresent(next -> Commands.info(player, "  "
                        + (next - standing) + " more standing to become "
                        + StandingTier.values()[tier.ordinal() + 1].displayName() + "."));
            }
            int hostility = hostility(id, settlement.id());
            if (hostility > 0 && plugin.settings().redemption().fine().enabled()) {
                Commands.info(player, "  Pay off hostility with /reputation fine " + settlement.commandName() + " <points>.");
            }
            plugin.amends().describe(id, settlement.id()).forEach(line -> Commands.info(player, "  " + line));
        }
        if (!any) {
            Commands.info(player, "No settlement knows you yet. Visit one, trade there, or defend it from monsters.");
        }
    }

    void show(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "reputation.view")) {
            return;
        }
        if (args.length != 2) {
            Commands.error(sender, "Usage: /reputation show <player>");
            return;
        }
        UUID id = ReputationCommand.knownPlayer(sender, plugin.worldLink(), args[1]);
        if (id == null) {
            return;
        }
        Commands.info(sender, plugin.worldLink().nameOf(id) + ": hostility toward other players " + plugin.wanted().hostility(id)
                + (plugin.wanted().isWanted(id)
                        ? ", Wanted with a bounty of " + plugin.bounties().total(id) + " emerald(s)." : "."));
        long now = System.currentTimeMillis();
        boolean any = false;
        for (Settlement settlement : plugin.service().settlements().all()) {
            any |= showScores(sender, id, settlement, false, now);
        }
        if (!any) {
            Commands.info(sender, "No settlement knows them yet.");
        }
    }

    /**
     * Shows a player's tier and scores with one settlement.
     *
     * @return false, having shown nothing, if they have no scores there and {@code evenWithoutAny} isn't set
     */
    private boolean showScores(CommandSender to, UUID id, Settlement settlement, boolean evenWithoutAny, long now) {
        ReputationService service = plugin.service();
        ReputationTarget target = ReputationTarget.settlement(settlement.id());
        List<String> scores = new ArrayList<>();
        for (ReputationCategory category : service.categories().all()) {
            int score = service.settle(id, target, category.id(), now);
            if (score != 0) {
                scores.add(category.displayName() + " " + score);
            }
        }
        if (scores.isEmpty() && !evenWithoutAny) {
            return false;
        }
        StandingTier tier = service.tier(id, settlement.id(), now);
        to.sendMessage(Component.text(settlement.displayName() + ": ", NamedTextColor.WHITE)
                .append(Component.text(tier.displayName() + " (" + service.standing(id, settlement.id(), now) + ")",
                        StandingNotifier.color(tier))));
        if (!scores.isEmpty()) {
            Commands.info(to, "  " + String.join(", ", scores));
        }
        return true;
    }

    void top(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "reputation.view")) {
            return;
        }
        Optional<Settlement> settlement = Optional.empty();
        if (args.length == 2) {
            settlement = Optional.ofNullable(ReputationCommand.knownSettlement(sender,
                    plugin.service().settlements(), args[1]));
            if (settlement.isEmpty()) {
                return;
            }
        } else if (args.length == 1 && sender instanceof Player player) {
            settlement = plugin.locator().at(player.getLocation());
        }
        if (settlement.isEmpty()) {
            Commands.error(sender, "Usage: /reputation top [settlement]. Without a settlement, stand inside one.");
            return;
        }
        String id = settlement.get().id();
        List<ReputationService.Ranked> ranking = plugin.service().ranking(id, TOP_LENGTH);
        if (ranking.isEmpty()) {
            Commands.info(sender, "Nobody has made a name for themselves in " + settlement.get().displayName() + " yet.");
            return;
        }
        Commands.info(sender, "Best regarded in " + settlement.get().displayName() + ":");
        for (int i = 0; i < ranking.size(); i++) {
            ReputationService.Ranked ranked = ranking.get(i);
            String name = plugin.worldLink().nameOf(ranked.player());
            StandingTier tier = plugin.service().tier(ranked.player(), id, System.currentTimeMillis());
            sender.sendMessage(Component.text((i + 1) + ". " + name + ": ",
                    NamedTextColor.WHITE).append(Component.text(tier.displayName() + " (" + ranked.standing() + ")",
                            StandingNotifier.color(tier))));
        }
    }

    private List<String> effects(StandingTier tier) {
        ConsequenceSettings consequences = plugin.settings().consequences();
        List<String> effects = new ArrayList<>();
        boolean refused = tier == StandingTier.OUTLAW && consequences.refuseOutlaws();
        if (refused) {
            effects.add("Villagers refuse to trade with you.");
        }
        int percent = consequences.prices().enabled() ? consequences.prices().percent(tier) : 0;
        if (percent != 0 && !refused) {
            effects.add("Villagers charge you " + Math.abs(percent) + "% " + (percent > 0 ? "more." : "less."));
        }
        if (tier == StandingTier.OUTLAW && consequences.golems().enabled()) {
            effects.add("Iron golems attack you on sight.");
        }
        return effects;
    }

    void fine(CommandSender sender, String[] args) {
        Player player = Commands.player(sender, "reputation.redeem");
        if (player == null) {
            return;
        }
        RedemptionSettings.Fine fine = plugin.settings().redemption().fine();
        if (!fine.enabled()) {
            Commands.error(player, "Fines are turned off.");
            return;
        }
        ReputationService service = plugin.service();
        boolean named = args.length > 1 && !ReputationCommand.named(service.settlements(), args[1]).isEmpty();
        Optional<Settlement> settlement;
        if (named) {
            settlement = Optional.ofNullable(ReputationCommand.knownSettlement(sender, service.settlements(), args[1]));
            if (settlement.isEmpty()) {
                return;
            }
        } else {
            settlement = plugin.locator().at(player.getLocation());
        }
        int pointsIndex = named ? 2 : 1;
        if (settlement.isEmpty() || args.length > pointsIndex + 1) {
            Commands.error(player, "Usage: /reputation fine [settlement] [points]. Without a settlement, stand inside one.");
            return;
        }
        String id = settlement.get().id();
        int hostility = hostility(player.getUniqueId(), id);
        if (hostility <= 0) {
            Commands.info(player, settlement.get().displayName() + " has no hostility toward you to pay off.");
            return;
        }
        if (args.length <= pointsIndex) {
            Commands.info(player, "Your hostility with " + settlement.get().displayName() + " is " + hostility
                    + ". Each point costs " + fine.emeraldsPerPoint() + " emerald(s): /reputation fine "
                    + settlement.get().commandName() + " <points>");
            return;
        }
        int points;
        try {
            points = Integer.parseInt(args[pointsIndex]);
        } catch (NumberFormatException e) {
            Commands.error(player, args[pointsIndex] + " is not a known settlement or a whole number.");
            return;
        }
        if (points < 1) {
            Commands.error(player, "Points must be at least 1.");
            return;
        }
        points = Math.min(points, hostility);
        long cost = (long) points * fine.emeraldsPerPoint();
        if (Exemptions.hasFreeItems(player)) {
            Commands.error(player, "You can't pay a fine in creative mode.");
            return;
        }
        if (!Emeralds.take(player, cost)) {
            Commands.error(player, "That costs " + cost + " emeralds, which you don't have in your inventory.");
            return;
        }
        int redeemed = service.redeem(player.getUniqueId(), ReputationTarget.settlement(id),
                plugin.settings().redemption().hostilityCategory(), points, "fine", System.currentTimeMillis());
        // Hostility can fall between the check above and the redemption (decay); repay the unused points.
        int unused = points - redeemed;
        if (unused > 0) {
            Emeralds.give(player, unused * fine.emeraldsPerPoint());
        }
        Commands.success(player, "Paid " + ((long) redeemed * fine.emeraldsPerPoint()) + " emerald(s). Hostility with "
                + settlement.get().displayName() + " is now " + hostility(player.getUniqueId(), id) + ".");
    }

    void donate(CommandSender sender) {
        Player player = Commands.player(sender, "reputation.redeem");
        if (player == null) {
            return;
        }
        RedemptionSettings redemption = plugin.settings().redemption();
        RedemptionSettings.Donation donation = redemption.donation();
        if (!donation.enabled()) {
            Commands.error(player, "Donations are turned off.");
            return;
        }
        if (Exemptions.hasFreeItems(player)) {
            Commands.error(player, "You can't donate in creative mode.");
            return;
        }
        Optional<Settlement> settlement = plugin.locator().at(player.getLocation());
        if (settlement.isEmpty()) {
            Commands.error(player, "Stand inside the settlement you want to donate to.");
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        Integer perPoint = donation.itemsPerPoint().get(held.getType().name());
        if (perPoint == null || held.getAmount() < perPoint) {
            Commands.error(player, "Hold enough of something useful: " + donation.itemsPerPoint().entrySet().stream()
                    .map(e -> e.getValue() + " " + e.getKey().toLowerCase(Locale.ROOT).replace('_', ' '))
                    .sorted().collect(Collectors.joining(", ")) + " per point.");
            return;
        }
        ReputationService service = plugin.service();
        UUID id = player.getUniqueId();
        String settlementId = settlement.get().id();
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        long now = System.currentTimeMillis();
        int leftToday = plugin.limiter().remaining("donate", id, settlementId, donation.dailyLimit(), now);
        DonationPolicy.Plan plan = DonationPolicy.plan(held.getAmount(), perPoint,
                hostility(id, settlementId),
                Math.min(leftToday, service.roomToRise(id, target, donation.trustCategory(), now)));
        if (plan.points() == 0) {
            Commands.error(player, leftToday == 0
                    ? settlement.get().displayName() + " trusts you as much as donations can buy today."
                    : "A donation can't improve your standing right now, so nothing was taken.");
            return;
        }
        held.setAmount(held.getAmount() - plan.itemsTaken());
        player.getInventory().setItemInMainHand(held);
        plugin.limiter().use("donate", id, settlementId, plan.trustPoints(), now);
        if (plan.hostilityPoints() > 0) {
            service.redeem(id, target, redemption.hostilityCategory(), plan.hostilityPoints(), "donation", now);
        }
        if (plan.trustPoints() > 0) {
            service.adjust(id, target, donation.trustCategory(), plan.trustPoints(), "donation", now);
        }
        Commands.success(player, settlement.get().displayName() + " accepts " + plan.itemsTaken() + " items: "
                + plan.hostilityPoints() + " hostility worked off, " + plan.trustPoints() + " trust gained.");
    }

    /** Up to date, so that players are never charged for points that have already decayed. */
    private int hostility(UUID player, String settlementId) {
        String category = plugin.settings().redemption().hostilityCategory();
        return plugin.service().categories().contains(category)
                ? plugin.service().settle(player, ReputationTarget.settlement(settlementId), category,
                        System.currentTimeMillis()) : 0;
    }
}
