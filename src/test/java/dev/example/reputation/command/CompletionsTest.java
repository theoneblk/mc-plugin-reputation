package dev.example.reputation.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class CompletionsTest {

    private final Completions.Source source = new Completions.Source() {
        @Override
        public List<String> players() {
            return List.of("Alex", "Steve");
        }

        @Override
        public List<String> settlements() {
            return List.of("hilltop", "riverside");
        }

        @Override
        public List<String> categories() {
            return List.of("trust", "hostility");
        }
    };

    private List<String> admin(String... args) {
        return Completions.complete(args, permission -> true, source);
    }

    private List<String> player(String... args) {
        return Completions.complete(args, permission -> !permission.equals("reputation.admin"), source);
    }

    @Test
    void onlyOffersWhatMatchesTheTypedText() {
        assertEquals(List.of("set"), admin("se"));
        assertEquals(List.of("Steve"), player("show", "s"));
        assertEquals(List.of("Alex"), admin("forgive", "a"));
        assertEquals(List.of("riverside"), admin("top", "R"));
    }

    @Test
    void hidesCommandsThePlayerMayNotUse() {
        assertEquals(List.of(), player("rel"));
        assertEquals(List.of(), player("set", ""));
        assertEquals(List.of("me"), player("m"));
    }

    @Test
    void completesEachArgument() {
        assertEquals(List.of("Alex", "Steve"), admin("set", ""));
        assertEquals(List.of("player", "settlement"), admin("get", "Alex", ""));
        assertEquals(List.of("hilltop", "riverside"), admin("get", "Alex", "settlement", ""));
        assertEquals(List.of("trust", "hostility"), admin("get", "Alex", "settlement", "riverside", ""));
        assertEquals(List.of("Alex", "Steve"), admin("history", "player", ""));
        assertEquals(List.of("Alex", "Steve"), admin("history", "settlement", "riverside", ""));
        assertEquals(List.of("Alex", "Steve"), admin("bounty", "cancel", ""));
        assertEquals(List.of(), admin("bounty", "Alex", ""));
        assertEquals(List.of("emeralds", "money"), admin("bounty", "Alex", "5", ""));
    }
}
