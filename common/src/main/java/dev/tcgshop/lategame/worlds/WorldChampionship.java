package dev.tcgshop.lategame.worlds;

import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.League;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.compete.CompeteItems;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C5 item 58) The world championship (Empire system "worlds"): once every championship year
 * (CompeteConfig.worldsYearDays phone days) a mega tournament is played during the year's last worldsOpenDays days.
 * Register any time of the year before it closes (worldsFee; needs worldsMinRating TCG League rating). During the
 * championship you play its rounds from the panel, one after the other, against named world-class AI duelists of
 * worldsLevels; a lost round ends your run, draws and aborted matches can be replayed. Your prize, worldsPrizeMult[rounds
 * won] x the fee, is paid when your run ends or the championship closes. Winning every round makes you world champion of
 * that year: the engraved trophy (CompeteItems.WORLD_TROPHY), a server announcement and worldsRep reputation in every
 * shop until the next championship starts. Save: Empire.data(player, "worlds").
 */
public final class WorldChampionship implements EmpireSystem {
    public static final String ID = "worlds";
    static final String[] RIVALS = {"Matteo Brightfoil", "Sora Vantablack", "Ingrid Mythweaver", "The Masked Collector", "Reigning Champion Leon Aster"};

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 74; }
    @Override public long defaultUnlockPrice() { return 10_000_000_000L; }
    @Override public String icon() { return "minecraft:totem_of_undying"; }
    @Override public boolean enabled() { return c().worldsEnabled; }

    static long year(long day) {
        return Math.floorDiv(day, c().worldsYearDays);
    }

    static long openDay(long year) {
        return year * c().worldsYearDays + c().worldsYearDays - c().worldsOpenDays;
    }

    static boolean open(long day) {
        return day >= openDay(year(day));
    }

    static int rounds() {
        return c().worldsLevels.length;
    }

    static String rival(int round) {
        return round < RIVALS.length ? RIVALS[round] : RIVALS[RIVALS.length - 1] + " " + (round - RIVALS.length + 2);
    }

    public static int repBonus(MinecraftServer s, UUID owner) {
        if (!c().worldsEnabled) return 0;
        CompoundTag d = Empire.peekData(s, owner, ID);
        return d != null && d.contains("repUntil") && EmpireKit.today(s) < d.getLong("repUntil") ? c().worldsRep : 0;
    }

    static boolean registered(CompoundTag d, long year) {
        return entered(d, year) && !d.getBoolean("paid");
    }

    /** True once the player registered for that year, also after the run ended: one run per championship year. */
    static boolean entered(CompoundTag d, long year) {
        return d.contains("year") && d.getLong("year") == year;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long day = EmpireKit.today(s), y = year(day);
        out.putLong("year", y);
        out.putLong("day", day);
        out.putLong("openDay", openDay(y));
        out.putLong("closeDay", (y + 1) * c().worldsYearDays);
        out.putBoolean("open", open(day));
        out.putLong("fee", c().worldsFee);
        out.putInt("minRating", c().worldsMinRating);
        out.putInt("rating", League.get(s).entry(p.getUUID(), p.getGameProfile().getName()).rating);
        out.putIntArray("levels", c().worldsLevels.clone());
        long[] pm = new long[c().worldsPrizeMult.length];
        for (int i = 0; i < pm.length; i++) pm[i] = Math.round(c().worldsPrizeMult[i] * 100);
        out.putLongArray("prizeMult", pm);
        ListTag names = new ListTag();
        for (int i = 0; i < rounds(); i++) names.add(StringTag.valueOf(rival(i)));
        out.put("rivals", names);
        out.putInt("rep", c().worldsRep);
        out.putLong("wallet", EmpireKit.wallet(p));
        boolean reg = entered(d, y); // also after the run ended, so the panel shows its result instead of a new registration
        out.putBoolean("reg", reg);
        if (reg) {
            out.putInt("won", d.getInt("won"));
            out.putBoolean("out", d.getBoolean("out"));
        }
        out.put("titles", d.getList("titles", Tag.TAG_INT).copy());
        out.putBoolean("playing", CompeteHub.AiMatch.playing(p.getUUID()));
        // this year's champions so far
        ListTag champs = new ListTag();
        Empire.forEachUnlocked(s, ID, (u, od) -> {
            ListTag t = od.getList("titles", Tag.TAG_INT);
            for (int i = 0; i < t.size(); i++) if (t.getInt(i) == y + 1) champs.add(StringTag.valueOf(od.getString("name")));
        });
        out.put("champs", champs);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.worlds.name";
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long day = EmpireKit.today(s), y = year(day);
        switch (a.getString("op")) {
            case "register" -> {
                if (!c().worldsEnabled) { PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled"); return; }
                if (entered(d, y)) return; // one run per championship year (also after it ended)
                if (d.contains("year") && !d.getBoolean("paid")) settle(s, p.getUUID(), d); // an old run still open
                int rating = League.get(s).entry(p.getUUID(), p.getGameProfile().getName()).rating;
                if (rating < c().worldsMinRating) { PhoneApps.notice(p, "error", title, "tcgshop.worlds.err.rating", c().worldsMinRating); return; }
                long fee = c().worldsFee;
                if (!ShopPeak.seen(p, a, fee) || !EmpireKit.charge(p, fee, title)) return;
                d.putLong("year", y);
                d.putLong("fee", fee);
                d.putInt("won", 0);
                d.putBoolean("out", false);
                d.putBoolean("paid", false);
                d.putString("name", p.getGameProfile().getName());
                Empire.dirty(s);
                PhoneApps.notice(p, "success", title, "tcgshop.worlds.registered", y + 1, PriceService.format(fee), openDay(y));
                p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 0.6f);
                TcgShop.LOGGER.info("[worlds] {} registered for championship year {} ({})", p.getGameProfile().getName(), y + 1, fee);
            }
            case "play" -> {
                if (!registered(d, y) || !open(day) || d.getBoolean("out") || d.getInt("won") >= rounds()) return;
                int round = d.getInt("won");
                long yr = y;
                if (!CompeteHub.AiMatch.start(p, rival(round), c().worldsLevels[round], (u, r) -> roundEnded(u, yr, round, r))) return;
                PhoneApps.notice(p, "info", title, "tcgshop.worlds.round_start", round + 1, rounds(), rival(round));
            }
            default -> { return; }
        }
        Empire.send(p);
    }

    private static void roundEnded(UUID player, long yr, int round, int result) {
        MinecraftServer s = CompeteHub.server();
        if (s == null) return;
        CompoundTag d = Empire.data(s, player, ID);
        String title = "tcgshop.empire.sys.worlds.name";
        if (!registered(d, yr) || d.getBoolean("out") || d.getInt("won") != round) return;
        if (result < 0) CompeteHub.tell(s, player, "info", title, "tcgshop.worlds.round_void", round + 1);
        else if (result == 0) {
            d.putBoolean("out", true);
            CompeteHub.tell(s, player, "error", title, "tcgshop.worlds.round_lost", round + 1, rival(round));
            settle(s, player, d);
        } else {
            d.putInt("won", round + 1);
            if (round + 1 >= rounds()) settle(s, player, d);
            else CompeteHub.tell(s, player, "success", title, "tcgshop.worlds.round_won", round + 1, rounds());
        }
        Empire.dirty(s);
        ServerPlayer sp = s.getPlayerList().getPlayer(player);
        if (sp != null) Empire.send(sp);
    }

    /** Pays a run (rounds won so far) and crowns a champion. */
    private static void settle(MinecraftServer s, UUID player, CompoundTag d) {
        if (d.getBoolean("paid")) return;
        d.putBoolean("paid", true);
        int won = Math.max(0, Math.min(rounds(), d.getInt("won")));
        long y = d.getLong("year");
        double mult = won < c().worldsPrizeMult.length ? c().worldsPrizeMult[won] : 0;
        long prize = EmpireKit.mul(d.getLong("fee"), mult);
        String title = "tcgshop.empire.sys.worlds.name";
        boolean champ = won >= rounds();
        if (champ) {
            ListTag t = d.getList("titles", Tag.TAG_INT);
            t.add(IntTag.valueOf((int) (y + 1)));
            d.put("titles", t);
            d.putLong("repUntil", openDay(y + 1));
            CompoundTag eng = new CompoundTag();
            eng.putInt("year", (int) (y + 1));
            eng.putString("name", d.getString("name"));
            CompeteHub.give(s, player, CompeteItems.engraved(CompeteItems.WORLD_TROPHY, eng));
            EmpireKit.broadcast(s, Component.translatable("tcgshop.worlds.announce", d.getString("name"), y + 1).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            ServerPlayer sp = s.getPlayerList().getPlayer(player);
            if (sp != null) sp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
        }
        Empire.dirty(s);
        CompeteHub.payout(s, player, prize, title, champ ? "tcgshop.worlds.result_champ" : "tcgshop.worlds.result", y + 1, won, rounds(), PriceService.format(prize));
        TcgShop.LOGGER.info("[worlds] {} finished championship year {} with {} rounds won: prize {}", d.getString("name"), y + 1, won, prize);
    }

    /** Closes the runs of a championship that is over (CompeteHub, every 10 s). */
    public static void process(MinecraftServer s) {
        long y = year(EmpireKit.today(s));
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            if (d.contains("year") && !d.getBoolean("paid") && d.getLong("year") < y && !CompeteHub.AiMatch.playing(u)) settle(s, u, d);
        });
    }
}
