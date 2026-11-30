package dev.tcgshop.lategame.halloffame;

import dev.tcgshop.TcgShop;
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
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a item 18) Hall of Fame (Empire system "halloffame"): a statue of yourself bought here
 * (PeakConfig.hofStatuePrice; a replacement costs hofReplacePrice and can only be bought while none stands and none is
 * in your inventory). One per player: it can only be placed outside every shop zone ("in town") and only while you
 * have no other statue standing. While it stands outside every shop, every shop you own gets hofRep reputation points
 * (ShopLife factor "halloffame", via ShopPeak.repFactors) as long as the system stays unlocked for you. The statue item
 * is bound to its buyer (custom data BOUND, kept when the statue is broken): nobody else can place it, and an unbound
 * statue (bought before the binding existed) only by a player who unlocked the system. Placed statues live in
 * PeakState.hof.
 */
public final class HallOfFame implements EmpireSystem {
    public static final String ID = "halloffame";

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 60; }
    @Override public long defaultUnlockPrice() { return 10_000_000_000L; }
    @Override public String icon() { return "tcgshop:hall_of_fame_statue"; }
    @Override public boolean enabled() { return c().hofEnabled; }

    static String dim(ServerLevel w) {
        return w.dimension().location().toString();
    }

    static String key(ServerLevel w, BlockPos pos) {
        return dim(w) + "|" + pos.asLong();
    }

    /** The key of the player's standing statue, or null. */
    @Nullable
    static String standing(MinecraftServer server, UUID player) {
        for (Map.Entry<String, PeakState.Statue> e : PeakState.get(server).hof().entrySet())
            if (player.equals(e.getValue().owner)) return e.getKey();
        return null;
    }

    static void placed(ServerLevel w, BlockPos pos, UUID owner, String name) {
        PeakState st = PeakState.get(w.getServer());
        PeakState.Statue s = new PeakState.Statue();
        s.owner = owner;
        s.ownerName = name;
        st.hof().put(key(w, pos), s);
        st.setDirty();
    }

    static void removed(ServerLevel w, BlockPos pos) {
        PeakState st = PeakState.get(w.getServer());
        if (st.hof().remove(key(w, pos)) != null) st.setDirty();
    }

    /** Is the statue with that registry key outside every shop zone of its dimension? */
    static boolean inTown(MinecraftServer server, String key) {
        String[] k = key.split("\\|");
        if (k.length < 2) return false;
        for (ServerLevel w : server.getAllLevels()) {
            if (!dim(w).equals(k[0])) continue;
            try {
                return ShopZones.get(w).at(BlockPos.of(Long.parseLong(k[1]))) == null;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    /** Reputation the owner's statue adds to each of their shops (0 without a standing statue in town). */
    public static int repBonus(@Nullable MinecraftServer server, UUID owner) {
        if (server == null || !c().hofEnabled || c().hofRep <= 0 || !Empire.unlocked(server, owner, ID)) return 0;
        String k = standing(server, owner);
        return k != null && inTown(server, k) ? c().hofRep : 0;
    }

    /** Custom-data key of the statue item's bound owner (UUID) and the owner's name. */
    static final String BOUND = "tcgshop_hof_owner", BOUND_NAME = "tcgshop_hof_name";

    /** A statue item bound to that player. */
    static ItemStack statueFor(UUID owner, String name) {
        ItemStack st = new ItemStack(PeakBlocks.HOF_STATUE_ITEM);
        CompoundTag t = new CompoundTag();
        t.putUUID(BOUND, owner);
        t.putString(BOUND_NAME, name);
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return st;
    }

    /** The player a statue item is bound to (null = unbound). */
    @Nullable
    static UUID boundTo(ItemStack st) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return null;
        CompoundTag t = cd.copyTag();
        return t.hasUUID(BOUND) ? t.getUUID(BOUND) : null;
    }

    /** May that player put up this statue item? Its bound owner only; an unbound one needs the system unlocked. */
    static boolean mayPlace(MinecraftServer server, UUID player, ItemStack st) {
        UUID b = boundTo(st);
        return b != null ? b.equals(player) : Empire.unlocked(server, player, ID);
    }

    static boolean carries(ServerPlayer p) {
        return p.getInventory().contains(st -> st.is(PeakBlocks.HOF_STATUE_ITEM));
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        int bought = d.getInt("bought");
        out.putInt("bought", bought);
        out.putLong("price", bought == 0 ? c().hofStatuePrice : c().hofReplacePrice);
        out.putInt("rep", c().hofRep);
        out.putBoolean("carry", carries(p));
        String k = standing(p.getServer(), p.getUUID());
        if (k != null) {
            String[] parts = k.split("\\|");
            try {
                BlockPos bp = BlockPos.of(Long.parseLong(parts[1]));
                CompoundTag t = new CompoundTag();
                t.putString("dim", parts[0]);
                t.putInt("x", bp.getX());
                t.putInt("y", bp.getY());
                t.putInt("z", bp.getZ());
                t.putBoolean("town", inTown(p.getServer(), k));
                out.put("statue", t);
            } catch (RuntimeException ignored) {
            }
        }
        int shops = 0;
        for (ServerLevel w : p.getServer().getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).all()) if (z.owner.equals(p.getUUID())) shops++;
        out.putInt("shops", shops);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"buy".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.halloffame.name";
        if (!c().hofEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        int bought = d.getInt("bought");
        if (bought > 0 && (standing(server, p.getUUID()) != null || carries(p))) {
            PhoneApps.notice(p, "error", title, "tcgshop.hof.err.have");
            Empire.send(p);
            return;
        }
        long price = bought == 0 ? c().hofStatuePrice : c().hofReplacePrice;
        if (a.getLong("seen") != price) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, price, title)) return;
        d.putInt("bought", bought + 1);
        Empire.dirty(server);
        p.getInventory().placeItemBackInInventory(statueFor(p.getUUID(), p.getGameProfile().getName()));
        PhoneApps.notice(p, "success", title, "tcgshop.hof.bought", PriceService.format(price));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.1f);
        if (bought == 0)
            EmpireKit.broadcast(server, Component.translatable("tcgshop.hof.announce", p.getDisplayName()).withStyle(ChatFormatting.GOLD));
        TcgShop.LOGGER.info("[halloffame] {} bought a statue for {}", p.getGameProfile().getName(), price);
        Empire.send(p);
    }
}
