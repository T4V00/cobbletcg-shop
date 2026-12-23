package dev.tcgshop.lategame.convention;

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
import dev.tcgshop.shop.Cleanliness;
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
 * 1.3 (C5 item 19) TCG conventions (Empire system "conventions"): host a Local expo, a Regional convention or a World
 * TCG Expo in one of your shops. Price = CompeteConfig.convPrice x the tier factor (1 + convTierScale x tier rank).
 * While it runs (convHours): customer arrivals x convArrivals, and convVisitors convention visitors (event visitors
 * titled as such, who browse more and buy up to two things) walk in over the first half (CompeteHub waves, while the
 * shop is open, has room and is run). The convention tournament (3 rounds: normal, hard, champion AI) is played from the
 * panel: each round won adds convHypePerWin hype, a lost round ends the run, winning the final pays
 * convTournamentPrize x the tier factor. When it ends: quality = min(1, 0.25 + 0.55 x reputation / 100 + 0.20 x
 * cleanliness / 100); revenue = (visitors who came x ticket x quality + round(stands x quality) x stand rent) x (1 + hype),
 * paid to the owner who hosted it. Then the shop waits convCooldownDays days. Save: CompeteState (per shop).
 */
public final class Conventions implements EmpireSystem {
    public static final String ID = "conventions";
    public static final int SIZES = 3, ROUNDS = 3;
    static final int[] ROUND_LEVEL = {1, 2, 3};
    static final String[] RIVALS = {"Kiko Paperfold", "Rhea Holloway", "Grand Duelist Ostrava"};

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 70; }
    @Override public long defaultUnlockPrice() { return 2_000_000_000L; }
    @Override public String icon() { return "minecraft:white_banner"; }
    @Override public boolean enabled() { return c().convEnabled; }

    static double tierFactor(ShopZones.Zone z) {
        return 1 + c().convTierScale * Math.max(0, z.tier);
    }

    static long price(ShopZones.Zone z, int size) {
        return EmpireKit.mul(c().convPrice[size], tierFactor(z));
    }

    /** Quality of the shop right now (0.25-1). */
    public static double quality(ShopZones.Zone z) {
        double q = 0.25 + 0.55 * Math.max(0, Math.min(100, z.reputation)) / 100.0 + 0.20 * Cleanliness.score(z) / 100.0;
        return Math.max(0.25, Math.min(1.0, q));
    }

    static boolean running(CompeteState.ZoneCompete zc, long now) {
        return zc.conv >= 0 && zc.convUntil > now;
    }

    /** Arrival multiplier while a convention runs there. */
    public static double arrivalMult(MinecraftServer s, CompeteState.ZoneCompete zc) {
        return running(zc, CompeteHub.now(s)) ? c().convArrivals[zc.conv] : 1;
    }

    // ---------------------------------------------------------------- panel

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompeteState st = CompeteState.get(s);
        long now = CompeteHub.now(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            CompeteState.ZoneCompete zc = st.peek(z.id);
            boolean run = zc != null && running(zc, now);
            t.putInt("cv", run ? zc.conv : -1);
            if (run) {
                t.putLong("cu", zc.convUntil);
                t.putInt("left", zc.convLeft);
                t.putInt("came", zc.convCame);
                t.putInt("hype", (int) Math.round(zc.hype * 100));
                t.putInt("tw", zc.tourWon);
                t.putBoolean("to", zc.tourOver);
                t.putString("rival", RIVALS[Math.min(ROUNDS - 1, zc.tourWon)]);
            }
            t.putLong("next", zc == null ? 0 : zc.convNext);
            t.putInt("q", (int) Math.round(quality(z) * 100));
            t.putBoolean("closed", z.closed);
            long[] pr = new long[SIZES];
            for (int i = 0; i < SIZES; i++) pr[i] = price(z, i);
            t.putLongArray("prices", pr);
            t.putInt("tf", (int) Math.round(tierFactor(z) * 100));
        });
        out.putIntArray("hours", c().convHours.clone());
        out.putIntArray("visitors", c().convVisitors.clone());
        out.putIntArray("stands", c().convStands.clone());
        out.putLongArray("rent", c().convStandRent.clone());
        out.putLongArray("ticket", c().convTicket.clone());
        out.putLongArray("prize", c().convTournamentPrize.clone());
        out.putInt("hypeWin", (int) Math.round(c().convHypePerWin * 100));
        long[] arr = new long[SIZES];
        for (int i = 0; i < SIZES; i++) arr[i] = Math.round(c().convArrivals[i] * 100);
        out.putLongArray("arrivals", arr);
        out.putBoolean("playing", CompeteHub.AiMatch.playing(p.getUUID()));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        switch (a.getString("op")) {
            case "host" -> host(p, a);
            case "play" -> play(p, a);
            default -> {}
        }
    }

    private static void host(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.conventions.name";
        if (!c().convEnabled) {
            PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        int size = a.getInt("size");
        if (z == null || size < 0 || size >= SIZES) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        CompeteState st = CompeteState.get(s);
        long now = CompeteHub.now(s);
        CompeteState.ZoneCompete old = st.peek(z.id);
        if (old != null && running(old, now)) {
            PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.conv.err.running");
            return;
        }
        if (old != null && old.convNext > now) {
            PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.conv.err.cooldown");
            return;
        }
        if (z.closed) {
            PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.conv.err.closed");
            return;
        }
        long price = price(z, size);
        if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
        CompeteState.ZoneCompete zc = st.zone(z.id);
        zc.conv = size;
        zc.convStart = now;
        zc.convUntil = now + c().convHours[size] * ShopPeak.HOUR;
        zc.convLeft = c().convVisitors[size];
        zc.convCame = 0;
        zc.hype = 0;
        zc.tourWon = 0;
        zc.tourOver = false;
        zc.convOwner = p.getUUID();
        zc.convPaid = price;
        st.setDirty();
        PhoneApps.noticeCat(p, "events", "success", title, "tcgshop.conv.started", PhoneApps.KEY_ARG + "tcgshop.conv.size." + size, PriceService.format(price), c().convHours[size]);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.0f);
        if (size >= c().convAnnounceFrom)
            EmpireKit.broadcast(s, Component.translatable("tcgshop.conv.announce", p.getDisplayName(), Component.translatable("tcgshop.conv.size." + size),
                    Component.translatable("tcgshop.shop.tier." + z.tierInfo().key)).withStyle(ChatFormatting.AQUA));
        TcgShop.LOGGER.info("[conventions] {} hosts convention {} at {} for {}", p.getGameProfile().getName(), size, z.id, price);
        Empire.send(p);
    }

    /** Plays the next round of the convention tournament. */
    private static void play(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.conventions.name";
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        CompeteState.ZoneCompete zc = CompeteState.get(s).peek(z.id);
        long now = CompeteHub.now(s);
        if (zc == null || !running(zc, now) || zc.tourOver || zc.tourWon >= ROUNDS) {
            PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.conv.err.no_tour");
            return;
        }
        int round = zc.tourWon;
        UUID zoneId = z.id;
        long started = zc.convStart;
        if (!CompeteHub.AiMatch.start(p, RIVALS[round], ROUND_LEVEL[round], (u, r) -> roundEnded(zoneId, started, round, u, r))) return;
        PhoneApps.noticeCat(p, "events", "info", title, "tcgshop.conv.round_start", round + 1, RIVALS[round]);
        Empire.send(p);
    }

    private static void roundEnded(UUID zoneId, long started, int round, UUID player, int result) {
        MinecraftServer s = CompeteHub.server();
        if (s == null) return;
        CompeteState st = CompeteState.get(s);
        CompeteState.ZoneCompete zc = st.peek(zoneId);
        String title = "tcgshop.empire.sys.conventions.name";
        // the same convention, still running, and that round still the next one
        if (zc == null || zc.convStart != started || !running(zc, CompeteHub.now(s)) || zc.tourOver || zc.tourWon != round) return;
        if (result < 0) {
            CompeteHub.tell(s, player, "info", title, "tcgshop.conv.round_void", round + 1);
        } else if (result == 0) {
            zc.tourOver = true;
            CompeteHub.tell(s, player, "error", title, "tcgshop.conv.round_lost", round + 1, Math.round(zc.hype * 100));
        } else {
            zc.tourWon++;
            zc.hype += c().convHypePerWin;
            if (zc.tourWon >= ROUNDS) {
                zc.tourOver = true;
                ShopZones.Zone z = ShopPeak.find(s, zoneId);
                long prize = z == null ? 0 : EmpireKit.mul(c().convTournamentPrize[zc.conv], tierFactor(z));
                CompeteHub.payout(s, player, prize, title, "tcgshop.conv.tour_won", PriceService.format(prize));
                ServerPlayer sp = s.getPlayerList().getPlayer(player);
                if (sp != null) sp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
            } else CompeteHub.tell(s, player, "success", title, "tcgshop.conv.round_won", round + 1, Math.round(zc.hype * 100));
        }
        st.setDirty();
        ServerPlayer sp = s.getPlayerList().getPlayer(player);
        if (sp != null) Empire.send(sp);
    }

    // ---------------------------------------------------------------- visitors and the end

    /** One wave step (CompeteHub, every 3 s while the shop is open and run): true = something changed. */
    public static boolean wave(ServerLevel w, ShopZones.Zone z, CompeteState.ZoneCompete zc, long now) {
        int total = zc.convCame + zc.convLeft;
        double frac = (now - zc.convStart) / (double) Math.max(1, zc.convUntil - zc.convStart);
        int due = (int) Math.ceil(total * Math.min(1, frac * 2)); // every visitor is due by the half of the convention
        if (zc.convCame >= due) return false;
        double r = w.random.nextDouble();
        CustomerEntity.Type type = r < 0.12 ? CustomerEntity.Type.WHALE : r < 0.25 ? CustomerEntity.Type.PICKY : CustomerEntity.Type.REGULAR;
        if (ShopLife.forceSpawnVisitor(w, z, CompeteHub.visitor(type, "tcgshop.conv.visitor", "conv", 6, 4, 2, 1.25, 1.3, 1.4)) == null) return false;
        zc.convCame++;
        zc.convLeft--;
        return true;
    }

    /** Ends the conventions whose time is up and pays them (CompeteHub, every 10 s). */
    public static void process(MinecraftServer s) {
        CompeteState st = CompeteState.get(s);
        long now = CompeteHub.now(s);
        for (Map.Entry<UUID, CompeteState.ZoneCompete> e : st.zones().entrySet()) {
            CompeteState.ZoneCompete zc = e.getValue();
            if (zc.conv < 0 || zc.convUntil > now) continue;
            settle(s, e.getKey(), zc, now);
            st.setDirty();
        }
    }

    private static void settle(MinecraftServer s, UUID zoneId, CompeteState.ZoneCompete zc, long now) {
        int size = zc.conv;
        ShopZones.Zone z = ShopPeak.find(s, zoneId);
        UUID owner = zc.convOwner != null ? zc.convOwner : z != null ? z.owner : null;
        zc.conv = -1;
        zc.convLeft = 0;
        zc.convNext = now + (long) c().convCooldownDays * ShopPeak.DAY;
        if (owner == null) return;
        String title = "tcgshop.empire.sys.conventions.name";
        if (z == null) { // the shop is gone: nothing to pay
            CompeteHub.tell(s, owner, "error", title, "tcgshop.conv.gone");
            return;
        }
        double tf = tierFactor(z), q = quality(z);
        int stands = (int) Math.round(c().convStands[size] * q);
        long tickets = EmpireKit.mul(EmpireKit.mul(c().convTicket[size], tf), zc.convCame * q);
        long rent = EmpireKit.mul(EmpireKit.mul(c().convStandRent[size], tf), stands);
        long total = EmpireKit.mul(EmpireKit.sat(tickets, rent), 1 + zc.hype);
        long profit = total - zc.convPaid;
        CompeteHub.payout(s, owner, total, title, profit >= 0 ? "tcgshop.conv.result_good" : "tcgshop.conv.result_bad",
                PhoneApps.KEY_ARG + "tcgshop.conv.size." + size, zc.convCame, PriceService.format(tickets), stands, PriceService.format(rent),
                Math.round(zc.hype * 100), Math.round(q * 100), PriceService.format(total), PriceService.format(Math.abs(profit)));
        TcgShop.LOGGER.info("[conventions] convention {} at {} ended: {} visitors, quality {}, paid {} (cost {})", size, zoneId, zc.convCame, q, total, zc.convPaid);
    }
}
