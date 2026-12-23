package dev.tcgshop.lategame.staff;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 1.3 (C4b item 48) General manager (Empire system "gmanager"): a very expensive NPC hired per shop (managerHire, which
 * includes the first managerBlockDays days of salary, then managerWage a day paid in advance). While its salary is paid
 * it stands at the shop (LateStaffEntity, at the first register). It RUNS the shop ({@link #runs}) only while the shop is
 * open, its area is loaded and no owner or partner is within managerAwayRange blocks of the core; then:
 * <ul>
 *   <li>customers keep coming (ShopLife.spawnCustomers) and deal customers shop like regular ones (it does not haggle);</li>
 *   <li>it takes payments at the register (ShopServer.cashierOnDuty), day and night;</li>
 *   <li>every managerRoundSeconds ({@link #rounds}): restocks the displays from the chests, barrels and shulker boxes inside
 *       the shop (tops up slots of the same product; refills slots it saw holding a product that sold out; with "fill
 *       empty slots" on, also puts the most valuable card, pack or box in a free slot), up to managerMovesPerRound items, and
 *       reprices every product to market x (1 + markup) of the chosen policy (left alone within 1 %, or policy Off).</li>
 * </ul>
 * What a slot held is remembered in memory only (since the manager last saw it, lost on restart).
 */
public final class GeneralManager implements EmpireSystem {
    public static final String ID = "gmanager";

    private static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    /** Last product seen in each display slot (zone -> pos -> slot -> one item), memory only. */
    private static final Map<UUID, Map<BlockPos, ItemStack[]>> MEMORY = new HashMap<>();

    static void clear() {
        MEMORY.clear();
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 58; }
    @Override public long defaultUnlockPrice() { return 5_000_000_000L; }
    @Override public String icon() { return "minecraft:writable_book"; }
    @Override public boolean enabled() { return c().managerEnabled; }

    static long block() {
        return EmpireKit.mul(c().managerWage, c().managerBlockDays);
    }

    /** Hired and salary paid (the NPC stands at the shop). */
    static boolean active(MinecraftServer s, StaffState.ZoneStaff zs) {
        return c().managerEnabled && zs.manager && zs.managerUntil > StaffHub.now(s);
    }

    /** Does it run the shop now? (active, open, not dormant, loaded and nobody of yours within managerAwayRange) */
    static boolean runs(ServerLevel w, ShopZones.Zone z, StaffState.ZoneStaff zs) {
        if (!zs.manager || z.closed || z.dormant || !active(w.getServer(), zs)) return false;
        return ShopZones.presentManager(w, z, c().managerAwayRange) == null && ShopLife.zoneLoaded(w, z);
    }

    /** Why it does not run the shop right now ("" = it does). */
    static String idleReason(ServerLevel w, ShopZones.Zone z, StaffState.ZoneStaff zs) {
        if (!active(w.getServer(), zs)) return "unpaid";
        if (z.closed) return "closed";
        if (ShopZones.presentManager(w, z, c().managerAwayRange) != null) return "here";
        if (!ShopLife.zoneLoaded(w, z)) return "unloaded";
        return "";
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            StaffState.ZoneStaff zs = st.peek(z.id);
            boolean hired = zs != null && zs.manager;
            t.putBoolean("hired", hired);
            if (!hired) return;
            t.putLong("until", zs.managerUntil);
            t.putString("name", zs.managerName);
            t.putInt("policy", zs.policy);
            t.putBoolean("fill", zs.fillEmpty);
            t.putLong("restocked", zs.restocked);
            t.putLong("repriced", zs.repriced);
            ServerLevel w = StaffHub.levelOf(s, z);
            t.putString("idle", w == null ? "unloaded" : idleReason(w, z, zs));
        });
        out.putLong("hire", EmpireKit.sat(c().managerHire, 0));
        out.putLong("ext", block());
        out.putLong("wage", c().managerWage);
        out.putInt("days", c().managerBlockDays);
        out.putInt("maxDays", c().managerMaxDays);
        out.putIntArray("markups", c().managerMarkups.clone());
        out.putInt("round", c().managerRoundSeconds);
        out.putInt("moves", c().managerMovesPerRound);
        out.putInt("range", c().managerAwayRange);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.gmanager.name";
        if (!c().managerEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.zone(z.id);
        long now = StaffHub.now(s);
        switch (a.getString("op")) {
            case "hire" -> {
                if (zs.manager) break;
                long price = c().managerHire;
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.manager = true;
                zs.managerUntil = now + (long) c().managerBlockDays * StaffHub.DAY;
                if (zs.managerName.isEmpty()) zs.managerName = NpcIdentity.randomName(p.getRandom());
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.gm.hired", zs.managerName, PriceService.format(price), c().managerBlockDays);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.1f);
                TcgShop.LOGGER.info("[gmanager] {} hired a general manager at {} for {}", p.getGameProfile().getName(), z.id, price);
            }
            case "extend" -> {
                if (!zs.manager) break;
                long until = ShopPeak.extend(now, zs.managerUntil, c().managerBlockDays, c().managerMaxDays);
                if (until < 0) {
                    PhoneApps.notice(p, "error", title, "tcgshop.peak.err.max_days", c().managerMaxDays);
                    return;
                }
                long price = block();
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.managerUntil = until;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.gm.extended", ShopPeak.daysLeft(now, until), PriceService.format(price));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            case "policy" -> {
                if (!zs.manager) break;
                int pol = a.getInt("policy");
                if (pol < -1 || pol >= c().managerMarkups.length) break;
                zs.policy = pol;
                st.setDirty();
            }
            case "fill" -> {
                if (!zs.manager) break;
                zs.fillEmpty = a.getBoolean("on");
                st.setDirty();
            }
            default -> {}
        }
        Empire.send(p);
    }

    // ---------------------------------------------------------------- the rounds

    /** Every managerRoundSeconds: each running manager restocks and reprices its shop. */
    static void rounds(MinecraftServer s) {
        StaffState st = StaffState.get(s);
        StaffHub.forEach(s, (w, z, zs) -> {
            if (!runs(w, z, zs)) return;
            int[] done = round(w, z, zs);
            if (done[0] > 0 || done[1] > 0) {
                zs.restocked += done[0];
                zs.repriced += done[1];
                st.setDirty();
            }
        });
    }

    /** One round at one shop: returns {items moved, prices changed}. */
    static int[] round(ServerLevel w, ShopZones.Zone z, StaffState.ZoneStaff zs) {
        List<ShopDisplayBlockEntity> displays = new ArrayList<>();
        List<Container> stock = new ArrayList<>();
        int half = z.size() / 2;
        int cx0 = (z.core.getX() - half) >> 4, cx1 = (z.core.getX() + half) >> 4, cz0 = (z.core.getZ() - half) >> 4, cz1 = (z.core.getZ() + half) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk ch = w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (!z.contains(be.getBlockPos())) continue;
                    if (be instanceof ShopDisplayBlockEntity d) { if (!d.isHome()) displays.add(d); }
                    else if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof ShulkerBoxBlockEntity) stock.add((Container) be);
                }
            }
        Map<BlockPos, ItemStack[]> mem = MEMORY.computeIfAbsent(z.id, k -> new HashMap<>());
        mem.keySet().removeIf(pos -> displays.stream().noneMatch(d -> d.getBlockPos().equals(pos)));
        dev.tcgshop.events.Mods mods = dev.tcgshop.events.EventManager.mods(z);
        int moves = 0, priced = 0, budget = c().managerMovesPerRound;
        int pct = zs.policy >= 0 && zs.policy < c().managerMarkups.length ? c().managerMarkups[zs.policy] : Integer.MIN_VALUE;
        BlockPos firstMoved = null;
        for (ShopDisplayBlockEntity d : displays) {
            ItemStack[] seen = mem.computeIfAbsent(d.getBlockPos().immutable(), k -> new ItemStack[d.getContainerSize()]);
            if (seen.length != d.getContainerSize()) mem.put(d.getBlockPos().immutable(), seen = new ItemStack[d.getContainerSize()]);
            boolean changed = false;
            for (int i = 0; i < d.getContainerSize(); i++) {
                if (mods.isDisplayDisabled(d.getBlockPos(), i)) continue;
                ItemStack cur = d.getItem(i);
                int moved = 0;
                if (!cur.isEmpty()) {
                    seen[i] = cur.copyWithCount(1);
                    if (budget > 0 && cur.getMaxStackSize() > 1 && cur.getCount() < cur.getMaxStackSize() && !stock.isEmpty()) {
                        int got = take(stock, cur, Math.min(budget, cur.getMaxStackSize() - cur.getCount()));
                        if (got > 0) {
                            ItemStack n = cur.copy();
                            n.grow(got);
                            d.setItem(i, n);
                            moved = got;
                        }
                    }
                } else if (budget > 0 && !stock.isEmpty()) {
                    ItemStack proto = seen[i];
                    if (proto != null && d.canPlaceItem(i, proto)) {
                        int got = take(stock, proto, Math.min(budget, proto.getMaxStackSize()));
                        if (got > 0) {
                            d.setItem(i, proto.copyWithCount(got));
                            if (pct == Integer.MIN_VALUE && d.price(i) <= 0) d.setPrice(i, ShopServer.priceOf(proto, 1.0));
                            moved = got;
                        }
                    } else if (zs.fillEmpty) {
                        ItemStack best = bestFor(stock, d, i);
                        if (!best.isEmpty()) {
                            int got = take(stock, best, Math.min(budget, best.getMaxStackSize() > 1 ? best.getMaxStackSize() : 1));
                            if (got > 0) {
                                ItemStack put = best.copyWithCount(got);
                                d.setItem(i, put);
                                d.setPrice(i, ShopServer.priceOf(put.copyWithCount(1), 1.0));
                                seen[i] = put.copyWithCount(1);
                                moved = got;
                            }
                        }
                    }
                }
                if (moved > 0) {
                    moves += moved;
                    budget -= moved;
                    changed = true;
                    if (firstMoved == null) firstMoved = d.getBlockPos();
                }
                ItemStack now = d.getItem(i);
                if (pct != Integer.MIN_VALUE && !now.isEmpty()) {
                    long market = Math.max(1, ShopServer.priceOf(now.copyWithCount(1), 1.0));
                    long target = pct == 0 ? market : ShopServer.applyMarkup(market, pct);
                    long cp = d.price(i);
                    if (Math.abs(cp - target) > Math.max(1, target / 100)) {
                        d.setPrice(i, target);
                        priced++;
                        changed = true;
                    }
                }
            }
            if (changed) d.changed();
        }
        if (firstMoved != null) LateStaffEntity.walkTo(w, z, LateStaffEntity.MANAGER, firstMoved);
        return new int[]{moves, priced};
    }

    /** Takes up to n items equal to proto (same item and components) out of the stockroom; returns how many. */
    private static int take(List<Container> stock, ItemStack proto, int n) {
        int got = 0;
        for (Container c : stock) {
            for (int s = 0; s < c.getContainerSize() && got < n; s++) {
                ItemStack st = c.getItem(s);
                if (st.isEmpty() || !ItemStack.isSameItemSameComponents(st, proto)) continue;
                int k = Math.min(n - got, st.getCount());
                st.shrink(k);
                if (st.isEmpty()) c.setItem(s, ItemStack.EMPTY);
                got += k;
                c.setChanged();
            }
            if (got >= n) break;
        }
        return got;
    }

    /** The most valuable card, pack or box in the stockroom (never a counterfeit) that display slot accepts (empty = none). */
    private static ItemStack bestFor(List<Container> stock, ShopDisplayBlockEntity d, int slot) {
        ItemStack best = ItemStack.EMPTY;
        long bv = -1;
        for (Container c : stock)
            for (int s = 0; s < c.getContainerSize(); s++) {
                ItemStack st = c.getItem(s);
                if (st.isEmpty() || !d.canPlaceItem(slot, st) || Counterfeits.is(st) || dev.tcgshop.partners.PartnerSigned.isSigned(st)) continue; // 2.3.0: never stocks a partner-signed card
                if (!dev.masterball.api.card.CardInfo.isCard(st) && !ShopServer.needsCashier(st)) continue; // only cards, packs and boxes
                long v = ShopServer.priceOf(st.copyWithCount(1), 1.0);
                if (v > bv) { bv = v; best = st.copyWithCount(1); }
            }
        return best;
    }
}
