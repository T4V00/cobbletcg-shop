package dev.tcgshop.lategame.contracts;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.buyout.DonBuyout;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.Ranking;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2 item 4) Distribution contracts with the Ranking's fictional shops (phone.Ranking, owners 1-99; Don Cobbledome
 * never signs). Every in-game day each player gets contractOffers offers (two from the top 10, the rest from ranks
 * 11-100; chosen from the world seed, the day and the player). Signing pays a fee and fixes, from the partner's capital
 * that day: the fee (contractFeeShare), the daily income (contractDailyShare) and the display stock to keep
 * (contractStockShare), each with a minimum, for contractDays days.
 * <p>
 * Once per in-game day the player's display stock (EmpireKit.stockValue: market value on the displays of the active
 * shops) covers the contracts in signing order; a covered contract pays its daily income x the Empire income bonus into
 * the contracts' till, an uncovered one pays nothing and gets a strike (at contractMaxStrikes the partner cancels it).
 * A contract ends after its days. Slots: contractSlots + Don Cobbledome's distribution network. The till is collected
 * from the Empire app; it counts in the Ranking capital.
 * <p>
 * Save: Empire.data(player, "contracts") = {day, till, earned, list:[{npc, name, fee, daily, stock, start, end, strikes, ok, paid}]}.
 */
public final class Contracts implements EmpireSystem {
    public static final String ID = "contracts";

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 40; }
    @Override public long defaultUnlockPrice() { return 750_000_000L; }
    @Override public String icon() { return "minecraft:writable_book"; }
    @Override public boolean enabled() { return c().contractsEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 71) tick(s); });
    }

    // ---------------------------------------------------------------- offers

    /** One offer: partner owner index of the Ranking and the terms fixed today. */
    record Offer(int npc, String name, long fee, long daily, long stock) {}

    static List<Offer> offers(MinecraftServer server, UUID player, long day) {
        long seed = server.overworld().getSeed();
        Random r = new Random(seed * 0x2545F4914F6CDD1DL ^ day * 0x9E3779B97F4A7C15L ^ player.getMostSignificantBits() ^ player.getLeastSignificantBits() * 7);
        Set<Integer> picks = new LinkedHashSet<>();
        int n = c().contractOffers, top = Math.min(2, n), guard = 0;
        while (picks.size() < top && guard++ < 100) picks.add(1 + r.nextInt(9));
        while (picks.size() < n && guard++ < 400) picks.add(10 + r.nextInt(Ranking.NPCS - 10));
        List<Offer> out = new ArrayList<>();
        for (int i : picks) {
            long cap = Ranking.npcCapital(seed, i, day);
            out.add(new Offer(i, Ranking.npcName(seed, i), Math.max(c().contractMinFee, EmpireKit.mul(cap, c().contractFeeShare)),
                    Math.max(c().contractMinDaily, EmpireKit.mul(cap, c().contractDailyShare)),
                    Math.max(c().contractMinStock, EmpireKit.mul(cap, c().contractStockShare))));
        }
        return out;
    }

    static int slots(MinecraftServer server, UUID player) {
        return c().contractSlots + DonBuyout.extraContractSlots(server, player);
    }

    // ---------------------------------------------------------------- daily processing

    private static void tick(MinecraftServer server) {
        long today = EmpireKit.today(server);
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(server);
            ListTag l = d.getList("list", Tag.TAG_COMPOUND);
            if (l.isEmpty()) return;
            double mult = EmpireKit.incomeMult(server, uuid, EmpireKit.Income.CONTRACT);
            long stock = EmpireKit.stockValue(server, uuid); // today's stock is used for every caught-up day
            long paidToday = 0;
            int uncovered = 0;
            for (int k = 0; k < days; k++) {
                long day = today - days + 1 + k;
                long left = stock;
                for (int i = 0; i < l.size(); i++) {
                    CompoundTag ct = l.getCompound(i);
                    if (day > ct.getLong("end")) continue;
                    long need = ct.getLong("stock");
                    if (left >= need) {
                        left -= need;
                        long pay = EmpireKit.mul(ct.getLong("daily"), mult);
                        d.putLong("till", EmpireKit.sat(d.getLong("till"), pay));
                        ct.putLong("paid", EmpireKit.sat(ct.getLong("paid"), pay));
                        ct.putBoolean("ok", true);
                        if (k == days - 1) paidToday = EmpireKit.sat(paidToday, pay);
                    } else {
                        ct.putInt("strikes", ct.getInt("strikes") + 1);
                        ct.putBoolean("ok", false);
                        if (k == days - 1) uncovered++;
                    }
                }
            }
            // ended and cancelled contracts
            for (int i = l.size() - 1; i >= 0; i--) {
                CompoundTag ct = l.getCompound(i);
                boolean cancelled = ct.getInt("strikes") >= c().contractMaxStrikes, ended = today >= ct.getLong("end");
                if (!cancelled && !ended) continue;
                l.remove(i);
                Component who = arg(ct.getString("name"));
                EmpireKit.message(server, uuid, cancelled
                        ? Component.translatable("tcgshop.contract.msg.cancelled", who, ct.getInt("strikes"))
                        : Component.translatable("tcgshop.contract.msg.ended", who, PriceService.format(ct.getLong("paid"))));
            }
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null && c().dailyNotices && (paidToday > 0 || uncovered > 0))
                PhoneApps.notice(p, uncovered > 0 ? "error" : "info", "tcgshop.empire.sys.contracts.name",
                        uncovered > 0 ? "tcgshop.contract.daily_short" : "tcgshop.contract.daily", PriceService.format(paidToday), uncovered);
        });
    }

    private static Component arg(String s) {
        return s.startsWith(PhoneApps.KEY_ARG) ? Component.translatable(s.substring(PhoneApps.KEY_ARG.length())) : Component.literal(s);
    }

    // ---------------------------------------------------------------- queries

    @Nullable
    private static CompoundTag peek(MinecraftServer server, UUID player) {
        return Empire.peekData(server, player, ID);
    }

    public static int count(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        return d == null ? 0 : d.getList("list", Tag.TAG_COMPOUND).size();
    }

    /** Signing fees of the running contracts (prestige empire value). */
    public static long runningFees(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        if (d == null) return 0;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        long v = 0;
        for (int i = 0; i < l.size(); i++) v = EmpireKit.sat(v, l.getCompound(i).getLong("fee"));
        return v;
    }

    /** Prestige: ends every contract (no refund; the till stays to be collected). */
    public static void clear(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        if (d == null) return;
        d.put("list", new ListTag());
        Empire.dirty(server);
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        return d == null ? 0 : Math.max(0, d.getLong("till"));
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer server = p.getServer();
        UUID id = p.getUUID();
        CompoundTag d = Empire.data(server, id, ID);
        long today = EmpireKit.today(server);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND), act = new ListTag();
        Set<Integer> signed = new java.util.HashSet<>();
        long need = 0;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag ct = l.getCompound(i).copy();
            ct.putLong("left", Math.max(0, ct.getLong("end") - today));
            need = EmpireKit.sat(need, ct.getLong("stock"));
            signed.add(ct.getInt("npc"));
            act.add(ct);
        }
        out.put("list", act);
        ListTag off = new ListTag();
        for (Offer o : offers(server, id, today)) {
            CompoundTag t = new CompoundTag();
            t.putInt("npc", o.npc());
            t.putString("name", o.name());
            t.putLong("fee", o.fee());
            t.putLong("daily", o.daily());
            t.putLong("stock", o.stock());
            t.putBoolean("signed", signed.contains(o.npc()));
            off.add(t);
        }
        out.put("offers", off);
        out.putInt("slots", slots(server, id));
        out.putInt("days", c().contractDays);
        out.putInt("maxStrikes", c().contractMaxStrikes);
        out.putLong("stock", EmpireKit.stockValue(server, id));
        out.putLong("need", need);
        out.putLong("till", d.getLong("till"));
        out.putLong("earned", d.getLong("earned"));
        out.putDouble("mult", EmpireKit.incomeMult(server, id, EmpireKit.Income.CONTRACT));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        UUID id = p.getUUID();
        CompoundTag d = Empire.data(server, id, ID);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        if (!d.contains("list")) d.put("list", l);
        long today = EmpireKit.today(server);
        switch (a.getString("op")) {
            case "sign" -> {
                int npc = a.getInt("npc");
                Offer o = null;
                for (Offer x : offers(server, id, today)) if (x.npc() == npc) o = x;
                if (o == null) break;
                for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("npc") == npc) o = null;
                if (o == null) break;
                if (l.size() >= slots(server, id)) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.sys.contracts.name", "tcgshop.contract.err.slots", slots(server, id));
                    break;
                }
                if (a.getLong("seen") != o.fee()) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(o.fee()));
                    break;
                }
                if (!EmpireKit.charge(p, o.fee(), "tcgshop.empire.sys.contracts.name")) break;
                CompoundTag ct = new CompoundTag();
                ct.putInt("npc", o.npc());
                ct.putString("name", o.name());
                ct.putLong("fee", o.fee());
                ct.putLong("daily", o.daily());
                ct.putLong("stock", o.stock());
                ct.putLong("start", today);
                ct.putLong("end", today + c().contractDays);
                ct.putBoolean("ok", true);
                l.add(ct);
                if (!d.contains("day")) d.putLong("day", today);
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.contracts.name", "tcgshop.contract.signed", o.name(), PriceService.format(o.daily()),
                        PriceService.format(o.stock()));
                p.playNotifySound(SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 0.9f, 1f);
                TcgShop.LOGGER.info("[empire] {} signed a contract with owner {} (fee {})", p.getGameProfile().getName(), o.npc(), o.fee());
            }
            case "cancel" -> {
                int npc = a.getInt("npc");
                for (int i = 0; i < l.size(); i++)
                    if (l.getCompound(i).getInt("npc") == npc) {
                        PhoneApps.notice(p, "info", "tcgshop.empire.sys.contracts.name", "tcgshop.contract.cancelled", l.getCompound(i).getString("name"));
                        l.remove(i);
                        break;
                    }
            }
            case "collect" -> {
                long till = d.getLong("till");
                if (till <= 0 || !EmpireKit.pay(p, till)) break;
                d.putLong("till", 0);
                d.putLong("earned", EmpireKit.sat(d.getLong("earned"), till));
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.contracts.name", "tcgshop.contract.collected", PriceService.format(till));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            default -> { return; }
        }
        Empire.dirty(server);
        Empire.send(p);
    }
}
