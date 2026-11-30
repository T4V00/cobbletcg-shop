package dev.tcgshop.compat;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.5 (F5): tells WILD Cobblemon Pokémon apart from everything else, with no compile-time dependency on Cobblemon
 * (entity type id {@code cobblemon:pokemon}; owner / battle / wild state read by reflection, cached per class).
 * Used by the Pokémon Repeller ({@link dev.tcgshop.shop.PokemonRepeller}). When in doubt it says "not wild": a Pokémon
 * whose state can't be read is left alone.
 * <p>Never repellable: owned or tamed Pokémon (player or NPC owned, sent out, on a shoulder, pastured), Pokémon in or
 * joining a battle, ones being beamed in/out, ridden / riding / leashed ones, anything with a custom name (name tag) or
 * a nickname, and every Pokémon the mod itself keeps (any entity tag starting with "tcgshop": event actors, temporary
 * battle Pokémon, shop mascots and ranch residents, mansion Pokémon, the tutorial Meowth...).
 */
public final class CobblemonWild {
    private static final ResourceLocation POKEMON_ID = ResourceLocation.fromNamespaceAndPath("cobblemon", "pokemon");
    private static final Map<Class<?>, Map<String, Optional<Method>>> METHODS = new HashMap<>();
    @Nullable private static EntityType<?> type;
    private static boolean resolved;

    private CobblemonWild() {}

    /** Is Cobblemon installed? */
    public static boolean available() {
        return CobblemonSpawn.available();
    }

    /** Cobblemon's Pokémon entity type, or null without Cobblemon (resolved once, after registries are frozen). */
    @Nullable
    public static EntityType<?> type() {
        if (!resolved) {
            resolved = true;
            type = available() ? BuiltInRegistries.ENTITY_TYPE.getOptional(POKEMON_ID).orElse(null) : null;
        }
        return type;
    }

    /** Is this a Cobblemon Pokémon entity (any: wild or not)? */
    public static boolean isPokemon(@Nullable Entity e) {
        EntityType<?> t = type();
        return t != null && e != null && e.getType() == t;
    }

    /** A wild Pokémon the repeller may shoo away or despawn (see the class comment for what is never touched). */
    public static boolean isRepellable(@Nullable Entity e) {
        if (!isPokemon(e) || !e.isAlive() || e.isRemoved()) return false;
        if (e.hasCustomName()) return false; // a name tag
        for (String tag : e.getTags()) if (tag.startsWith("tcgshop")) return false; // the mod's own Pokémon
        if (e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof Mob m && m.isLeashed()) return false;
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e instanceof TamableAnimal t && t.isTame()) return false;
        if (Boolean.TRUE.equals(call(e, "isBattling"))) return false;
        if (call(e, "getBattleId") != null) return false;
        Object beam = call(e, "getBeamMode"); // 0 = none; 1/2 = being sent out / recalled
        if (beam instanceof Number n && n.intValue() != 0) return false;
        if (call(e, "getTethering") != null) return false; // pastured
        Object pk = call(e, "getPokemon");
        if (pk == null) return false; // can't tell: leave it alone
        if (Boolean.FALSE.equals(call(pk, "isWild"))) return false;
        if (Boolean.TRUE.equals(call(pk, "isPlayerOwned")) || Boolean.TRUE.equals(call(pk, "isNPCOwned"))) return false;
        if (call(pk, "getOwnerUUID") != null) return false;
        if (call(pk, "getNickname") != null) return false;
        return true;
    }

    /** Calls a public no-argument method (cached lookup); null when it is missing, returns null or throws. */
    @Nullable
    private static Object call(Object target, String name) {
        Method m;
        synchronized (METHODS) {
            m = METHODS.computeIfAbsent(target.getClass(), k -> new HashMap<>()).computeIfAbsent(name, n -> {
                try {
                    return Optional.of(target.getClass().getMethod(n));
                } catch (Throwable t) {
                    return Optional.empty();
                }
            }).orElse(null);
        }
        if (m == null) return null;
        try {
            return m.invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }
}
