package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CategoryRegistryTest {

    @Test
    void defaultsContainTheFivePlannedCategories() {
        CategoryRegistry registry = CategoryRegistry.defaults();
        assertEquals(5, registry.size());
        assertTrue(registry.contains("trust"));
        assertTrue(registry.contains("commerce"));
        assertTrue(registry.contains("protection"));
        assertTrue(registry.contains("exploration"));
        assertTrue(registry.contains("hostility"));
        assertFalse(registry.contains("nonexistent"));
    }

    @Test
    void byIdReturnsTheCategory() {
        CategoryRegistry registry = CategoryRegistry.defaults();
        assertEquals("Trust", registry.byId("trust").orElseThrow().displayName());
        assertTrue(registry.byId("nonexistent").isEmpty());
    }

    @Test
    void rejectsDuplicateCategoryIds() {
        assertThrows(IllegalArgumentException.class, () -> new CategoryRegistry(List.of(
                new ReputationCategory("trust", "Trust"),
                new ReputationCategory("trust", "Also Trust"))));
    }

    @Test
    void rejectsBlankIdOrDisplayName() {
        assertThrows(IllegalArgumentException.class, () -> new ReputationCategory("", "Trust"));
        assertThrows(IllegalArgumentException.class, () -> new ReputationCategory("trust", " "));
    }
}
