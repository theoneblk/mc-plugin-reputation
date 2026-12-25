package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReputationTargetTest {

    @Test
    void playerFactoryUsesTheUuidStringAsId() {
        UUID id = UUID.randomUUID();
        ReputationTarget target = ReputationTarget.player(id);
        assertEquals(TargetType.PLAYER, target.type());
        assertEquals(id.toString(), target.id());
    }

    @Test
    void settlementFactoryUsesTheGivenId() {
        ReputationTarget target = ReputationTarget.settlement("riverside");
        assertEquals(TargetType.SETTLEMENT, target.type());
        assertEquals("riverside", target.id());
    }

    @Test
    void rejectsBlankIdOrNullType() {
        assertThrows(IllegalArgumentException.class, () -> new ReputationTarget(TargetType.PLAYER, ""));
        assertThrows(IllegalArgumentException.class, () -> new ReputationTarget(null, "x"));
    }
}
