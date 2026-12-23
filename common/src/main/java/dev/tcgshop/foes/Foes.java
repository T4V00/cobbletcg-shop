package dev.tcgshop.foes;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.EngineerEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.packduel.PackChallengers;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.story.Story;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.7.0: who attacks whom and when. Three kinds of trouble, rolled for every player in the Overworld:
 * <ul><li>patrols: one or two people who go for you;</li>
 * <li>Don's people: two waves, Team Rocket and hired muscle, the second with a Rocket Elite;</li>
 * <li>the scalper horde: three waves, the last one with their boss.</li></ul>
 * Raids have a warning, a boss bar and a reward, and end when everybody is out, the player dies or gets far away. Nobody
 * is attacked in Peaceful, in Creative, asleep, in a battle, or inside a gym, a tower, a card shop of the village or The Sanctuary.
 */
public final class Foes {
    private Foes() {}

    private static final int WARNING = 200, CHECK = 600;
    private static final Map<UUID, Raid> RAIDS = new HashMap<>();

    /** A raid on one player. */
    static final class Raid {
        final UUID player;
        final FoeKind.Side side;
        final List<List<FoeKind>> waves;
        final List<FoeEntity> alive = new ArrayList<>();
        final ServerBossEvent bar;
        int wave = -1, wait = WARNING, away, total;

        Raid(ServerPlayer p, FoeKind.Side side, List<List<FoeKind>> waves) {
            this.player = p.getUUID();
            this.side = side;
            this.waves = waves;
            bar = new ServerBossEvent(Component.translatable(key("bar")), side == FoeKind.Side.DON ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
            bar.addPlayer(p);
        }

        String key(String s) { return "tcgshop.foe.raid." + (side == FoeKind.Side.DON ? "don." : "scalpers.") + s; }
    }

    public static void register() {
        FoeConfig.load();
        ServerEvents.TICK_END.register(Foes::tick);
        ServerEvents.STOPPING.register(s -> {
            for (Raid r : RAIDS.values()) r.bar.removeAllPlayers();
            RAIDS.clear();
        });
        PlayerEvents.LEAVE.register(p -> {
            Raid r = RAIDS.remove(p.getUUID());
            if (r != null) end(r);
        });
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgfoes").requires(s -> s.hasPermission(2))
                .then(Commands.literal("raid")
                        .then(Commands.literal("don").executes(c -> start(c.getSource().getPlayerOrException(), FoeKind.Side.DON) ? 1 : 0))
                        .then(Commands.literal("scalpers").executes(c -> start(c.getSource().getPlayerOrException(), FoeKind.Side.SCALPERS) ? 1 : 0)))
                .then(Commands.literal("spawn").then(Commands.argument("who", StringArgumentType.word()).suggests((c, b) -> {
                    for (FoeKind k : FoeKind.values()) b.suggest(k.key);
                    return b.buildFuture();
                }).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    return spawn(p, FoeKind.byKey(StringArgumentType.getString(c, "who")), 5, 9) == null ? 0 : 1;
                })))
                .then(Commands.literal("stop").executes(c -> {
                    Raid r = RAIDS.remove(c.getSource().getPlayerOrException().getUUID());
                    if (r != null) end(r);
                    return r == null ? 0 : 1;
                }))));
    }

    // ------------------------------------------------------------------ who may be attacked

    public static boolean mayAttack(ServerPlayer p) {
        if (!FoeConfig.INSTANCE.enabled || p.isCreative() || p.isSpectator() || !p.isAlive() || p.isSleeping() || p.level().getDifficulty() == Difficulty.PEACEFUL) return false;
        return !TrainerBattle.active(p.getUUID()) && !dev.tcgshop.ptcg.PtcgDuels.busy(p.getUUID());
    }

    /** No trouble starts here: gyms, towers, village card shops, The Sanctuary. */
    static boolean quietPlace(ServerPlayer p) {
        for (ProtectedBoxes.Box b : ProtectedBoxes.near(p.serverLevel(), p.getBoundingBox().inflate(24)))
            if (b.kind() == ProtectedBoxes.Kind.TOWER || b.kind() == ProtectedBoxes.Kind.GYM || b.kind() == ProtectedBoxes.Kind.SANCTUARY || b.kind() == ProtectedBoxes.Kind.NPC_SHOP) return true;
        return false;
    }

    static boolean fits(FoeKind k, int chapter) { return k.side == FoeKind.Side.SCALPERS || chapter >= k.minChapter; }

    private static int chapter(ServerPlayer p) {
        return !FoeConfig.INSTANCE.followStory || !Story.active(p) ? 99 : Story.chapterOf(p);
    }

    // ------------------------------------------------------------------ rolling

    private static void tick(MinecraftServer s) {
        for (Raid r : List.copyOf(RAIDS.values()))
            if (!run(s, r)) {
                RAIDS.remove(r.player);
                end(r);
            }
        if (s.getTickCount() % CHECK != 311) return;
        FoeConfig c = FoeConfig.INSTANCE;
        long day = PhoneMessages.day(s);
        if (!c.enabled || day < c.quietDays) return;
        double per = CHECK / 24_000.0;
        for (ServerPlayer p : List.copyOf(s.getPlayerList().getPlayers())) {
            if (p.level().dimension() != Level.OVERWORLD || !mayAttack(p) || RAIDS.containsKey(p.getUUID()) || quietPlace(p) || !outside(p) || dev.tcgshop.calls.Calls.busy(p.getUUID())) continue;
            double x = p.getRandom().nextDouble() / per;
            boolean rested = s.overworld().getGameTime() >= State.get(s).next.getOrDefault(p.getUUID(), 0L);
            boolean don = chapter(p) >= FoeKind.ROCKET_GRUNT.minChapter;
            if ((x -= c.patrolsPerDay) < 0) patrol(p);
            else if (rested && don && x < c.donRaidsPerDay) start(p, FoeKind.Side.DON);
            else if (rested && (!don || x >= c.donRaidsPerDay) && x < (don ? c.donRaidsPerDay : 0) + c.scalperHordesPerDay) start(p, FoeKind.Side.SCALPERS);
        }
    }

    private static boolean outside(ServerPlayer p) {
        return p.getY() >= p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - 12;
    }

    private static void patrol(ServerPlayer p) {
        List<FoeKind> pool = new ArrayList<>();
        for (FoeKind k : FoeKind.values()) if (!k.boss() && fits(k, chapter(p))) pool.add(k);
        for (int i = 0, n = 1 + p.getRandom().nextInt(2); i < n; i++) spawn(p, pool.get(p.getRandom().nextInt(pool.size())), 18, 30);
    }

    // ------------------------------------------------------------------ raids

    static List<List<FoeKind>> waves(FoeKind.Side side, int chapter) {
        if (side == FoeKind.Side.SCALPERS) {
            FoeKind t = FoeKind.SCALPER_THUG, b = FoeKind.SCALPER_THROWER;
            return List.of(List.of(t, t, b), List.of(t, t, t, b, b), List.of(FoeKind.SCALPER_BOSS, t, t, b));
        }
        chapter = Math.max(chapter, FoeKind.ROCKET_GRUNT.minChapter); // the command works before the story gets there
        List<FoeKind> one = new ArrayList<>(), two = new ArrayList<>();
        for (FoeKind k : new FoeKind[]{FoeKind.ROCKET_GRUNT, FoeKind.ROCKET_GRUNT, FoeKind.ROCKET_POACHER, FoeKind.DON_COLLECTOR}) if (fits(k, chapter)) one.add(k);
        for (FoeKind k : new FoeKind[]{FoeKind.ROCKET_ELITE, FoeKind.DON_ENFORCER, FoeKind.ROCKET_SCIENTIST, FoeKind.ROCKET_GRUNT}) if (fits(k, chapter)) two.add(k);
        return List.of(one, two);
    }

    static boolean start(ServerPlayer p, FoeKind.Side side) {
        if (RAIDS.containsKey(p.getUUID()) || p.level().getDifficulty() == Difficulty.PEACEFUL) return false;
        Raid r = new Raid(p, side, waves(side, chapter(p)));
        RAIDS.put(p.getUUID(), r);
        State st = State.get(p.server);
        st.next.put(p.getUUID(), p.server.overworld().getGameTime() + (long) (FoeConfig.INSTANCE.daysBetweenRaids * 24_000));
        st.setDirty();
        p.sendSystemMessage(Component.translatable(r.key("warning")).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1f, side == FoeKind.Side.DON ? 0.8f : 1.1f);
        return true;
    }

    /** false = it is over. */
    private static boolean run(MinecraftServer s, Raid r) {
        ServerPlayer p = s.getPlayerList().getPlayer(r.player);
        if (p == null || !p.isAlive() || p.level().getDifficulty() == Difficulty.PEACEFUL) {
            if (p != null) p.sendSystemMessage(Component.translatable(r.key("lost")).withStyle(ChatFormatting.GRAY));
            return false;
        }
        r.alive.removeIf(FoeEntity::out);
        float now = 0, max = 0;
        boolean near = r.wave < 0 || r.alive.isEmpty();
        for (FoeEntity f : r.alive) {
            now += f.getHealth() / f.getMaxHealth();
            near |= f.level() == p.level() && f.distanceToSqr(p) < 80 * 80;
        }
        max = Math.max(1, r.total);
        r.bar.setProgress(r.wave < 0 ? 1f - Math.max(0, r.wait) / (float) WARNING : Math.max(0, Math.min(1, now / max)));
        r.away = near ? 0 : r.away + 1;
        if (r.away > 600) {
            p.sendSystemMessage(Component.translatable(r.key("lost")).withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (!r.alive.isEmpty()) return true;
        if (r.wave + 1 >= r.waves.size()) {
            won(p, r);
            return false;
        }
        if (--r.wait > 0) return true;
        r.wave++;
        r.wait = 100;
        double players = p.serverLevel().getPlayers(q -> q.distanceToSqr(p) < 48 * 48 && mayAttack(q)).size();
        List<FoeKind> who = new ArrayList<>(r.waves.get(r.wave));
        for (int i = 1; i < Math.min(4, players); i++) who.add(who.get(who.size() - 1)); // company brings company
        for (FoeKind k : who) {
            FoeEntity f = spawn(p, k, 12, 22);
            if (f == null) continue;
            f.raid = r;
            r.alive.add(f);
        }
        r.total = r.alive.size();
        r.bar.setName(Component.translatable("tcgshop.foe.raid.wave", Component.translatable(r.key("bar")), r.wave + 1, r.waves.size()));
        if (r.total == 0) { // nowhere to stand: they give up
            p.sendSystemMessage(Component.translatable(r.key("lost")).withStyle(ChatFormatting.GRAY));
            return false;
        }
        r.alive.get(0).shout("arrive");
        return true;
    }

    private static void end(Raid r) {
        r.bar.removeAllPlayers();
        for (FoeEntity f : r.alive) if (!f.out()) f.leave();
        r.alive.clear();
    }

    private static void won(ServerPlayer p, Raid r) {
        p.sendSystemMessage(Component.translatable(r.key("won")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
        pay(p, r.side == FoeKind.Side.DON ? 25_000 : 18_000);
        int packs = r.side == FoeKind.Side.DON ? 2 : 4; // the scalpers leave what they had bought up
        for (int i = 0; i < packs; i++) {
            ResourceLocation id = PackChallengers.pickPack(p.getRandom(), TrainerBattle.bestPartyLevel(p));
            if (id != null) p.getInventory().placeItemBackInInventory(new ItemStack(BuiltInRegistries.ITEM.get(id)));
        }
        CardAdvancements.grant(p, r.side == FoeKind.Side.DON ? "foes_don" : "foes_scalpers");
    }

    // ------------------------------------------------------------------ people

    @Nullable
    static FoeEntity spawn(ServerPlayer p, FoeKind k, int min, int max) {
        ServerLevel w = p.serverLevel();
        BlockPos b = EngineerEntity.ground(w, p.position(), min, max);
        if (b == null || !w.isPositionEntityTicking(b)) return null;
        FoeEntity f = TcgEntities.FOE.create(w);
        if (f == null) return null;
        f.setup(k, p.getUUID());
        f.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, w.random.nextFloat() * 360, 0);
        return w.addFreshEntity(f) ? f : null;
    }

    private static void pay(ServerPlayer p, double base) {
        long m = Math.round(base * FoeConfig.INSTANCE.rewardMultiplier);
        if (m > 0 && CobbleDollarsBridge.isAvailable() && CobbleDollarsBridge.add(p, m))
            p.sendSystemMessage(Component.translatable("tcgshop.foe.reward", PriceService.format(m)).withStyle(ChatFormatting.GREEN));
    }

    /** Beaten by hand or in a Pokemon battle. */
    static void defeated(FoeEntity f, ServerPlayer by) {
        f.giveBack();
        pay(by, f.kind().boss() ? 6_000 : 900 + f.getRandom().nextInt(900));
        if (f.getRandom().nextInt(f.kind().boss() ? 1 : 5) == 0) {
            ResourceLocation id = PackChallengers.pickPack(f.getRandom(), TrainerBattle.bestPartyLevel(by));
            if (id != null) f.spawnAtLocation(new ItemStack(BuiltInRegistries.ITEM.get(id)));
        }
    }

    /** Lost the Pokemon battle: they help themselves to a little money and go. */
    static void lostTo(ServerPlayer p) {
        long take = CobbleDollarsBridge.isAvailable() ? Math.min(FoeConfig.INSTANCE.stealMax, CobbleDollarsBridge.getBalance(p) / 50) : 0;
        if (take > 0 && CobbleDollarsBridge.tryCharge(p, take))
            p.sendSystemMessage(Component.translatable("tcgshop.foe.lost_battle", PriceService.format(take)).withStyle(ChatFormatting.RED));
    }

    /** When each player may be raided again (overworld game time): data/tcgshop_foes.dat. */
    static final class State extends SavedData {
        private static final Factory<State> TYPE = new Factory<>(State::new, State::read, null);
        final Map<UUID, Long> next = new HashMap<>();

        static State get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_foes"); }

        static State read(CompoundTag t, HolderLookup.Provider l) {
            State s = new State();
            CompoundTag n = t.getCompound("next");
            for (String k : n.getAllKeys()) {
                try { s.next.put(UUID.fromString(k), n.getLong(k)); } catch (IllegalArgumentException ignored) {}
            }
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag t, HolderLookup.Provider l) {
            CompoundTag n = new CompoundTag();
            next.forEach((k, v) -> n.putLong(k.toString(), v));
            t.put("next", n);
            return t;
        }
    }
}
