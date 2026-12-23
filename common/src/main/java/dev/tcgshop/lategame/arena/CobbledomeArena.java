package dev.tcgshop.lategame.arena;

import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.League;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.buyout.DonBuyout;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C5 item 22) The Cobbledome as an arena (Empire system "arena"; hosting needs the Cobbledome piece of the Don
 * Cobbledome buyout, DonBuyout.COBBLEDOME). Book one show at a time (CompeteConfig.arenaCost, then arenaCooldownHours
 * before the next): a Pro showdown (two NPC pros; pays after arenaShowHours), an Exhibition match (you play a hard AI
 * pro) or a Grand gala (you play the champion-level Dome champion). The audience is fixed when you book: arenaAudience
 * x hype (0.7 + 0.3 x (League rating - 1000) / 700, clamped 0-0.3, + arenaScreenHype with the giant screen) x the
 * chosen ticket's arenaTicketDraw, at most the seat capacity (arenaSeats by seat level). Revenue = spectators x (ticket
 * + arenaConcession) x (1 + arenaBoxesShare with VIP boxes), x arenaWinMult / arenaLoseMult by your match (draws and
 * aborted matches can be replayed) or x arenaNoShowMult if you do not play within arenaNoShowHours. After every show
 * your shops get arenaRep reputation for arenaRepDays days. Save: Empire.data(player, "arena").
 */
public final class CobbledomeArena implements EmpireSystem {
    public static final String ID = "arena";
    public static final int SHOWS = 3, TICKETS = 3, SEAT_LEVELS = 4;
    static final String[] OPPONENT = {"", "Pro Brennan Vale", "Dome Champion Aurora Kestrel"};
    static final int[] LEVEL = {0, 2, 3};

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 73; }
    @Override public long defaultUnlockPrice() { return 3_000_000_000L; }
    @Override public String icon() { return "minecraft:target"; }
    @Override public boolean enabled() { return c().arenaEnabled; }

    public static int repBonus(MinecraftServer s, UUID owner) {
        if (!c().arenaEnabled) return 0;
        CompoundTag d = Empire.peekData(s, owner, ID);
        return d != null && d.getLong("repUntil") > CompeteHub.now(s) ? c().arenaRep : 0;
    }

    static double hype(MinecraftServer s, UUID u, String name, CompoundTag d) {
        int rating = League.get(s).entry(u, name).rating;
        double h = 0.7 + Math.max(0, Math.min(0.3, 0.3 * (rating - 1000) / 700.0));
        if (d.getBoolean("screen")) h += c().arenaScreenHype;
        return h;
    }

    static int audience(MinecraftServer s, UUID u, String name, CompoundTag d, int show, int ticket) {
        int seats = c().arenaSeats[Math.max(0, Math.min(SEAT_LEVELS - 1, d.getInt("seats")))];
        double a = c().arenaAudience[show] * hype(s, u, name, d) * c().arenaTicketDraw[ticket];
        return (int) Math.min(seats, Math.round(a));
    }

    static long revenue(CompoundTag d, int audience, int ticket) {
        long per = EmpireKit.sat(c().arenaTicket[ticket], c().arenaConcession);
        long v = EmpireKit.mul(per, audience);
        return d.getBoolean("boxes") ? EmpireKit.mul(v, 1 + c().arenaBoxesShare) : v;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        String name = p.getGameProfile().getName();
        out.putBoolean("tDone", dev.tcgshop.story.StoryLogic.willPlay(dev.tcgshop.story.Story.chapterOf(p)));
        out.putBoolean("dome", DonBuyout.owns(s, p.getUUID(), DonBuyout.COBBLEDOME));
        out.putLong("now", CompeteHub.now(s));
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putInt("seats", d.getInt("seats"));
        out.putBoolean("screen", d.getBoolean("screen"));
        out.putBoolean("boxes", d.getBoolean("boxes"));
        out.putIntArray("seatCap", c().arenaSeats.clone());
        out.putLongArray("seatPrice", c().arenaSeatPrice.clone());
        out.putLong("screenPrice", c().arenaScreenPrice);
        out.putLong("boxesPrice", c().arenaBoxesPrice);
        out.putInt("screenHype", (int) Math.round(c().arenaScreenHype * 100));
        out.putInt("boxesShare", (int) Math.round(c().arenaBoxesShare * 100));
        out.putLongArray("cost", c().arenaCost.clone());
        out.putLongArray("ticket", c().arenaTicket.clone());
        out.putInt("hype", (int) Math.round(hype(s, p.getUUID(), name, d) * 100));
        // estimated audience and revenue of every show at every ticket price, as it would be booked now
        int[] aud = new int[SHOWS * TICKETS];
        long[] rev = new long[SHOWS * TICKETS];
        for (int sh = 0; sh < SHOWS; sh++)
            for (int t = 0; t < TICKETS; t++) {
                aud[sh * TICKETS + t] = audience(s, p.getUUID(), name, d, sh, t);
                rev[sh * TICKETS + t] = revenue(d, aud[sh * TICKETS + t], t);
            }
        out.putIntArray("aud", aud);
        out.putLongArray("rev", rev);
        long[] wm = new long[SHOWS], lm = new long[SHOWS];
        for (int i = 0; i < SHOWS; i++) {
            wm[i] = Math.round(c().arenaWinMult[i] * 100);
            lm[i] = Math.round(c().arenaLoseMult[i] * 100);
        }
        out.putLongArray("winMult", wm);
        out.putLongArray("loseMult", lm);
        out.putInt("noShow", (int) Math.round(c().arenaNoShowMult * 100));
        out.putInt("show", d.contains("show") ? d.getInt("show") : -1);
        out.putLong("due", d.getLong("due"));
        out.putInt("showAud", d.getInt("aud"));
        out.putLong("base", d.getLong("base"));
        out.putLong("next", d.getLong("next"));
        out.putInt("shows", d.getInt("shows"));
        out.putLong("earned", d.getLong("earned"));
        out.putBoolean("playing", CompeteHub.AiMatch.playing(p.getUUID()));
        // 2.3.0 (story): the Title Match against Don Cobbledome (why it is locked, "" = open; badges for the checklist)
        out.putString("tWhy", dev.tcgshop.story.TitleMatch.why(p));
        out.putInt("tBadges", dev.tcgshop.story.Story.tcgBadgesOf(p));
        out.putBoolean("tPlaying", dev.tcgshop.story.TitleMatch.playing(p.getUUID()));
    }

    static boolean pending(CompoundTag d) {
        return d.contains("show") && d.getInt("show") >= 0;
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.arena.name";
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long now = CompeteHub.now(s);
        String op = a.getString("op");
        if (op.equals("title")) { // 2.3.0 (story): the finale is played from here (or /tcgshop story titlematch)
            dev.tcgshop.story.TitleMatch.start(p);
            Empire.send(p);
            return;
        }
        if (op.equals("seat") || op.equals("screen") || op.equals("boxes") || op.equals("book")) { // building and booking need a working Cobbledome
            if (!c().arenaEnabled) { PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled"); return; }
            if (!DonBuyout.owns(s, p.getUUID(), DonBuyout.COBBLEDOME)) { PhoneApps.notice(p, "error", title, "tcgshop.arena.err.dome"); return; }
        }
        switch (op) {
            case "seat" -> {
                int lv = d.getInt("seats");
                if (lv >= SEAT_LEVELS - 1 || a.getInt("lv") != lv + 1) { Empire.send(p); return; }
                long price = c().arenaSeatPrice[lv];
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
                d.putInt("seats", lv + 1);
                d.putLong("invested", EmpireKit.sat(d.getLong("invested"), price));
                PhoneApps.notice(p, "success", title, "tcgshop.arena.seats_bought", c().arenaSeats[lv + 1]);
            }
            case "screen", "boxes" -> {
                String k = a.getString("op");
                if (d.getBoolean(k)) return;
                long price = k.equals("screen") ? c().arenaScreenPrice : c().arenaBoxesPrice;
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
                d.putBoolean(k, true);
                d.putLong("invested", EmpireKit.sat(d.getLong("invested"), price));
                PhoneApps.notice(p, "success", title, "tcgshop.arena." + k + "_bought");
            }
            case "book" -> {
                if (pending(d)) { PhoneApps.notice(p, "error", title, "tcgshop.arena.err.pending"); return; }
                if (d.getLong("next") > now) { PhoneApps.notice(p, "error", title, "tcgshop.arena.err.cooldown"); return; }
                int show = a.getInt("show"), ticket = a.getInt("ticket");
                if (show < 0 || show >= SHOWS || ticket < 0 || ticket >= TICKETS) return;
                long cost = c().arenaCost[show];
                if (!ShopPeak.seen(p, a, cost) || !EmpireKit.charge(p, cost, title)) return;
                int aud = audience(s, p.getUUID(), p.getGameProfile().getName(), d, show, ticket);
                d.putInt("show", show);
                d.putInt("ticket", ticket);
                d.putInt("aud", aud);
                d.putLong("base", revenue(d, aud, ticket));
                d.putLong("cost", cost);
                d.putLong("due", now + (show == 0 ? c().arenaShowHours : c().arenaNoShowHours) * ShopPeak.HOUR);
                d.putLong("next", now + c().arenaCooldownHours * ShopPeak.HOUR);
                PhoneApps.notice(p, "success", title, show == 0 ? "tcgshop.arena.booked_showdown" : "tcgshop.arena.booked_match",
                        PhoneApps.KEY_ARG + "tcgshop.arena.show." + show, aud, PriceService.format(cost), show == 0 ? c().arenaShowHours : c().arenaNoShowHours);
                p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 0.8f);
                if (show == 2)
                    EmpireKit.broadcast(s, Component.translatable("tcgshop.arena.announce_gala", p.getDisplayName(), aud).withStyle(ChatFormatting.GOLD));
                TcgShop.LOGGER.info("[arena] {} booked show {} (ticket {}) for {}: audience {}", p.getGameProfile().getName(), show, ticket, cost, aud);
            }
            case "play" -> {
                if (!pending(d) || d.getInt("show") == 0 || d.getLong("due") <= now) return;
                int show = d.getInt("show");
                long booked = d.getLong("due");
                if (!CompeteHub.AiMatch.start(p, OPPONENT[show], LEVEL[show], (u, r) -> matchEnded(u, booked, r))) return;
                PhoneApps.notice(p, "info", title, "tcgshop.arena.match_start", OPPONENT[show]);
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }

    private static void matchEnded(UUID player, long booked, int result) {
        MinecraftServer s = CompeteHub.server();
        if (s == null) return;
        CompoundTag d = Empire.data(s, player, ID);
        if (!pending(d) || d.getLong("due") != booked) return; // another show by now
        if (result < 0) {
            CompeteHub.tell(s, player, "info", "tcgshop.empire.sys.arena.name", "tcgshop.arena.match_void");
            return;
        }
        int show = d.getInt("show");
        settle(s, player, d, result == 1 ? c().arenaWinMult[show] : c().arenaLoseMult[show], result == 1 ? "won" : "lost");
        ServerPlayer sp = s.getPlayerList().getPlayer(player);
        if (sp != null) Empire.send(sp);
    }

    private static void settle(MinecraftServer s, UUID player, CompoundTag d, double mult, String how) {
        int show = d.getInt("show");
        long pay = EmpireKit.mul(d.getLong("base"), mult);
        d.putInt("show", -1);
        d.putInt("shows", d.getInt("shows") + 1);
        d.putLong("earned", EmpireKit.sat(d.getLong("earned"), pay));
        d.putLong("repUntil", CompeteHub.now(s) + (long) c().arenaRepDays * ShopPeak.DAY);
        Empire.dirty(s);
        CompeteHub.payout(s, player, pay, "tcgshop.empire.sys.arena.name", "tcgshop.arena.result." + how, PhoneApps.KEY_ARG + "tcgshop.arena.show." + show,
                d.getInt("aud"), PriceService.format(pay), PriceService.format(d.getLong("cost")));
        TcgShop.LOGGER.info("[arena] show {} of {} ended ({}): paid {}", show, player, how, pay);
    }

    /** Pays the showdowns that are over and the matches nobody played in time (CompeteHub, every 10 s). */
    public static void process(MinecraftServer s) {
        long now = CompeteHub.now(s);
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            if (!pending(d) || d.getLong("due") > now) return;
            if (CompeteHub.AiMatch.playing(u)) return; // the match is being played: its result settles it
            int show = d.getInt("show");
            settle(s, u, d, show == 0 ? 1.0 : c().arenaNoShowMult, show == 0 ? "showdown" : "noshow");
        });
    }

    /** The seats, screen and boxes bought count in the Ranking capital at half their price. */
    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : d.getLong("invested") / 2;
    }
}
