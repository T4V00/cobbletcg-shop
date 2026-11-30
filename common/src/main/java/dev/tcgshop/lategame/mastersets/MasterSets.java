package dev.tcgshop.lategame.mastersets;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.masterball.api.card.RarityData;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardExtras;
import dev.tcgshop.lategame.cards.CardsKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 11) Master sets (Empire system "mastersets"). A master set is one copy of every card of a set in
 * every print variant that card really has and its packs can give ({@link #packVariants}: the standard print plus
 * reverse holo, Poké Ball, Master Ball and the other balls, 1st edition, Shadowless...; the Base Set 4th print, which
 * has no market data of its own, is not required). A set without packs (BoosterBox.isDeadSet) only needs the standard
 * print of each card, the only one bounties and scouts can still bring. Any copy counts, graded or error cards
 * included, in the player's own General Binder, Personal Binder or inventory (CollectionService.forEachOwned), except
 * copies that already carry a master set seal.
 * <p>
 * Each master set can be claimed once per player: reward = masterRewardBase + masterRewardShare x the master set's
 * market value at that moment (one copy of each required print), into the wallet; announced with announceMasterSets.
 * The claim is bound to the cards: one copy of every required print gets the master set seal (CardExtras.CLAIM_SEAL,
 * CollectionService.markOwnedCopy). Sealed copies stay with the player, keep their value and can be sold or traded,
 * but never count for a master set again, so one set of cards can't be passed around to claim the reward again.
 * <p>
 * Save: Empire.data(player, "mastersets") = {claimed: [set ids], earned}.
 */
public final class MasterSets implements EmpireSystem {
    public static final String ID = "mastersets";
    private static final Map<String, List<String>> REQUIRED = new HashMap<>();
    private static final Map<UUID, Cached> CACHE = new HashMap<>();

    private record Cached(int tick, ListTag sets) {}

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 35; }
    @Override public long defaultUnlockPrice() { return 400_000_000L; }
    @Override public String icon() { return "minecraft:book"; }
    @Override public boolean enabled() { return c().masterSetsEnabled; }

    public static void register() {
        dev.masterball.api.platform.event.ServerEvents.STOPPED.register(s -> CACHE.clear());
    }

    /** Variant key as counted for master sets (Unlimited = the standard print). */
    static String variantKey(ItemStack st) {
        PrintVariant v = PrintVariant.of(st);
        return v == PrintVariant.UNLIMITED ? PrintVariant.STANDARD.key : v.key;
    }

    /** "card id|variant key" entries of a set's master set. */
    static synchronized List<String> required(String set) {
        return REQUIRED.computeIfAbsent(set, s -> {
            List<String> out = new ArrayList<>();
            List<String> ids = new ArrayList<>(CardsKit.cards(s));
            ids.sort(String::compareTo);
            boolean packs = !dev.tcgshop.shop.BoosterBox.isDeadSet(s); // no packs: only the standard print can still be found
            for (String id : ids) {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                if (rl == null || CardInfo.item(rl) == null) continue;
                out.add(id + "|" + PrintVariant.STANDARD.key);
                if (packs) for (PrintVariant v : packVariants(rl)) out.add(id + "|" + v.key);
            }
            return out;
        });
    }

    /**
     * Special prints of a card that its packs can really give (the same rules as PrintVariant.roll): Base Set 1st
     * edition / Shadowless (the 4th print has no market data and is not required), 1st edition of the other old sets,
     * and the ball / reverse holo prints of common and rare cards. Prints with market data that no pack gives (e.g. a
     * stamped promo print) are not required, so every master set can be completed from packs.
     */
    static List<PrintVariant> packVariants(ResourceLocation id) {
        RarityData.CardData c = RarityData.card(id);
        Set<PrintVariant> has = c.variantUsd().keySet();
        List<PrintVariant> out = new ArrayList<>();
        if (CardInfo.setId(id).equals("baseset")) {
            if (has.contains(PrintVariant.FIRST_EDITION)) out.add(PrintVariant.FIRST_EDITION);
            if (has.contains(PrintVariant.SHADOWLESS)) out.add(PrintVariant.SHADOWLESS);
            return out;
        }
        if (has.contains(PrintVariant.FIRST_EDITION)) {
            out.add(PrintVariant.FIRST_EDITION);
            return out;
        }
        dev.masterball.api.card.Rarity.Family fam = c.rarity().family;
        if (fam != dev.masterball.api.card.Rarity.Family.COMMON && fam != dev.masterball.api.card.Rarity.Family.RARE) return out;
        for (PrintVariant v : new PrintVariant[]{PrintVariant.REVERSE_HOLO, PrintVariant.POKE_BALL, PrintVariant.MASTER_BALL, PrintVariant.LOVE_BALL,
                PrintVariant.FRIEND_BALL, PrintVariant.QUICK_BALL, PrintVariant.DUSK_BALL})
            if (has.contains(v)) out.add(v);
        return out;
    }

    static Set<String> owned(ServerPlayer p) {
        Set<String> have = new HashSet<>();
        CollectionService.forEachOwned(p, st -> {
            if (!CardExtras.sealed(st, CardExtras.SEAL_MASTER)) have.add(entryOf(st));
        });
        return have;
    }

    /** "card id|variant key" of a copy. */
    static String entryOf(ItemStack st) {
        return CardInfo.id(st) + "|" + variantKey(st);
    }

    static ItemStack entryStack(String entry) {
        int bar = entry.lastIndexOf('|');
        ItemStack st = CardsKit.stack(entry.substring(0, bar));
        if (st.isEmpty()) return st;
        PrintVariant v = PrintVariant.byKey(entry.substring(bar + 1));
        return PrintVariant.apply(st, v == null ? PrintVariant.STANDARD : v);
    }

    /**
     * Market value of one copy of every required print. 1.4.0 (O, B6): memoized per set for the current price revision
     * (it depends only on the set's required prints and the prices, never on the player).
     */
    public static long masterValue(String set) {
        List<String> req = required(set);
        return dev.tcgshop.pricing.StandardPrices.memo("master:" + set, req, () -> masterValueUncached(set));
    }

    /** The uncached masterValue (the selftest reference). */
    public static long masterValueUncached(String set) {
        long v = 0;
        for (String e : required(set)) {
            ItemStack st = entryStack(e);
            if (!st.isEmpty()) v = EmpireKit.sat(v, PriceService.priceCd(st));
        }
        return v;
    }

    static long reward(long value) {
        return EmpireKit.sat(c().masterRewardBase, EmpireKit.mul(value, c().masterRewardShare));
    }

    static boolean claimed(CompoundTag d, String set) {
        ListTag l = d.getList("claimed", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) if (l.getString(i).equals(set)) return true;
        return false;
    }

    /** Progress of every set (cached 5 s): claimable first, then the most complete. */
    private static ListTag progress(ServerPlayer p, CompoundTag d) {
        int now = p.getServer().getTickCount();
        Cached ca = CACHE.get(p.getUUID());
        if (ca != null && now >= ca.tick() && now - ca.tick() < 100) return ca.sets();
        Set<String> have = owned(p);
        List<CompoundTag> rows = new ArrayList<>();
        for (String set : CardsKit.sets(1)) {
            List<String> req = required(set);
            if (req.isEmpty()) continue;
            int got = 0;
            List<String> missing = new ArrayList<>();
            for (String e : req) {
                if (have.contains(e)) got++;
                else if (missing.size() < 6) missing.add(e);
            }
            CompoundTag t = new CompoundTag();
            t.putString("set", set);
            t.putString("name", CardsKit.setName(set));
            t.putInt("have", got);
            t.putInt("need", req.size());
            boolean done = claimed(d, set);
            t.putBoolean("claimed", done);
            if (got >= req.size() && !done) {
                long value = masterValue(set);
                t.putLong("value", value);
                t.putLong("reward", reward(value));
            }
            ListTag ml = new ListTag(); // the first missing prints, only for sets already started (keeps the sync small)
            if (got > 0) for (String e : missing) ml.add(StringTag.valueOf(e));
            t.put("missing", ml);
            rows.add(t);
        }
        rows.sort((a, b) -> {
            int ca1 = a.contains("reward") ? 0 : a.getBoolean("claimed") ? 2 : 1, cb1 = b.contains("reward") ? 0 : b.getBoolean("claimed") ? 2 : 1;
            if (ca1 != cb1) return Integer.compare(ca1, cb1);
            double ra = a.getInt("have") / (double) Math.max(1, a.getInt("need")), rb = b.getInt("have") / (double) Math.max(1, b.getInt("need"));
            return Double.compare(rb, ra);
        });
        ListTag out = new ListTag();
        out.addAll(rows);
        CACHE.put(p.getUUID(), new Cached(now, out));
        return out;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.put("sets", progress(p, d));
        out.putInt("claimedN", d.getList("claimed", Tag.TAG_STRING).size());
        out.putLong("earned", d.getLong("earned"));
        out.putLong("base", c().masterRewardBase);
        out.putDouble("share", c().masterRewardShare);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String op = a.getString("op");
        if ("check".equals(op)) {
            CACHE.remove(p.getUUID());
            Empire.send(p);
            return;
        }
        if (!"claim".equals(op)) return;
        String title = "tcgshop.empire.sys.mastersets.name";
        if (!c().masterSetsEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            return;
        }
        String set = a.getString("set");
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        List<String> req = required(set);
        if (req.isEmpty() || claimed(d, set)) return;
        Set<String> have = owned(p);
        for (String e : req)
            if (!have.contains(e)) {
                CACHE.remove(p.getUUID());
                PhoneApps.notice(p, "error", title, "tcgshop.mastersets.incomplete", CardsKit.setName(set));
                Empire.send(p);
                return;
            }
        long reward = reward(masterValue(set));
        if (!dev.tcgshop.economy.CobbleDollarsBridge.isAvailable()) { // checked before the cards are sealed
            EmpireKit.pay(p, reward); // shows the "no CobbleDollars" notice
            return;
        }
        // bind the claim to the cards: seal one copy of every required print (all present, checked just above)
        String who = p.getGameProfile().getName();
        int sealedN = 0;
        for (String e : req)
            if (CollectionService.markOwnedCopy(p, st -> !CardExtras.sealed(st, CardExtras.SEAL_MASTER) && entryOf(st).equals(e),
                    st -> CardExtras.seal(st, CardExtras.SEAL_MASTER, who))) sealedN++;
        CollectionService.sync(p);
        if (sealedN < req.size()) { // should not happen: the copies were all there a moment ago
            TcgShop.LOGGER.warn("[mastersets] {}: only {}/{} copies of {} could be sealed, no reward", who, sealedN, req.size(), set);
            CACHE.remove(p.getUUID());
            PhoneApps.notice(p, "error", title, "tcgshop.mastersets.incomplete", CardsKit.setName(set));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.pay(p, reward)) return;
        ListTag l = d.getList("claimed", Tag.TAG_STRING);
        l.add(StringTag.valueOf(set));
        d.put("claimed", l);
        d.putLong("earned", EmpireKit.sat(d.getLong("earned"), reward));
        Empire.dirty(p.getServer());
        CACHE.remove(p.getUUID());
        PhoneApps.notice(p, "success", title, "tcgshop.mastersets.claimed", CardsKit.setName(set), PriceService.format(reward));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1.1f);
        if (c().announceMasterSets)
            EmpireKit.broadcast(p.getServer(), Component.translatable("tcgshop.mastersets.announce", p.getDisplayName(), CardsKit.setName(set), req.size())
                    .withStyle(ChatFormatting.GOLD));
        TcgShop.LOGGER.info("[mastersets] {} claimed the master set of {} ({} prints) for {}", p.getGameProfile().getName(), set, req.size(), reward);
        Empire.send(p);
    }
}
