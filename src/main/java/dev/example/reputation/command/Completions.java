package dev.example.reputation.command;

import dev.example.worldcore.api.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Which words of {@code /reputation} fit what has been typed so far. Bukkit-free. */
final class Completions {

    /** What the server knows; names are looked up only when needed. */
    interface Source {
        List<String> players();

        List<String> settlements();

        List<String> categories();
    }

    private record Subcommand(String name, String permission) {
    }

    private static final String VIEW = "reputation.view";
    private static final String REDEEM = "reputation.redeem";
    private static final String BOUNTY = "reputation.bounty";
    private static final String ADMIN = "reputation.admin";

    private static final List<Subcommand> SUBCOMMANDS = List.of(new Subcommand("me", VIEW),
            new Subcommand("show", VIEW), new Subcommand("top", VIEW), new Subcommand("fine", REDEEM), new Subcommand("donate", REDEEM),
            new Subcommand("wanted", VIEW), new Subcommand("bounty", BOUNTY), new Subcommand("forgive", BOUNTY),
            new Subcommand("get", VIEW), new Subcommand("history", VIEW), new Subcommand("set", ADMIN),
            new Subcommand("container", ADMIN),
            new Subcommand("reload", ADMIN));

    private Completions() {
    }

    /** @param args what has been typed; the last one is being completed and may be empty */
    static List<String> complete(String[] args, Predicate<String> hasPermission, Source source) {
        List<Subcommand> allowed = SUBCOMMANDS.stream().filter(s -> hasPermission.test(s.permission())).toList();
        List<String> words;
        if (args.length <= 1) {
            words = allowed.stream().map(Subcommand::name).toList();
        } else {
            String sub = args[0].toLowerCase(Locale.ROOT);
            words = allowed.stream().anyMatch(s -> s.name().equals(sub)) ? argument(sub, args, source) : List.of();
        }
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return Commands.complete(words, typed);
    }

    private static List<String> argument(String sub, String[] args, Source source) {
        int position = args.length - 1;
        return switch (sub) {
            case "top", "fine" -> position == 1 ? source.settlements() : List.of();
            case "show", "forgive" -> position == 1 ? source.players() : List.of();
            case "container" -> position == 1 ? with("settlement", source.players()) : List.of();
            case "bounty" -> position == 1 ? with("cancel", source.players())
                    : position == 2 && args[1].equalsIgnoreCase("cancel") ? source.players()
                    : position == 3 && !args[1].equalsIgnoreCase("cancel") ? List.of("emeralds", "money") : List.of();
            case "history" -> switch (position) {
                case 1 -> List.of("player", "settlement");
                case 2 -> target(args[1], source);
                case 3 -> source.players();
                default -> List.of();
            };
            case "get", "set" -> switch (position) {
                case 1 -> source.players();
                case 2 -> List.of("player", "settlement");
                case 3 -> target(args[2], source);
                case 4 -> source.categories();
                default -> List.of();
            };
            default -> List.of();
        };
    }

    private static List<String> target(String type, Source source) {
        return type.equalsIgnoreCase("settlement") ? source.settlements() : source.players();
    }

    private static List<String> with(String first, List<String> rest) {
        List<String> all = new ArrayList<>(List.of(first));
        all.addAll(rest);
        return all;
    }
}
