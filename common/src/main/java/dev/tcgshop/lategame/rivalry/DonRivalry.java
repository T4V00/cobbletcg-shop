package dev.tcgshop.lategame.rivalry;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.buyout.DonBuyout;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.compete.CompeteState;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.StaffRaises;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 1.3 (C5 item 61) The rivalry with Don Cobbledome (Empire system "rivalry" = the war room). From the late game on
 * (CompeteConfig.rivalryAutoStart; otherwise only once unlocked) Don Cobbledome's heat (0-100) grows every phone day
 * by rivalryHeatDaily + rivalryHeatPerPiece per piece of him you bought; each day a sabotage happens with chance heat /
 * 100 x rivalrySabotageMax (none while he is exposed). Sabotages, each blocked by a defence:
 * <ul>
 *   <li>price war (legal team): arrivals of one of your shops x (1 - priceWarCut) for priceWarHours;</li>
 *   <li>buying your stock (security contract): his buyers take up to stockRaidItems of the priciest display items of a
 *       loaded shop of yours and pay stockRaidPay of their market value into its register (an unloaded shop gets a
 *       price war instead);</li>
 *   <li>poaching (loyalty contracts): an employee leaves after poachHours unless you pay the retention bonus (only
 *       once the war room is unlocked; before that he starts a price war instead);</li>
 *   <li>smear campaign (legal team): - smearRep reputation in all your shops for smearDays.</li>
 * </ul>
 * Defences are bought rivalryDefenseDays at a time, counterattacks (ad blitz, steal his customers, expose him) once
 * each; both cost max(base, Ranking capital x rate), counterattacks remove heat. Buying his title (the last buyout
 * piece) ends the rivalry for good. Save: Empire.data(player, "rivalry"); the price war and the stolen customers of a
 * shop are in CompeteState.
 */
public final class DonRivalry implements EmpireSystem {
    public static final String ID = "rivalry";
    public static final int DEFENSES = 3, ATTACKS = 3, KINDS = 4;
    public static final int PRICE_WAR = 0, STOCK_RAID = 1, POACH = 2, SMEAR = 3;
    /** Defence that blocks each kind of sabotage. */
    static final int[] BLOCKED_BY = {0, 1, 2, 0};

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 76; }
    @Override public long defaultUnlockPrice() { return 250_000_000L; }
    @Override public String icon() { return "minecraft:crossbow"; }
    @Override public boolean enabled() { return c().rivalryEnabled; }

    static boolean over(MinecraftServer s, UUID u) {
        return DonBuyout.crowned(s, u) || dev.tcgshop.story.Story.champion(s, u); // 2.3.0 (story): the Title Match ends it too
    }

    static long defensePrice(MinecraftServer s, UUID u, int i) {
        return CompeteHub.scaled(s, u, c().rivalryDefenseBase[i], c().rivalryDefenseRate[i]);
    }

    static long attackPrice(MinecraftServer s, UUID u, int i) {
        return CompeteHub.scaled(s, u, c().rivalryAttackBase[i], c().rivalryAttackRate[i]);
    }

    // ---------------------------------------------------------------- hooks

    /** Arrival multiplier of a shop: a price war there and its owner's ad blitz. */
    public static double arrivalMult(MinecraftServer s, ShopZones.Zone z) {
        if (!c().rivalryEnabled) return 1;
        long now = CompeteHub.now(s);
        double m = 1;
        CompeteState.ZoneCompete zc = CompeteState.get(s).peek(z.id);
        if (zc != null && zc.priceWarUntil > now) m *= 1 - c().priceWarCut;
        CompoundTag d = Empire.peekData(s, z.owner, ID);
        if (d != null && d.getLong("blitzUntil") > now) m *= 1 + c().rivalryBlitzBonus;
        return m;
    }

    /** Reputation of the player's shops: - a smear campaign, + exposing him. */
    public static int repBonus(MinecraftServer s, UUID owner) {
        if (!c().rivalryEnabled) return 0;
        CompoundTag d = Empire.peekData(s, owner, ID);
        if (d == null) return 0;
        long now = CompeteHub.now(s);
        int r = 0;
        if (d.getLong("smearUntil") > now) r -= c().smearRep;
        if (d.getLong("exposeUntil") > now) r += c().rivalryExposeRep;
        return r;
    }

    // ---------------------------------------------------------------- panel

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        UUID u = p.getUUID();
        CompoundTag d = Empire.data(s, u, ID);
        long now = CompeteHub.now(s);
        out.putBoolean("over", over(s, u));
        out.putInt("heat", d.getInt("heat"));
        out.putInt("chance", (int) Math.round(d.getInt("heat") * c().rivalrySabotageMax));
        out.putInt("pieces", DonBuyout.pieces(s, u));
        out.putLong("now", now);
        out.putLong("wallet", EmpireKit.wallet(p));
        long[] dp = new long[DEFENSES], ap = new long[ATTACKS];
        for (int i = 0; i < DEFENSES; i++) dp[i] = defensePrice(s, u, i);
        for (int i = 0; i < ATTACKS; i++) ap[i] = attackPrice(s, u, i);
        out.putLongArray("defPrice", dp);
        out.putLongArray("atkPrice", ap);
        out.putLongArray("defUntil", defUntil(d));
        out.putInt("defDays", c().rivalryDefenseDays);
        out.putIntArray("atkHeat", c().rivalryAttackHeat.clone());
        out.putLong("blitzUntil", d.getLong("blitzUntil"));
        out.putLong("exposeUntil", d.getLong("exposeUntil"));
        out.putLong("smearUntil", d.getLong("smearUntil"));
        out.putInt("blitz", (int) Math.round(c().rivalryBlitzBonus * 100));
        out.putInt("blitzHours", c().rivalryBlitzHours);
        out.putInt("steal", c().rivalryStealWave);
        out.putInt("exposeDays", c().rivalryExposeDays);
        out.putInt("exposeRep", c().rivalryExposeRep);
        if (d.contains("poach", Tag.TAG_COMPOUND)) out.put("poach", d.getCompound("poach").copy());
        out.put("log", d.getList("log", Tag.TAG_COMPOUND).copy());
        out.putInt("sabotages", d.getInt("sabotages"));
        out.putInt("blocked", d.getInt("blocked"));
        CompeteState st = CompeteState.get(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            CompeteState.ZoneCompete zc = st.peek(z.id);
            t.putLong("war", zc == null ? 0 : zc.priceWarUntil);
            t.putInt("stealLeft", zc == null ? 0 : zc.stealLeft);
        });
    }

    static long[] defUntil(CompoundTag d) {
        long[] v = d.getLongArray("def");
        return v.length == DEFENSES ? v : java.util.Arrays.copyOf(v, DEFENSES);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.rivalry.name";
        MinecraftServer s = p.getServer();
        UUID u = p.getUUID();
        CompoundTag d = Empire.data(s, u, ID);
        long now = CompeteHub.now(s);
        switch (a.getString("op")) {
            case "defend" -> {
                int i = a.getInt("i");
                if (i < 0 || i >= DEFENSES || over(s, u)) return;
                long[] du = defUntil(d);
                long end = ShopPeak.extend(now, du[i], c().rivalryDefenseDays, c().rivalryDefenseMaxDays);
                if (end < 0) { PhoneApps.notice(p, "error", title, "tcgshop.rivalry.err.max", c().rivalryDefenseMaxDays); return; }
                long price = defensePrice(s, u, i);
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
                du[i] = end;
                d.putLongArray("def", du);
                PhoneApps.notice(p, "success", title, "tcgshop.rivalry.defended", PhoneApps.KEY_ARG + "tcgshop.rivalry.def." + i, c().rivalryDefenseDays);
            }
            case "attack" -> {
                int i = a.getInt("i");
                if (i < 0 || i >= ATTACKS || over(s, u)) return;
                ShopZones.Zone z = null;
                if (i == 1) {
                    z = ShopPeak.ownShop(p, a);
                    if (z == null) { Empire.send(p); return; }
                }
                long price = attackPrice(s, u, i);
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
                switch (i) {
                    case 0 -> d.putLong("blitzUntil", Math.max(now, d.getLong("blitzUntil")) + c().rivalryBlitzHours * ShopPeak.HOUR);
                    case 1 -> {
                        CompeteState st = CompeteState.get(s);
                        st.zone(z.id).stealLeft += c().rivalryStealWave;
                        st.setDirty();
                    }
                    default -> d.putLong("exposeUntil", Math.max(now, d.getLong("exposeUntil")) + (long) c().rivalryExposeDays * ShopPeak.DAY);
                }
                d.putInt("heat", Math.max(0, d.getInt("heat") - c().rivalryAttackHeat[i]));
                d.putInt("attacks", d.getInt("attacks") + 1);
                log(s, d, "atk" + i, false);
                PhoneApps.notice(p, "success", title, "tcgshop.rivalry.attacked." + i, d.getInt("heat"));
                if (d.getInt("heat") == 0) PhoneApps.notice(p, "success", title, "tcgshop.rivalry.cooled");
            }
            case "retain" -> {
                if (!d.contains("poach", Tag.TAG_COMPOUND)) return;
                CompoundTag po = d.getCompound("poach");
                long price = po.getLong("price");
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
                d.remove("poach");
                PhoneApps.notice(p, "success", title, "tcgshop.rivalry.retained", po.getString("name"), PriceService.format(price));
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }

    // ---------------------------------------------------------------- daily processing

    public static void process(MinecraftServer s) {
        if (!c().rivalryEnabled) return;
        long today = EmpireKit.today(s), now = CompeteHub.now(s);
        Empire.forEachReached(s, ID, (u, unlocked) -> {
            if (!unlocked && !c().rivalryAutoStart) return;
            if (over(s, u)) return;
            CompoundTag d = Empire.data(s, u, ID);
            poachDeadline(s, u, d, now);
            boolean first = !d.contains("day");
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) {
                if (first) Empire.dirty(s); // the first call only stores today
                return;
            }
            Random r = new Random(s.overworld().getSeed() ^ today * 0x9E3779B97F4A7C15L ^ u.getMostSignificantBits() * 31 + u.getLeastSignificantBits());
            for (int k = 0; k < days; k++) {
                int heat = Math.min(100, d.getInt("heat") + c().rivalryHeatDaily + c().rivalryHeatPerPiece * DonBuyout.pieces(s, u));
                d.putInt("heat", heat);
                if (d.getLong("exposeUntil") > now) continue;
                if (r.nextDouble() < heat / 100.0 * c().rivalrySabotageMax) sabotage(s, u, unlocked, d, r.nextInt(KINDS), r, now);
            }
            Empire.dirty(s);
        });
    }

    private static List<ShopZones.Zone> shops(MinecraftServer s, UUID u) {
        List<ShopZones.Zone> l = new ArrayList<>();
        for (ServerLevel w : s.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).all()) if (z.owner.equals(u) && !z.dormant) l.add(z);
        return l;
    }

    private static void sabotage(MinecraftServer s, UUID u, boolean unlocked, CompoundTag d, int kind, Random r, long now) {
        List<ShopZones.Zone> shops = shops(s, u);
        if (shops.isEmpty()) return;
        String title = "tcgshop.empire.sys.rivalry.name";
        d.putInt("sabotages", d.getInt("sabotages") + 1);
        if (defUntil(d)[BLOCKED_BY[kind]] > now) {
            d.putInt("blocked", d.getInt("blocked") + 1);
            log(s, d, "blk" + kind, true);
            CompeteHub.tell(s, u, "success", title, "tcgshop.rivalry.blocked." + kind, PhoneApps.KEY_ARG + "tcgshop.rivalry.def." + BLOCKED_BY[kind]);
            return;
        }
        ShopZones.Zone z = shops.get(r.nextInt(shops.size()));
        // poaching can only be answered from the war room: without it unlocked Don Cobbledome starts a price war instead
        if (kind == POACH && (!unlocked || d.contains("poach", Tag.TAG_COMPOUND) || !poach(s, u, d, shops, r, now))) kind = PRICE_WAR;
        if (kind == STOCK_RAID && !stockRaid(s, u, d, z)) kind = PRICE_WAR;
        if (kind == PRICE_WAR) {
            CompeteState st = CompeteState.get(s);
            CompeteState.ZoneCompete zc = st.zone(z.id);
            zc.priceWarUntil = Math.max(now, zc.priceWarUntil) + c().priceWarHours * ShopPeak.HOUR;
            st.setDirty();
            log(s, d, "sab0", false);
            CompeteHub.tell(s, u, "error", title, "tcgshop.rivalry.sab.0", PhoneApps.KEY_ARG + "tcgshop.shop.tier." + z.tierInfo().key, z.core.getX(), z.core.getZ(),
                    Math.round(c().priceWarCut * 100), c().priceWarHours);
        } else if (kind == SMEAR) {
            d.putLong("smearUntil", Math.max(now, d.getLong("smearUntil")) + (long) c().smearDays * ShopPeak.DAY);
            log(s, d, "sab3", false);
            CompeteHub.tell(s, u, "error", title, "tcgshop.rivalry.sab.3", c().smearRep, c().smearDays);
        }
        if (!unlocked && !d.getBoolean("warned")) {
            d.putBoolean("warned", true);
            CompeteHub.tell(s, u, "info", title, "tcgshop.rivalry.hint");
        }
        TcgShop.LOGGER.info("[rivalry] Don Cobbledome sabotaged {} (kind {})", u, kind);
        try {
            dev.tcgshop.partners.PartnerReactions.onRivalry(s, u, "tcgshop.rivalry.what." + kind); // 2.3.0 (story phase 3)
        } catch (Throwable ignored) {
            // partners unavailable
        }
    }

    /** His buyers take the priciest display items of a loaded shop and pay a lowball price into the register. */
    private static boolean stockRaid(MinecraftServer s, UUID u, CompoundTag d, ShopZones.Zone z) {
        ServerLevel w = ShopPeak.levelOf(s, z);
        if (w == null || !ShopLife.zoneLoaded(w, z) || c().stockRaidItems <= 0) return false;
        record Cand(ShopDisplayBlockEntity d, int slot, long price) {}
        List<Cand> cands = new ArrayList<>();
        int half = z.size() / 2;
        int cx0 = (z.core.getX() - half) >> 4, cx1 = (z.core.getX() + half) >> 4, cz0 = (z.core.getZ() - half) >> 4, cz1 = (z.core.getZ() + half) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk ch = w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (!(be instanceof ShopDisplayBlockEntity sd) || sd.isHome() || !z.contains(be.getBlockPos())) continue;
                    for (int i = 0; i < sd.getContainerSize(); i++) {
                        ItemStack st = sd.getItem(i);
                        if (!st.isEmpty()) cands.add(new Cand(sd, i, ShopServer.priceOf(st, 1.0)));
                    }
                }
            }
        if (cands.isEmpty()) return false;
        cands.sort((a, b) -> Long.compare(b.price(), a.price()));
        int took = 0;
        long value = 0;
        for (Cand cd : cands) {
            if (took >= c().stockRaidItems) break;
            ItemStack got = cd.d().removeItem(cd.slot(), 1);
            if (got.isEmpty()) continue;
            took++;
            value = EmpireKit.sat(value, cd.price());
        }
        if (took == 0) return false;
        long pay = EmpireKit.mul(value, c().stockRaidPay);
        z.balance = EmpireKit.sat(z.balance, pay);
        ShopZones.markDirty(s, z);
        ShopServer.syncZones(s);
        log(s, d, "sab1", false);
        CompeteHub.tell(s, u, "error", "tcgshop.empire.sys.rivalry.name", "tcgshop.rivalry.sab.1", took, PriceService.format(value), PriceService.format(pay));
        return true;
    }

    /** He makes one of your employees an offer (a retention bonus keeps them). */
    private static boolean poach(MinecraftServer s, UUID u, CompoundTag d, List<ShopZones.Zone> shops, Random r, long now) {
        List<Object[]> staff = new ArrayList<>();
        for (ShopZones.Zone z : shops) for (StaffRaises.Staff st : StaffRaises.staff(z)) staff.add(new Object[]{z, st});
        if (staff.isEmpty()) return false;
        Object[] pick = staff.get(r.nextInt(staff.size()));
        ShopZones.Zone z = (ShopZones.Zone) pick[0];
        StaffRaises.Staff st = (StaffRaises.Staff) pick[1];
        long wage = StaffRaises.wageOf(StaffRaises.baseWage(st.role()), StaffRaises.bonus(z, st.role(), st.name()));
        long price = Math.max(EmpireKit.mul(wage, c().poachRetentionDays), CompeteHub.scaled(s, u, 0, c().poachRetentionRate));
        CompoundTag po = new CompoundTag();
        po.putUUID("zone", z.id);
        po.putString("role", st.role());
        po.putString("name", st.name());
        po.putLong("until", now + c().poachHours * ShopPeak.HOUR);
        po.putLong("price", price);
        d.put("poach", po);
        log(s, d, "sab2", false);
        CompeteHub.tell(s, u, "error", "tcgshop.empire.sys.rivalry.name", "tcgshop.rivalry.sab.2", st.name(), PhoneApps.KEY_ARG + "tcgshop.rivalry.role." + st.role(),
                PriceService.format(price), c().poachHours);
        return true;
    }

    private static void poachDeadline(MinecraftServer s, UUID u, CompoundTag d, long now) {
        if (!d.contains("poach", Tag.TAG_COMPOUND)) return;
        CompoundTag po = d.getCompound("poach");
        if (po.getLong("until") > now) return;
        d.remove("poach");
        Empire.dirty(s);
        ShopZones.Zone z = po.hasUUID("zone") ? ShopPeak.find(s, po.getUUID("zone")) : null;
        if (z == null || !z.owner.equals(u)) return;
        if (StaffRaises.leave(s, z, po.getString("role"), po.getString("name")))
            CompeteHub.tell(s, u, "error", "tcgshop.empire.sys.rivalry.name", "tcgshop.rivalry.poached", po.getString("name"));
    }

    /** Keeps the last 8 events (newest first) for the war room. */
    private static void log(MinecraftServer s, CompoundTag d, String key, boolean good) {
        ListTag l = d.getList("log", Tag.TAG_COMPOUND);
        CompoundTag e = new CompoundTag();
        e.putString("k", key);
        e.putLong("day", EmpireKit.today(s));
        e.putBoolean("g", good);
        l.add(0, e);
        while (l.size() > 8) l.remove(l.size() - 1);
        d.put("log", l);
    }
}
