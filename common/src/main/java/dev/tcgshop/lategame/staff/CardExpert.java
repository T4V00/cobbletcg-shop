package dev.tcgshop.lategame.staff;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.StaffRaises;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C4b item 54) Card expert (Empire system "cardexpert"): a new employee hired per shop (expertHire, which includes
 * the first expertBlockDays days of wages, then expertWage a day paid in advance). While paid it patrols the shop like a
 * guard (LateStaffEntity) and checks every counterfeit seller that comes within its sight range (expertSight +
 * expertSightPerLevel x academy level, with a clear line of sight) once: with chance {@link #detectChance} it walks up to
 * them and throws them out ({@link #expose}): the deal is closed, the seller leaves without a review, and the owner is told
 * how much the fake would have cost.
 * <p>
 * Counterfeit sellers (StaffHub.onCustomerSpawn): in shops of owners who own a Netherite shop (2.2.0: counterfeitNetheriteOnly; before: late game, counterfeitLateGameOnly),
 * counterfeitChance of the customers selling one ungraded card worth at least counterfeitMinValue bring a fake, at
 * prices x counterfeitPriceMult (never under the sell floor). Nothing in the deal shows it. Bought, the card is marked
 * counterfeit (Counterfeits): worth 1 CobbleDollar and refused for grading.
 */
public final class CardExpert implements EmpireSystem {
    public static final String ID = "cardexpert";

    private static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 61; }
    @Override public long defaultUnlockPrice() { return 1_200_000_000L; }
    @Override public String icon() { return "minecraft:spyglass"; }
    @Override public boolean enabled() { return c().expertEnabled; }

    static long block() {
        return EmpireKit.mul(c().expertWage, c().expertBlockDays);
    }

    static boolean active(MinecraftServer s, StaffState.ZoneStaff zs) {
        return c().expertEnabled && zs.expert && zs.expertUntil > StaffHub.now(s);
    }

    static int level(StaffState.ZoneStaff zs) {
        return c().academyEnabled ? StaffHub.level(zs, StaffRaises.key(StaffHub.ROLE_EXPERT, zs.expertName)) : 0;
    }

    static double detectChance(StaffState.ZoneStaff zs) {
        return Math.min(0.98, c().expertDetect + level(zs) * c().expertDetectPerLevel);
    }

    static int sight(StaffState.ZoneStaff zs) {
        return c().expertSight + level(zs) * c().expertSightPerLevel;
    }

    /** The expert NPC saw a seller it has not checked yet: checks it once. True = caught (the NPC walks up to it). */
    static boolean check(ServerLevel w, ShopZones.Zone z, CustomerEntity seller) {
        seller.markFakeChecked();
        StaffState.ZoneStaff zs = StaffState.get(w.getServer()).peek(z.id);
        if (zs == null || !active(w.getServer(), zs)) return false;
        return w.random.nextDouble() < detectChance(zs);
    }

    /** The expert reached the caught seller: out it goes. */
    static void expose(ServerLevel w, ShopZones.Zone z, LateStaffEntity expert, CustomerEntity seller) {
        if (!seller.isAlive() || !seller.isCounterfeitSeller()) return;
        long value = Math.max(0, seller.askingPrice());
        Component line = Component.translatable("tcgshop.expert.caught_line", seller.getName());
        seller.exposeCounterfeit(w, z, line);
        expert.announce(Component.translatable("tcgshop.lstaff.say.caught." + w.random.nextInt(6), seller.getName()));
        w.playSound(null, seller.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8f, 0.8f);
        MinecraftServer s = w.getServer();
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.zone(z.id);
        zs.caught++;
        zs.savedValue = EmpireKit.sat(zs.savedValue, value);
        st.setDirty();
        for (ServerPlayer m : ShopZones.onlineManagers(s, z))
            m.displayClientMessage(Component.translatable("tcgshop.expert.caught", expert.getName(), seller.getName(), PriceService.format(value))
                    .withStyle(ChatFormatting.GOLD), false);
        if (s.getPlayerList().getPlayer(z.owner) == null)
            EmpireKit.message(s, z.owner, Component.translatable("tcgshop.expert.caught", expert.getName(), seller.getName(), PriceService.format(value)));
        TcgShop.LOGGER.info("[cardexpert] {} caught a counterfeit seller at {} ({})", expert.getName().getString(), z.id, value);
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            StaffState.ZoneStaff zs = st.peek(z.id);
            boolean hired = zs != null && zs.expert;
            t.putBoolean("hired", hired);
            t.putInt("fakes", zs == null ? 0 : zs.fakesBought);
            t.putLong("loss", zs == null ? 0 : zs.fakeLoss);
            if (!hired) return;
            t.putLong("until", zs.expertUntil);
            t.putString("name", zs.expertName);
            t.putInt("lv", level(zs));
            t.putInt("det", (int) Math.round(detectChance(zs) * 100));
            t.putInt("sight", sight(zs));
            t.putInt("caught", zs.caught);
            t.putLong("saved", zs.savedValue);
        });
        out.putLong("hire", c().expertHire);
        out.putLong("ext", block());
        out.putLong("wage", c().expertWage);
        out.putInt("days", c().expertBlockDays);
        out.putInt("maxDays", c().expertMaxDays);
        out.putInt("det0", (int) Math.round(Math.min(0.98, c().expertDetect) * 100));
        out.putInt("sight0", c().expertSight);
        out.putBoolean("fakesOn", c().counterfeitsEnabled);
        out.putInt("fakeChance", (int) Math.round(c().counterfeitChance * 100));
        out.putLong("fakeMin", c().counterfeitMinValue);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.cardexpert.name";
        if (!c().expertEnabled) {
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
                if (zs.expert) break;
                long price = c().expertHire;
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.expert = true;
                zs.expertUntil = now + (long) c().expertBlockDays * StaffHub.DAY;
                if (zs.expertName.isEmpty()) zs.expertName = NpcIdentity.randomName(p.getRandom());
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.expert.hired", zs.expertName, PriceService.format(price), c().expertBlockDays);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.1f);
                TcgShop.LOGGER.info("[cardexpert] {} hired a card expert at {} for {}", p.getGameProfile().getName(), z.id, price);
            }
            case "extend" -> {
                if (!zs.expert) break;
                long until = ShopPeak.extend(now, zs.expertUntil, c().expertBlockDays, c().expertMaxDays);
                if (until < 0) {
                    PhoneApps.notice(p, "error", title, "tcgshop.peak.err.max_days", c().expertMaxDays);
                    return;
                }
                long price = block();
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.expertUntil = until;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.expert.extended", ShopPeak.daysLeft(now, until), PriceService.format(price));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            default -> {}
        }
        Empire.send(p);
    }
}
