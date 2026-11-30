package dev.tcgshop.lategame.membership;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.life.LifeBlocks;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6 item 25) VIP membership (Empire system "membership"): three tiers [Silver, Gold, Black] paid memberDays at a
 * time (up to memberMaxDays ahead, optional auto-renew when it runs out). While active, in every shop and market of the
 * mod: cashback on purchases (Furniture Seller / phone Furniture app, grading and restoration fees: {@link #cashback};
 * not on other players' shop displays, where the money goes to a player and a cashback from nowhere would let two
 * players create money by trading back and forth), a bonus on quick-sells of cards ({@link #sellBonus}), a discount on fast travel
 * ({@link #travelDiscount}) and free lottery tickets every draw ({@link #lotteryTickets}). Members get a membership card
 * item (cosmetic, shows the tier; "Get my card" gives one only when none is in the inventory). Changing tier starts a new period of the new tier.
 * <p>
 * Save: Empire.data(player, "membership") = {v, tier (-1 none), until (game time), auto, cash (cashback paid), bonus
 * (sell bonus paid), paid (fees paid)}.
 */
public final class Membership implements EmpireSystem {
    public static final String ID = "membership";
    public static final int TIERS = 3;
    static final String TITLE = "tcgshop.empire.sys.membership.name";

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 82; }
    @Override public long defaultUnlockPrice() { return 100_000_000L; }
    @Override public String icon() { return "tcgshop:membership_card"; }
    @Override public boolean enabled() { return c().memberEnabled; }

    /** Active tier of the player (-1 = not a member, membership turned off or not unlocked). */
    public static int tier(@Nullable MinecraftServer s, UUID player) {
        if (s == null || !c().memberEnabled) return -1;
        CompoundTag d = Empire.peekData(s, player, ID);
        if (d == null || !Empire.unlocked(s, player, ID)) return -1;
        int t = d.contains("tier") ? d.getInt("tier") : -1;
        return t >= 0 && t < TIERS && d.getLong("until") > ShopPeak.now(s) ? t : -1;
    }

    /** Pays the member's cashback on a purchase of amount (call after the purchase was charged). */
    public static void cashback(ServerPlayer p, long amount) {
        if (amount <= 0) return;
        int t = tier(p.getServer(), p.getUUID());
        if (t < 0) return;
        long back = EmpireKit.mul(amount, c().memberCashback[t]);
        if (back <= 0 || !EmpireKit.pay(p, back)) return;
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putLong("cash", EmpireKit.sat(d.getLong("cash"), back));
        Empire.dirty(p.getServer());
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("tcgshop.member.cashback", PriceService.format(back),
                net.minecraft.network.chat.Component.translatable("tcgshop.member.tier." + t)).withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE), true);
    }

    /** The total of a quick-sale plus the member's bonus (records the bonus). */
    public static long sellBonus(ServerPlayer p, long total) {
        if (total <= 0) return total;
        int t = tier(p.getServer(), p.getUUID());
        if (t < 0) return total;
        long extra = EmpireKit.mul(total, c().memberSellBonus[t]);
        if (extra <= 0) return total;
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putLong("bonus", EmpireKit.sat(d.getLong("bonus"), extra));
        Empire.dirty(p.getServer());
        return EmpireKit.sat(total, extra);
    }

    public static double travelDiscount(MinecraftServer s, UUID player) {
        int t = tier(s, player);
        return t < 0 ? 0 : c().memberTravelDiscount[t];
    }

    public static int lotteryTickets(MinecraftServer s, UUID player) {
        int t = tier(s, player);
        return t < 0 ? 0 : c().memberLotteryTickets[t];
    }

    /** A membership card of that tier with the member's name. */
    static ItemStack card(ServerPlayer p, int tier) {
        ItemStack st = new ItemStack(LifeBlocks.MEMBER_CARD);
        CompoundTag t = new CompoundTag();
        t.putInt("tier", tier);
        t.putString("name", p.getGameProfile().getName());
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return st;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        out.putInt("tier", tier(s, p.getUUID()));
        out.putInt("lastTier", d.contains("tier") ? d.getInt("tier") : -1);
        out.putLong("until", d.getLong("until"));
        out.putBoolean("auto", d.getBoolean("auto"));
        out.putLong("cash", d.getLong("cash"));
        out.putLong("bonus", d.getLong("bonus"));
        out.putLongArray("fee", c().memberFee.clone());
        out.putInt("days", c().memberDays);
        out.putInt("maxDays", c().memberMaxDays);
        long[] cb = new long[TIERS], sb = new long[TIERS], td = new long[TIERS];
        for (int i = 0; i < TIERS; i++) {
            cb[i] = Math.round(c().memberCashback[i] * 1000);
            sb[i] = Math.round(c().memberSellBonus[i] * 1000);
            td[i] = Math.round(c().memberTravelDiscount[i] * 100);
        }
        out.putLongArray("cb", cb);
        out.putLongArray("sb", sb);
        out.putLongArray("td", td);
        out.putIntArray("lt", c().memberLotteryTickets.clone());
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putLong("now", ShopPeak.now(s));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        long now = ShopPeak.now(s);
        switch (a.getString("op")) {
            case "join" -> {
                int t = a.getInt("t");
                if (t < 0 || t >= TIERS) return;
                if (!c().memberEnabled) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled");
                    break;
                }
                long fee = c().memberFee[t];
                int cur = tier(s, p.getUUID());
                long until = cur == t ? ShopPeak.extend(now, d.getLong("until"), c().memberDays, c().memberMaxDays) : now + (long) c().memberDays * ShopPeak.DAY;
                if (until < 0) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.member.err.max", c().memberMaxDays);
                    break;
                }
                if (!ShopPeak.seen(p, a, fee) || !EmpireKit.charge(p, fee, TITLE)) return;
                boolean fresh = cur != t;
                d.putInt("tier", t);
                d.putLong("until", until);
                d.putLong("paid", EmpireKit.sat(d.getLong("paid"), fee));
                PhoneApps.notice(p, "success", TITLE, fresh ? "tcgshop.member.joined" : "tcgshop.member.extended", PhoneApps.KEY_ARG + "tcgshop.member.tier." + t,
                        PriceService.format(fee), ShopPeak.daysLeft(now, until));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.4f);
                if (fresh) p.getInventory().placeItemBackInInventory(card(p, t));
                dev.tcgshop.lategame.highroller.Lottery.giveFree(s, p.getUUID());
                TcgShop.LOGGER.info("[membership] {} paid tier {} for {}", p.getGameProfile().getName(), t, fee);
            }
            case "auto" -> d.putBoolean("auto", a.getBoolean("on"));
            case "card" -> {
                int t = tier(s, p.getUUID());
                if (t < 0) return;
                if (p.getInventory().hasAnyMatching(st -> st.is(LifeBlocks.MEMBER_CARD))) {
                    PhoneApps.notice(p, "info", TITLE, "tcgshop.member.err.has_card");
                    return;
                }
                p.getInventory().placeItemBackInInventory(card(p, t));
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }

    /** Auto-renew (LifeHub, every 10 s): an online member whose period ran out pays the next one of the same tier. */
    public static void process(MinecraftServer s) {
        if (!c().memberEnabled) return;
        long now = ShopPeak.now(s);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (!Empire.unlocked(s, p.getUUID(), ID)) continue;
            CompoundTag d = Empire.peekData(s, p.getUUID(), ID);
            if (d == null || !d.getBoolean("auto") || !d.contains("tier")) continue;
            int t = d.getInt("tier");
            if (t < 0 || t >= TIERS || d.getLong("until") > now) continue;
            long fee = c().memberFee[t];
            if (EmpireKit.wallet(p) < fee || !EmpireKit.charge(p, fee, TITLE)) {
                d.putBoolean("auto", false);
                PhoneApps.notice(p, "error", TITLE, "tcgshop.member.renew_failed", PriceService.format(fee));
                Empire.dirty(s);
                continue;
            }
            d.putLong("until", now + (long) c().memberDays * ShopPeak.DAY);
            d.putLong("paid", EmpireKit.sat(d.getLong("paid"), fee));
            Empire.dirty(s);
            PhoneApps.notice(p, "success", TITLE, "tcgshop.member.renewed", PhoneApps.KEY_ARG + "tcgshop.member.tier." + t, PriceService.format(fee));
            dev.tcgshop.lategame.highroller.Lottery.giveFree(s, p.getUUID());
        }
    }
}
