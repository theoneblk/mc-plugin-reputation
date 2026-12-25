package dev.example.reputation.command;

import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.worldcore.WorldLink;

import org.bukkit.entity.Player;

import java.math.BigDecimal;

/** Pays and names bounties, with or without an economy on the server. Main thread only. */
public final class Money {

    private Money() {
    }

    /** Pays a player. @return whether they have it now; also true for nothing */
    public static boolean give(Player player, long amount, WorldLink worldLink) {
        return amount == 0 || worldLink.economy()
                .map(economy -> economy.give(player, BigDecimal.valueOf(amount))).orElse(false);
    }

    /** Names a reward for players, such as "5 emerald(s) and $200". */
    public static String describe(Reward reward, WorldLink worldLink) {
        if (reward.money() == 0) {
            return reward.emeralds() + " emerald(s)";
        }
        String money = worldLink.economy().map(economy -> economy.format(BigDecimal.valueOf(reward.money())))
                .orElse(reward.money() + " money");
        return reward.emeralds() == 0 ? money : reward.emeralds() + " emerald(s) and " + money;
    }
}
