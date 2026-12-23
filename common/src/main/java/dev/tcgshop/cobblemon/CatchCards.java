package dev.tcgshop.cobblemon;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.compat.CobblemonHooks;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 2.2.0 (misc, item 10): catching a Cobblemon Pokémon gives one random card of that species.
 * <p>
 * Pool: every card of the species ({@link MonTrades#cardsOf}: Official TCG and TCG Pocket), split by market value
 * ({@link PriceService#priceCd}) at {@link MonConfig#catchCardThreshold} (20,000): "low" below it, "high" at or above it with no
 * upper limit. Roll ({@link #roll}): with {@link MonConfig#catchCardHighChance} (1%; a shiny capture x
 * {@link MonConfig#catchCardShinyMult}) a uniform pick among the high cards when there are any; otherwise a low card weighted by
 * 1/sqrt(price + 100), so the cheap ones are the common outcome. 2.2.0 fix: a species with only high cards also follows
 * the 1% rule (a high card on the 1%, nothing on the other 99%); a species with no card gives nothing (an action-bar note
 * the first time only).
 * <p>
 * Delivery: the General / Personal Binder ({@link CollectionService#store}), else the inventory, else dropped at the feet.
 * Feedback: action bar (gold, a chat line and a sparkle for a high card). The first catch card marks the progress flag
 * "catch:card" and asks a professor call "catch_card_first" (both optional, in try blocks). Save data: overworld
 * "tcgshop_catch_cards" (cards per player, the "no card" note). Cobblemon events come from {@link CobblemonHooks} (reflection,
 * fail-soft); without Cobblemon {@link #register} does nothing.
 * <p>
 * 2.3.0 (shiny): with {@link MonConfig#catchCardShinyGuaranteed} (on by default) a shiny capture always gives a card and ignores
 * the cooldown. It is one of the species' shiny cards ({@link ShinyCards}) when there is any ({@link #pickShiny}: weighted like a
 * low card, so the cheaper shiny cards come more often but any can); otherwise a valuable card of the species
 * ({@link #pickValuable}: among the cards worth catchCardThreshold up to {@link MonConfig#catchCardShinyFallbackMaxCd}, weighted like
 * a low card; else the cheaper of the 3 most expensive). Both have their own chat + action-bar message and the big-card
 * celebration. With the toggle off a shiny capture uses the normal roll.
 */
public final class CatchCards {
    private CatchCards() {}

    private static boolean registered, active;
    /** Player -> server tick of the last catch card (catchCardCooldownTicks). */
    private static final Map<UUID, Integer> LAST = new HashMap<>();

    /** TcgShop init. Idempotent; a no-op without Cobblemon. */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        if (!Platform.INSTANCE.isModLoaded("cobblemon")) return;
        active = true;
        CobblemonHooks.register(); // idempotent (MonFeatures does it too)
        CobblemonHooks.onCapture(CatchCards::onCapture);
    }

    /** Is the capture listener installed (Cobblemon present)? */
    public static boolean active() {
        return active;
    }

    // ------------------------------------------------------------------ capture

    static void onCapture(CobblemonHooks.Capture c) {
        ServerPlayer p = c.player();
        if (p == null || p.isRemoved() || !MonConfig.INSTANCE.catchCards) return;
        try {
            ItemStack card = give(p, c.species(), c.shiny());
            if (c.shiny()) { // 2.3.0 (story phase 3): the partner hears about a shiny capture (and its shiny card)
                try {
                    dev.tcgshop.partners.PartnerReactions.onShiny(p, speciesName(c.species()), card.isEmpty() ? null : card.getHoverName(),
                            !card.isEmpty() && ShinyCards.isShiny(card.getItem()));
                } catch (Throwable ignored) {
                    // partners unavailable
                }
            }
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[mon] catch card for {} failed: {}", p.getGameProfile().getName(), t.toString());
        }
    }

    /** 2.3.0: what kind of catch card was given (the message and effects depend on it). */
    public enum Kind { NORMAL, SHINY, SHINY_VALUABLE }

    /** Rolls, delivers and announces one card of the species. Returns the card given (EMPTY = none). */
    public static ItemStack give(ServerPlayer p, String species, boolean shiny) {
        MonConfig cfg = MonConfig.INSTANCE;
        MinecraftServer server = p.getServer();
        int now = server.getTickCount();
        boolean guaranteed = shiny && cfg.catchCardShinyGuaranteed; // 2.3.0: a shiny capture always gives a card
        if (!guaranteed && cfg.catchCardCooldownTicks > 0) {
            Integer last = LAST.get(p.getUUID());
            if (last != null && now - last >= 0 && now - last < cfg.catchCardCooldownTicks) return ItemStack.EMPTY;
        }
        State st = State.get(server);
        List<Item> pool = MonTrades.cardsOf(species);
        if (pool.isEmpty()) {
            if (st.noteNone(p.getUUID()) || guaranteed) { // 2.3.0: a shiny capture always explains why there is no card
                p.displayClientMessage(Component.translatable("tcgshop.catch.none", speciesName(species)).withStyle(ChatFormatting.GRAY), true);
                st.setDirty();
            }
            return ItemStack.EMPTY;
        }
        long[] prices = new long[pool.size()];
        for (int i = 0; i < prices.length; i++) prices[i] = Math.max(0, PriceService.priceCd(new ItemStack(pool.get(i))));
        int pick;
        Kind kind = Kind.NORMAL;
        if (guaranteed) { // 2.3.0: a shiny card of the species, else a valuable one
            pick = pickShiny(prices, ShinyCards.flags(pool), p.getRandom());
            kind = Kind.SHINY;
            if (pick < 0) {
                pick = pickValuable(prices, cfg.catchCardThreshold, cfg.catchCardShinyFallbackMaxCd, p.getRandom());
                kind = Kind.SHINY_VALUABLE;
            }
        } else {
            double high = highChance(cfg.catchCardHighChance, shiny, cfg.catchCardShinyMult);
            pick = roll(prices, cfg.catchCardThreshold, high, p.getRandom());
        }
        if (pick < 0) { // 2.2.0: only expensive cards and the 1% missed: no card this time
            p.displayClientMessage(Component.translatable("tcgshop.catch.missed_high", speciesName(species)).withStyle(ChatFormatting.GRAY), true);
            return ItemStack.EMPTY;
        }
        ItemStack card = new ItemStack(pool.get(pick));
        long price = prices[pick];
        boolean big = price >= cfg.catchCardThreshold;
        LAST.put(p.getUUID(), now);

        Dest where = deliver(p, card.copy());
        int total = st.add(p.getUUID());
        st.setDirty();

        Component name = card.getHoverName();
        if (kind != Kind.NORMAL) { // 2.3.0: shiny capture messages (chat + action bar) and the big-card celebration with extra sparkle
            boolean shinyCard = kind == Kind.SHINY;
            ChatFormatting color = shinyCard ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD;
            Component money = Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD);
            String key = shinyCard ? "tcgshop.catch.got_shiny" : "tcgshop.catch.shiny_valuable";
            p.displayClientMessage(Component.translatable(key, speciesName(species), name, money).withStyle(color), true);
            p.displayClientMessage(Component.translatable(key + "_chat", speciesName(species), name, money)
                    .withStyle(color, ChatFormatting.BOLD), false);
            celebrate(p);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1f, 1.6f);
            p.serverLevel().sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 1.4, p.getZ(), 24, 0.6, 0.7, 0.6, 0.05);
        } else if (big) {
            Component money = Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD);
            p.displayClientMessage(Component.translatable("tcgshop.catch.got_big", speciesName(species), name, money)
                    .withStyle(ChatFormatting.GOLD), true);
            p.displayClientMessage(Component.translatable("tcgshop.catch.got_big_chat", speciesName(species), name, money)
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
            celebrate(p);
        } else {
            Component money = Component.literal(PriceService.format(price)).withStyle(ChatFormatting.YELLOW);
            p.displayClientMessage(Component.translatable("tcgshop.catch.got", speciesName(species), name, money)
                    .withStyle(ChatFormatting.AQUA), true);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.3f);
        }
        if (where == Dest.DROPPED)
            p.displayClientMessage(Component.translatable("tcgshop.catch.dropped").withStyle(ChatFormatting.YELLOW), false);
        if (total == 1) {
            p.displayClientMessage(Component.translatable("tcgshop.catch.first", speciesName(species)).withStyle(ChatFormatting.GREEN), false);
            try {
                dev.tcgshop.calls.Calls.request(p, "catch_card_first", 1);
            } catch (Throwable ignored) {
                // calls turned off or missing: the card is already given
            }
        }
        try {
            dev.tcgshop.progress.Progress.mark(p, "catch:card"); // idempotent
        } catch (Throwable ignored) {
            // progress turned off or missing
        }
        TcgShop.LOGGER.info("[mon] catch card for {} ({}{}): {} ({}{})", p.getGameProfile().getName(), species, shiny ? ", shiny" : "",
                BuiltInRegistries.ITEM.getKey(card.getItem()), PriceService.format(price),
                kind == Kind.SHINY ? ", shiny card" : kind == Kind.SHINY_VALUABLE ? ", no shiny card: valuable" : "");
        return card;
    }

    /** The big-card celebration (sounds and particles), also used by the 2.3.0 shiny captures. */
    private static void celebrate(ServerPlayer p) {
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.5f);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.2f);
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.2, p.getZ(), 18, 0.5, 0.6, 0.5, 0.03);
        p.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1.0, p.getZ(), 10, 0.5, 0.5, 0.5, 0.02);
    }

    /** Cobblemon species display name ("cobblemon.species.&lt;id&gt;.name"; the id as fallback text). */
    static Component speciesName(String species) {
        String id = MonProgress.norm(species);
        String fallback = id.isEmpty() ? "?" : Character.toUpperCase(id.charAt(0)) + id.substring(1);
        return Component.translatableWithFallback("cobblemon.species." + id + ".name", fallback);
    }

    // ------------------------------------------------------------------ delivery

    public enum Dest { BINDER, INVENTORY, DROPPED }

    /** Pure: where a catch card goes (binder first, then the inventory, then the ground). */
    public static Dest destination(boolean hasCardStorage, boolean inventoryRoom) {
        return hasCardStorage ? Dest.BINDER : inventoryRoom ? Dest.INVENTORY : Dest.DROPPED;
    }

    static Dest deliver(ServerPlayer p, ItemStack card) {
        Dest d = destination(CollectionService.hasCardStorage(p), p.getInventory().getFreeSlot() >= 0 || hasStackRoom(p, card));
        if (d == Dest.BINDER) {
            if (CollectionService.store(p, new ArrayList<>(List.of(card)))) return Dest.BINDER;
            d = destination(false, p.getInventory().getFreeSlot() >= 0 || hasStackRoom(p, card));
        }
        if (d == Dest.INVENTORY) {
            int left = CollectionService.giveToInventory(p, card);
            if (left <= 0) return Dest.INVENTORY;
            card = card.copyWithCount(left);
        }
        p.drop(card, false);
        return Dest.DROPPED;
    }

    private static boolean hasStackRoom(ServerPlayer p, ItemStack card) {
        for (ItemStack s : p.getInventory().items)
            if (ItemStack.isSameItemSameComponents(s, card) && s.getCount() < s.getMaxStackSize()) return true;
        return false;
    }

    // ------------------------------------------------------------------ roll (pure)

    /** The high-card chance for this capture: base, x shinyMult when shiny, at most 1. */
    public static double highChance(double base, boolean shiny, double shinyMult) {
        double c = Math.max(0, base) * (shiny ? Math.max(1, shinyMult) : 1);
        return Math.min(1, c);
    }

    /** Pick weight of a low card: cheaper cards come more often. */
    public static double lowWeight(long price) {
        return 1.0 / Math.sqrt(Math.max(0, price) + 100.0);
    }

    /**
     * Index of the card given, from the cards' prices: with highChance a uniform high card (price &ge; threshold) when there is
     * one, otherwise a low card weighted by {@link #lowWeight}; no cards, or only high cards and the chance missed = -1
     * (2.2.0: the high-card chance is never bypassed).
     */
    public static int roll(long[] prices, long threshold, double highChance, RandomSource r) {
        if (prices == null || prices.length == 0) return -1;
        List<Integer> low = new ArrayList<>(), high = new ArrayList<>();
        for (int i = 0; i < prices.length; i++) (prices[i] >= threshold ? high : low).add(i);
        if (!high.isEmpty() && r.nextDouble() < highChance) return high.get(r.nextInt(high.size()));
        if (!low.isEmpty()) {
            double sum = 0;
            for (int i : low) sum += lowWeight(prices[i]);
            double x = r.nextDouble() * sum;
            for (int i : low) {
                x -= lowWeight(prices[i]);
                if (x < 0) return i;
            }
            return low.get(low.size() - 1);
        }
        return -1; // 2.2.0: only high cards: the chance roll above is the only way to get one
    }

    /** 2.3.0: one of these card indexes, weighted by {@link #lowWeight} (cheaper cards more often); -1 = an empty list. */
    private static int weighted(long[] prices, List<Integer> idx, RandomSource r) {
        if (idx.isEmpty()) return -1;
        double sum = 0;
        for (int i : idx) sum += lowWeight(prices[i]);
        double x = r.nextDouble() * sum;
        for (int i : idx) {
            x -= lowWeight(prices[i]);
            if (x < 0) return i;
        }
        return idx.get(idx.size() - 1);
    }

    /**
     * 2.3.0: index of the shiny card given for a shiny capture: any card with {@code shiny[i]} set, weighted by {@link #lowWeight}
     * (the cheaper shiny cards come more often, the expensive ones can still come); -1 = the species has no shiny card.
     */
    public static int pickShiny(long[] prices, boolean[] shiny, RandomSource r) {
        if (prices == null || shiny == null) return -1;
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < Math.min(prices.length, shiny.length); i++) if (shiny[i]) idx.add(i);
        return weighted(prices, idx, r);
    }

    /** 2.3.0: how many of the most expensive cards {@link #pickValuable} chooses from when none reaches the threshold. */
    public static final int VALUABLE_TOP = 3;

    /**
     * 2.3.0: index of the valuable card given for a shiny capture of a species without shiny cards: among the cards worth
     * {@code threshold} up to {@code maxCd}, weighted by {@link #lowWeight} (2.3.0 balance: a capped, cheaper-first pick, so it
     * is never worth far more than a real shiny card). When none fits: the {@link #VALUABLE_TOP} most expensive cards,
     * cheapest first (those up to maxCd weighted by lowWeight; if all of them are above maxCd, the cheapest of them).
     * -1 = no cards.
     */
    public static int pickValuable(long[] prices, long threshold, long maxCd, RandomSource r) {
        if (prices == null || prices.length == 0) return -1;
        long cap = Math.max(threshold, maxCd);
        List<Integer> fit = new ArrayList<>();
        for (int i = 0; i < prices.length; i++) if (prices[i] >= threshold && prices[i] <= cap) fit.add(i);
        if (!fit.isEmpty()) return weighted(prices, fit, r);
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < prices.length; i++) all.add(i);
        all.sort((a, b) -> Long.compare(prices[b], prices[a])); // stable: equal prices keep their order
        List<Integer> top = all.subList(0, Math.min(VALUABLE_TOP, all.size()));
        List<Integer> under = new ArrayList<>();
        for (int i : top) if (prices[i] <= cap) under.add(i);
        return under.isEmpty() ? top.get(top.size() - 1) : weighted(prices, under, r);
    }

    // ------------------------------------------------------------------ save data

    /** Overworld SavedData "tcgshop_catch_cards": catch cards per player, and who saw the "no card" note. */
    public static final class State extends SavedData {
        private static final Factory<State> TYPE = new Factory<>(State::new, State::read, null);
        final Map<UUID, Integer> cards = new HashMap<>();
        final java.util.Set<UUID> noneNoted = new java.util.HashSet<>();

        public static State get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_catch_cards");
        }

        /** One more card for this player; returns the new total. */
        int add(UUID p) {
            return cards.merge(p, 1, Integer::sum);
        }

        public int count(UUID p) {
            return cards.getOrDefault(p, 0);
        }

        /** True the first time only (the "no card of this species" note). */
        boolean noteNone(UUID p) {
            return noneNoted.add(p);
        }

        @Override
        public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
            CompoundTag c = new CompoundTag();
            cards.forEach((u, n) -> c.putInt(u.toString(), n));
            nbt.put("cards", c);
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (UUID u : noneNoted) l.add(net.minecraft.nbt.NbtUtils.createUUID(u));
            nbt.put("none_noted", l);
            return nbt;
        }

        static State read(CompoundTag nbt, HolderLookup.Provider lookup) {
            State s = new State();
            CompoundTag c = nbt.getCompound("cards");
            for (String k : c.getAllKeys()) {
                try {
                    s.cards.put(UUID.fromString(k), Math.max(0, c.getInt(k)));
                } catch (IllegalArgumentException ignored) {
                    // a broken key: skipped
                }
            }
            for (net.minecraft.nbt.Tag t : nbt.getList("none_noted", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
                try {
                    s.noneNoted.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
                } catch (IllegalArgumentException ignored) {
                    // a broken entry: skipped
                }
            }
            return s;
        }
    }
}
