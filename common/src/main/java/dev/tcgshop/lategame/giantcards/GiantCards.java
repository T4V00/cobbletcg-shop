package dev.tcgshop.lategame.giantcards;

import dev.tcgshop.TcgShop;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.PeakBlocks;
import dev.tcgshop.lategame.peak.PeakState;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a item 40) Giant card statues (Empire system "giantcards"): pedestals bought here (PeakConfig.giantPrice
 * each, into the inventory) that show a graded slab several blocks tall above them (GiantStatueRenderer). Each
 * mounted slab standing in one of its owner's shops adds reputation by grade (giantRep: below 9 / 9.x / 10, at most
 * giantRepMax per shop; ShopLife factor "giantcards"); pedestals count giantPoints decoration points. The mounted
 * slabs' current market value (re-priced from a stored copy of each slab) counts in the owner's Ranking capital.
 * Registry: PeakState.giants.
 */
public final class GiantCards implements EmpireSystem {
    public static final String ID = "giantcards";

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 62; }
    @Override public long defaultUnlockPrice() { return 5_000_000_000L; }
    @Override public String icon() { return "tcgshop:giant_card_statue"; }
    @Override public boolean enabled() { return c().giantEnabled; }

    static String dim(ServerLevel w) {
        return w.dimension().location().toString();
    }

    static String key(ServerLevel w, BlockPos pos) {
        return dim(w) + "|" + pos.asLong();
    }

    /** A pedestal was placed or its slab changed. */
    static void update(ServerLevel w, BlockPos pos, GiantStatueBlockEntity be) {
        if (be.owner == null) return;
        PeakState st = PeakState.get(w.getServer());
        PeakState.Statue s = st.giants().computeIfAbsent(key(w, pos), k -> new PeakState.Statue());
        s.owner = be.owner;
        s.ownerName = be.ownerName;
        ItemStack slab = be.slab;
        s.grade = slab.isEmpty() ? 0 : Math.max(0, Grading.grade(slab));
        s.value = slab.isEmpty() ? 0 : Math.max(0, PriceService.priceCd(slab));
        s.slab = slab.isEmpty() ? ItemStack.EMPTY : slab.copyWithCount(1);
        st.setDirty();
    }

    /** The mounted slab's market value now (statues saved before the slab copy existed keep their mount-time value). */
    static long valueOf(PeakState.Statue s) {
        if (s.slab.isEmpty()) return s.grade <= 0 ? 0 : s.value;
        return Math.max(0, PriceService.priceCd(s.slab));
    }

    static void remove(ServerLevel w, BlockPos pos) {
        PeakState st = PeakState.get(w.getServer());
        if (st.giants().remove(key(w, pos)) != null) st.setDirty();
    }

    /** Reputation of one mounted slab of that grade (x10 scale, 0 = none). */
    static int repOf(int grade) {
        if (grade <= 0) return 0;
        return grade >= 100 ? c().giantRep[2] : grade >= 90 ? c().giantRep[1] : c().giantRep[0];
    }

    /** Reputation the owner's giant statues standing in this shop add (0 with giantEnabled off). */
    public static int repBonus(@Nullable ServerLevel w, @Nullable ShopZones.Zone z) {
        if (w == null || z == null || !c().giantEnabled) return 0;
        Map<String, PeakState.Statue> g = PeakState.get(w.getServer()).giants();
        if (g.isEmpty()) return 0;
        String prefix = dim(w) + "|";
        int rep = 0;
        for (Map.Entry<String, PeakState.Statue> e : g.entrySet()) {
            PeakState.Statue s = e.getValue();
            if (s.grade <= 0 || !z.owner.equals(s.owner) || !e.getKey().startsWith(prefix)) continue;
            try {
                if (z.contains(BlockPos.of(Long.parseLong(e.getKey().substring(prefix.length()))))) rep += repOf(s.grade);
            } catch (NumberFormatException ignored) {
            }
        }
        return Math.min(c().giantRepMax, rep);
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        long v = 0;
        for (PeakState.Statue s : PeakState.get(server).giants().values()) if (player.equals(s.owner)) v = EmpireKit.sat(v, valueOf(s));
        return v;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putLong("price", c().giantPrice);
        out.putInt("bought", d.getInt("bought"));
        out.putIntArray("rep", c().giantRep.clone());
        out.putInt("max", c().giantRepMax);
        out.putInt("points", c().giantPoints);
        out.putLong("wallet", EmpireKit.wallet(p));
        ListTag l = new ListTag();
        long value = 0;
        for (Map.Entry<String, PeakState.Statue> e : PeakState.get(p.getServer()).giants().entrySet()) {
            PeakState.Statue s = e.getValue();
            if (!p.getUUID().equals(s.owner)) continue;
            String[] k = e.getKey().split("\\|");
            if (k.length < 2) continue;
            CompoundTag t = new CompoundTag();
            try {
                BlockPos bp = BlockPos.of(Long.parseLong(k[1]));
                t.putString("dim", k[0]);
                t.putInt("x", bp.getX());
                t.putInt("y", bp.getY());
                t.putInt("z", bp.getZ());
                ServerLevel w = null;
                for (ServerLevel sl : p.getServer().getAllLevels()) if (dim(sl).equals(k[0])) w = sl;
                ShopZones.Zone z = w == null ? null : ShopZones.get(w).at(bp);
                t.putBoolean("inShop", z != null && z.owner.equals(p.getUUID()));
            } catch (NumberFormatException ex) {
                continue;
            }
            t.putInt("grade", s.grade);
            long sv = valueOf(s);
            t.putLong("value", sv);
            t.putInt("rep", repOf(s.grade));
            value = EmpireKit.sat(value, sv);
            l.add(t);
        }
        out.put("list", l);
        out.putLong("value", value);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"buy".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.giantcards.name";
        if (!c().giantEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        long price = c().giantPrice;
        if (a.getLong("seen") != price) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, price, title)) return;
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putInt("bought", d.getInt("bought") + 1);
        Empire.dirty(p.getServer());
        p.getInventory().placeItemBackInInventory(new ItemStack(PeakBlocks.GIANT_STATUE_ITEM));
        PhoneApps.notice(p, "success", title, "tcgshop.giant.bought", PriceService.format(price));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.2f);
        TcgShop.LOGGER.info("[giantcards] {} bought a pedestal for {}", p.getGameProfile().getName(), price);
        Empire.send(p);
    }
}
