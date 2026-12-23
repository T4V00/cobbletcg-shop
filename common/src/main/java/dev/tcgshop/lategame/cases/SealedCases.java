package dev.tcgshop.lategame.cases;

import dev.masterball.api.card.Rarity;
import dev.masterball.api.pack.PackContents;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgSounds;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.CardCollection;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardItems;
import dev.tcgshop.lategame.cards.CardsKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.pack.PackOpener;
import dev.tcgshop.pack.PackSpectators;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.TcgBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 10) Sealed cases (Empire system "cases"). Once unlocked, the Empire app sells sealed cases of 6 or 12
 * booster boxes of any set that has booster boxes: price = boxes x today's box price (the market price the shop uses)
 * x casePriceMult; each case also holds caseToppers extra god packs (stored on the item when bought).
 * <p>
 * <b>Case opening</b> (right-click the case; a General Binder is needed, because thousands of cards go straight into
 * it): a staged show. Every caseBoxTicks one box is opened (PackOpener.openDirect, as with the Box-Opening Gloves: a
 * perfect cut, cards filed in the binder with the usual advancements, titles and pull announcements), then the
 * toppers one by one (each a god pack of the set). After every step the opener and every player within
 * {@link #SHOW_RADIUS} blocks see the box's best pull (action bar), with sounds and particles; spectators
 * (/tcgshop watch, PackSpectators) see the case's ten best pulls so far grow box by box. With announceCases the start
 * is announced to the server with a «Watch» button (only when the opener allows spectators). At the end the opener gets
 * a chat summary and the best pull is announced. Logging out pauses the opening; it goes on a few seconds after the
 * player comes back.
 * <p>
 * Save: Empire.data(player, "cases") = {bought, opened, best, bestName, session}. "session" is the opening in progress
 * ({@link Session#save}, version {@link #SESSION_VERSION}), written when it starts and after every box or topper and
 * removed when it finishes, so a crash, a restart or a logout never loses the boxes and toppers not opened yet.
 */
public final class SealedCases implements EmpireSystem {
    public static final String ID = "cases";
    public static final int[] BOXES = {6, 12};
    static final int SHOW_RADIUS = 24;

    static final int SESSION_VERSION = 1;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static final class Session {
        final UUID player;
        final String set;
        final int boxes, toppers;
        int done, toppersDone, packs, cards, god;
        long value, next;
        final List<ItemStack> best = new ArrayList<>();
        final List<Long> bestPrices = new ArrayList<>();

        Session(UUID player, String set, int boxes, int toppers) {
            this.player = player;
            this.set = set;
            this.boxes = boxes;
            this.toppers = toppers;
        }

        boolean finished() {
            return done >= boxes && toppersDone >= toppers;
        }

        CompoundTag save(HolderLookup.Provider lookup) {
            CompoundTag t = new CompoundTag();
            t.putInt("v", SESSION_VERSION);
            t.putString("set", set);
            t.putInt("boxes", boxes);
            t.putInt("toppers", toppers);
            t.putInt("done", done);
            t.putInt("toppersDone", toppersDone);
            t.putInt("packs", packs);
            t.putInt("cards", cards);
            t.putInt("god", god);
            t.putLong("value", value);
            ListTag bl = new ListTag();
            long[] bp = new long[best.size()];
            for (int i = 0; i < best.size(); i++) {
                bl.add(best.get(i).save(lookup));
                bp[i] = bestPrices.get(i);
            }
            t.put("best", bl);
            t.putLongArray("bestPrices", bp);
            return t;
        }

        static Session load(UUID player, CompoundTag t, HolderLookup.Provider lookup) {
            Session s = new Session(player, t.getString("set"), Math.max(0, Math.min(BOXES[BOXES.length - 1], t.getInt("boxes"))),
                    Math.max(0, Math.min(36, t.getInt("toppers"))));
            s.done = Math.max(0, t.getInt("done"));
            s.toppersDone = Math.max(0, t.getInt("toppersDone"));
            s.packs = t.getInt("packs");
            s.cards = t.getInt("cards");
            s.god = t.getInt("god");
            s.value = Math.max(0, t.getLong("value"));
            ListTag bl = t.getList("best", Tag.TAG_COMPOUND);
            long[] bp = t.getLongArray("bestPrices");
            for (int i = 0; i < bl.size() && i < bp.length; i++) {
                ItemStack st = ItemStack.parse(lookup, bl.getCompound(i)).orElse(ItemStack.EMPTY);
                if (st.isEmpty()) continue;
                s.best.add(st);
                s.bestPrices.add(bp[i]);
            }
            return s;
        }

        void merge(List<ItemStack> cs, List<Long> ps) {
            for (int i = 0; i < cs.size(); i++) {
                long pr = i < ps.size() ? ps.get(i) : PriceService.priceCd(cs.get(i));
                int at = 0;
                while (at < bestPrices.size() && bestPrices.get(at) >= pr) at++;
                if (at >= PackSpectators.DIRECT_BEST) continue;
                best.add(at, cs.get(i).copyWithCount(1));
                bestPrices.add(at, pr);
                while (best.size() > PackSpectators.DIRECT_BEST) {
                    best.remove(best.size() - 1);
                    bestPrices.remove(bestPrices.size() - 1);
                }
            }
        }
    }

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 34; }
    @Override public long defaultUnlockPrice() { return 300_000_000L; }
    @Override public String icon() { return "tcgshop:sealed_case_12"; }
    @Override public boolean enabled() { return c().casesEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(SealedCases::tick);
        // logging out pauses the opening (it is saved after every step); coming back resumes it
        PlayerEvents.LEAVE.register(p -> {
            Session s = SESSIONS.remove(p.getUUID());
            if (s != null) persist(p.getServer(), s, p.registryAccess());
        });
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> resume(p)));
        ServerEvents.STOPPED.register(s -> SESSIONS.clear());
    }

    // ---------------------------------------------------------------- buying

    static boolean hasBoxes(String set) {
        return BoosterBox.sold(set); // 1.6.0: real boxes only
    }

    static long boxPrice(String set) {
        return ShopServer.priceOf(BoosterBox.of(set), 1.0);
    }

    static long casePrice(String set, int size) {
        return EmpireKit.mul(EmpireKit.mul(boxPrice(set), BOXES[size]), c().casePriceMult[size]);
    }

    public static ItemStack caseStack(String set, int size, int toppers) {
        ItemStack st = new ItemStack(size == 0 ? CardItems.SEALED_CASE_6 : CardItems.SEALED_CASE_12);
        st.set(TcgBlocks.BOX_SET, set);
        st.set(CardItems.CASE_TOPPERS, toppers);
        return st;
    }

    // ---------------------------------------------------------------- opening

    /** Writes the opening in progress into the player's Empire data. */
    private static void persist(MinecraftServer server, Session s, HolderLookup.Provider lookup) {
        Empire.data(server, s.player, ID).put("session", s.save(lookup));
        Empire.dirty(server);
    }

    /** Resumes a saved opening (after a logout, a restart or a crash) a few seconds after the player joins. */
    private static void resume(ServerPlayer p) {
        if (p.hasDisconnected() || SESSIONS.containsKey(p.getUUID())) return;
        CompoundTag d = Empire.peekData(p.getServer(), p.getUUID(), ID);
        if (d == null || !d.contains("session", Tag.TAG_COMPOUND)) return;
        Session s = Session.load(p.getUUID(), d.getCompound("session"), p.registryAccess());
        if (s.set.isEmpty()) {
            d.remove("session");
            Empire.dirty(p.getServer());
            return;
        }
        s.next = p.getServer().getTickCount() + 100;
        SESSIONS.put(p.getUUID(), s);
        p.displayClientMessage(Component.translatable("tcgshop.cases.resume", CardsKit.setName(s.set), Math.max(0, s.boxes - s.done),
                Math.max(0, s.toppers - s.toppersDone)).withStyle(ChatFormatting.GOLD), false);
        TcgShop.LOGGER.info("[cases] {} resumes a {}-box case of {} ({} boxes done)", p.getGameProfile().getName(), s.boxes, s.set, s.done);
    }

    static void open(ServerPlayer p, InteractionHand hand, ItemStack st, SealedCaseItem item) {
        CompoundTag saved = Empire.peekData(p.getServer(), p.getUUID(), ID);
        if (SESSIONS.containsKey(p.getUUID()) || (saved != null && saved.contains("session", Tag.TAG_COMPOUND))) {
            p.displayClientMessage(Component.translatable("tcgshop.cases.busy").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        String set = SealedCaseItem.set(st);
        if (!hasBoxes(set)) {
            p.displayClientMessage(Component.translatable("tcgshop.cases.dead_set").withStyle(ChatFormatting.RED), false);
            return;
        }
        if (CollectionService.ownedBinderId(p) == null) {
            p.displayClientMessage(Component.translatable("tcgshop.cases.need_binder").withStyle(ChatFormatting.RED), false);
            return;
        }
        int toppers = item.toppers(st);
        st.shrink(1);
        Session s = new Session(p.getUUID(), set, item.boxes(), toppers);
        s.next = p.getServer().getTickCount() + 30;
        SESSIONS.put(p.getUUID(), s);
        persist(p.getServer(), s, p.registryAccess()); // the case item is gone: from now on the saved session holds its contents
        String setName = CardsKit.setName(set);
        p.level().playSound(null, p.blockPosition(), SoundEvents.CHEST_OPEN, SoundSource.PLAYERS, 1f, 0.6f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6f, 1.4f);
        p.displayClientMessage(Component.translatable("tcgshop.cases.start", s.boxes, setName, toppers).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        if (c().announceCases && PackSpectators.watchable(p)) {
            MutableComponent watch = Component.translatable("tcgshop.watch.button").withStyle(sty -> sty.withColor(ChatFormatting.GREEN).withBold(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop watch " + p.getGameProfile().getName()))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.watch.button_hint", p.getDisplayName()))));
            Component msg = Component.translatable("tcgshop.cases.announce", p.getDisplayName(), s.boxes, setName).withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal("  ")).append(watch);
            for (ServerPlayer o : p.getServer().getPlayerList().getPlayers()) if (o != p) o.displayClientMessage(msg, false);
        }
        TcgShop.LOGGER.info("[cases] {} opens a {}-box case of {}", p.getGameProfile().getName(), s.boxes, set);
    }

    private static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        long now = server.getTickCount();
        for (Session s : new ArrayList<>(SESSIONS.values())) {
            if (now < s.next) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(s.player);
            if (p == null) continue; // LEAVE pauses it (saved), JOIN resumes it
            s.next = now + Math.max(5, c().caseBoxTicks);
            if (s.finished()) finish(p, s);
            else step(p, s, true);
        }
    }

    /** Opens the next box (or topper). show = effects and messages. */
    private static void step(ServerPlayer p, Session s, boolean show) {
        List<ItemStack> cards;
        List<Long> prices;
        boolean topper = s.done >= s.boxes;
        int god;
        if (!topper) {
            PackOpener.DirectResult r = PackOpener.openDirect(p, s.set, BoosterBox.PACKS);
            s.done++;
            s.packs += r.packs();
            s.cards += r.cards();
            s.value = EmpireKit.sat(s.value, r.value());
            god = r.godPacks();
            cards = r.best();
            prices = r.bestPrices();
        } else {
            s.toppersDone++;
            cards = openTopper(p, s.set);
            prices = new ArrayList<>();
            for (ItemStack st : cards) prices.add(PriceService.priceCd(st));
            long v = 0;
            for (long pr : prices) v = EmpireKit.sat(v, pr);
            s.value = EmpireKit.sat(s.value, v);
            s.packs++;
            s.cards += cards.size();
            god = cards.isEmpty() ? 0 : 1;
        }
        s.god += god;
        s.merge(cards, prices);
        persist(p.getServer(), s, p.registryAccess());
        if (!show) return;
        int bi = 0;
        for (int i = 1; i < prices.size(); i++) if (prices.get(i) > prices.get(bi)) bi = i;
        Component line;
        if (cards.isEmpty()) line = Component.translatable(topper ? "tcgshop.cases.topper_empty" : "tcgshop.cases.box_empty", s.done, s.boxes);
        else {
            ItemStack b = cards.get(bi);
            Rarity ra = Rarity.of(b);
            Component name = b.getHoverName().copy().withColor(ra.color & 0xFFFFFF);
            Component pr = Component.literal(PriceService.format(prices.get(bi))).withStyle(ChatFormatting.GOLD);
            line = topper ? Component.translatable("tcgshop.cases.topper", s.toppersDone, s.toppers, name, pr).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
                    : Component.translatable("tcgshop.cases.box", s.done, s.boxes, name, pr).withStyle(ChatFormatting.AQUA);
        }
        var w = p.serverLevel();
        for (ServerPlayer o : w.players()) if (o == p || o.distanceToSqr(p) <= SHOW_RADIUS * SHOW_RADIUS) o.displayClientMessage(line, true);
        double x = p.getX(), y = p.getY() + 1.2, z = p.getZ();
        w.playSound(null, p.blockPosition(), TcgSounds.BOX_OPEN_ALL, SoundSource.PLAYERS, 0.9f, 0.9f + 0.02f * Math.min(12, s.done));
        w.sendParticles(ParticleTypes.END_ROD, x, y, z, 18, 0.6, 0.5, 0.6, 0.05);
        if (god > 0 || topper) {
            w.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y + 0.4, z, 50, 0.7, 0.7, 0.7, 0.35);
            w.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 1f, 1f);
        }
        PackSpectators.onDirectOpening(p, s.set, s.packs, s.god, s.best, s.bestPrices, "tcgshop.watch.case");
    }

    /** One topper: a god pack of the set, filed like any opened pack. */
    private static List<ItemStack> openTopper(ServerPlayer p, String set) {
        List<ItemStack> cards = new ArrayList<>(PackContents.open(set, 3, p.getRandom()));
        if (cards.isEmpty()) return cards;
        CardCollection col = CollectionService.playerData(p);
        col.packsOpened++;
        col.godPacks++;
        CardAdvancements.grant(p, "god_pack");
        CardAdvancements.grant(p, "semigod_pack");
        List<Long> prices = new ArrayList<>();
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack st : cards) {
            prices.add(PriceService.priceCd(st));
            copies.add(st.copy());
        }
        CardAdvancements.creditPull(p, cards, prices); // 1.3.5: noted as pulled BEFORE filing, so the set reward check sees them
        if (!CollectionService.store(p, copies)) for (ItemStack st : copies) p.getInventory().placeItemBackInInventory(st);
        dev.tcgshop.collection.Titles.creditPulls(p, col, cards);
        CollectionService.dirty(p);
        return cards;
    }

    private static void finish(ServerPlayer p, Session s) {
        SESSIONS.remove(s.player);
        MinecraftServer server = p.getServer();
        p.sendSystemMessage(Component.translatable("tcgshop.cases.done", s.boxes, CardsKit.setName(s.set), s.packs, s.cards, s.god,
                Component.literal(PriceService.format(s.value)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.AQUA));
        for (int i = 0; i < Math.min(5, s.best.size()); i++) {
            ItemStack b = s.best.get(i);
            p.sendSystemMessage(Component.literal("  " + (i + 1) + ". ").withStyle(ChatFormatting.GRAY).append(b.getHoverName().copy().withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("  " + PriceService.format(s.bestPrices.get(i))).withStyle(ChatFormatting.GOLD)));
        }
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        d.remove("session");
        d.putInt("opened", d.getInt("opened") + 1);
        if (!s.best.isEmpty() && s.bestPrices.get(0) > d.getLong("best")) {
            d.putLong("best", s.bestPrices.get(0));
            d.putString("bestName", s.best.get(0).getHoverName().getString());
        }
        Empire.dirty(server);
        if (c().announceCases && !s.best.isEmpty())
            EmpireKit.broadcast(server, Component.translatable("tcgshop.cases.announce_done", p.getDisplayName(), s.boxes, CardsKit.setName(s.set),
                    s.best.get(0).getHoverName(), Component.literal(PriceService.format(s.bestPrices.get(0))).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.LIGHT_PURPLE));
        p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
        TcgShop.LOGGER.info("[cases] {} opened a {}-box case of {}: {} cards, value {}", p.getGameProfile().getName(), s.boxes, s.set, s.cards, s.value);
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putInt("bought", d.getInt("bought"));
        out.putInt("opened", d.getInt("opened"));
        out.putLong("best", d.getLong("best"));
        out.putString("bestName", d.getString("bestName"));
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putIntArray("toppers", c().caseToppers.clone());
        out.putInt("ticks", c().caseBoxTicks);
        out.putBoolean("binder", CollectionService.ownedBinderId(p) != null);
        ListTag l = new ListTag();
        for (String set : CardsKit.sets(1)) {
            if (!hasBoxes(set)) continue;
            CompoundTag t = new CompoundTag();
            t.putString("set", set);
            t.putString("name", CardsKit.setName(set));
            t.putLong("box", boxPrice(set));
            t.putLong("p0", casePrice(set, 0));
            t.putLong("p1", casePrice(set, 1));
            l.add(t);
        }
        out.put("sets", l);
        // 1.7.0: the two vaults (Collector's Vault: a box or top product of every set; Pack Vault: a pack of every set)
        ListTag vl = new ListTag();
        for (boolean collectors : new boolean[]{true, false}) {
            ItemStack v = ShopServer.vaultStack(collectors);
            if (v.isEmpty()) continue;
            CompoundTag t = new CompoundTag();
            t.putBoolean("collectors", collectors);
            t.putString("item", (collectors ? ShopServer.COLLECTORS_VAULT_ID : ShopServer.PACK_VAULT_ID).toString());
            t.putLong("price", vaultPrice(collectors));
            vl.add(t);
        }
        out.put("vaults", vl);
    }

    /** 1.7.0: Empire price of a vault = its shop price (contents x 0.95, PriceService.vaultCd). */
    static long vaultPrice(boolean collectors) {
        return PriceService.vaultCd(collectors);
    }

    /** 1.7.0: op "buy_vault" {collectors, seen}: the end-game sink, charged from the Empire wallet like a case. */
    private void buyVault(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.cases.name";
        if (!c().casesEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        boolean collectors = a.getBoolean("collectors");
        ItemStack v = ShopServer.vaultStack(collectors);
        if (v.isEmpty()) return;
        long price = vaultPrice(collectors);
        long seen = a.getLong("seen");
        if (price > EmpireKit.sat(seen, Math.max(1, seen / 50))) { // same 2 % market tolerance as the cases
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, price, title)) return;
        p.getInventory().placeItemBackInInventory(v);
        PhoneApps.notice(p, "success", title, "tcgshop.cases.vault_bought", v.getHoverName().getString(), PriceService.format(price));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.2f);
        TcgShop.LOGGER.info("[cases] {} bought a {} for {}", p.getGameProfile().getName(), collectors ? "Collector's Vault" : "Pack Vault", price);
        Empire.send(p);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if ("buy_vault".equals(a.getString("op"))) { buyVault(p, a); return; } // 1.7.0
        if (!"buy".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.cases.name";
        if (!c().casesEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        String set = a.getString("set");
        int size = Math.max(0, Math.min(1, a.getInt("size")));
        if (!hasBoxes(set)) return;
        long price = casePrice(set, size);
        // the box price follows the market: accept the price seen if it moved by at most 2 %
        long seen = a.getLong("seen");
        if (price > EmpireKit.sat(seen, Math.max(1, seen / 50))) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, price, title)) return;
        int toppers = c().caseToppers[size];
        p.getInventory().placeItemBackInInventory(caseStack(set, size, toppers));
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putInt("bought", d.getInt("bought") + 1);
        Empire.dirty(p.getServer());
        PhoneApps.notice(p, "success", title, "tcgshop.cases.bought", String.valueOf(BOXES[size]), CardsKit.setName(set), PriceService.format(price));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.2f);
        TcgShop.LOGGER.info("[cases] {} bought a {}-box case of {} for {}", p.getGameProfile().getName(), BOXES[size], set, price);
        Empire.send(p);
    }
}
