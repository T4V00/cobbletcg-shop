package dev.tcgshop.lategame.luxury;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.PeakBlocks;
import dev.tcgshop.lategame.peak.PeakState;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.TcgBlocks;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.3 (C4a item 16) Luxury themes and cosmetics (Empire system "luxury"):
 * <ul>
 *   <li>themes (Gold Rush, Royal Velvet, Neon Nights, Crystal Palace), bought per shop (PeakConfig.themePrice); the
 *       shop's active theme adds themePoints decoration points to its decoration score (ShopLife via
 *       ShopPeak.themePoints). A theme already bought for that shop can be switched on again for free;</li>
 *   <li>cosmetic bundles into the inventory (luxItemPrice / luxItemCount): gold and marble floors, velvet carpet, an
 *       animated neon sign, velvet ropes, a VIP entrance and the gold plating kit. Each placed piece has its own
 *       decoration points (luxPoints, DecorScore); a gold-plated register counts luxPoints[6] ({@link #statePoints}).</li>
 * </ul>
 */
public final class LuxuryThemes implements EmpireSystem {
    public static final String ID = "luxury";
    public static final int THEMES = PeakState.THEMES, BUNDLES = 7;

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 56; }
    @Override public long defaultUnlockPrice() { return 750_000_000L; }
    @Override public String icon() { return "tcgshop:lux_neon_sign"; }
    @Override public boolean enabled() { return c().luxuryEnabled; }

    /** Decoration points of a gold-plated register (any shop, whatever the config switch: it is a placed piece). */
    public static int statePoints(BlockState s) {
        if (s.is(TcgBlocks.CASH_REGISTER) && s.hasProperty(DecorBlocks.RegisterBlock.GOLD) && s.getValue(DecorBlocks.RegisterBlock.GOLD))
            return c().luxPoints[6];
        return 0;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        PeakState st = PeakState.get(p.getServer());
        ShopPeak.writeShops(p, out, (z, t) -> {
            PeakState.ZonePeak zp = st.peek(z.id);
            t.putInt("owned", zp == null ? 0 : zp.themesOwned);
            t.putInt("theme", zp == null ? -1 : zp.theme);
            t.putInt("decor", Math.max(0, Math.min(100, z.factors.getOrDefault("m_decor_pct", 0))));
        });
        out.putLongArray("themePrice", c().themePrice.clone());
        out.putIntArray("themePoints", c().themePoints.clone());
        out.putLongArray("itemPrice", c().luxItemPrice.clone());
        out.putIntArray("itemCount", c().luxItemCount.clone());
        out.putIntArray("itemPoints", c().luxPoints.clone());
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.luxury.name";
        if (!c().luxuryEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        String op = a.getString("op");
        if (op.equals("buy")) {
            int i = a.getInt("item");
            if (i < 0 || i >= BUNDLES) return;
            long price = c().luxItemPrice[i];
            if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
            List<Item> items = PeakBlocks.luxItems();
            p.getInventory().placeItemBackInInventory(new ItemStack(items.get(i), c().luxItemCount[i]));
            PhoneApps.notice(p, "success", title, "tcgshop.lux.bought", c().luxItemCount[i], PhoneApps.KEY_ARG + items.get(i).getDescriptionId(),
                    PriceService.format(price));
            p.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1.0f);
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        PeakState st = PeakState.get(p.getServer());
        PeakState.ZonePeak zp = st.zone(z.id);
        if (op.equals("off")) {
            zp.theme = -1;
            st.setDirty();
            Empire.send(p);
            return;
        }
        if (!op.equals("theme")) return;
        int t = a.getInt("theme");
        if (t < 0 || t >= THEMES) return;
        if ((zp.themesOwned & (1 << t)) == 0) {
            long price = c().themePrice[t];
            if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
            zp.themesOwned |= 1 << t;
            PhoneApps.notice(p, "success", title, "tcgshop.lux.theme_bought", PhoneApps.KEY_ARG + "tcgshop.lux.theme." + t, PriceService.format(price));
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.3f);
            TcgShop.LOGGER.info("[luxury] {} bought theme {} for shop {} ({})", p.getGameProfile().getName(), t, z.id, price);
        }
        zp.theme = t;
        st.setDirty();
        Empire.send(p);
    }
}
