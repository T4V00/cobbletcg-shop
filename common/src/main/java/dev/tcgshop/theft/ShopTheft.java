package dev.tcgshop.theft;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.entity.CollectorHunt;
import dev.tcgshop.entity.LcsGuardEntity;
import dev.tcgshop.npc.NpcConfig;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.world.npcshop.NpcShopState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): stealing from a village card shop (LCS) and the shop cases' timers.
 * <ul>
 *   <li>{@link #trySteal}: sneak + right-click on any stocked slot of a village shop fixture (2.1.1: any item - cards,
 *       packs, sealed products, boxes - and anything in hand) asks to confirm; the same click again within confirmSeconds
 *       pockets one unit (marked "shop:&lt;id&gt;"), opens the TheftCase and always raises the
 *       shop's alarm (NpcShopState.raiseAlarm: the keeper shouts, doors open, guards come).</li>
 *   <li>Every second: a thief no guard has reached for guardGiveUpTicks, or a hunt longer than guardHuntTicks, escapes;
 *       reinforcements come after reinforceAfterSeconds. Time stops while the thief battles a guard (Cobblemon).</li>
 *   <li>Every tick (only while a shop case is open): a thief who teleports (24+ blocks in a tick, same dimension) gets the
 *       nearest guard back on their heels, guardTeleportFollows times per case.</li>
 *   <li>Deaths: a thief killed by a guard is CAUGHT; when the last guard is down (after the reinforcements) the shop is a
 *       crime scene (GUARDS_DEFEATED), or STOOD_DOWN if every guard lost a Cobblemon battle instead.</li>
 * </ul>
 */
public final class ShopTheft {
    private ShopTheft() {}

    private record Pending(String shopId, BlockPos pos, int slot, long until) {}

    private record Seen(ResourceKey<Level> dim, Vec3 pos) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    /** victim -> where its thief was last tick (teleport following). */
    private static final Map<String, Seen> LAST = new HashMap<>();
    static final double TELEPORT_JUMP = 24;

    /** 1.9.0: everything the theft package needs (TcgShop.init, right after CollectorTheft.register). */
    public static void register() {
        TheftConfig.load();
        LcsGuards.register();
        dev.tcgshop.compat.TrainerBattle.register();
        dev.tcgshop.world.npcshop.NpcShopDisplays.register(); // 2.1.1: the sneak-click steal works with items in hand
        ServerEvents.TICK_END.register(ShopTheft::tick);
        ServerEvents.LIVING_DEATH.register(ShopTheft::onDeath);
        ServerEvents.STOPPING.register(s -> {
            PENDING.clear();
            LAST.clear();
        });
        PlayerEvents.JOIN.register(p -> { // escaped while offline: the advancement now
            MinecraftServer s = p.getServer();
            if (s != null && Wanted.isWanted(s, p.getUUID())) CardAdvancements.grant(p, "lcs_wanted");
        });
        PlayerEvents.LEAVE.register(p -> PENDING.remove(p.getUUID()));
    }

    // ------------------------------------------------------------------ stealing

    /**
     * Sneak + right-click on a stocked slot of an NPC shop display (NpcShopDisplays calls it; 2.1.1: any item). The first
     * click asks to confirm, the second (same slot, within confirmSeconds) steals one unit. true = the interaction is
     * consumed; false = theft is off (or the slot is invalid) and the click may buy instead.
     */
    public static boolean trySteal(ServerPlayer p, ShopDisplayBlockEntity be, int slot, String shopId) {
        if (!(p.level() instanceof ServerLevel w) || p.isSpectator()) return false;
        TheftConfig cfg = TheftConfig.INSTANCE;
        if (!cfg.shopTheftEnabled) return false;
        if (slot < 0 || slot >= be.getContainerSize()) return false;
        ItemStack it = be.getItem(slot);
        if (it.isEmpty()) return false;
        // 2.1.1: not only single cards: packs, sealed products and booster boxes can be pocketed too (one unit per theft)
        MinecraftServer s = w.getServer();
        long now = s.overworld().getGameTime();
        // 1.9.0: a Wanted thief (or one banned from this shop) cannot steal again: escaping must not reset the shop for them
        if (Wanted.isWanted(s, p.getUUID()) || Wanted.isBanned(s, p.getUUID(), shopId)) {
            p.displayClientMessage(Component.translatable("tcgshop.theft.wanted_refused").withStyle(ChatFormatting.RED), true);
            return true;
        }
        try {
            if (NpcShopState.get(w).isClosed(shopId, w.getGameTime())) {
                p.displayClientMessage(Component.translatable("tcgshop.theft.closed").withStyle(ChatFormatting.GRAY), true);
                return true;
            }
        } catch (Throwable ignored) {
        }
        TheftCase st = TheftCase.get(s);
        String victim = TheftCase.shopVictim(shopId);
        if (st.get(victim) != null) { // one theft at a time per shop: the guards are already on alert
            p.displayClientMessage(Component.translatable("tcgshop.theft.on_alert").withStyle(ChatFormatting.RED), true);
            return true;
        }
        BlockPos pos = be.getBlockPos();
        Pending pd = PENDING.get(p.getUUID());
        if (pd == null || !pd.shopId.equals(shopId) || !pd.pos.equals(pos) || pd.slot != slot || now > pd.until) {
            PENDING.put(p.getUUID(), new Pending(shopId, pos.immutable(), slot, now + cfg.confirmSeconds * 20L));
            p.displayClientMessage(Component.translatable("tcgshop.theft.confirm", it.getHoverName(), cfg.confirmSeconds)
                    .withStyle(ChatFormatting.GOLD), true);
            return true;
        }
        PENDING.remove(p.getUUID());
        ItemStack card = be.removeItem(slot, 1);
        if (card.isEmpty()) return true;
        card = card.copyWithCount(1);
        Component name = card.getHoverName();
        st.open(victim, p, card); // marks the card "shop:<id>"
        p.getInventory().placeItemBackInInventory(card);
        try {
            NpcShopState.get(w).raiseAlarm(shopId, p.getUUID(), w.getGameTime());
        } catch (Throwable t) {
            dev.tcgshop.TcgShop.LOGGER.warn("[theft] alarm of shop {}: {}", shopId, t.toString());
        }
        for (LcsGuardEntity g : LcsGuards.loaded(shopId)) g.resetHunt();
        w.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2f, 1.4f);
        p.displayClientMessage(Component.translatable("tcgshop.theft.stolen", name).withStyle(ChatFormatting.RED), false);
        p.displayClientMessage(Component.translatable("tcgshop.theft.stolen_hint").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
        return true;
    }

    // ------------------------------------------------------------------ timers

    private static void tick(MinecraftServer s) {
        TheftCase st = TheftCase.get(s);
        if (!st.hasShopCases()) {
            if (!LAST.isEmpty()) LAST.clear();
            return;
        }
        boolean second = s.getTickCount() % 20 == 11;
        long now = s.overworld().getGameTime();
        TheftConfig cfg = TheftConfig.INSTANCE;
        for (TheftCase.Case c : st.shopCases()) {
            ServerPlayer thief = s.getPlayerList().getPlayer(c.thief);
            follow(s, c, thief);
            if (!second) continue;
            if (thief != null && TrainerBattle.active(thief.getUUID())) { // the hunt clock stops while they battle a guard
                c.start += 20;
                c.lastNear = now;
                continue;
            }
            // 1.9.0: a thief who is offline or in another dimension is out of the guards' reach: their absence must not
            // count towards an escape (logging out / a portal used to always win), so the case's clocks stand still
            if (thief == null || (!c.dim.isEmpty() && !thief.level().dimension().location().toString().equals(c.dim))) {
                c.start += 20;
                c.lastNear += 20;
                st.setDirty();
                continue;
            }
            if (timeout(c, now, cfg) != null) {
                st.close(s, c.victim, TheftCase.Outcome.ESCAPED);
                LAST.remove(c.victim);
                continue;
            }
            if (reinforceDue(c, now, cfg)) {
                c.reinforced = true;
                st.setDirty();
                LcsGuards.reinforce(s, c);
            }
        }
        LAST.keySet().removeIf(v -> st.get(v) == null);
    }

    /** Teleport following for shop cases (the nearest guard of the shop, same dimension). */
    private static void follow(MinecraftServer s, TheftCase.Case c, @Nullable ServerPlayer p) {
        if (p == null || !p.isAlive() || p.isSpectator()) {
            LAST.remove(c.victim);
            return;
        }
        Seen now = new Seen(p.level().dimension(), p.position());
        Seen before = LAST.put(c.victim, now);
        if (before == null || !before.dim().equals(now.dim()) || before.pos().distanceToSqr(now.pos()) <= TELEPORT_JUMP * TELEPORT_JUMP) return;
        TheftConfig cfg = TheftConfig.INSTANCE;
        String shopId = c.shopId();
        if (shopId == null || c.follows >= cfg.guardTeleportFollows || !NpcConfig.INSTANCE.collectorTeleportFollow) return;
        ServerLevel w = p.serverLevel();
        LcsGuardEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LcsGuardEntity g : LcsGuards.active(shopId)) {
            if (g.level() != w) continue;
            double d = g.distanceToSqr(before.pos());
            if (d < bd) { bd = d; best = g; }
        }
        if (best == null) return;
        BlockPos spot = CollectorHunt.ringSpot(w, p.position(), NpcConfig.INSTANCE.collectorTeleportDistance);
        if (spot == null) return;
        if (CollectorHunt.moveHunter(best, w, spot) instanceof LcsGuardEntity moved) {
            c.follows++;
            c.lastNear = s.overworld().getGameTime();
            TheftCase.get(s).setDirty();
            moved.chasingThief = true;
            if (!p.isCreative()) moved.setTarget(p);
            p.displayClientMessage(Component.translatable("tcgshop.theft.followed", moved.getDisplayName(),
                    Math.max(0, cfg.guardTeleportFollows - c.follows)).withStyle(ChatFormatting.RED), false);
        }
    }

    // ------------------------------------------------------------------ deaths

    private static void onDeath(LivingEntity e, DamageSource src) {
        if (!(e.level() instanceof ServerLevel w)) return;
        MinecraftServer s = w.getServer();
        if (e instanceof LcsGuardEntity g) {
            if (g.shopId.isEmpty()) return;
            try { NpcShopState.get(w).removeGuard(g.shopId, g.getUUID()); } catch (Throwable ignored) {}
            TheftCase st = TheftCase.get(s);
            TheftCase.Case c = st.get(TheftCase.shopVictim(g.shopId));
            if (c == null) {
                // 1.9.0: killing an idle guard is a crime too: the killer is Wanted (and banned from that shop), so guards
                // are no free XP farm and can't be cleared before a theft
                ServerPlayer killer = src.getEntity() instanceof ServerPlayer sp ? sp : g.getKillCredit() instanceof ServerPlayer kp ? kp : null;
                if (killer != null && !killer.isCreative() && !killer.isSpectator()) {
                    Wanted.mark(s, killer.getUUID(), g.shopId, Math.max(1, TheftConfig.INSTANCE.wantedDays));
                    killer.displayClientMessage(Component.translatable("tcgshop.theft.guard_killed_wanted").withStyle(ChatFormatting.RED), false);
                }
                return;
            }
            c.guardsKilled++;
            st.setDirty();
            checkDefeated(s, c);
            return;
        }
        if (!(e instanceof ServerPlayer p)) return;
        LcsGuardEntity killer = null;
        if (src.getEntity() instanceof LcsGuardEntity a) killer = a; // arrows count: their owner is the guard
        else if (p.getKillCredit() instanceof LcsGuardEntity b) killer = b;
        if (killer == null) return;
        TheftCase st = TheftCase.get(s);
        TheftCase.Case c = killer.shopId.isEmpty() ? null : st.get(TheftCase.shopVictim(killer.shopId));
        if (c == null || !c.thief.equals(p.getUUID())) {
            c = null;
            for (TheftCase.Case o : st.byThief(p.getUUID())) if (o.isShop()) { c = o; break; }
        }
        if (c != null) st.close(s, c.victim, TheftCase.Outcome.CAUGHT);
    }

    /**
     * A guard of that case is down (killed or stood down): when none is left in the fight, the reinforcements come first
     * (once), then the case closes: GUARDS_DEFEATED if any was killed, else STOOD_DOWN.
     */
    static void checkDefeated(MinecraftServer s, TheftCase.Case c) {
        String shopId = c.shopId();
        if (shopId == null || !LcsGuards.active(shopId).isEmpty()) return;
        if (!c.reinforced) {
            c.reinforced = true;
            TheftCase.get(s).setDirty();
            if (LcsGuards.reinforce(s, c) > 0) return;
        }
        TheftCase.get(s).close(s, c.victim, c.guardsKilled > 0 ? TheftCase.Outcome.GUARDS_DEFEATED : TheftCase.Outcome.STOOD_DOWN);
    }

    /** Pure timer rule (the selftest checks it): the outcome a case reaches at `now` by time alone, or null. */
    @Nullable
    static TheftCase.Outcome timeout(TheftCase.Case c, long now, TheftConfig cfg) {
        if (now - c.lastNear > cfg.guardGiveUpTicks || now - c.start > cfg.guardHuntTicks || now < c.start) return TheftCase.Outcome.ESCAPED;
        return null;
    }

    /** Pure rule: reinforcements are due at `now`. */
    static boolean reinforceDue(TheftCase.Case c, long now, TheftConfig cfg) {
        return !c.reinforced && now - c.start >= cfg.reinforceAfterSeconds * 20L;
    }
}
