package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.ExplosionResult;
import org.junit.jupiter.api.Test;

class TheftCaptureListenerTest {

    @Test
    void onlyExplosionsThatDestroyBlocksCanBeTheft() {
        assertTrue(TheftCaptureListener.destroysBlocks(ExplosionResult.DESTROY));
        assertTrue(TheftCaptureListener.destroysBlocks(ExplosionResult.DESTROY_WITH_DECAY));
        assertFalse(TheftCaptureListener.destroysBlocks(ExplosionResult.TRIGGER_BLOCK));
        assertFalse(TheftCaptureListener.destroysBlocks(ExplosionResult.KEEP));
    }
}
