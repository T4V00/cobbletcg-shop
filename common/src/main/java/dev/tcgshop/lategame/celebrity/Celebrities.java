package dev.tcgshop.lategame.celebrity;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.compete.CompeteState;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C5 item 60) Celebrity visits (Empire system "celebrities"): invite one of six original NPC celebrities to one of
 * your shops for celebHours in-game hours. Price = CompeteConfig.celebPrice x (1 + celebTierScale x tier rank). The
 * celebrity walks in (an event visitor with their name above the head who looks at many items and buys up to four,
 * paying well above market), and celebCrowd fans (titled "Fan of ...") keep coming over the visit (CompeteHub waves, while
 * the shop is open, has room and is run). Meanwhile customer arrivals are x celebArrivals, whales x celebWhales and the
 * shop has celebRep reputation (factor "celebrity"). One visit per shop at a time. Save: CompeteState (per shop).
 */
public final class Celebrities implements EmpireSystem {
    public static final String ID = "celebrities";
    public static final int COUNT = 6;

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 75; }
    @Override public long defaultUnlockPrice() { return 750_000_000L; }
    @Override public String icon() { return "minecraft:amethyst_shard"; }
    @Override public boolean enabled() { return c().celebEnabled; }

    static long price(ShopZones.Zone z, int who) {
        return EmpireKit.mul(c().celebPrice[who], 1 + c().celebTierScale * Math.max(0, z.tier));
    }

    static boolean visiting(CompeteState.ZoneCompete zc, long now) {
        return zc.celeb >= 0 && zc.celebUntil > now;
    }

    // A visit already paid for keeps all its effects until it ends, also after celebEnabled is turned off (only new
    // bookings stop), the same way its fans keep coming (CompeteHub waves).
    public static double arrivalMult(MinecraftServer s, CompeteState.ZoneCompete zc) {
        return visiting(zc, CompeteHub.now(s)) ? c().celebArrivals[zc.celeb] : 1;
    }

    public static double whaleMult(MinecraftServer s, CompeteState.ZoneCompete zc) {
        return visiting(zc, CompeteHub.now(s)) ? c().celebWhales[zc.celeb] : 1;
    }

    public static int repBonus(MinecraftServer s, CompeteState.ZoneCompete zc) {
        return visiting(zc, CompeteHub.now(s)) ? c().celebRep[zc.celeb] : 0;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompeteState st = CompeteState.get(s);
        long now = CompeteHub.now(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            CompeteState.ZoneCompete zc = st.peek(z.id);
            boolean v = zc != null && visiting(zc, now);
            t.putInt("ce", v ? zc.celeb : -1);
            if (v) {
                t.putLong("cu", zc.celebUntil);
                t.putInt("came", zc.celebCame);
                t.putInt("left", zc.celebLeft);
                t.putBoolean("in", zc.celebIn);
            }
            t.putBoolean("closed", z.closed);
            long[] pr = new long[COUNT];
            for (int i = 0; i < COUNT; i++) pr[i] = price(z, i);
            t.putLongArray("prices", pr);
        });
        out.putInt("hours", c().celebHours);
        out.putIntArray("crowd", c().celebCrowd.clone());
        out.putIntArray("rep", c().celebRep.clone());
        long[] arr = new long[COUNT], wh = new long[COUNT];
        for (int i = 0; i < COUNT; i++) {
            arr[i] = Math.round(c().celebArrivals[i] * 100);
            wh[i] = Math.round(c().celebWhales[i] * 100);
        }
        out.putLongArray("arrivals", arr);
        out.putLongArray("whales", wh);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"invite".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.celebrities.name";
        if (!c().celebEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        int who = a.getInt("who");
        if (z == null || who < 0 || who >= COUNT) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        CompeteState st = CompeteState.get(s);
        long now = CompeteHub.now(s);
        CompeteState.ZoneCompete old = st.peek(z.id);
        if (old != null && visiting(old, now)) {
            PhoneApps.notice(p, "error", title, "tcgshop.celeb.err.visiting");
            return;
        }
        if (z.closed) {
            PhoneApps.notice(p, "error", title, "tcgshop.conv.err.closed");
            return;
        }
        long price = price(z, who);
        if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
        CompeteState.ZoneCompete zc = st.zone(z.id);
        zc.celeb = who;
        zc.celebStart = now;
        zc.celebUntil = now + c().celebHours * ShopPeak.HOUR;
        zc.celebLeft = c().celebCrowd[who];
        zc.celebCame = 0;
        zc.celebIn = false;
        st.setDirty();
        String name = PhoneApps.KEY_ARG + "tcgshop.celeb.name." + who;
        PhoneApps.notice(p, "success", title, "tcgshop.celeb.invited", name, PriceService.format(price), c().celebHours);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 1f, 1.2f);
        if (who >= c().celebAnnounceFrom)
            EmpireKit.broadcast(s, Component.translatable("tcgshop.celeb.announce", Component.translatable("tcgshop.celeb.name." + who), p.getDisplayName(),
                    Component.translatable("tcgshop.shop.tier." + z.tierInfo().key)).withStyle(ChatFormatting.LIGHT_PURPLE));
        TcgShop.LOGGER.info("[celebrities] {} invited celebrity {} to {} for {}", p.getGameProfile().getName(), who, z.id, price);
        Empire.send(p);
    }

    /** One wave step (CompeteHub, every 3 s while the shop is open and run): true = something changed. */
    public static boolean wave(ServerLevel w, ShopZones.Zone z, CompeteState.ZoneCompete zc, long now) {
        int who = zc.celeb;
        if (!zc.celebIn) { // the celebrity first
            if (ShopLife.forceSpawnVisitor(w, z, CompeteHub.visitor(CustomerEntity.Type.WHALE, "tcgshop.celeb.title." + who, "celeb" + who, 4, 8, 4, 2.0, 1.8, 3.0)) == null)
                return false;
            zc.celebIn = true;
            for (ServerPlayer m : ShopZones.onlineManagers(w.getServer(), z))
                m.displayClientMessage(Component.translatable("tcgshop.celeb.arrived", Component.translatable("tcgshop.celeb.name." + who)).withStyle(ChatFormatting.LIGHT_PURPLE), false);
            return true;
        }
        int total = zc.celebCame + zc.celebLeft;
        double frac = (now - zc.celebStart) / (double) Math.max(1, zc.celebUntil - zc.celebStart);
        int due = (int) Math.ceil(total * Math.min(1, frac * 1.25));
        if (zc.celebCame >= due) return false;
        CustomerEntity.Type type = w.random.nextDouble() < 0.1 + 0.03 * who ? CustomerEntity.Type.WHALE : CustomerEntity.Type.REGULAR;
        if (ShopLife.forceSpawnVisitor(w, z, CompeteHub.visitor(type, "tcgshop.celeb.fan." + who, "fan", 6, 3, 2, 1.3, 1.35, 1.5)) == null) return false;
        zc.celebCame++;
        zc.celebLeft--;
        return true;
    }

    /** Ends the visits whose time is up (CompeteHub, every 10 s). */
    public static void process(MinecraftServer s) {
        CompeteState st = CompeteState.get(s);
        long now = CompeteHub.now(s);
        for (Map.Entry<UUID, CompeteState.ZoneCompete> e : st.zones().entrySet()) {
            CompeteState.ZoneCompete zc = e.getValue();
            if (zc.celeb < 0 || zc.celebUntil > now) continue;
            ShopZones.Zone z = ShopPeak.find(s, e.getKey());
            if (z != null)
                CompeteHub.tell(s, z.owner, "info", "tcgshop.empire.sys.celebrities.name", "tcgshop.celeb.left", PhoneApps.KEY_ARG + "tcgshop.celeb.name." + zc.celeb,
                        zc.celebCame);
            zc.celeb = -1;
            zc.celebLeft = 0;
            st.setDirty();
        }
    }
}
