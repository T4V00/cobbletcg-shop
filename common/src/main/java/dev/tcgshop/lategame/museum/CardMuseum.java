package dev.tcgshop.lategame.museum;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.lategame.CollectorsConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3 item 9) Card museum: wings bought in order (museumWingPrices), each with exhibit slots. An exhibit is a
 * complete set the player owns (one copy of every card in the own General / Personal Binder they carry or the inventory;
 * graded copies and print variants count too). Putting it up costs museumCurationShare of the set's market value (at
 * least museumCurationMin); the cards are NOT taken, but the set has to stay complete: while the owner is online it is
 * checked every museumCheckTicks ticks, and an incomplete exhibit earns nothing until it is complete again (it keeps its
 * slot). A new exhibit goes to the best wing with a free slot.
 * <p>
 * Every in-game day (days that pass while the owner is offline are run on their next login, up to maxCatchUpDays, after
 * the exhibits are re-checked against the cards they own then): each complete exhibit gets wing visitors x set factor
 * (sqrt(set value / museumSetValueRef), within museumSetFactorMin..Max) x (0.5 + renown / 100) x the ticket's visitor
 * multiplier x random 0.85-1.15, each paying the ticket price; minus the wings' upkeep (museumUpkeepShare of their price),
 * into the till (never below 0, at most museumTillDays days of the expected income). Renown moves museumRenownRate of
 * the way toward its target (museumRenownPerExhibit x complete exhibits + museumRenownPerWing x wings, max 100) and adds
 * up to museumShopRep reputation points to every shop the player owns (ShopLife, factor "museum").
 * <p>
 * Save: Empire.data(player, "museum") = {day, wings, pol, till, renown, earned, visitors, last, lastVis, inv,
 * list:[{set, name, value, wing, ok, day}]}.
 */
public final class CardMuseum implements EmpireSystem {
    public static final String ID = "museum";
    public static final int POLICIES = 3;
    /** Cached candidate sets per player (computing them walks the whole catalogue). */
    private static final Map<UUID, Cached> CACHE = new HashMap<>();

    private record Cached(int tick, ListTag sets) {}

    private static CollectorsConfig c() {
        return CollectorsConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 33; }
    @Override public long defaultUnlockPrice() { return 750_000_000L; }
    @Override public String icon() { return "minecraft:item_frame"; }
    @Override public boolean enabled() { return c().museumEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> {
            if (s.getTickCount() % 200 == 101) tick(s);
            if (s.getTickCount() % Math.max(200, c().museumCheckTicks) == 157) checkOnline(s);
        });
        ServerEvents.STOPPED.register(s -> CACHE.clear());
    }

    @Override
    public void onUnlock(ServerPlayer player) {
        CompoundTag d = Empire.data(player.getServer(), player.getUUID(), ID);
        d.putInt("pol", 1);
        d.putLong("day", EmpireKit.today(player.getServer()));
        Empire.dirty(player.getServer());
    }

    // ---------------------------------------------------------------- economics

    static int wingCount() {
        return Math.min(c().museumWingPrices.length, Math.min(c().museumWingSlots.length, c().museumWingVisitors.length));
    }

    static int wings(CompoundTag d) {
        return Math.max(0, Math.min(wingCount(), d.getInt("wings")));
    }

    static int pol(CompoundTag d) {
        return Math.max(0, Math.min(POLICIES - 1, d.getInt("pol")));
    }

    static double setFactor(long value) {
        double f = Math.sqrt(Math.max(0, value) / (double) Math.max(1, c().museumSetValueRef));
        return Math.max(c().museumSetFactorMin, Math.min(c().museumSetFactorMax, f));
    }

    static long curationFee(long value) {
        return Math.max(c().museumCurationMin, EmpireKit.mul(value, c().museumCurationShare));
    }

    static long upkeep(CompoundTag d) {
        long u = 0;
        for (int i = 0; i < wings(d); i++) u = EmpireKit.sat(u, EmpireKit.mul(c().museumWingPrices[i], c().museumUpkeepShare));
        return u;
    }

    /** Expected visitors of one exhibit per day (no random swing). */
    static double visitors(CompoundTag d, CompoundTag ex) {
        int w = Math.max(0, Math.min(wingCount() - 1, ex.getInt("wing")));
        return c().museumWingVisitors[w] * setFactor(ex.getLong("value")) * (0.5 + renown(d) / 100.0) * c().museumTicketDemand[pol(d)];
    }

    static double renown(CompoundTag d) {
        return Math.max(0, Math.min(100, d.getDouble("renown")));
    }

    static long expectedDaily(CompoundTag d) {
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        double v = 0;
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getBoolean("ok")) v += visitors(d, l.getCompound(i));
        return EmpireKit.mul(c().museumTickets[pol(d)], v) - upkeep(d);
    }

    static int slots(int wing) {
        return c().museumWingSlots[Math.max(0, Math.min(wingCount() - 1, wing))];
    }

    /** Best wing (highest index) with a free slot, or -1. */
    static int freeWing(CompoundTag d) {
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        for (int w = wings(d) - 1; w >= 0; w--) {
            int used = 0;
            for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("wing") == w) used++;
            if (used < slots(w)) return w;
        }
        return -1;
    }

    // ---------------------------------------------------------------- sets

    /** Copies per card id the player owns (own binders + inventory); counterfeits never count toward a set. */
    static Map<String, Integer> owned(ServerPlayer p) {
        Map<String, Integer> have = new HashMap<>(CollectionService.storedCopies(p, true));
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty() && CardInfo.isCard(st) && !dev.tcgshop.lategame.staff.Counterfeits.is(st)) have.merge(CardInfo.id(st).toString(), st.getCount(), Integer::sum);
        }
        return have;
    }

    @Nullable
    static Set<String> cardsOf(String set) {
        if (CardCatalog.REMOVED_SETS.contains(set)) return null;
        Set<String> s = CardAdvancements.setCards().get(set);
        return s == null || s.isEmpty() ? null : s;
    }

    /** Market value of one standard copy of every card of the set (uncached; the selftest reference). */
    public static long setValue(Set<String> cards) {
        long v = 0;
        for (String id : cards) {
            if (CardCatalog.isRemovedId(id)) continue;
            ResourceLocation rl = ResourceLocation.tryParse(id);
            Item it = rl == null ? null : CardInfo.item(rl);
            if (it != null) v = EmpireKit.sat(v, PriceService.priceCd(new ItemStack(it)));
        }
        return v;
    }

    /**
     * 1.4.0 (O, B6): {@link #setValue(Set)} memoized per set for the current price revision (it depends only on the card
     * ids and the prices, never on the player). Unit prices come from the shared StandardPrices memo
     * (= priceCd of a new stack, which is >= 0, so the sum is the same).
     */
    public static long setValue(String set, Set<String> cards) {
        return dev.tcgshop.pricing.StandardPrices.memo("museum:" + set, cards, () -> {
            long v = 0;
            for (String id : cards) {
                if (CardCatalog.isRemovedId(id)) continue;
                v = EmpireKit.sat(v, dev.tcgshop.pricing.StandardPrices.unitCd(id));
            }
            return v;
        });
    }

    static String setName(String set) {
        CardCatalog.SetInfo s = CardCatalog.set(set);
        return s == null ? set : s.name();
    }

    /** Complete sets the player owns that are not on display yet (cached for 5 s). */
    private static ListTag candidates(ServerPlayer p, CompoundTag d) {
        int now = p.getServer().getTickCount();
        Cached ca = CACHE.get(p.getUUID());
        if (ca != null && now >= ca.tick() && now - ca.tick() < 100) return ca.sets();
        java.util.Set<String> shown = new java.util.HashSet<>();
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) shown.add(l.getCompound(i).getString("set"));
        Map<String, Integer> have = owned(p);
        ListTag out = new ListTag();
        for (Map.Entry<String, Set<String>> e : CardAdvancements.setCards().entrySet()) {
            if (shown.contains(e.getKey()) || cardsOf(e.getKey()) == null) continue;
            if (!CardAdvancements.isSetComplete(e.getValue(), have)) continue;
            long value = setValue(e.getKey(), e.getValue());
            CompoundTag t = new CompoundTag();
            t.putString("set", e.getKey());
            t.putString("name", setName(e.getKey()));
            t.putInt("cards", e.getValue().size());
            t.putLong("value", value);
            t.putLong("fee", curationFee(value));
            out.add(t);
        }
        CACHE.put(p.getUUID(), new Cached(now, out));
        return out;
    }

    // ---------------------------------------------------------------- daily processing

    private static void tick(MinecraftServer server) {
        long today = EmpireKit.today(server), seed = server.overworld().getSeed();
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            // Days are only run while the owner is online, right after re-checking the exhibits against the cards they
            // own now: days that passed offline wait (up to maxCatchUpDays) and are paid on the next login only for
            // exhibits that are still complete. So a set given away or shared before logging out earns nothing.
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p == null) return;
            if (!d.contains("day")) {
                EmpireKit.daysToRun(d, today);
                Empire.dirty(server);
                return;
            }
            if (d.getLong("day") >= today) return;
            recheck(p, d);
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(server);
            for (int k = 0; k < days; k++) runDay(d, seed, uuid, today - days + 1 + k);
        });
    }

    static void runDay(CompoundTag d, long seed, UUID owner, long day) {
        Random r = new Random(seed ^ owner.getLeastSignificantBits() * 29 ^ day * 0xC2B2AE3D27D4EB4FL ^ 0x51ED);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        long vis = 0;
        int ok = 0;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag ex = l.getCompound(i);
            if (!ex.getBoolean("ok")) continue;
            ok++;
            vis += Math.max(0, Math.round(visitors(d, ex) * (0.85 + 0.3 * r.nextDouble())));
        }
        long net = EmpireKit.mul(c().museumTickets[pol(d)], vis) - upkeep(d);
        long cap = EmpireKit.mul(Math.max(0, expectedDaily(d)), c().museumTillDays);
        long till = d.getLong("till"), before = till;
        if (net > 0) till = till >= cap ? till : Math.min(cap, EmpireKit.sat(till, net));
        else till = Math.max(0, till + net);
        d.putLong("till", till);
        d.putLong("last", net);
        d.putLong("lastVis", vis);
        d.putLong("visitors", EmpireKit.sat(d.getLong("visitors"), vis));
        if (till > before) d.putLong("earned", EmpireKit.sat(d.getLong("earned"), till - before));
        double target = Math.min(100, c().museumRenownPerExhibit * ok + c().museumRenownPerWing * wings(d));
        double ren = renown(d);
        d.putDouble("renown", Math.max(0, Math.min(100, ren + (target - ren) * c().museumRenownRate)));
    }

    /** Online owners: re-checks every exhibit against the cards they own now. */
    private static void checkOnline(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!Empire.unlocked(server, p.getUUID(), ID)) continue;
            CompoundTag d = Empire.data(server, p.getUUID(), ID);
            if (recheck(p, d)) Empire.dirty(server);
        }
    }

    /** Updates the "ok" flags; notices for exhibits that changed. True = something changed. */
    private static boolean recheck(ServerPlayer p, CompoundTag d) {
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        if (l.isEmpty()) return false;
        Map<String, Integer> have = owned(p);
        boolean changed = false;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag ex = l.getCompound(i);
            Set<String> cards = cardsOf(ex.getString("set"));
            boolean ok = cards != null && CardAdvancements.isSetComplete(cards, have);
            if (ok == ex.getBoolean("ok")) continue;
            ex.putBoolean("ok", ok);
            changed = true;
            PhoneApps.notice(p, ok ? "success" : "error", "tcgshop.empire.sys.museum.name", ok ? "tcgshop.museum.complete_again" : "tcgshop.museum.incomplete",
                    ex.getString("name"));
        }
        return changed;
    }

    // ---------------------------------------------------------------- queries

    /** Reputation points the museum adds to every shop of that owner (0 without the museum or with museumEnabled off). */
    public static int repBonus(@Nullable MinecraftServer server, @Nullable UUID owner) {
        if (!c().museumEnabled || server == null || owner == null || !Empire.unlocked(server, owner, ID)) return 0;
        CompoundTag d = Empire.peekData(server, owner, ID);
        return d == null ? 0 : (int) Math.round(c().museumShopRep * renown(d) / 100.0);
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : EmpireKit.sat(EmpireKit.mul(d.getLong("inv"), c().museumAssetShare), d.getLong("till"));
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        int w = wings(d);
        out.putInt("wings", w);
        out.putInt("wingMax", wingCount());
        long[] prices = new long[wingCount()];
        int[] slots = new int[wingCount()], vis = new int[wingCount()];
        for (int i = 0; i < wingCount(); i++) {
            prices[i] = c().museumWingPrices[i];
            slots[i] = c().museumWingSlots[i];
            vis[i] = c().museumWingVisitors[i];
        }
        out.putLongArray("prices", prices);
        out.putIntArray("slots", slots);
        out.putIntArray("vis", vis);
        out.putInt("pol", pol(d));
        out.putLongArray("tickets", c().museumTickets.clone());
        out.putLong("till", d.getLong("till"));
        out.putLong("exp", expectedDaily(d));
        out.putLong("upkeep", upkeep(d));
        out.putLong("last", d.getLong("last"));
        out.putLong("lastVis", d.getLong("lastVis"));
        out.putLong("visitors", d.getLong("visitors"));
        out.putLong("earned", d.getLong("earned"));
        out.putDouble("renown", renown(d));
        out.putInt("rep", (int) Math.round(c().museumShopRep * renown(d) / 100.0));
        out.putInt("repMax", c().museumShopRep);
        out.putInt("free", freeWing(d));
        // values quoted by the panel's explanations
        out.putLong("ref", c().museumSetValueRef);
        out.putDouble("fMin", c().museumSetFactorMin);
        out.putDouble("fMax", c().museumSetFactorMax);
        out.putDouble("rate", c().museumRenownRate);
        out.putDouble("perEx", c().museumRenownPerExhibit);
        out.putDouble("perWing", c().museumRenownPerWing);
        out.putInt("tillDays", c().museumTillDays);
        out.putLong("check", c().museumCheckTicks);
        out.putDouble("curShare", c().museumCurationShare);
        out.putLong("curMin", c().museumCurationMin);
        double[] dem = new double[POLICIES];
        for (int i = 0; i < POLICIES; i++) dem[i] = c().museumTicketDemand[i];
        ListTag dl = new ListTag();
        for (double v : dem) dl.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        out.put("demand", dl);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND), o = new ListTag();
        for (int i = 0; i < l.size(); i++) {
            CompoundTag ex = l.getCompound(i).copy();
            ex.putLong("vis", Math.round(visitors(d, ex)));
            ex.putDouble("factor", setFactor(ex.getLong("value")));
            o.add(ex);
        }
        out.put("list", o);
        out.put("cands", candidates(p, d));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        if (!d.contains("list")) d.put("list", l);
        String title = "tcgshop.empire.sys.museum.name";
        switch (a.getString("op")) {
            case "wing" -> {
                int w = wings(d);
                if (w >= wingCount()) break;
                long price = c().museumWingPrices[w];
                if (!seen(p, a, price) || !EmpireKit.charge(p, price, title)) break;
                d.putInt("wings", w + 1);
                d.putLong("inv", EmpireKit.sat(d.getLong("inv"), price));
                PhoneApps.notice(p, "success", title, "tcgshop.museum.wing_bought", PhoneApps.KEY_ARG + "tcgshop.museum.wing." + w, PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.2f);
                TcgShop.LOGGER.info("[museum] {} bought wing {} for {}", p.getGameProfile().getName(), w, price);
            }
            case "exhibit" -> {
                String set = a.getString("set");
                Set<String> cards = cardsOf(set);
                if (cards == null) break;
                for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getString("set").equals(set)) return;
                int wing = freeWing(d);
                if (wing < 0) {
                    PhoneApps.notice(p, "error", title, "tcgshop.museum.err.full");
                    break;
                }
                if (!CardAdvancements.isSetComplete(cards, owned(p))) {
                    PhoneApps.notice(p, "error", title, "tcgshop.museum.err.incomplete", setName(set));
                    break;
                }
                long value = setValue(set, cards), fee = curationFee(value);
                if (fee > EmpireKit.sat(a.getLong("seen"), Math.max(1, a.getLong("seen") / 50))) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(fee));
                    break;
                }
                if (!EmpireKit.charge(p, fee, title)) break;
                CompoundTag ex = new CompoundTag();
                ex.putString("set", set);
                ex.putString("name", setName(set));
                ex.putLong("value", value);
                ex.putInt("wing", wing);
                ex.putBoolean("ok", true);
                ex.putLong("day", EmpireKit.today(server));
                l.add(ex);
                CACHE.remove(p.getUUID());
                PhoneApps.notice(p, "success", title, "tcgshop.museum.exhibited", setName(set), PhoneApps.KEY_ARG + "tcgshop.museum.wing." + wing, PriceService.format(fee));
                p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.3f);
            }
            case "remove" -> {
                String set = a.getString("set");
                for (int i = 0; i < l.size(); i++)
                    if (l.getCompound(i).getString("set").equals(set)) {
                        PhoneApps.notice(p, "info", title, "tcgshop.museum.removed", l.getCompound(i).getString("name"));
                        l.remove(i);
                        CACHE.remove(p.getUUID());
                        break;
                    }
            }
            case "policy" -> d.putInt("pol", Math.max(0, Math.min(POLICIES - 1, a.getInt("v"))));
            case "collect" -> {
                long till = d.getLong("till");
                if (till <= 0 || !EmpireKit.pay(p, till)) break;
                d.putLong("till", 0);
                PhoneApps.notice(p, "success", title, "tcgshop.museum.collected", PriceService.format(till));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            case "check" -> {
                recheck(p, d);
                CACHE.remove(p.getUUID());
            }
            default -> { return; }
        }
        Empire.dirty(server);
        Empire.send(p);
    }

    private static boolean seen(ServerPlayer p, CompoundTag a, long price) {
        if (a.getLong("seen") == price) return true;
        PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
        return false;
    }
}
