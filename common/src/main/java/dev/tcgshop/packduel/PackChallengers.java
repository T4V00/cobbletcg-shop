package dev.tcgshop.packduel;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.ProductKind;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.compat.CobblemonParty;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.entity.CardPools;
import dev.tcgshop.entity.EngineerEntity;
import dev.tcgshop.entity.PackChallengerEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.PackLock;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 2.4.0 · Pack Challenger ("Retador de sobres"): someone with a booster pack in hand walks up to a player and offers a
 * real Cobblemon battle for it. The pack's market value sets the difficulty ({@link PackDuelRules}), the character sets
 * the team ({@link PackTrainers}); the encounter itself is {@link PackChallengerEntity}. Losing costs nothing.
 * Here: who gets a visit and when, picking the pack, handing it over, and the command.
 */
public final class PackChallengers {
    private PackChallengers() {}

    /** Lines everybody says / lines of each character (tcgshop.packch.line.<cat>.<n>, ...<cat>.<character>.<n>). */
    public static final Map<String, Integer> COMMON = Map.of("greet", 15, "accept", 15, "decline", 15, "win", 15, "lose", 15,
            "bored", 5, "excuse", 4, "runaway", 5, "busy", 4, "already", 4);
    public static final int OWN = 2;
    /** Categories that also have lines of each character. */
    public static final List<String> OWN_CATS = List.of("greet", "accept", "decline", "win", "lose");

    public static void register() {
        PackChallengerConfig.load();
        TrainerBattle.register();
        ServerEvents.TICK_END.register(PackChallengers::tick);
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> deliver(p)));
    }

    public static Component line(RandomSource r, String cat, PackTrainers.Archetype a, Object... args) {
        int common = COMMON.getOrDefault(cat, 1);
        int own = OWN_CATS.contains(cat) ? OWN : 0;
        // the character's own lines come up about half of the time
        if (own > 0 && r.nextInt(2) == 0) return Component.translatable("tcgshop.packch.line." + cat + "." + a.key + "." + r.nextInt(own), args);
        return Component.translatable("tcgshop.packch.line." + cat + "." + r.nextInt(common), args);
    }

    // ------------------------------------------------------------------ visits

    private static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t % 100 == 61 && PackChallengerState.get(s).owesAnything())
            for (ServerPlayer p : List.copyOf(s.getPlayerList().getPlayers())) deliver(p);
        PackChallengerConfig c = PackChallengerConfig.INSTANCE;
        if (!c.enabled || c.maxAlive <= 0 || c.visitsPerDay <= 0 || t % (c.checkSeconds * 20) != 83 || !TrainerBattle.available()) return;
        PackChallengerState st = PackChallengerState.get(s);
        int alive = -1;
        for (ServerPlayer p : List.copyOf(s.getPlayerList().getPlayers())) {
            if (p.isSpectator() || p.isCreative() || !p.isAlive() || p.isSleeping() || !st.ready(p.getUUID())) continue;
            double chance = c.visitsPerDay * c.checkSeconds * 20 / 24_000.0;
            if (p.getRandom().nextDouble() >= chance * Math.max(1, c.shopVillageMultiplier)) continue; // cheap test first
            if (c.shopVillageMultiplier != 1 && p.getRandom().nextDouble() >= (busyPlace(p) ? c.shopVillageMultiplier : 1) / Math.max(1, c.shopVillageMultiplier)) continue;
            if (TrainerBattle.active(p.getUUID()) || dev.tcgshop.ptcg.PtcgDuels.busy(p.getUUID()) || TrainerBattle.bestPartyLevel(p) <= 0) continue;
            if (alive < 0) alive = alive(s);
            if (alive >= c.maxAlive) return;
            if (spawnFor(p, null, null, false) == null) alive++;
        }
    }

    private static int alive(MinecraftServer s) {
        int n = 0;
        for (ServerLevel w : s.getAllLevels()) n += w.getEntities(TcgEntities.PACK_CHALLENGER, e -> e.isAlive()).size();
        return n;
    }

    /** Within 96 blocks of a village or of a shop this player runs. */
    private static boolean busyPlace(ServerPlayer p) {
        for (ShopZones.Zone z : ShopZones.get(p.serverLevel()).all())
            if (z.canManage(p.getUUID()) && z.core.getCenter().distanceToSqr(p.position()) < 96 * 96) return true;
        return EngineerEntity.nearVillage(p.serverLevel(), p.blockPosition());
    }

    /**
     * Brings one to that player. who / pack: null = whatever fits. forced: the command (cooldowns do not apply to this
     * one). Returns null when it came, else the reason (lang key).
     */
    @Nullable
    public static String spawnFor(ServerPlayer p, @Nullable PackTrainers.Archetype who, @Nullable ResourceLocation pack, boolean forced) {
        if (!TrainerBattle.available()) return "tcgshop.packch.cmd.no_cobblemon";
        ServerLevel w = p.serverLevel();
        if (!forced && !w.getEntitiesOfClass(PackChallengerEntity.class, p.getBoundingBox().inflate(64), e -> e.isAlive()).isEmpty())
            return "tcgshop.packch.cmd.already_near";
        if (pack == null) pack = pickPack(w.random, TrainerBattle.bestPartyLevel(p));
        if (pack == null) return "tcgshop.packch.cmd.no_pack";
        BlockPos pos = EngineerEntity.ground(w, p.position(), forced ? 6 : 14, forced ? 14 : 26);
        if (pos == null || !w.isPositionEntityTicking(pos)) return "tcgshop.packch.cmd.no_room";
        PackChallengerEntity e = TcgEntities.PACK_CHALLENGER.create(w);
        if (e == null) return "tcgshop.packch.cmd.no_room";
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, w.random.nextFloat() * 360f, 0f);
        e.setup(p, who != null ? who : PackTrainers.pick(difficulty(value(pack)), w.random), pack, forced);
        return w.addFreshEntity(e) ? null : "tcgshop.packch.cmd.no_room";
    }

    /** May this player be challenged again already? */
    public static boolean ready(ServerPlayer p) { return PackChallengerState.get(p.getServer()).ready(p.getUUID()); }

    // ------------------------------------------------------------------ the pack

    public static long value(ResourceLocation pack) { return PriceService.sealedCd(CardInfo.setId(pack), PriceService.Sealed.PACK); }

    /** 0..1 for a pack of that value, with the server's difficulty mode on top (Easy a bit less, Hard a bit more). */
    public static double difficulty(long value) {
        PackChallengerConfig c = PackChallengerConfig.INSTANCE;
        double d = PackDuelRules.difficulty(value, c.easy(), c.hard());
        return switch (dev.tcgshop.lategame.difficulty.Difficulty.active()) {
            case EASY -> Math.max(0, d - 0.08);
            case HARD -> Math.min(1, d + 0.08);
            default -> d;
        };
    }

    /** Every real booster pack that may be at stake (no kits, promos or energy bundles). */
    static List<ResourceLocation> candidates() {
        PackChallengerConfig c = PackChallengerConfig.INSTANCE;
        List<ResourceLocation> out = new ArrayList<>();
        for (ResourceLocation id : CardPools.sealedIds()) {
            if (!ProductKind.isRealPack(new ItemStack(BuiltInRegistries.ITEM.get(id)))) continue;
            if (!c.includeLockedPacks && PackLock.locked(id)) continue;
            long v = value(id);
            if (v <= 0 || v < c.minPackValue || c.maxPackValue > 0 && v > c.maxPackValue) continue;
            out.add(id);
        }
        return out;
    }

    /** A pack this player could reasonably fight for: cheap ones often, expensive ones seldom. */
    @Nullable
    public static ResourceLocation pickPack(RandomSource r, int bestLevel) {
        PackChallengerConfig c = PackChallengerConfig.INSTANCE;
        List<ResourceLocation> all = candidates(), ok = new ArrayList<>();
        List<Long> values = new ArrayList<>();
        ResourceLocation cheapest = null;
        for (ResourceLocation id : all) {
            long v = value(id);
            if (cheapest == null || v < value(cheapest)) cheapest = id;
            if (!PackDuelRules.offered(difficulty(v), bestLevel, c.curve())) continue;
            ok.add(id);
            values.add(v);
        }
        int i = PackDuelRules.pick(values, c.rarityBias, r.nextDouble());
        return i < 0 ? cheapest : ok.get(i);
    }

    /** What this player would face for this pack right now. */
    public static PackDuelRules.Plan plan(ServerPlayer p, PackTrainers.Archetype who, long value) {
        PackChallengerConfig c = PackChallengerConfig.INSTANCE;
        PackDuelRules.Plan base = PackDuelRules.plan(difficulty(value), Math.max(1, TrainerBattle.bestPartyLevel(p)), CobblemonParty.count(p), c.curve());
        return PackTrainers.adjust(base, who, c.maxAiSkill);
    }

    /** The winner gets the pack: now, or as soon as they are online and alive. A full inventory drops it at their feet. */
    public static void award(MinecraftServer s, java.util.UUID player, ResourceLocation pack) {
        PackChallengerState.get(s).owe(player, pack.toString());
        ServerPlayer p = s.getPlayerList().getPlayer(player);
        if (p != null) deliver(p);
    }

    private static void deliver(ServerPlayer p) {
        if (!p.isAlive() || p.getServer() == null || p.hasDisconnected()) return;
        for (String id : PackChallengerState.get(p.getServer()).take(p.getUUID())) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) continue;
            ItemStack st = new ItemStack(BuiltInRegistries.ITEM.get(rl));
            Component name = st.getHoverName();
            p.getInventory().placeItemBackInInventory(st);
            p.displayClientMessage(Component.translatable("tcgshop.packch.won", name).withStyle(ChatFormatting.GOLD), false);
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
        }
    }

    // ------------------------------------------------------------------ /tcgshop packchallenger

    /** /tcgshop packchallenger [character|any] [pack] | cooldown (operators). */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        LiteralArgumentBuilder<CommandSourceStack> n = Commands.literal("packchallenger").requires(src -> src.hasPermission(2))
                .executes(ctx -> spawn(ctx.getSource(), null, null))
                .then(Commands.literal("cooldown").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    PackChallengerState.get(p.getServer()).clearCooldown(p.getUUID());
                    ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.packch.cmd.cooldown"), true);
                    return 1;
                }));
        n.then(withPack("any", null));
        for (PackTrainers.Archetype a : PackTrainers.Archetype.values()) n.then(withPack(a.key, a));
        return n;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> withPack(String name, @Nullable PackTrainers.Archetype a) {
        return Commands.literal(name).executes(ctx -> spawn(ctx.getSource(), a, null))
                .then(Commands.argument("pack", ResourceLocationArgument.id())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(CardPools.sealedIds(), b))
                        .executes(ctx -> spawn(ctx.getSource(), a, ResourceLocationArgument.getId(ctx, "pack"))));
    }

    private static int spawn(CommandSourceStack src, @Nullable PackTrainers.Archetype a, @Nullable ResourceLocation pack)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        String err = pack != null && !CardPools.sealedIds().contains(pack) ? "tcgshop.packch.cmd.no_pack" : spawnFor(p, a, pack, true);
        if (err != null) {
            src.sendFailure(Component.translatable(err));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable("tcgshop.packch.cmd.spawned"), true);
        return 1;
    }
}
