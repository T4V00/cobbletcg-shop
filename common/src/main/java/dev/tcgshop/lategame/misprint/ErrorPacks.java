package dev.tcgshop.lategame.misprint;

import dev.masterball.api.card.Rarity;
import dev.masterball.api.pack.PackContents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgSounds;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.CardCollection;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardExtras;
import dev.tcgshop.lategame.cards.CardItems;
import dev.tcgshop.lategame.cards.CardsKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.pack.PackSpectators;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.ShopServer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 52) Premium packs and error cards (Empire system "errorpacks"). Once unlocked, the Empire app sells
 * premium packs of any set that has sealed packs: price = the pack's market price (as the shop sells it) x
 * premiumPackMult, at least premiumPackMin. Error cards only come from them.
 * <p>
 * Opening (right-click, instant): a normal pack of the set (normal / semi-god / god roll, the usual contents and print
 * variants), but each card has errorChancePerCard of being an error card. Its type is drawn by errorWeight; it keeps
 * a value multiplier drawn between errorMultMin and errorMultMax and the type's errorFlat (CardExtras.MISPRINT: value =
 * (normal value + flat) x multiplier). Cards are filed like any opened pack (binder or inventory, advancements, titles);
 * the opener sees each card in chat, error cards are announced (announceErrors) and spectators see the pack's cards.
 * <p>
 * Save: Empire.data(player, "errorpacks") = {bought, opened, errors, best, bestName}.
 */
public final class ErrorPacks implements EmpireSystem {
    public static final String ID = "errorpacks";

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 39; }
    @Override public long defaultUnlockPrice() { return 800_000_000L; }
    @Override public String icon() { return "tcgshop:premium_pack"; }
    @Override public boolean enabled() { return c().errorPacksEnabled; }

    static long packPrice(String set) {
        Item sealed = BoosterBox.sealedFor(set);
        return sealed == null ? 0 : ShopServer.priceOf(new ItemStack(sealed), 1.0);
    }

    static long premiumPrice(String set) {
        return Math.max(c().premiumPackMin, EmpireKit.mul(packPrice(set), c().premiumPackMult));
    }

    public static ItemStack packStack(String set, int count) {
        ItemStack st = new ItemStack(CardItems.PREMIUM_PACK, Math.max(1, count));
        st.set(CardItems.PREMIUM_SET, set);
        return st;
    }

    /** Error type drawn by the configured weights. */
    static int rollType(RandomSource r) {
        double total = 0;
        for (double w : c().errorWeight) total += Math.max(0, w);
        if (total <= 0) return 0;
        double x = r.nextDouble() * total;
        for (int i = 0; i < c().errorWeight.length; i++) {
            x -= Math.max(0, c().errorWeight[i]);
            if (x < 0) return i;
        }
        return c().errorWeight.length - 1;
    }

    // ---------------------------------------------------------------- opening

    static void open(ServerPlayer p, ItemStack st) {
        String set = PremiumPackItem.set(st);
        if (BoosterBox.isDeadSet(set)) {
            p.displayClientMessage(Component.translatable("tcgshop.cases.dead_set").withStyle(ChatFormatting.RED), false);
            return;
        }
        RandomSource r = p.getRandom();
        int tier = PackContents.rollTier(set, r); // 1.6.0: per set (Pocket packs have their own tiers)
        List<ItemStack> raw = PackContents.open(set, tier, r);
        if (raw.isEmpty()) return;
        st.shrink(1);
        List<ItemStack> cards = new ArrayList<>();
        int errors = 0;
        for (ItemStack card : raw) {
            if (r.nextDouble() < c().errorChancePerCard) {
                int type = rollType(r);
                double lo = c().errorMultMin[type], hi = c().errorMultMax[type];
                cards.add(CardExtras.makeMisprint(card, type, lo + (hi - lo) * r.nextDouble(), c().errorFlat[type]));
                errors++;
            } else cards.add(card.copy());
        }
        List<Long> prices = new ArrayList<>();
        for (ItemStack cst : cards) prices.add(PriceService.priceCd(cst));
        // file like a normal opening
        CardCollection col = CollectionService.playerData(p);
        col.packsOpened++;
        if (tier == 3) { col.godPacks++; CardAdvancements.grant(p, "god_pack"); }
        if (tier >= 2) CardAdvancements.grant(p, "semigod_pack");
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack cst : cards) copies.add(cst.copy());
        CardAdvancements.creditPull(p, cards, prices); // 1.3.5: noted as pulled BEFORE filing, so the set reward check sees them
        boolean toBinder = CollectionService.hasCardStorage(p) && CollectionService.store(p, copies);
        if (!toBinder) for (ItemStack cst : copies) p.getInventory().placeItemBackInInventory(cst);
        dev.tcgshop.collection.Titles.creditPulls(p, col, cards);
        CollectionService.dirty(p);
        // show
        p.sendSystemMessage(Component.translatable(toBinder ? "tcgshop.errorpacks.opened_binder" : "tcgshop.errorpacks.opened_inv", CardsKit.setName(set))
                .withStyle(ChatFormatting.GOLD));
        long best = 0;
        String bestName = "";
        for (int i = 0; i < cards.size(); i++) {
            ItemStack cst = cards.get(i);
            int e = CardExtras.misprint(cst);
            Rarity ra = Rarity.of(cst);
            Component line = Component.literal("  • ").withStyle(ChatFormatting.DARK_GRAY).append(cst.getHoverName().copy().withColor(ra.color & 0xFFFFFF))
                    .append(Component.literal("  " + PriceService.format(prices.get(i))).withStyle(ChatFormatting.GOLD));
            if (e >= 0) {
                line = Component.empty().append(line).append(Component.literal("  ")).append(Component.translatable("tcgshop.errorpacks.error_tag",
                        Component.translatable("tcgshop.misprint.type." + CardExtras.ERRORS[e]), CardExtras.mult(CardExtras.misprintMult(cst)))
                        .withColor(CardExtras.ERROR_COLOR & 0xFFFFFF).withStyle(ChatFormatting.BOLD));
                if (prices.get(i) > best) {
                    best = prices.get(i);
                    bestName = cst.getHoverName().getString();
                }
                if (c().announceErrors)
                    EmpireKit.broadcast(p.getServer(), Component.translatable("tcgshop.errorpacks.announce", p.getDisplayName(),
                            Component.translatable("tcgshop.misprint.type." + CardExtras.ERRORS[e]), cst.getHoverName(),
                            Component.literal(PriceService.format(prices.get(i))).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.RED));
            }
            p.sendSystemMessage(line);
        }
        var w = p.serverLevel();
        w.playSound(null, p.blockPosition(), TcgSounds.PACK_OPEN, SoundSource.PLAYERS, 1f, 0.9f);
        if (errors > 0) {
            w.playSound(null, p.blockPosition(), TcgSounds.CARD_LEGENDARY, SoundSource.PLAYERS, 1f, 0.8f);
            w.sendParticles(ParticleTypes.CRIMSON_SPORE, p.getX(), p.getY() + 1.2, p.getZ(), 60, 0.6, 0.6, 0.6, 0.02);
            w.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1.2, p.getZ(), 30, 0.5, 0.5, 0.5, 0.3);
        } else w.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.2, p.getZ(), 12, 0.4, 0.4, 0.4, 0.03);
        // spectators: the pack's cards, best first
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) idx.add(i);
        idx.sort((a, b) -> Long.compare(prices.get(b), prices.get(a)));
        List<ItemStack> show = new ArrayList<>();
        List<Long> showP = new ArrayList<>();
        for (int i : idx) { show.add(cards.get(i).copy()); showP.add(prices.get(i)); }
        PackSpectators.onDirectOpening(p, set, 1, tier == 3 ? 1 : 0, show, showP, "tcgshop.watch.premium");
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putInt("opened", d.getInt("opened") + 1);
        d.putInt("errors", d.getInt("errors") + errors);
        if (best > d.getLong("best")) {
            d.putLong("best", best);
            d.putString("bestName", bestName);
        }
        Empire.dirty(p.getServer());
        if (errors > 0) TcgShop.LOGGER.info("[errorpacks] {} pulled {} error card(s) from a premium pack of {}", p.getGameProfile().getName(), errors, set);
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putInt("bought", d.getInt("bought"));
        out.putInt("opened", d.getInt("opened"));
        out.putInt("errors", d.getInt("errors"));
        out.putLong("best", d.getLong("best"));
        out.putString("bestName", d.getString("bestName"));
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putDouble("chance", c().errorChancePerCard);
        out.putDouble("mult", c().premiumPackMult);
        out.putLong("min", c().premiumPackMin);
        ListTag types = new ListTag();
        double total = 0;
        for (double v : c().errorWeight) total += Math.max(0, v);
        for (int i = 0; i < CardExtras.ERRORS.length; i++) {
            CompoundTag t = new CompoundTag();
            t.putDouble("share", total <= 0 ? 0 : Math.max(0, c().errorWeight[i]) / total);
            t.putDouble("lo", c().errorMultMin[i]);
            t.putDouble("hi", c().errorMultMax[i]);
            t.putLong("flat", c().errorFlat[i]);
            types.add(t);
        }
        out.put("types", types);
        ListTag l = new ListTag();
        for (String set : CardsKit.sets(1)) {
            if (BoosterBox.isDeadSet(set)) continue;
            CompoundTag t = new CompoundTag();
            t.putString("set", set);
            t.putString("name", CardsKit.setName(set));
            t.putLong("price", premiumPrice(set));
            l.add(t);
        }
        out.put("sets", l);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"buy".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.errorpacks.name";
        if (!c().errorPacksEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            return;
        }
        String set = a.getString("set");
        int n = a.getInt("n") >= 5 ? 5 : 1;
        if (BoosterBox.isDeadSet(set)) return;
        long one = premiumPrice(set), price = EmpireKit.mul(one, n), seen = a.getLong("seen");
        if (price > EmpireKit.sat(seen, Math.max(1, seen / 50))) { // pack prices follow the market: 2 % tolerance
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, price, title)) return;
        p.getInventory().placeItemBackInInventory(packStack(set, n));
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putInt("bought", d.getInt("bought") + n);
        Empire.dirty(p.getServer());
        PhoneApps.notice(p, "success", title, "tcgshop.errorpacks.bought", String.valueOf(n), CardsKit.setName(set), PriceService.format(price));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.4f);
        Empire.send(p);
    }
}
