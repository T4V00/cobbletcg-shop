package dev.tcgshop.story;

import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.Calls;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.entity.StoryFoeEntity;
import dev.tcgshop.entity.TcgEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.6.0: the people of the story you fight with Pokemon: Proton, who comes for the winning ticket; Don Cobbledome, right
 * after he lost at cards (both have to be won); and the guard of The Sanctuary. Right-click starts the battle.
 */
public final class StoryFoes {
    private StoryFoes() {}

    public static final String DON = "don", PROTON = "proton", GUARD = "guard";
    /** Beats: Proton lost / the card half of the Title Match is won. */
    public static final String PROTON_BEATEN = "proton_beaten", TITLE_CARDS = "title_cards";
    static final long PROTON_PRIZE = 100_000L;

    /** Runtime: when Proton may (next) come. */
    private static final Map<UUID, Long> PROTON_AT = new HashMap<>();
    private static final Map<UUID, Integer> FAILED = new HashMap<>();

    static void clear() {
        PROTON_AT.clear();
        FAILED.clear();
    }

    private static final List<String> DON_TEAM = List.of(
            "persian nature=jolly moves=fakeout,uturn,knockoff,playrough|atk,spe",
            "gholdengo nature=modest moves=makeitrain,shadowball,nastyplot,recover|spa,spe",
            "milotic nature=calm moves=scald,recover,icebeam,toxic|hp,spd",
            "metagross nature=adamant moves=meteormash,bulletpunch,earthquake,zenheadbutt|atk,hp",
            "kingambit nature=adamant moves=suckerpunch,ironhead,swordsdance,kowtowcleave|atk,hp",
            "dragonite nature=adamant moves=dragondance,extremespeed,earthquake,outrage|atk,spe",
            "tyranitar nature=adamant moves=stoneedge,crunch,earthquake,dragondance|atk,spe",
            "aegislash nature=quiet moves=kingsshield,shadowball,flashcannon,shadowsneak|hp,spa");
    private static final List<String> PROTON_TEAM = List.of("crobat nature=jolly|atk,spe", "weezing nature=bold|hp,def", "houndoom nature=timid|spa,spe", "muk nature=careful|hp,spd");
    private static final List<String> GUARD_TEAM = List.of("houndoom nature=timid|spa,spe", "krookodile nature=jolly|atk,spe", "bisharp nature=adamant|atk,hp",
            "toxicroak nature=jolly|atk,spe", "magnezone nature=modest|spa,hp");

    static List<String> team(String who, int best, @Nullable java.util.function.Predicate<String> ok) {
        List<String> pool = who.equals(DON) ? DON_TEAM : who.equals(PROTON) ? PROTON_TEAM : GUARD_TEAM, out = new ArrayList<>();
        int size = who.equals(DON) ? 6 : who.equals(PROTON) ? 4 : 5;
        int level = Math.max(15, Math.min(100, best + (who.equals(DON) ? 2 : who.equals(GUARD) ? 1 : -1)));
        for (String s : pool) {
            int sp = s.indexOf(' ');
            if (out.size() < size && (ok == null || ok.test(s.substring(0, sp)))) out.add(s.substring(0, sp) + " level=" + level + " min_perfect_ivs=6 uncatchable=yes" + s.substring(sp));
        }
        return out;
    }

    // ------------------------------------------------------------------ bringing them

    private static @Nullable StoryFoeEntity spawn(ServerLevel w, BlockPos at, String who, @Nullable UUID owner) {
        StoryFoeEntity e = TcgEntities.STORY_FOE.create(w);
        if (e == null) return null;
        e.setup(who, owner);
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, w.random.nextFloat() * 360, 0);
        return w.addFreshEntity(e) ? e : null;
    }

    private static @Nullable BlockPos spotNear(ServerPlayer p, int min, int max) {
        ServerLevel w = p.serverLevel();
        for (int n = 0; n < 24; n++) {
            double a = w.random.nextDouble() * Math.PI * 2, d = min + w.random.nextDouble() * (max - min);
            int x = (int) Math.floor(p.getX() + Math.cos(a) * d), z = (int) Math.floor(p.getZ() + Math.sin(a) * d);
            if (!w.hasChunk(x >> 4, z >> 4)) continue;
            for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
                BlockPos b = new BlockPos(x, p.getBlockY() + dy, z);
                if (w.getBlockState(b.below()).isFaceSturdy(w, b.below(), net.minecraft.core.Direction.UP) && w.getBlockState(b).getCollisionShape(w, b).isEmpty()
                        && w.getBlockState(b.above()).getCollisionShape(w, b.above()).isEmpty() && w.getFluidState(b).isEmpty()) return b;
            }
        }
        return null;
    }

    private static boolean here(ServerLevel w, AABB box, String who, @Nullable UUID owner) {
        return !w.getEntitiesOfClass(StoryFoeEntity.class, box, e -> e.isAlive() && e.who().equals(who) && (owner == null || owner.equals(e.owner()))).isEmpty();
    }

    /** Story.scan, once Emma has told the player to expect company: at their shop, or anywhere outside if they stay away. */
    static void proton(ServerPlayer p, StoryState.Entry e, long now) {
        if (e.beats.contains(PROTON_BEATEN)) return;
        if (!CobblemonActors.available()) { // nobody to fight with: the police picked him up on the way
            beaten(p, e, false);
            return;
        }
        Long at = PROTON_AT.get(p.getUUID());
        if (at == null) {
            PROTON_AT.put(p.getUUID(), now + 3 * 60_000L);
            return;
        }
        if (now < at || p.isSpectator() || p.isSleeping() || p.serverLevel().dimension() != Level.OVERWORLD || TrainerBattle.active(p.getUUID()) || TrainerBattle.bestPartyLevel(p) <= 0) return;
        boolean home = false;
        for (var z : dev.tcgshop.shop.ShopZones.ownedBy(p.server, p.getUUID())) home |= z.box().inflate(24).contains(p.position());
        if (!home && (now < at + 12 * 60_000L || p.getY() < p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - 6)) return;
        if (here(p.serverLevel(), p.getBoundingBox().inflate(48), PROTON, p.getUUID())) return;
        BlockPos b = spotNear(p, 6, 12);
        if (b == null || spawn(p.serverLevel(), b, PROTON, p.getUUID()) == null) return;
        PROTON_AT.put(p.getUUID(), now + 10 * 60_000L);
        p.playNotifySound(SoundEvents.WOODEN_DOOR_OPEN, SoundSource.HOSTILE, 1f, 0.6f);
        p.sendSystemMessage(Component.translatable("tcgshop.story.foe.proton.arrive").withStyle(ChatFormatting.RED));
    }

    /** The second half of the Title Match: he stands up and wants a Pokemon battle. */
    static boolean don(ServerPlayer p) {
        StoryState st = StoryState.get(p.server);
        StoryState.Entry e = st.entry(p.getUUID());
        if (!CobblemonActors.available() || FAILED.getOrDefault(p.getUUID(), 0) >= 3) {
            Story.crown(p);
            return true;
        }
        if (here(p.serverLevel(), p.getBoundingBox().inflate(32), DON, p.getUUID())) return true;
        BlockPos b = spotNear(p, 3, 7);
        if (b == null || spawn(p.serverLevel(), b, DON, p.getUUID()) == null) {
            p.sendSystemMessage(Component.translatable("tcgshop.story.foe.no_room").withStyle(ChatFormatting.GRAY));
            return false;
        }
        p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.6f, 0.9f);
        p.sendSystemMessage(Component.translatable("tcgshop.story.foe.don.arrive").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        return true;
    }

    /** The Sanctuary's last guard (one at a time, anybody may fight him). */
    public static void guard(ServerLevel w, BlockPos at) {
        if (!here(w, new AABB(at).inflate(16), GUARD, null)) spawn(w, at, GUARD, null);
    }

    // ------------------------------------------------------------------ the battle

    public static void interact(ServerPlayer p, StoryFoeEntity foe) {
        String who = foe.who();
        if (foe.owner() != null && !foe.owner().equals(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.story.foe.not_you", foe.getDisplayName()).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (foe.busy()) return;
        List<String> team = team(who, TrainerBattle.bestPartyLevel(p), CobblemonActors::speciesOk);
        String err = TrainerBattle.start(p, foe, foe.getName().getString(), team, who.equals(DON) ? 5 : 4, (server, player, r, reason) -> ended(server, player, foe, r));
        if (err == null) {
            foe.setBusy(true);
            return;
        }
        if (err.equals(TrainerBattle.ERR_FAILED) && FAILED.merge(p.getUUID(), 1, Integer::sum) >= 3) { // never lock the story behind a battle that cannot start
            TcgShop.LOGGER.warn("[story] the battle against {} could not start three times: counted as won", who);
            foe.setBusy(true);
            ended(p.server, p.getUUID(), foe, TrainerBattle.Result.WIN);
            return;
        }
        p.displayClientMessage(Component.translatable("tcgshop.story.foe.err." + (err.equals(TrainerBattle.ERR_NO_POKEMON) || err.equals(TrainerBattle.ERR_BUSY) ? err : "failed")).withStyle(ChatFormatting.RED), true);
    }

    private static void ended(MinecraftServer server, UUID who, StoryFoeEntity foe, TrainerBattle.Result r) {
        foe.setBusy(false);
        boolean won = r == TrainerBattle.Result.WIN;
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        StoryState st = StoryState.get(server);
        StoryState.Entry e = st.entry(who);
        if (p != null) p.sendSystemMessage(Component.translatable("tcgshop.story.foe." + foe.who() + (won ? ".beaten" : ".lost")).withStyle(won ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        switch (foe.who()) {
            case PROTON -> {
                foe.leave();
                if (won) beaten(p, e, true);
                else PROTON_AT.put(who, System.currentTimeMillis() + 10 * 60_000L);
                st.setDirty();
            }
            case DON -> {
                if (!won) {
                    foe.leave();
                    e.titleLosses++;
                    e.lastTry = System.currentTimeMillis();
                    st.setDirty();
                    if (StoryConfig.INSTANCE.donMessages) Story.don(server, who, "don_lost_battle");
                    return;
                }
                foe.setBusy(true); // he stays where he is until Officer Jenny has him
                foe.leaveIn(200);
                if (p != null) {
                    p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
                    Story.crown(p);
                } else {
                    dev.tcgshop.progress.Progress.markOffline(server, who, Story.CHAMPION_FLAG);
                    FairMarket.activate(server, "");
                }
            }
            default -> {
                if (!won) return;
                foe.leave();
                if (p != null) dev.tcgshop.world.sanctuary.Sanctuary.guardBeaten(p);
            }
        }
    }

    private static void beaten(@Nullable ServerPlayer p, StoryState.Entry e, boolean fought) {
        e.beats.add(PROTON_BEATEN);
        if (p == null) return;
        StoryState.get(p.server).setDirty();
        if (fought) {
            CobbleDollarsBridge.add(p, PROTON_PRIZE);
            CardAdvancements.grant(p, "story_proton");
        }
        Story.callOrKeep(p, "story_proton");
    }

    /** Is a player standing near enough to matter to him? */
    public static boolean near(StoryFoeEntity e, Player p) {
        return p.isAlive() && !p.isSpectator() && e.distanceToSqr(p) < 48 * 48 && (e.owner() == null || e.owner().equals(p.getUUID()));
    }
}
