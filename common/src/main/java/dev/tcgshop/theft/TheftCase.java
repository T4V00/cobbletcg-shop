package dev.tcgshop.theft;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.world.npcshop.NpcShopState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): every open theft, keyed by its victim, plus the Wanted list. Generalizes the 1.0 beta 3
 * CollectorTheft state (same overworld data name, so old saves load: their UUID keys become collector victims).
 * <ul>
 *   <li>Victims: {@code "collector:<uuid>"} (a robbed Wandering Collector, rules in entity.CollectorTheft) or
 *       {@code "shop:<shopId>"} (a village card shop, rules here + ShopTheft + LcsGuards).</li>
 *   <li>The stolen card carries {@link #MARK}: the collector's UUID as before, or {@code "shop:<shopId>"}. While its case is
 *       open, or it was voided and not taken back yet, the card is "hot" (binders, displays, sales and trades refuse it).</li>
 *   <li>Shop outcomes ({@link #settle} is the pure data part, {@link #close} applies it to the world):
 *       ESCAPED = Wanted (wantedDays, banned from that shop, +20% prices at every LCS, guards attack on sight) + reputation
 *       loss of the thief's own shops; CAUGHT = card voided + fine of fineMultiplier x its value (wallet, then registers);
 *       GUARDS_DEFEATED = 3-day crime scene + 75% of the escape penalty; STOOD_DOWN (the guards lost Cobblemon battles) =
 *       Wanted only.</li>
 * </ul>
 * Time is the overworld game time. Everything here is cheap: a handful of map lookups, no per-tick scans.
 */
public final class TheftCase extends SavedData {
    private static final Factory<TheftCase> TYPE = new Factory<>(TheftCase::new, TheftCase::fromNbt, null);
    /** Same name as 1.0 beta 3's CollectorTheft state. */
    public static final String DATA_NAME = "tcgshop_collector_thefts";
    /** CUSTOM_DATA key on a stolen card (entity.CollectorTheft.MARK is the same string). */
    public static final String MARK = "tcgshop_stolen_from";
    public static final String COLLECTOR = "collector:", SHOP = "shop:";
    public static final long DAY = 24_000L;
    /** How long a voided theft is remembered to remove marked copies that show up later (7 Minecraft days). */
    public static final long VOID_KEEP = 7 * DAY;

    public enum Outcome { ESCAPED, CAUGHT, HUNTER_KILLED, GUARDS_DEFEATED, STOOD_DOWN }

    /** An open theft (a hunt in progress). */
    public static final class Case {
        public final String victim;
        public UUID thief;
        public String card = "";
        /** Market value of the stolen card when it was taken (shop fines use it). */
        public long value;
        public long start, lastSeen, lastNear;
        /** Dimension id of the victim (shops: where NpcShopState lives). */
        public String dim = "";
        public int follows, guardsKilled, guardsStood;
        public boolean reinforced;

        Case(String victim) { this.victim = victim; }

        public boolean isShop() { return victim.startsWith(SHOP); }

        @Nullable
        public String shopId() { return isShop() ? victim.substring(SHOP.length()) : null; }

        @Nullable
        public UUID collector() { return collectorOf(victim); }
    }

    /** The thief was caught: the stolen card must vanish wherever it turns up. */
    public static final class Voided {
        public UUID thief;
        public String card = "";
        public long time;
        /** A copy was already taken back or its value paid: later marked copies only lose the mark. */
        public boolean settled;
    }

    static final class WantedEntry {
        long until;
        final Map<String, Long> bans = new HashMap<>();
    }

    /** What closing a shop case does (pure data, see {@link #settle}). */
    public record Effects(Outcome outcome, String victim, UUID thief, String card, long value, String dim, int rep, int infamy,
                          long fine, int wantedDays, long crimeSceneUntil) {}

    final Map<String, Case> cases = new LinkedHashMap<>();
    final Map<String, Voided> voided = new HashMap<>();
    final Map<UUID, WantedEntry> wanted = new HashMap<>();
    /** Collector UUIDs with an open hunt (CollectorHunt reads it every tick: kept up to date, never rebuilt). */
    private final Set<UUID> collectorHunts = new HashSet<>();
    private final Set<UUID> collectorView = Collections.unmodifiableSet(collectorHunts);
    private int shopCases;

    public static TheftCase get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(TYPE, DATA_NAME);
    }

    // ------------------------------------------------------------------ names and marks

    public static String collectorVictim(UUID collector) { return COLLECTOR + collector; }

    public static String shopVictim(String shopId) { return SHOP + shopId; }

    @Nullable
    static UUID collectorOf(String victim) {
        if (!victim.startsWith(COLLECTOR)) return null;
        try { return UUID.fromString(victim.substring(COLLECTOR.length())); } catch (IllegalArgumentException e) { return null; }
    }

    /** The mark a card stolen from that victim carries (collector: its UUID, as in 1.0 beta 3; shop: the victim id). */
    public static String markFor(String victim) {
        return victim.startsWith(COLLECTOR) ? victim.substring(COLLECTOR.length()) : victim;
    }

    /** Victim of a mark (inverse of {@link #markFor}). */
    public static String victimOfMark(String mark) {
        return mark.startsWith(SHOP) ? mark : COLLECTOR + mark;
    }

    /** The mark on a card, or null. Common code (the client tooltip uses it too). */
    @Nullable
    public static String markOf(@Nullable ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        CustomData c = st.get(DataComponents.CUSTOM_DATA);
        if (c == null || !c.contains(MARK)) return null;
        String s = c.copyTag().getString(MARK);
        return s.isEmpty() ? null : s;
    }

    public static void mark(ItemStack st, String victim) {
        String m = markFor(victim);
        CustomData.update(DataComponents.CUSTOM_DATA, st, nbt -> nbt.putString(MARK, m));
    }

    public static void strip(ItemStack st) {
        CustomData.update(DataComponents.CUSTOM_DATA, st, nbt -> nbt.remove(MARK));
    }

    // ------------------------------------------------------------------ cases

    /** Marks the stack and opens the case (victim = collectorVictim / shopVictim). Replaces an older case of that victim. */
    public Case open(String victim, ServerPlayer thief, ItemStack stolen) {
        MinecraftServer server = thief.getServer();
        long now = server == null ? thief.level().getGameTime() : server.overworld().getGameTime();
        String card = labelOf(stolen); // 2.1.1: sealed products / packs / boxes get a label too (was "")
        long value = stolen.isEmpty() ? 0 : Math.max(0, dev.tcgshop.shop.CardSales.unitValue(stolen));
        Case c = openRaw(victim, thief.getUUID(), card, value, now, thief.level().dimension().location().toString());
        mark(stolen, victim);
        return c;
    }

    /** The data part of {@link #open} (selftest). */
    Case openRaw(String victim, UUID thief, String card, long value, long now, String dim) {
        Case c = new Case(victim);
        c.thief = thief;
        c.card = card == null ? "" : card;
        c.value = Math.max(0, value);
        c.start = c.lastSeen = c.lastNear = now;
        c.dim = dim == null ? "" : dim;
        put(c);
        setDirty();
        return c;
    }

    private void put(Case c) {
        Case old = cases.put(c.victim, c);
        if (old != null && old.isShop()) shopCases--;
        if (c.isShop()) shopCases++;
        UUID cid = c.collector();
        if (cid != null) collectorHunts.add(cid);
    }

    /** Removes a case without any outcome (the caller applies its own). */
    @Nullable
    public Case removeCase(String victim) {
        Case c = cases.remove(victim);
        if (c == null) return null;
        if (c.isShop()) shopCases--;
        UUID cid = c.collector();
        if (cid != null) collectorHunts.remove(cid);
        setDirty();
        return c;
    }

    @Nullable
    public Case get(String victim) { return cases.get(victim); }

    public List<Case> byThief(UUID thief) {
        List<Case> out = new ArrayList<>();
        for (Case c : cases.values()) if (c.thief.equals(thief)) out.add(c);
        return out;
    }

    public boolean hasShopCases() { return shopCases > 0; }

    /** Open shop cases (a copy, safe to close while iterating). */
    public List<Case> shopCases() {
        if (shopCases <= 0) return List.of();
        List<Case> out = new ArrayList<>();
        for (Case c : cases.values()) if (c.isShop()) out.add(c);
        return out;
    }

    /** Collector UUIDs with an open hunt (read-only live view). */
    public Set<UUID> collectorHunts() { return collectorView; }

    @Nullable
    public Voided voided(String victim) { return voided.get(victim); }

    public void putVoided(String victim, Voided v) {
        voided.put(victim, v);
        setDirty();
    }

    // ------------------------------------------------------------------ hot cards

    /** Is a card with this mark hot (open case, or voided and not taken back yet)? */
    public boolean isHotMark(String mark) {
        String victim = victimOfMark(mark);
        if (!victim.startsWith(SHOP) && collectorOf(victim) == null) return false; // a broken mark is never hot
        if (cases.containsKey(victim)) return true;
        Voided v = voided.get(victim);
        return v != null && !v.settled;
    }

    /** Server: is this card hot? (no server = assume the worst). Stale marks are not hot. */
    public static boolean isHot(@Nullable MinecraftServer s, ItemStack st) {
        String from = markOf(st);
        if (from == null) return false;
        if (s == null) return true;
        return get(s).isHotMark(from);
    }

    // ------------------------------------------------------------------ closing

    /**
     * Closes the victim's case with that outcome and applies it: penalties, voiding, fine, Wanted, crime scene, alarm off.
     * Collector victims follow the collector rules (entity.CollectorTheft); only ESCAPED makes sense there without the entity,
     * any other outcome just ends the hunt with the card kept.
     */
    public void close(MinecraftServer s, String victim, Outcome o) {
        Case c = cases.get(victim);
        if (c == null) return;
        if (!c.isShop()) {
            UUID cid = c.collector();
            if (o == Outcome.ESCAPED && cid != null) {
                dev.tcgshop.entity.CollectorTheft.settleEscapeById(s, cid);
                return;
            }
            removeCase(victim);
            ServerPlayer p = s.getPlayerList().getPlayer(c.thief);
            if (p != null) stripMarks(p, markFor(victim));
            return;
        }
        Effects e = settle(victim, o, s.overworld().getGameTime());
        if (e != null) apply(s, e);
    }

    /** Fine for a card of that value: value x mult, rounded, never negative, capped far below overflow. */
    public static long fine(long value, double mult) {
        if (value <= 0 || !(mult > 0)) return 0;
        double d = value * mult;
        return d >= 1e15 ? 1_000_000_000_000_000L : Math.round(d);
    }

    /**
     * The data part of closing a shop case (no world access; the selftest drives it): removes the case and records the
     * Wanted entry (escape, guards defeated, stood down) or the voided card (caught). Null if there is no such case.
     */
    @Nullable
    Effects settle(String victim, Outcome o, long now) {
        Case c = removeCase(victim);
        if (c == null) return null;
        TheftConfig cfg = TheftConfig.INSTANCE;
        int rep = 0, inf = 0, days = 0;
        long fine = 0, crime = 0;
        switch (o) {
            case ESCAPED -> {
                rep = cfg.escapeRepLoss;
                inf = cfg.escapeInfamy;
                days = cfg.wantedDays;
            }
            case CAUGHT -> {
                fine = fine(c.value, cfg.fineMultiplier);
                Voided v = new Voided();
                v.thief = c.thief;
                v.card = c.card;
                v.time = now;
                voided.put(victim, v);
            }
            case GUARDS_DEFEATED, HUNTER_KILLED -> {
                double f = cfg.guardsDefeatedPenaltyFactor;
                rep = (int) Math.round(cfg.escapeRepLoss * f);
                inf = (int) Math.round(cfg.escapeInfamy * f);
                days = (int) Math.ceil(cfg.wantedDays * f);
                crime = now + cfg.crimeSceneDays * DAY;
            }
            case STOOD_DOWN -> days = cfg.wantedDays;
        }
        if (days > 0) markWanted(c.thief, c.shopId(), days, now);
        setDirty();
        return new Effects(o == Outcome.HUNTER_KILLED ? Outcome.GUARDS_DEFEATED : o, victim, c.thief, c.card, c.value, c.dim,
                Math.max(0, Math.min(100, rep)), Math.max(0, Math.min(100, inf)), fine, days, crime);
    }

    private void apply(MinecraftServer s, Effects e) {
        String shopId = e.victim().substring(SHOP.length());
        ServerLevel w = level(s, e.dim());
        if (w != null) {
            try {
                NpcShopState st = NpcShopState.get(w);
                st.clearAlarm(shopId);
                if (e.crimeSceneUntil() > 0) st.setCrimeScene(shopId, e.crimeSceneUntil());
            } catch (Throwable t) {
                dev.tcgshop.TcgShop.LOGGER.warn("[theft] shop {} state: {}", shopId, t.toString());
            }
        }
        LcsGuards.caseClosed(s, e.victim(), w);
        boolean any = (e.rep() > 0 || e.infamy() > 0) && penalize(s, e.thief(), e.rep(), e.infamy());
        ServerPlayer p = s.getPlayerList().getPlayer(e.thief());
        Component card = cardName(e.card());
        String mark = markFor(e.victim());
        switch (e.outcome()) {
            case CAUGHT -> {
                if (p != null) {
                    boolean back = confiscate(p, mark);
                    Voided v = voided.get(e.victim());
                    if (v != null && back) { v.settled = true; setDirty(); }
                    // 1.9.0: card not found on them (hidden, handed over): they pay its value on top of the fine
                    long due = e.fine() + (back ? 0 : e.value());
                    long[] paid = charge(s, p, due);
                    p.displayClientMessage(Component.translatable("tcgshop.theft.caught", card, money(paid[0] + paid[1]), money(due))
                            .withStyle(ChatFormatting.RED), false);
                }
                PhoneMessages.send(s, e.thief(), "tcgshop.theft.msg.sender", Component.translatable("tcgshop.theft.msg.caught", card, money(e.fine())), false);
            }
            case ESCAPED, GUARDS_DEFEATED, STOOD_DOWN -> {
                String key = switch (e.outcome()) {
                    case ESCAPED -> "tcgshop.theft.escaped";
                    case GUARDS_DEFEATED -> "tcgshop.theft.crime_scene";
                    default -> "tcgshop.theft.stood_down";
                };
                if (p != null) {
                    stripMarks(p, mark);
                    p.displayClientMessage(Component.translatable(key, card, e.wantedDays(), e.rep()).withStyle(ChatFormatting.GOLD), false);
                    CardAdvancements.grant(p, "lcs_wanted");
                    if (any) ShopServer.syncZones(p);
                }
                PhoneMessages.send(s, e.thief(), "tcgshop.theft.msg.sender", Component.translatable("tcgshop.theft.msg.wanted", e.wantedDays()), false);
            }
            default -> { }
        }
    }

    @Nullable
    static ServerLevel level(MinecraftServer s, String dim) {
        if (dim == null || dim.isEmpty()) return s.overworld();
        ResourceLocation id = ResourceLocation.tryParse(dim);
        if (id == null) return null;
        return s.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    // ------------------------------------------------------------------ Wanted (static API in Wanted)

    void markWanted(UUID p, @Nullable String shopId, int days, long now) {
        if (days <= 0) return;
        WantedEntry w = wanted.computeIfAbsent(p, k -> new WantedEntry());
        long until = now + days * DAY;
        w.until = Math.max(w.until, until);
        if (shopId != null) w.bans.merge(shopId, until, Math::max);
        setDirty();
    }

    long wantedUntilAt(UUID p, long now) {
        WantedEntry w = wanted.get(p);
        return w != null && w.until > now ? w.until : 0;
    }

    boolean isBannedAt(UUID p, String shopId, long now) {
        WantedEntry w = wanted.get(p);
        if (w == null) return false;
        Long b = w.bans.get(shopId);
        return b != null && b > now;
    }

    /** Drops expired Wanted entries and bans. */
    boolean expireWanted(long now) {
        boolean changed = false;
        var it = wanted.values().iterator();
        while (it.hasNext()) {
            WantedEntry w = it.next();
            if (w.bans.values().removeIf(b -> b <= now)) changed = true;
            if (w.until <= now && w.bans.isEmpty()) {
                it.remove();
                changed = true;
            }
        }
        if (changed) setDirty();
        return changed;
    }

    // ------------------------------------------------------------------ housekeeping (CollectorTheft's 5-second tick)

    /** Old voided records go, voided cards that show up are taken, Wanted entries expire. */
    public void housekeeping(MinecraftServer s, long now) {
        // 1.9.0: a shop's voided card is remembered until a copy is taken back (it stays hot, never goes clean after 7 days)
        if (voided.entrySet().removeIf(en -> now < en.getValue().time
                || now - en.getValue().time > VOID_KEEP && (en.getValue().settled || !en.getKey().startsWith(SHOP)))) setDirty();
        for (Voided v : voided.values()) {
            if (v.settled) continue;
            ServerPlayer p = s.getPlayerList().getPlayer(v.thief);
            if (p != null) scanMarks(p);
        }
        if (!wanted.isEmpty()) expireWanted(now);
    }

    public boolean idle() { return cases.isEmpty() && voided.isEmpty() && wanted.isEmpty(); }

    // ------------------------------------------------------------------ the card (shared by collector and shop thefts)

    /** Removes every copy with that mark from the inventory, ender chest, cursor and the items dropped around the player. */
    public static boolean confiscate(ServerPlayer p, String mark) {
        boolean found = removeMarked(p.getInventory(), mark, true) | removeMarked(p.getEnderChestInventory(), mark, true);
        if (mark.equals(markOf(p.containerMenu.getCarried()))) {
            p.containerMenu.setCarried(ItemStack.EMPTY);
            found = true;
        } else if (nested(p.containerMenu.getCarried(), in -> mark.equals(markOf(in)) ? 1 : 0)) found = true;
        for (ItemEntity ie : p.serverLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(8),
                ie -> mark.equals(markOf(ie.getItem())) || ie.getItem().has(DataComponents.CONTAINER) || ie.getItem().has(DataComponents.BUNDLE_CONTENTS))) {
            if (mark.equals(markOf(ie.getItem()))) {
                ie.discard();
                found = true;
            } else if (nested(ie.getItem(), in -> mark.equals(markOf(in)) ? 1 : 0)) found = true; // 1.9.0: a dropped shulker / bundle
        }
        return found;
    }

    /** Removes (remove = true) or un-marks every card with that mark in an inventory. */
    public static boolean removeMarked(Container inv, String mark, boolean remove) {
        boolean any = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            // 1.9.0: also inside shulker boxes and bundles carried in that inventory
            if (nested(s, in -> mark.equals(markOf(in)) ? (remove ? 1 : 2) : 0)) { inv.setChanged(); any = true; }
            if (!mark.equals(markOf(s))) continue;
            if (remove) inv.setItem(i, ItemStack.EMPTY);
            else strip(s);
            inv.setChanged();
            any = true;
        }
        return any;
    }

    /**
     * 1.9.0: applies `verdict` to every stack inside a container item (shulker box CONTAINER) or a bundle
     * (BUNDLE_CONTENTS): 0 = keep, 1 = remove, 2 = strip the mark. Rewrites the component when anything changed.
     */
    static boolean nested(ItemStack holder, java.util.function.ToIntFunction<ItemStack> verdict) {
        if (holder == null || holder.isEmpty()) return false;
        boolean changed = false;
        net.minecraft.world.item.component.ItemContainerContents cc = holder.get(DataComponents.CONTAINER);
        if (cc != null) {
            List<ItemStack> items = new ArrayList<>();
            cc.stream().forEach(it -> items.add(it.copy()));
            boolean any = false;
            for (int i = 0; i < items.size(); i++) {
                ItemStack in = items.get(i);
                if (in.isEmpty()) continue;
                int v = verdict.applyAsInt(in);
                if (v == 1) { items.set(i, ItemStack.EMPTY); any = true; }
                else if (v == 2) { strip(in); any = true; }
            }
            if (any) {
                holder.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(items));
                changed = true;
            }
        }
        net.minecraft.world.item.component.BundleContents bc = holder.get(DataComponents.BUNDLE_CONTENTS);
        if (bc != null && !bc.isEmpty()) {
            List<ItemStack> items = new ArrayList<>();
            boolean any = false;
            for (ItemStack in : bc.itemsCopy()) {
                int v = in.isEmpty() ? 0 : verdict.applyAsInt(in);
                if (v == 1) { any = true; continue; }
                if (v == 2) { strip(in); any = true; }
                items.add(in);
            }
            if (any) {
                holder.set(DataComponents.BUNDLE_CONTENTS, new net.minecraft.world.item.component.BundleContents(items));
                changed = true;
            }
        }
        return changed;
    }

    /** The theft is settled in the thief's favour: the card is theirs for good (no mark, stacks normally again). */
    public static void stripMarks(ServerPlayer p, String mark) {
        removeMarked(p.getInventory(), mark, false);
        removeMarked(p.getEnderChestInventory(), mark, false);
        ItemStack cur = p.containerMenu.getCarried();
        if (mark.equals(markOf(cur))) strip(cur);
        else nested(cur, in -> mark.equals(markOf(in)) ? 2 : 0); // 1.9.0
    }

    /**
     * Checks the marks in a player's inventory and ender chest: cards of an open case keep it, cards of a voided theft
     * vanish (or only lose the mark if a copy was already taken back), any other mark is stale and is removed.
     */
    public static void scanMarks(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        if (server == null) return;
        TheftCase st = get(server);
        boolean took = false, tookShop = false;
        boolean[] tookNested = {false, false};
        for (Container inv : List.<Container>of(p.getInventory(), p.getEnderChestInventory())) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                // 1.9.0: marked cards hidden in a shulker box or bundle get the same treatment
                if (nested(s, in -> st.verdict(in, tookNested))) inv.setChanged();
                String from = markOf(s);
                if (from == null) continue;
                String victim = victimOfMark(from);
                if (!victim.startsWith(SHOP) && collectorOf(victim) == null) { strip(s); inv.setChanged(); continue; }
                if (st.cases.containsKey(victim)) continue;
                Voided v = st.voided.get(victim);
                if (v != null && !v.settled) {
                    inv.setItem(i, ItemStack.EMPTY);
                    v.settled = true;
                    st.setDirty();
                    if (victim.startsWith(SHOP)) tookShop = true;
                    else took = true;
                } else strip(s);
                inv.setChanged();
            }
        }
        took |= tookNested[0];
        tookShop |= tookNested[1];
        if (took) p.displayClientMessage(Component.translatable("tcgshop.collector_theft.vanished").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
        if (tookShop) p.displayClientMessage(Component.translatable("tcgshop.theft.vanished").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
    }

    /** 1.9.0: scanMarks' rule for one (nested) stack: 0 keep, 1 take (voided; settles it), 2 strip. took = {collector, shop}. */
    private int verdict(ItemStack s, boolean[] took) {
        String from = markOf(s);
        if (from == null) return 0;
        String victim = victimOfMark(from);
        if (!victim.startsWith(SHOP) && collectorOf(victim) == null) return 2;
        if (cases.containsKey(victim)) return 0;
        Voided v = voided.get(victim);
        if (v != null && !v.settled) {
            v.settled = true;
            setDirty();
            took[victim.startsWith(SHOP) ? 1 : 0] = true;
            return 1;
        }
        return 2;
    }

    /**
     * Takes up to `amount` from the player: CobbleDollars first, then the registers of their shops. Returns
     * {fromWallet, fromShops}.
     */
    public static long[] charge(MinecraftServer server, ServerPlayer p, long amount) {
        if (amount <= 0) return new long[]{0, 0};
        long fromWallet = 0;
        if (dev.tcgshop.economy.CobbleDollarsBridge.isAvailable()) {
            long take = Math.min(amount, Math.max(0, dev.tcgshop.economy.CobbleDollarsBridge.getBalance(p)));
            if (take > 0 && dev.tcgshop.economy.CobbleDollarsBridge.tryCharge(p, take)) fromWallet = take;
        }
        long fromShops = fromWallet < amount ? takeFromRegisters(server, p.getUUID(), amount - fromWallet) : 0;
        if (fromShops > 0) ShopServer.syncZones(p);
        return new long[]{fromWallet, fromShops};
    }

    /** Takes up to `want` from the registers (zone balance) of the shops that player owns. Returns how much it took. */
    public static long takeFromRegisters(MinecraftServer server, UUID owner, long want) {
        long got = 0;
        for (ServerLevel sw : server.getAllLevels()) {
            if (got >= want) break;
            ShopZones zs = ShopZones.get(sw);
            boolean dirty = false;
            for (ShopZones.Zone z : zs.allAndDormant()) {
                if (got >= want) break;
                if (!z.owner.equals(owner) || z.balance <= 0) continue;
                long take = Math.min(z.balance, want - got);
                z.balance -= take;
                got += take;
                dirty = true;
            }
            if (dirty) zs.setDirty();
        }
        return got;
    }

    /**
     * Sudden drop of every shop the player owns (any dimension, dormant too): reputation points now and infamy. Works
     * offline. Returns whether they own any shop.
     */
    public static boolean penalize(MinecraftServer server, UUID owner, int rep, int infamy) {
        boolean any = false;
        for (ServerLevel sw : server.getAllLevels()) {
            ShopZones zs = ShopZones.get(sw);
            for (ShopZones.Zone z : zs.allAndDormant()) {
                if (!z.owner.equals(owner)) continue;
                double cur = z.repExact < 0 ? z.reputation : z.repExact;
                z.repExact = Math.max(0, cur - rep);
                z.reputation = (int) Math.round(z.repExact);
                z.infamy = Math.min(100, z.infamy + infamy);
                zs.setDirty();
                any = true;
            }
        }
        return any;
    }

    /**
     * 2.1.1: what a case remembers of the stolen stack: a card's id (as before), "sealed:&lt;kind&gt;:&lt;set&gt;" for a
     * sealed product, "box:&lt;set&gt;" for a booster box, "item:&lt;registry id&gt;" for anything else (packs, promos...).
     */
    public static String labelOf(@Nullable ItemStack st) {
        if (st == null || st.isEmpty()) return "";
        if (CardInfo.isCard(st)) return CardInfo.id(st).toString();
        try {
            if (dev.tcgshop.shop.sealed.SealedProducts.is(st)) {
                var k = dev.tcgshop.shop.sealed.SealedProducts.kind(st);
                String set = dev.tcgshop.shop.sealed.SealedProducts.set(st);
                if (k != null && set != null) return "sealed:" + k.key + ":" + set;
            }
            if (st.is(dev.tcgshop.shop.TcgBlocks.BOOSTER_BOX_ITEM)) return "box:" + st.getOrDefault(dev.tcgshop.shop.TcgBlocks.BOX_SET, "mew151");
        } catch (Throwable ignored) {
        }
        return "item:" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem());
    }

    /** 2.1.1: one unit of what a {@link #labelOf} label names (EMPTY if it no longer resolves). Cards: BinderSlots. */
    public static ItemStack stackOfLabel(@Nullable String id) {
        if (id == null || id.isEmpty()) return ItemStack.EMPTY;
        try {
            if (id.startsWith("sealed:")) {
                String[] p = id.split(":", 3);
                var k = p.length < 3 ? null : dev.tcgshop.shop.sealed.SealedKind.byKey(p[1]);
                return k == null ? ItemStack.EMPTY : dev.tcgshop.shop.sealed.SealedProducts.of(k, p[2]);
            }
            if (id.startsWith("box:")) return dev.tcgshop.shop.BoosterBox.of(id.substring(4));
            if (id.startsWith("item:")) {
                ResourceLocation rl = ResourceLocation.tryParse(id.substring(5));
                return rl == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl) ? ItemStack.EMPTY
                        : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl));
            }
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
        return BinderSlots.stackFor(id, 1);
    }

    public static Component cardName(@Nullable String id) {
        ItemStack s = stackOfLabel(id); // 2.1.1: also sealed products, packs and boxes
        return s.isEmpty() ? Component.literal(id == null || id.isEmpty() ? "?" : id) : s.getHoverName();
    }

    public static Component money(long v) {
        return Component.literal(dev.tcgshop.pricing.PriceService.format(v)).withStyle(ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------------ persistence

    /** Old (1.0 beta 3..1.8) keys are bare collector UUIDs. */
    @Nullable
    private static String victimKey(String k) {
        if (k.startsWith(SHOP)) return k.length() > SHOP.length() ? k : null;
        String v = k.startsWith(COLLECTOR) ? k : COLLECTOR + k;
        return collectorOf(v) == null ? null : v;
    }

    static TheftCase fromNbt(CompoundTag nbt, @Nullable HolderLookup.Provider lookup) {
        TheftCase s = new TheftCase();
        CompoundTag hs = nbt.getCompound("hunts");
        for (String k : hs.getAllKeys()) {
            CompoundTag c = hs.getCompound(k);
            String victim = victimKey(k);
            if (victim == null || !c.hasUUID("thief")) continue;
            Case h = new Case(victim);
            h.thief = c.getUUID("thief");
            h.card = c.getString("card");
            h.start = c.getLong("start");
            h.lastSeen = c.getLong("last_seen");
            h.lastNear = c.contains("last_near") ? c.getLong("last_near") : h.lastSeen;
            h.value = c.getLong("value");
            h.dim = c.getString("dim");
            h.follows = c.getInt("follows");
            h.guardsKilled = c.getInt("killed");
            h.guardsStood = c.getInt("stood");
            h.reinforced = c.getBoolean("reinforced");
            s.put(h);
        }
        CompoundTag vs = nbt.getCompound("voided");
        for (String k : vs.getAllKeys()) {
            CompoundTag c = vs.getCompound(k);
            String victim = victimKey(k);
            if (victim == null || !c.hasUUID("thief")) continue;
            Voided v = new Voided();
            v.thief = c.getUUID("thief");
            v.card = c.getString("card");
            v.time = c.getLong("time");
            v.settled = c.getBoolean("settled");
            s.voided.put(victim, v);
        }
        CompoundTag ws = nbt.getCompound("wanted");
        for (String k : ws.getAllKeys()) {
            try {
                CompoundTag c = ws.getCompound(k);
                WantedEntry w = new WantedEntry();
                w.until = c.getLong("until");
                CompoundTag b = c.getCompound("bans");
                for (String id : b.getAllKeys()) w.bans.put(id, b.getLong(id));
                s.wanted.put(UUID.fromString(k), w);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag hs = new CompoundTag();
        cases.forEach((id, h) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("thief", h.thief);
            c.putString("card", h.card);
            c.putLong("start", h.start);
            c.putLong("last_seen", h.lastSeen);
            if (h.isShop()) { // 1.9.0 keys (collector hunts keep the old layout)
                c.putLong("last_near", h.lastNear);
                c.putLong("value", h.value);
                c.putString("dim", h.dim);
                c.putInt("follows", h.follows);
                c.putInt("killed", h.guardsKilled);
                c.putInt("stood", h.guardsStood);
                c.putBoolean("reinforced", h.reinforced);
            }
            // collector hunts keep their bare UUID key, so an older build still reads them
            hs.put(h.isShop() ? id : markFor(id), c);
        });
        nbt.put("hunts", hs);
        CompoundTag vs = new CompoundTag();
        voided.forEach((id, v) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("thief", v.thief);
            c.putString("card", v.card);
            c.putLong("time", v.time);
            c.putBoolean("settled", v.settled);
            vs.put(id.startsWith(SHOP) ? id : markFor(id), c);
        });
        nbt.put("voided", vs);
        CompoundTag ws = new CompoundTag();
        wanted.forEach((u, w) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("until", w.until);
            CompoundTag b = new CompoundTag();
            w.bans.forEach(b::putLong);
            c.put("bans", b);
            ws.put(u.toString(), c);
        });
        nbt.put("wanted", ws);
        return nbt;
    }

    /** Selftest: a detached copy through save + load. */
    TheftCase roundTrip(HolderLookup.Provider lookup) {
        return fromNbt(save(new CompoundTag(), lookup), lookup);
    }

    static long now(MinecraftServer s) { return s.overworld().getGameTime(); }
}
