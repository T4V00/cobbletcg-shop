package dev.tcgshop.lategame.vip;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.PeakBlocks;
import dev.tcgshop.lategame.peak.PeakState;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C4a item 17) VIP lounge (Empire system "viplounge"), per shop. Building it costs PeakConfig.vipBuildPrice
 * (includes the first vipBlockDays days of upkeep and one VIP sofa); later the upkeep (vipUpkeep a day) is paid in
 * advance vipBlockDays days at a time, at most vipMaxDays ahead, and more sofas cost vipSofaPrice. The lounge works
 * while it is built, its upkeep is paid and at least one VIP sofa stands inside the shop (counted by ShopLife into
 * the hidden factor "m_vip"): whale arrivals x vipWhaleArrivals, each whale looks at vipWhaleBrowses more items, buys
 * up to vipWhaleCeiling x higher over market, and tips more often (+vipWhaleTip) and more (+vipWhaleTipPct of the
 * price). Effects: ShopPeak.vip* (ShopLife.rollType, CustomerEntity).
 */
public final class VipLounge implements EmpireSystem {
    public static final String ID = "viplounge";

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 58; }
    @Override public long defaultUnlockPrice() { return 3_000_000_000L; }
    @Override public String icon() { return "tcgshop:vip_sofa"; }
    @Override public boolean enabled() { return c().vipEnabled; }

    static long block() {
        return EmpireKit.mul(c().vipUpkeep, c().vipBlockDays);
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        PeakState st = PeakState.get(p.getServer());
        ShopPeak.writeShops(p, out, (z, t) -> {
            PeakState.ZonePeak zp = st.peek(z.id);
            t.putBoolean("built", zp != null && zp.vipBuilt);
            t.putLong("until", zp == null ? 0 : zp.vipUntil);
            t.putInt("sofas", z.factors.getOrDefault("m_vip", 0));
            t.putBoolean("works", ShopPeak.vip(p.getServer(), z));
        });
        out.putLong("build", c().vipBuildPrice);
        out.putLong("upkeep", block());
        out.putLong("daily", c().vipUpkeep);
        out.putInt("days", c().vipBlockDays);
        out.putInt("maxDays", c().vipMaxDays);
        out.putLong("sofa", c().vipSofaPrice);
        out.putInt("arr", (int) Math.round(c().vipWhaleArrivals * 100));
        out.putInt("browse", c().vipWhaleBrowses);
        out.putInt("ceil", (int) Math.round(c().vipWhaleCeiling * 100));
        out.putInt("tip", (int) Math.round(c().vipWhaleTip * 100));
        out.putInt("tipPct", (int) Math.round(c().vipWhaleTipPct * 100));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.viplounge.name";
        if (!c().vipEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        PeakState st = PeakState.get(p.getServer());
        PeakState.ZonePeak zp = st.zone(z.id);
        long now = ShopPeak.now(p.getServer());
        switch (a.getString("op")) {
            case "build" -> {
                if (zp.vipBuilt) { Empire.send(p); return; }
                long price = c().vipBuildPrice;
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                zp.vipBuilt = true;
                zp.vipUntil = now + (long) c().vipBlockDays * ShopPeak.DAY;
                p.getInventory().placeItemBackInInventory(new ItemStack(PeakBlocks.VIP_SOFA_ITEM));
                PhoneApps.notice(p, "success", title, "tcgshop.vip.built", PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.0f);
                TcgShop.LOGGER.info("[vip] {} built a VIP lounge at {} for {}", p.getGameProfile().getName(), z.id, price);
            }
            case "upkeep" -> {
                if (!zp.vipBuilt) { Empire.send(p); return; }
                long until = ShopPeak.extend(now, zp.vipUntil, c().vipBlockDays, c().vipMaxDays);
                if (until < 0) {
                    PhoneApps.notice(p, "error", title, "tcgshop.peak.err.max_days", c().vipMaxDays);
                    return;
                }
                long price = block();
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                zp.vipUntil = until;
                PhoneApps.notice(p, "success", title, "tcgshop.vip.paid", ShopPeak.daysLeft(now, until), PriceService.format(price));
            }
            case "sofa" -> {
                if (!zp.vipBuilt) { Empire.send(p); return; }
                long price = c().vipSofaPrice;
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                p.getInventory().placeItemBackInInventory(new ItemStack(PeakBlocks.VIP_SOFA_ITEM));
                PhoneApps.notice(p, "success", title, "tcgshop.vip.sofa_bought", PriceService.format(price));
            }
            default -> { return; }
        }
        st.setDirty();
        Empire.send(p);
    }
}
