package dev.example.reputation.listener;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/** Who settlements don't judge: staff at work. */
public final class Exemptions {

    private Exemptions() {
    }

    /** Whether what this player pays with costs them nothing. */
    public static boolean hasFreeItems(Player player) {
        return player.getGameMode() == GameMode.CREATIVE;
    }

    public static boolean isExempt(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR
                || player.hasPermission("reputation.bypass");
    }
}
