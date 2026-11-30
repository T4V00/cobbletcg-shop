package dev.tcgshop.lategame.marketing;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.PeakState;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C4a item 14) Marketing campaigns (Empire system "marketing"): per shop, billboards, a radio spot or a TV ad.
 * Price = PeakConfig.campaignPrice x (1 + campaignTierScale x the shop's tier rank). While it runs (campaignHours
 * in-game hours) customer arrivals are x campaignArrivals and whales x campaignWhales (ShopPeak.arrivalMult /
 * whaleMult); right away a wave of campaignWave extra customers walks in one by one, whenever the shop is open, has room
 * and you or a partner are near (ShopPeak waves, every 3 s). One campaign per shop: a new one replaces the running one
 * (and its wave). A TV ad is announced to the whole server.
 */
public final class Marketing implements EmpireSystem {
    public static final String ID = "marketing";
    public static final int TYPES = PeakState.CAMPAIGNS;

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 52; }
    @Override public long defaultUnlockPrice() { return 500_000_000L; }
    @Override public String icon() { return "minecraft:bell"; }
    @Override public boolean enabled() { return c().marketingEnabled; }

    static long price(ShopZones.Zone z, int type) {
        return EmpireKit.mul(c().campaignPrice[type], 1 + c().campaignTierScale * Math.max(0, z.tier));
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        PeakState st = PeakState.get(p.getServer());
        ShopPeak.writeShops(p, out, (z, t) -> {
            PeakState.ZonePeak zp = st.peek(z.id);
            t.putInt("cp", zp == null ? -1 : zp.campaign);
            t.putLong("cu", zp == null ? 0 : zp.campaignUntil);
            t.putInt("wave", zp == null ? 0 : zp.waveLeft);
            t.putBoolean("closed", z.closed);
            long[] pr = new long[TYPES];
            for (int i = 0; i < TYPES; i++) pr[i] = price(z, i);
            t.putLongArray("prices", pr);
        });
        out.putIntArray("hours", c().campaignHours.clone());
        out.putIntArray("waves", c().campaignWave.clone());
        long[] arr = new long[TYPES], wh = new long[TYPES];
        for (int i = 0; i < TYPES; i++) {
            arr[i] = Math.round(c().campaignArrivals[i] * 100);
            wh[i] = Math.round(c().campaignWhales[i] * 100);
        }
        out.putLongArray("arrivals", arr);
        out.putLongArray("whales", wh);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.marketing.name";
        if (!"launch".equals(a.getString("op"))) return;
        if (!c().marketingEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        int type = a.getInt("type");
        if (z == null || type < 0 || type >= TYPES) { Empire.send(p); return; }
        long price = price(z, type);
        if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
        PeakState st = PeakState.get(p.getServer());
        PeakState.ZonePeak zp = st.zone(z.id);
        zp.campaign = type;
        zp.campaignUntil = ShopPeak.now(p.getServer()) + c().campaignHours[type] * ShopPeak.HOUR;
        zp.waveLeft = c().campaignWave[type];
        st.setDirty();
        PhoneApps.notice(p, "success", title, "tcgshop.marketing.launched", PhoneApps.KEY_ARG + "tcgshop.marketing.type." + type, PriceService.format(price),
                c().campaignHours[type]);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.2f);
        if (type == TYPES - 1)
            EmpireKit.broadcast(p.getServer(), Component.translatable("tcgshop.marketing.tv_announce", p.getDisplayName(),
                    Component.translatable("tcgshop.shop.tier." + z.tierInfo().key)).withStyle(ChatFormatting.AQUA));
        TcgShop.LOGGER.info("[marketing] {} launched campaign {} at {} for {}", p.getGameProfile().getName(), type, z.id, price);
        Empire.send(p);
    }
}
