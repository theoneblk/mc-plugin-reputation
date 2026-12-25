package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.base.Functions;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Chest;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.junit.jupiter.api.Test;

@SuppressWarnings("removal") // event constructors, which only the server is meant to call
class HarmTest {

    private final Map<UUID, Player> online = new HashMap<>();

    private final Player alex = player();
    private final Player steve = player();

    /** Answers the given methods with the given values, and everything else with null, 0, or false. */
    private static <T> T fake(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            if (answers.containsKey(method.getName())) {
                return answers.get(method.getName());
            }
            return switch (method.getName()) {
                case "equals" -> self == args[0];
                case "hashCode" -> System.identityHashCode(self);
                case "toString" -> type.getSimpleName();
                default -> method.getReturnType() == boolean.class ? (Object) false
                        : method.getReturnType() == int.class ? (Object) 0 : null;
            };
        }));
    }

    private Player player() {
        UUID id = UUID.randomUUID();
        Player player = fake(Player.class, Map.of("getUniqueId", id, "getGameMode", GameMode.SURVIVAL));
        online.put(id, player);
        return player;
    }

    private EntityDamageEvent hitFor(Map<DamageModifier, Double> damage) {
        Map<DamageModifier, com.google.common.base.Function<Double, Double>> unchanged = new HashMap<>();
        damage.keySet().forEach(modifier -> unchanged.put(modifier, Functions.identity()));
        return new EntityDamageByEntityEvent(alex, steve, DamageCause.ENTITY_ATTACK,
                fake(DamageSource.class, Map.of()), new HashMap<>(damage), unchanged);
    }

    @Test
    void damageTakenByAbsorptionHeartsStillHurts() {
        assertTrue(Harm.hurts(hitFor(Map.of(DamageModifier.BASE, 5.0))));
        assertTrue(Harm.hurts(hitFor(Map.of(DamageModifier.BASE, 5.0, DamageModifier.ABSORPTION, -5.0))));
        assertFalse(Harm.hurts(hitFor(Map.of(DamageModifier.BASE, 5.0, DamageModifier.BLOCKING, -5.0))));
        assertFalse(Harm.hurts(hitFor(Map.of(DamageModifier.BASE, 0.0)))); // a snowball
    }

    @Test
    void findsTheOtherHalfOfADoubleChest() {
        assertSame(BlockFace.EAST, sideOfOtherHalf(BlockFace.NORTH, Chest.Type.LEFT));
        assertSame(BlockFace.WEST, sideOfOtherHalf(BlockFace.NORTH, Chest.Type.RIGHT));
        assertSame(BlockFace.NORTH, sideOfOtherHalf(BlockFace.WEST, Chest.Type.LEFT));
        assertSame(BlockFace.NORTH, sideOfOtherHalf(BlockFace.EAST, Chest.Type.RIGHT));
        assertNull(sideOfOtherHalf(BlockFace.NORTH, Chest.Type.SINGLE));
    }

    private static BlockFace sideOfOtherHalf(BlockFace facing, Chest.Type type) {
        Chest data = fake(Chest.class, Map.of("getFacing", facing, "getType", type));
        BlockFace[] asked = new BlockFace[1];
        Block chest = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getBlockData" -> data;
                    case "getRelative" -> {
                        asked[0] = (BlockFace) args[0];
                        yield self;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        HopperTheftListener.joinedChest(chest);
        return asked[0];
    }
}
