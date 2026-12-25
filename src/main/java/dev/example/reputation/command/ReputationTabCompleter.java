package dev.example.reputation.command;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.Settlement;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/** Feeds {@link Completions} from the running server. */
public final class ReputationTabCompleter implements TabCompleter, Completions.Source {

    private final ReputationPlugin plugin;

    public ReputationTabCompleter(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return Completions.complete(args, sender::hasPermission, this);
    }

    @Override
    public List<String> players() {
        return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
    }

    @Override
    public List<String> settlements() {
        return plugin.service().settlements().all().stream().map(Settlement::commandName).distinct().toList();
    }

    @Override
    public List<String> categories() {
        return plugin.service().categories().all().stream().map(ReputationCategory::id).toList();
    }

}
