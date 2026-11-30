package dev.tcgshop.lategame.walloffame;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardItems;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3b item 44) Wall of Fame (Empire system "walloffame"). Once unlocked, frames are bought in the Empire app for
 * wallFramePrice each (into the inventory). A frame shows three slabs and only accepts Grade 10 slabs. Every Grade 10
 * slab on a frame that hangs inside a shop and belongs to that shop's owner adds wallRepPerSlab reputation points to
 * the shop (at most wallRepMax; ShopLife factor "walloffame"), while wallEnabled is on.
 * <p>
 * The server keeps a registry of every frame (Overworld data/tcgshop_walloffame.dat, versioned "v"): dimension, position,
 * owner, slab count and the slabs' market value when last changed (the value counts in the owner's Ranking capital, as the
 * slabs left the inventory). Frames update it whenever their contents change, and remove themselves when broken.
 */
public final class WallOfFame implements EmpireSystem {
    public static final String ID = "walloffame";

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 38; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "tcgshop:wall_of_fame"; }
    @Override public boolean enabled() { return c().wallEnabled; }

    // ---------------------------------------------------------------- registry

    static final class Frame {
        UUID owner;
        int slabs;
        long value;
    }

    static final class Registry extends SavedData {
        static final int VERSION = 1;
        private static final Factory<Registry> TYPE = new Factory<>(Registry::new, Registry::load, null);
        /** "dim|pos.asLong()" -> frame. */
        final Map<String, Frame> frames = new HashMap<>();

        static Registry get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_walloffame");
        }

        private static Registry load(CompoundTag nbt, HolderLookup.Provider lookup) {
            Registry r = new Registry();
            CompoundTag f = nbt.getCompound("frames");
            for (String k : f.getAllKeys()) {
                CompoundTag t = f.getCompound(k);
                if (!t.hasUUID("owner")) continue;
                Frame fr = new Frame();
                fr.owner = t.getUUID("owner");
                fr.slabs = t.getInt("n");
                fr.value = t.getLong("value");
                r.frames.put(k, fr);
            }
            return r;
        }

        @Override
        public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
            nbt.putInt("v", VERSION);
            CompoundTag f = new CompoundTag();
            frames.forEach((k, fr) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("owner", fr.owner);
                t.putInt("n", fr.slabs);
                t.putLong("value", fr.value);
                f.put(k, t);
            });
            nbt.put("frames", f);
            return nbt;
        }
    }

    static String dim(ServerLevel w) {
        return w.dimension().location().toString();
    }

    static String key(ServerLevel w, BlockPos pos) {
        return dim(w) + "|" + pos.asLong();
    }

    /** A frame changed (WallOfFameBlockEntity.changed). */
    static void update(ServerLevel w, BlockPos pos, WallOfFameBlockEntity be) {
        if (be.owner == null) return;
        Registry r = Registry.get(w.getServer());
        Frame f = r.frames.computeIfAbsent(key(w, pos), k -> new Frame());
        f.owner = be.owner;
        f.slabs = be.count();
        long v = 0;
        for (int i = 0; i < WallOfFameBlockEntity.SLOTS; i++) if (!be.slab(i).isEmpty()) v = EmpireKit.sat(v, PriceService.priceCd(be.slab(i)));
        f.value = v;
        r.setDirty();
    }

    static void remove(ServerLevel w, BlockPos pos) {
        Registry r = Registry.get(w.getServer());
        if (r.frames.remove(key(w, pos)) != null) r.setDirty();
    }

    /** Reputation the owner's Walls of Fame add to that shop (0 with wallEnabled off). */
    public static int repBonus(@Nullable ServerLevel w, ShopZones.Zone z) {
        if (w == null || z == null || !c().wallEnabled || c().wallRepPerSlab <= 0) return 0;
        Registry r = Registry.get(w.getServer());
        if (r.frames.isEmpty()) return 0;
        String prefix = dim(w) + "|";
        int n = 0;
        for (Map.Entry<String, Frame> e : r.frames.entrySet()) {
            Frame f = e.getValue();
            if (f.slabs <= 0 || !z.owner.equals(f.owner) || !e.getKey().startsWith(prefix)) continue;
            try {
                if (z.contains(BlockPos.of(Long.parseLong(e.getKey().substring(prefix.length()))))) n += f.slabs;
            } catch (NumberFormatException ignored) {
            }
        }
        return Math.min(c().wallRepMax, n * c().wallRepPerSlab);
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        long v = 0;
        for (Frame f : Registry.get(server).frames.values()) if (player.equals(f.owner)) v = EmpireKit.sat(v, f.value);
        return v;
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putLong("price", c().wallFramePrice);
        out.putInt("bought", d.getInt("bought"));
        out.putInt("per", c().wallRepPerSlab);
        out.putInt("max", c().wallRepMax);
        out.putLong("wallet", EmpireKit.wallet(p));
        ListTag l = new ListTag();
        int slabs = 0;
        long value = 0;
        for (Map.Entry<String, Frame> e : Registry.get(p.getServer()).frames.entrySet()) {
            Frame f = e.getValue();
            if (!p.getUUID().equals(f.owner)) continue;
            String[] k = e.getKey().split("\\|");
            if (k.length < 2) continue;
            CompoundTag t = new CompoundTag();
            t.putString("dim", k[0]);
            try {
                BlockPos bp = BlockPos.of(Long.parseLong(k[1]));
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
            t.putInt("n", f.slabs);
            t.putLong("value", f.value);
            slabs += f.slabs;
            value = EmpireKit.sat(value, f.value);
            l.add(t);
        }
        out.put("list", l);
        out.putInt("slabs", slabs);
        out.putLong("value", value);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"buy".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.walloffame.name";
        if (!c().wallEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        long price = c().wallFramePrice;
        if (a.getLong("seen") != price) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, price, title)) return;
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putInt("bought", d.getInt("bought") + 1);
        Empire.dirty(p.getServer());
        p.getInventory().placeItemBackInInventory(new ItemStack(CardItems.WALL_OF_FAME_ITEM));
        PhoneApps.notice(p, "success", title, "tcgshop.wall.bought", PriceService.format(price));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
        TcgShop.LOGGER.info("[walloffame] {} bought a frame for {}", p.getGameProfile().getName(), price);
        Empire.send(p);
    }
}
