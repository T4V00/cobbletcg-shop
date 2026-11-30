package dev.tcgshop.lategame.bounty;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardItems;
import dev.tcgshop.lategame.cards.CardsKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 63) Bounty board (Empire system "bounties"). Once unlocked, a player posts bounties for cards (same
 * targets as the pop bounties: held card, wishlist, missing top cards) with a minimum grade (any copy, 9.0, 9.5 or 10)
 * and a reward of bountyRewardMults x the card's market value at that grade. The reward is taken from the wallet when
 * posting, plus a posting fee (bountyPostFeeShare of it, at least bountyPostFeeMin, not refunded).
 * <p>
 * Who fills them:
 * <ul>
 *   <li><b>Players</b>: any player (Empire or not) right-clicks any Bounty Board block, sees every open bounty of the
 *       server and delivers a matching card from their inventory (that card, at the grade asked or better; any print;
 *       not damaged, not stolen). They get the reward at once; the card goes to the poster's claims box. Nobody can fill
 *       their own bounty.</li>
 *   <li><b>NPC hunters</b>: every in-game day each open bounty has bountyNpcChance x multiple^3 chance (at most
 *       bountyNpcMaxChance) of being filled by an NPC, who brings a copy (a fresh CobbleGrade slab at the grade asked or
 *       better, or a standard copy for "any copy") and takes the reward.</li>
 * </ul>
 * After bountyDays a bounty expires and the reward is owed back (paid when the poster is online); a bounty can also be
 * cancelled from the panel (reward back, fee kept). Bounty Board blocks are bought in the panel for bountyBoardPrice.
 * <p>
 * Save: Empire.data(player, "bounties") = {day, n, name, open:[{id, card, name, grade, mult, reward, left}], claims,
 * owed, posted, npc, players, expired}.
 */
public final class BountyBoard implements EmpireSystem {
    public static final String ID = "bounties";
    public static final int[] GRADES = {0, 90, 95, 100};
    /** Board a player opened last (deliveries are only accepted near it). */
    private static final Map<UUID, BlockPos> OPENED = new HashMap<>();

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 40; }
    @Override public long defaultUnlockPrice() { return 250_000_000L; }
    @Override public String icon() { return "tcgshop:bounty_board"; }
    @Override public boolean enabled() { return c().bountiesEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> {
            if (s.getTickCount() % 200 == 167) tick(s);
        });
        PlayerEvents.LEAVE.register(p -> OPENED.remove(p.getUUID()));
        ServerEvents.STOPPED.register(s -> OPENED.clear());
    }

    @Override
    public void onUnlock(ServerPlayer player) {
        CompoundTag d = Empire.data(player.getServer(), player.getUUID(), ID);
        d.putLong("day", EmpireKit.today(player.getServer()));
        d.putString("name", player.getGameProfile().getName());
        Empire.dirty(player.getServer());
    }

    static double npcChance(double mult) {
        return Math.min(c().bountyNpcMaxChance, c().bountyNpcChance * mult * mult * mult);
    }

    private static void tick(MinecraftServer server) {
        long today = EmpireKit.today(server);
        RandomSource r = server.overworld().getRandom();
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null && CardsKit.payOwed(p, d)) Empire.dirty(server);
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(server);
            ListTag open = d.getList("open", Tag.TAG_COMPOUND);
            for (int k = 0; k < days; k++) {
                for (int i = open.size() - 1; i >= 0; i--) {
                    CompoundTag b = open.getCompound(i);
                    if (r.nextDouble() < npcChance(b.getDouble("mult"))) {
                        String card = b.getString("card");
                        int g = b.getInt("grade");
                        ItemStack got = g > 0 ? CardsKit.scoutSlab(server, card, g, r) : CardsKit.stack(card);
                        if (!got.isEmpty()) {
                            CardsKit.addClaim(d, got, server.registryAccess());
                            EmpireKit.addCost(server, uuid, b.getLong("reward"));
                            d.putInt("npc", d.getInt("npc") + 1);
                            EmpireKit.message(server, uuid, Component.translatable("tcgshop.bounty.npc_filled", got.getHoverName(), PriceService.format(b.getLong("reward"))));
                            open.remove(i);
                            continue;
                        }
                    }
                    int left = b.getInt("left") - 1;
                    b.putInt("left", left);
                    if (left <= 0) {
                        d.putLong("owed", EmpireKit.sat(d.getLong("owed"), b.getLong("reward")));
                        d.putInt("expired", d.getInt("expired") + 1);
                        EmpireKit.message(server, uuid, Component.translatable("tcgshop.bounty.expired", b.getString("name"), PriceService.format(b.getLong("reward"))));
                        open.remove(i);
                    }
                }
            }
            d.put("open", open);
            if (p != null) CardsKit.payOwed(p, d);
        });
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        if (d == null) return 0;
        long v = EmpireKit.sat(d.getLong("owed"), CardsKit.claimsValue(server, d));
        ListTag open = d.getList("open", Tag.TAG_COMPOUND);
        for (int i = 0; i < open.size(); i++) v = EmpireKit.sat(v, open.getCompound(i).getLong("reward"));
        return v;
    }

    static long fee(long reward) {
        return Math.max(c().bountyPostFeeMin, EmpireKit.mul(reward, c().bountyPostFeeShare));
    }

    // ---------------------------------------------------------------- Empire panel

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        ListTag targets = CardsKit.targets(p, 24);
        for (int i = 0; i < targets.size(); i++) {
            CompoundTag t = targets.getCompound(i);
            long[] v = new long[GRADES.length];
            for (int g = 0; g < GRADES.length; g++) v[g] = CardsKit.value(t.getString("id"), GRADES[g]);
            t.putLongArray("v", v);
        }
        out.put("targets", targets);
        ListTag mults = new ListTag();
        for (double m : c().bountyRewardMults) mults.add(net.minecraft.nbt.DoubleTag.valueOf(m));
        out.put("mults", mults);
        ListTag open = d.getList("open", Tag.TAG_COMPOUND).copy();
        for (int i = 0; i < open.size(); i++) open.getCompound(i).putDouble("npc", npcChance(open.getCompound(i).getDouble("mult")));
        out.put("open", open);
        out.put("claims", CardsKit.claimsSync(p, d));
        out.putLong("owed", d.getLong("owed"));
        out.putInt("posted", d.getInt("posted"));
        out.putInt("npc", d.getInt("npc"));
        out.putInt("players", d.getInt("players"));
        out.putInt("expired", d.getInt("expired"));
        out.putInt("max", c().bountyMaxActive);
        out.putInt("days", c().bountyDays);
        out.putDouble("feeShare", c().bountyPostFeeShare);
        out.putLong("feeMin", c().bountyPostFeeMin);
        out.putLong("boardPrice", c().bountyBoardPrice);
        out.putDouble("npcBase", c().bountyNpcChance);
        out.putDouble("npcMax", c().bountyNpcMaxChance);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        String title = "tcgshop.empire.sys.bounties.name";
        d.putString("name", p.getGameProfile().getName());
        switch (a.getString("op")) {
            case "post" -> {
                if (!c().bountiesEnabled) {
                    PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
                    return;
                }
                ListTag open = d.getList("open", Tag.TAG_COMPOUND);
                if (open.size() >= c().bountyMaxActive) {
                    PhoneApps.notice(p, "error", title, "tcgshop.bounty.err.max", c().bountyMaxActive);
                    return;
                }
                String card = a.getString("card");
                ItemStack st = CardsKit.stack(card);
                if (st.isEmpty()) return;
                int g = GRADES[Math.max(0, Math.min(GRADES.length - 1, a.getInt("g")))];
                int mi = Math.max(0, Math.min(c().bountyRewardMults.length - 1, a.getInt("m")));
                double mult = c().bountyRewardMults[mi];
                long reward = Math.max(1, EmpireKit.mul(CardsKit.value(card, g), mult)), fee = fee(reward), total = EmpireKit.sat(reward, fee), seen = a.getLong("seen");
                if (total > EmpireKit.sat(seen, Math.max(1, seen / 50))) { // values follow the market: 2 % tolerance
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(total));
                    break;
                }
                if (!EmpireKit.hold(p, total, title)) return;
                EmpireKit.addCost(server, p.getUUID(), fee);
                int id = d.getInt("n") + 1;
                d.putInt("n", id);
                CompoundTag b = new CompoundTag();
                b.putInt("id", id);
                b.putString("card", card);
                b.putString("name", st.getHoverName().getString());
                b.putInt("grade", g);
                b.putDouble("mult", mult);
                b.putLong("reward", reward);
                b.putInt("left", c().bountyDays);
                open.add(b);
                d.put("open", open);
                d.putInt("posted", d.getInt("posted") + 1);
                if (!d.contains("day")) d.putLong("day", EmpireKit.today(server));
                PhoneApps.notice(p, "success", title, "tcgshop.bounty.posted", st.getHoverName().getString(), PriceService.format(reward), PriceService.format(fee));
                p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1f);
            }
            case "cancel" -> {
                ListTag open = d.getList("open", Tag.TAG_COMPOUND);
                int id = a.getInt("id");
                for (int i = 0; i < open.size(); i++) {
                    CompoundTag b = open.getCompound(i);
                    if (b.getInt("id") != id) continue;
                    open.remove(i);
                    d.putLong("owed", EmpireKit.sat(d.getLong("owed"), b.getLong("reward")));
                    CardsKit.payOwed(p, d);
                    PhoneApps.notice(p, "info", title, "tcgshop.bounty.cancelled", b.getString("name"), PriceService.format(b.getLong("reward")));
                    break;
                }
            }
            case "board" -> {
                long price = c().bountyBoardPrice;
                if (a.getLong("seen") != price) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
                    break;
                }
                if (!EmpireKit.charge(p, price, title)) return;
                p.getInventory().placeItemBackInInventory(new ItemStack(CardItems.BOUNTY_BOARD_ITEM));
                PhoneApps.notice(p, "success", title, "tcgshop.bounty.board_bought", PriceService.format(price));
            }
            case "collect" -> {
                int n = CardsKit.collectClaims(p, d);
                boolean paid = CardsKit.payOwed(p, d);
                if (n > 0 || paid) {
                    PhoneApps.notice(p, "success", title, "tcgshop.cards.collected", n);
                    p.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1f);
                }
            }
            default -> { return; }
        }
        Empire.dirty(server);
        Empire.send(p);
    }

    // ---------------------------------------------------------------- the board block (every player)

    /** Right-click on a Bounty Board: opens the board window with every open bounty of the server. */
    public static void openBoard(ServerPlayer p, BlockPos pos) {
        OPENED.put(p.getUUID(), pos.immutable());
        sendBoard(p);
    }

    private static void sendBoard(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, UiPayloads.Open.ID)) return;
        MinecraftServer server = p.getServer();
        CompoundTag out = new CompoundTag();
        ListTag l = new ListTag();
        List<ItemStack> inv = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) inv.add(p.getInventory().getItem(i));
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            ListTag open = d.getList("open", Tag.TAG_COMPOUND);
            for (int i = 0; i < open.size(); i++) {
                CompoundTag b = open.getCompound(i);
                CompoundTag t = b.copy();
                t.putUUID("owner", uuid);
                t.putString("poster", d.getString("name"));
                boolean own = uuid.equals(p.getUUID());
                t.putBoolean("own", own);
                boolean has = false;
                if (!own) for (ItemStack st : inv) if (CardsKit.matches(st, b.getString("card"), b.getInt("grade"))) { has = true; break; }
                t.putBoolean("has", has);
                l.add(t);
            }
        });
        // best rewards first
        List<CompoundTag> rows = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) rows.add(l.getCompound(i));
        rows.sort((x, y) -> {
            if (x.getBoolean("has") != y.getBoolean("has")) return x.getBoolean("has") ? -1 : 1;
            return Long.compare(y.getLong("reward"), x.getLong("reward"));
        });
        ListTag sorted = new ListTag();
        for (int i = 0; i < Math.min(200, rows.size()); i++) sorted.add(rows.get(i));
        out.put("list", sorted);
        out.putInt("total", rows.size());
        dev.tcgshop.shop.ShopServer.flushZones(p); // 1.4.0 (O, A4-07): a zone sync due this tick goes out before the window opens
        Net.INSTANCE.send(p, new UiPayloads.Open("bounty_board", out));
    }

    /** UiPayloads.Act "bounty_board" (LateGame.handleUi): op = list | deliver (owner, id, seen). */
    public static void handleUi(ServerPlayer p, CompoundTag a) {
        BlockPos at = OPENED.get(p.getUUID());
        if (at == null || p.distanceToSqr(at.getCenter()) > 64 || !p.level().getBlockState(at).is(CardItems.BOUNTY_BOARD)) return;
        if ("deliver".equals(a.getString("op")) && a.hasUUID("owner")) deliver(p, a.getUUID("owner"), a.getInt("id"), a.getLong("seen"));
        sendBoard(p);
    }

    private static void deliver(ServerPlayer p, UUID owner, int id, long seen) {
        MinecraftServer server = p.getServer();
        if (owner.equals(p.getUUID()) || !Empire.unlocked(server, owner, ID)) return;
        CompoundTag d = Empire.peekData(server, owner, ID);
        if (d == null) return;
        ListTag open = d.getList("open", Tag.TAG_COMPOUND);
        for (int i = 0; i < open.size(); i++) {
            CompoundTag b = open.getCompound(i);
            if (b.getInt("id") != id) continue;
            long reward = b.getLong("reward");
            if (reward != seen) return;
            // the cheapest matching copy in the inventory
            int slot = -1;
            long cheapest = Long.MAX_VALUE;
            for (int s = 0; s < p.getInventory().getContainerSize(); s++) {
                ItemStack st = p.getInventory().getItem(s);
                if (!CardsKit.matches(st, b.getString("card"), b.getInt("grade"))) continue;
                long v = PriceService.priceCd(st);
                if (v < cheapest) { cheapest = v; slot = s; }
            }
            if (slot < 0) {
                p.displayClientMessage(Component.translatable("tcgshop.bounty.no_card").withStyle(ChatFormatting.RED), true);
                return;
            }
            if (!EmpireKit.pay(p, reward)) return;
            ItemStack card = p.getInventory().getItem(slot).split(1);
            open.remove(i);
            d.put("open", open);
            CardsKit.addClaim(d, card, server.registryAccess());
            d.putInt("players", d.getInt("players") + 1);
            EmpireKit.addCost(server, owner, reward);
            Empire.dirty(server);
            p.displayClientMessage(Component.translatable("tcgshop.bounty.delivered", card.getHoverName(), PriceService.format(reward)).withStyle(ChatFormatting.GOLD), false);
            p.playNotifySound(SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 1f, 1f);
            p.playNotifySound(dev.tcgshop.TcgSounds.UI_COINS, SoundSource.PLAYERS, 1f, 1f);
            EmpireKit.message(server, owner, Component.translatable("tcgshop.bounty.player_filled", p.getDisplayName(), card.getHoverName(), PriceService.format(reward)));
            ServerPlayer op = server.getPlayerList().getPlayer(owner);
            if (op != null) Empire.send(op);
            TcgShop.LOGGER.info("[bounties] {} filled bounty {} of {} ({}) for {}", p.getGameProfile().getName(), id, owner, b.getString("card"), reward);
            return;
        }
    }
}
