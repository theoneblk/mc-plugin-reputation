package dev.example.reputation.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import dev.example.reputation.domain.KnownSettlements;
import dev.example.reputation.domain.Settlement;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

/** Commands take a settlement by name or by id. */
class SettlementNamesTest {

    private final Settlement camp = new Settlement("1", "Old Camp", false);
    private final Settlement hill = new Settlement("2", "Hill", true);
    private final Settlement otherHill = new Settlement("3", "hill", false);
    private final KnownSettlements settlements = new KnownSettlements(List.of(camp, hill, otherHill));
    private final CommandSender sender = mock(CommandSender.class);

    private Settlement known(String text) {
        return ReputationCommand.knownSettlement(sender, settlements, text);
    }

    private void verifyTold(String part) {
        verify(sender).sendMessage((Component) argThat(
                message -> message instanceof TextComponent text && text.content().contains(part)));
    }

    @Test
    void aNameWithSpacesIsTypedWithUnderscoresInAnyCase() {
        assertEquals("Old_Camp", camp.commandName());
        assertEquals(camp, known("old_camp"));
    }

    @Test
    void anIdFindsASettlementWhoseNameIsShared() {
        assertEquals(otherHill, known("3"));
    }

    @Test
    void aSharedNameListsTheIdsInsteadOfPickingOne() {
        assertNull(known("hill"));
        verifyTold("2, 3");
    }

    @Test
    void anUnknownNameIsReported() {
        assertNull(known("nowhere"));
        verifyTold("Unknown settlement: nowhere");
    }
}
