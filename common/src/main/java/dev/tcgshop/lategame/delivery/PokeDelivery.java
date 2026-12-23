package dev.tcgshop.lategame.delivery;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.TcgBlocks;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6 item 66) Pokémon delivery service between your franchises (Empire system "delivery"). Hire couriers [Pidgeot
 * courier, Dragonite express, Latios jet] (up to deliveryMaxCouriers). A courier assigned to a route between two of your
 * franchise branches carries their surplus packs: every day it earns deliveryRouteBonus of both branches' base daily
 * income (location income x (1 + franchiseLevelBonus x (level - 1))) into the delivery till, and its daily wage is paid
 * from that till (a courier whose wage cannot be paid earns nothing that day). A courier can also carry a shipment of
 * sealed products (the packs or booster boxes in your main hand, up to its capacity) to a branch: it arrives after the
 * courier's trip hours and is sold there at its wholesale value (market x the lower of the Wholesaler / phone buy
 * factors, so the products are worth what they cost to buy) x deliveryMarkup of the branch's location tier, into the
 * till. A shipment only goes to one end of the courier's route, and a courier starts at most deliveryTripsPerDay
 * shipments a day. The till and the shipments on the way count in the Ranking capital.
 * <p>
 * Save: Empire.data(player, "delivery") = {v, day, next, till, earned, shipped, list: [{id, t, a, b, busy, load: {f, n,
 * val, name}, strike, sd (day of the last shipment), sn (shipments that day)}]} (v1 data has no sd/sn: read as 0).
 */
public final class PokeDelivery implements EmpireSystem {
    public static final String ID = "delivery";
    public static final int TIERS = 3;
    static final String TITLE = "tcgshop.empire.sys.delivery.name";

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 87; }
    @Override public long defaultUnlockPrice() { return 750_000_000L; }
    @Override public String icon() { return "minecraft:feather"; }
    @Override public boolean enabled() { return c().deliveryEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 191) daily(s); });
    }

    // ---------------------------------------------------------------- franchises

    @Nullable
    static CompoundTag branch(MinecraftServer s, UUID owner, int fid) {
        CompoundTag d = Empire.peekData(s, owner, "franchises");
        if (d == null) return null;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == fid) return l.getCompound(i);
        return null;
    }

    static long base(CompoundTag f) {
        EmpireConfig e = EmpireConfig.INSTANCE;
        int loc = Math.max(0, Math.min(e.franchiseDailyIncome.length - 1, f.getInt("loc")));
        return EmpireKit.mul(e.franchiseDailyIncome[loc], 1 + e.franchiseLevelBonus * (Math.max(1, f.getInt("lvl")) - 1));
    }

    static double markup(CompoundTag f) {
        return c().deliveryMarkup[Math.max(0, Math.min(c().deliveryMarkup.length - 1, f.getInt("loc")))];
    }

    /** true when the courier has a route between two different branches you still own. */
    static boolean hasRoute(MinecraftServer s, UUID owner, CompoundTag k) {
        int a = k.getInt("a"), b = k.getInt("b");
        return a > 0 && b > 0 && a != b && branch(s, owner, a) != null && branch(s, owner, b) != null;
    }

    /** Route bonus of one courier for a day (0 without a valid route). */
    static long routeBonus(MinecraftServer s, UUID owner, CompoundTag k) {
        if (!hasRoute(s, owner, k)) return 0;
        CompoundTag fa = branch(s, owner, k.getInt("a")), fb = branch(s, owner, k.getInt("b"));
        return EmpireKit.mul(EmpireKit.sat(base(fa), base(fb)), c().deliveryRouteBonus[tier(k)]);
    }

    static int tier(CompoundTag k) {
        return Math.max(0, Math.min(TIERS - 1, k.getInt("t")));
    }

    static boolean shippable(ItemStack st) {
        // 1.7.0: sealed products ship too; vaults do not (end-game sink, the route markup would resell it at a profit)
        return !st.isEmpty() && (CardInfo.isPack(st) || st.is(TcgBlocks.BOOSTER_BOX_ITEM) || ShopServer.isSealedProduct(st));
    }

    /** Value of one unit of a shipment: what it costs to buy (the cheaper of the Wholesaler and phone prices). */
    static long unitValue(ItemStack st) {
        return ShopServer.priceOf(st.copyWithCount(1), Math.min(ShopServer.WHOLESALE_FACTOR, ShopServer.PHONE_FACTOR));
    }

    /** Shipments this courier already started today. */
    static int tripsToday(CompoundTag k, long today) {
        return k.getLong("sd") == today ? k.getInt("sn") : 0;
    }

    // ---------------------------------------------------------------- processing

    private static void daily(MinecraftServer s) {
        long today = EmpireKit.today(s), now = ShopPeak.now(s);
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            ListTag l = d.getList("list", Tag.TAG_COMPOUND);
            boolean changed = false;
            for (int i = 0; i < l.size(); i++) { // shipments that arrived
                CompoundTag k = l.getCompound(i);
                if (!k.contains("load") || k.getLong("busy") > now) continue;
                CompoundTag load = k.getCompound("load");
                CompoundTag f = branch(s, u, load.getInt("f"));
                long sale = EmpireKit.mul(load.getLong("val"), f == null ? 1.0 : markup(f));
                d.putLong("till", EmpireKit.sat(d.getLong("till"), sale));
                d.putLong("earned", EmpireKit.sat(d.getLong("earned"), sale));
                k.remove("load");
                changed = true;
                CompeteHub.tell(s, u, "success", TITLE, "tcgshop.delivery.arrived", load.getInt("n"), load.getString("name"), PriceService.format(sale));
                dev.tcgshop.visitors.PelipperCourier.onShipmentArrived(s, u, null); // 2.0.0 (Phase 6): visual courier
            }
            if (!c().deliveryEnabled) {
                if (changed) Empire.dirty(s);
                return;
            }
            int days = EmpireKit.daysToRun(d, today);
            if (days > 0) {
                long till = d.getLong("till"), earned = 0;
                for (int day = 0; day < days; day++)
                    for (int i = 0; i < l.size(); i++) {
                        CompoundTag k = l.getCompound(i);
                        long bonus = routeBonus(s, u, k), wage = c().deliveryWage[tier(k)];
                        if (till + bonus >= wage) {
                            till = till + bonus - wage;
                            earned = EmpireKit.sat(earned, bonus);
                            k.putBoolean("strike", false);
                        } else k.putBoolean("strike", true);
                    }
                d.putLong("till", Math.max(0, till));
                d.putLong("earned", EmpireKit.sat(d.getLong("earned"), earned));
                changed = true;
            }
            if (changed) Empire.dirty(s);
        });
    }

    /** Till plus the market value of the shipments on the way. */
    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        if (d == null) return 0;
        long v = d.getLong("till");
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).contains("load")) v = EmpireKit.sat(v, l.getCompound(i).getCompound("load").getLong("val"));
        return v;
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND), o = new ListTag();
        for (int i = 0; i < l.size(); i++) {
            CompoundTag k = l.getCompound(i).copy();
            k.putLong("bonus", routeBonus(s, p.getUUID(), k));
            o.add(k);
        }
        out.put("list", o);
        ListTag br = new ListTag();
        CompoundTag fd = Empire.peekData(s, p.getUUID(), "franchises");
        if (fd != null) {
            ListTag fl = fd.getList("list", Tag.TAG_COMPOUND);
            for (int i = 0; i < fl.size(); i++) {
                CompoundTag f = fl.getCompound(i), t = new CompoundTag();
                t.putInt("id", f.getInt("id"));
                t.putString("name", f.getString("name"));
                t.putInt("loc", f.getInt("loc"));
                t.putLong("base", base(f));
                t.putLong("mk", Math.round(markup(f) * 100));
                br.add(t);
            }
        }
        out.put("branches", br);
        out.putLong("till", d.getLong("till"));
        out.putLong("earned", d.getLong("earned"));
        out.putLongArray("hire", c().deliveryHire.clone());
        out.putLongArray("wage", c().deliveryWage.clone());
        out.putIntArray("cap", c().deliveryCapacity.clone());
        out.putIntArray("hours", c().deliveryHours.clone());
        long[] rb = new long[TIERS];
        for (int i = 0; i < TIERS; i++) rb[i] = Math.round(c().deliveryRouteBonus[i] * 100);
        out.putLongArray("rb", rb);
        out.putInt("max", c().deliveryMaxCouriers);
        out.putInt("trips", c().deliveryTripsPerDay);
        long today = EmpireKit.today(s);
        int[] used = new int[o.size()];
        for (int i = 0; i < o.size(); i++) used[i] = tripsToday(o.getCompound(i), today);
        out.putIntArray("used", used);
        ItemStack hand = p.getMainHandItem();
        out.putBoolean("handOk", shippable(hand));
        if (shippable(hand)) {
            out.putInt("handN", hand.getCount());
            out.putLong("handUnit", unitValue(hand));
            out.putString("handName", hand.getHoverName().getString());
        }
        out.putLong("now", ShopPeak.now(s));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Nullable
    private static CompoundTag courier(ListTag l, int id) {
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == id) return l.getCompound(i);
        return null;
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 2);
        if (!d.contains("day")) d.putLong("day", EmpireKit.today(s));
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        CompoundTag k = courier(l, a.getInt("k"));
        String op = a.getString("op");
        if (!c().deliveryEnabled && !op.equals("collect") && !op.equals("fire")) {
            PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.cards.err.disabled");
            return;
        }
        switch (op) {
            case "hire" -> {
                int t = a.getInt("t");
                if (t < 0 || t >= TIERS) return;
                if (l.size() >= c().deliveryMaxCouriers) {
                    PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.delivery.err.max", c().deliveryMaxCouriers);
                    break;
                }
                long price = c().deliveryHire[t];
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                int id = d.getInt("next") + 1;
                d.putInt("next", id);
                CompoundTag n = new CompoundTag();
                n.putInt("id", id);
                n.putInt("t", t);
                l.add(n);
                PhoneApps.noticeCat(p, "shop", "success", TITLE, "tcgshop.delivery.hired", PhoneApps.KEY_ARG + "tcgshop.delivery.tier." + t, PriceService.format(price));
                p.playNotifySound(SoundEvents.PARROT_FLY, SoundSource.PLAYERS, 1f, 1f);
            }
            case "route" -> {
                if (k == null) return;
                int ra = a.getInt("a"), rb = a.getInt("b");
                if (ra == 0 && rb == 0) {
                    k.putInt("a", 0);
                    k.putInt("b", 0);
                } else {
                    if (ra == rb || branch(s, p.getUUID(), ra) == null || branch(s, p.getUUID(), rb) == null) return;
                    k.putInt("a", ra);
                    k.putInt("b", rb);
                }
            }
            case "ship" -> {
                if (k == null) return;
                if (k.contains("load")) {
                    PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.delivery.err.busy");
                    break;
                }
                int fid = a.getInt("f");
                if (!hasRoute(s, p.getUUID(), k) || (fid != k.getInt("a") && fid != k.getInt("b"))) {
                    PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.delivery.err.route");
                    break;
                }
                CompoundTag f = branch(s, p.getUUID(), fid);
                ItemStack hand = p.getMainHandItem();
                if (f == null || !shippable(hand)) {
                    PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.delivery.err.hand");
                    break;
                }
                // 2.1.1: stolen (hot) products can't be shipped for their value
                if (dev.tcgshop.entity.CollectorTheft.refuseHot(p, hand)) break;
                if (dev.tcgshop.partners.PartnerGiftPacks.refuse(p, hand)) break; // 2.3.0: a partner's gift is never shipped for sale
                long today = EmpireKit.today(s);
                int used = tripsToday(k, today);
                if (used >= c().deliveryTripsPerDay) {
                    PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.delivery.err.trips", c().deliveryTripsPerDay);
                    break;
                }
                int n = Math.min(hand.getCount(), c().deliveryCapacity[tier(k)]);
                long val = EmpireKit.mul(unitValue(hand), n);
                k.putLong("sd", today);
                k.putInt("sn", used + 1);
                String name = hand.getHoverName().getString();
                hand.shrink(n);
                p.setItemInHand(InteractionHand.MAIN_HAND, hand.isEmpty() ? ItemStack.EMPTY : hand);
                CompoundTag load = new CompoundTag();
                load.putInt("f", f.getInt("id"));
                load.putInt("n", n);
                load.putLong("val", val);
                load.putString("name", name);
                load.putString("to", f.getString("name"));
                k.put("load", load);
                k.putLong("busy", ShopPeak.now(s) + c().deliveryHours[tier(k)] * ShopPeak.HOUR);
                d.putLong("shipped", EmpireKit.sat(d.getLong("shipped"), val));
                PhoneApps.noticeCat(p, "shop", "success", TITLE, "tcgshop.delivery.shipped", n, name, f.getString("name"), c().deliveryHours[tier(k)]);
                TcgShop.LOGGER.info("[delivery] {} shipped {} x {} ({}) to branch {}", p.getGameProfile().getName(), n, name, val, f.getInt("id"));
            }
            case "fire" -> {
                if (k == null) return;
                if (k.contains("load")) {
                    PhoneApps.noticeCat(p, "shop", "error", TITLE, "tcgshop.delivery.err.busy");
                    break;
                }
                for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == k.getInt("id")) { l.remove(i); break; }
                PhoneApps.noticeCat(p, "shop", "info", TITLE, "tcgshop.delivery.fired", PhoneApps.KEY_ARG + "tcgshop.delivery.tier." + tier(k));
            }
            case "collect" -> {
                long t = d.getLong("till");
                if (t <= 0 || !EmpireKit.pay(p, t)) return;
                d.putLong("till", 0);
                PhoneApps.noticeCat(p, "shop", "success", TITLE, "tcgshop.delivery.collected", PriceService.format(t));
            }
            default -> { return; }
        }
        d.put("list", l);
        Empire.dirty(s);
        Empire.send(p);
    }
}
