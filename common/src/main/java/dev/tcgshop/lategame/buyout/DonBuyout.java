package dev.tcgshop.lategame.buyout;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.nobility.NobleTitles;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C2 item 2) Buying out Don Cobbledome piece by piece. Six pieces, bought in order (EmpireConfig.buyoutPrices), each
 * with a permanent bonus:
 * <ol start="0">
 *   <li>his corner shops: +buyoutFranchiseBonus franchise income;</li>
 *   <li>the wholesale warehouse: +buyoutVendingBonus vending machine sales income;</li>
 *   <li>his distribution network: +buyoutContractBonus contract income and +buyoutContractSlots contract slots;</li>
 *   <li>the Cobbledome: +buyoutArrivalBonus customer arrival chance in every shop you own (ShopLife);</li>
 *   <li>his media empire: +buyoutMediaBonus on all Empire income;</li>
 *   <li>his title: +buyoutTitleBonus on all Empire income, the noble title "Don of the TCG" and the #1 spot of the
 *       Ranking for good (Ranking.table puts crowned players above everyone, Don Cobbledome included).</li>
 * </ol>
 * buyoutAssetShare of the money paid counts in the Ranking capital. Save: Empire.data(player, "buyout") = {n, days[]}.
 * Other systems can ask {@link #owns} (e.g. a later Cobbledome arena).
 */
public final class DonBuyout implements EmpireSystem {
    public static final String ID = "buyout";
    public static final int PIECES = 6;
    public static final int CORNER_SHOPS = 0, WAREHOUSE = 1, NETWORK = 2, COBBLEDOME = 3, MEDIA = 4, TITLE = 5;

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 20; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "minecraft:golden_helmet"; }
    @Override public boolean enabled() { return c().buyoutEnabled; }

    /** Pieces the player bought (0-6). */
    public static int pieces(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : Math.max(0, Math.min(PIECES, d.getInt("n")));
    }

    public static boolean owns(MinecraftServer server, UUID player, int piece) {
        return pieces(server, player) > piece;
    }

    /** Bought the last piece: #1 of the Ranking for good. */
    public static boolean crowned(MinecraftServer server, UUID player) {
        return pieces(server, player) >= PIECES;
    }

    /** Income bonus of the pieces for that kind of Empire income (added to 1 by EmpireKit.incomeMult). */
    public static double incomeBonus(MinecraftServer server, UUID player, EmpireKit.Income kind) {
        int n = pieces(server, player);
        if (n <= 0) return 0;
        double b = 0;
        if (kind == EmpireKit.Income.FRANCHISE && n > CORNER_SHOPS) b += c().buyoutFranchiseBonus;
        if (kind == EmpireKit.Income.VENDING && n > WAREHOUSE) b += c().buyoutVendingBonus;
        if (kind == EmpireKit.Income.CONTRACT && n > NETWORK) b += c().buyoutContractBonus;
        if (n > MEDIA) b += c().buyoutMediaBonus;
        if (n > TITLE) b += c().buyoutTitleBonus;
        return b;
    }

    public static int extraContractSlots(MinecraftServer server, UUID player) {
        return owns(server, player, NETWORK) ? c().buyoutContractSlots : 0;
    }

    /** ShopLife arrival chance multiplier of a shop owned by that player (the Cobbledome piece). */
    public static double arrivalMult(MinecraftServer server, UUID owner) {
        double fair = dev.tcgshop.story.FairMarket.customerMult(); // 2.3.0 (story): the Fair Market brings more customers everywhere
        if (server == null || owner == null) return fair;
        return (owns(server, owner, COBBLEDOME) ? 1 + c().buyoutArrivalBonus : 1) * fair;
    }

    /**
     * 2.3.0 (story): the price of piece n for this player. After the Title Match won (TCG Champion) his title is no longer
     * for sale: the last piece becomes the formal handover and costs nothing.
     */
    public static long price(MinecraftServer server, UUID player, int n) {
        if (n < 0 || n >= PIECES) return 0;
        if (n == TITLE && dev.tcgshop.story.Story.champion(server, player)) return 0;
        return c().buyoutPrices[n];
    }

    static long spent(int n) {
        long v = 0;
        for (int i = 0; i < Math.min(n, PIECES); i++) v = EmpireKit.sat(v, c().buyoutPrices[i]);
        return v;
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        return EmpireKit.mul(spent(pieces(server, player)), c().buyoutAssetShare);
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putInt("n", pieces(p.getServer(), p.getUUID()));
        long[] prices = c().buyoutPrices.clone(); // 2.3.0 (story): the title is a free handover for the TCG Champion
        if (prices.length > TITLE) prices[TITLE] = price(p.getServer(), p.getUUID(), TITLE);
        out.putLongArray("prices", prices);
        out.putLongArray("days", d.getLongArray("days"));
        // the bonus of each piece, as shown in the panel: [franchise, vending, contract, arrivals, media, title] and the extra slots
        CompoundTag b = new CompoundTag();
        b.putDouble("0", c().buyoutFranchiseBonus);
        b.putDouble("1", c().buyoutVendingBonus);
        b.putDouble("2", c().buyoutContractBonus);
        b.putInt("2s", c().buyoutContractSlots);
        b.putDouble("3", c().buyoutArrivalBonus);
        b.putDouble("4", c().buyoutMediaBonus);
        b.putDouble("5", c().buyoutTitleBonus);
        out.put("bonus", b);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!a.getString("op").equals("buy")) return;
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        int n = pieces(server, p.getUUID());
        if (n >= PIECES || a.getInt("piece") != n) { Empire.send(p); return; }
        long price = price(server, p.getUUID(), n); // 2.3.0 (story)
        if (a.getLong("seen") != price) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            Empire.send(p);
            return;
        }
        if (price > 0 && !EmpireKit.charge(p, price, "tcgshop.empire.sys.buyout.name")) return;
        d.putInt("n", n + 1);
        long[] days = d.getLongArray("days");
        long[] nd = java.util.Arrays.copyOf(days, n + 1);
        nd[n] = EmpireKit.today(server);
        d.putLongArray("days", nd);
        Empire.dirty(server);
        String piece = PhoneApps.KEY_ARG + "tcgshop.buyout.piece." + n;
        PhoneApps.notice(p, "success", "tcgshop.empire.sys.buyout.name", "tcgshop.buyout.bought", piece, PriceService.format(price));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, n + 1 >= PIECES ? 0.7f : 1.1f);
        TcgShop.LOGGER.info("[empire] {} bought Don Cobbledome's piece {} for {}", p.getGameProfile().getName(), n, price);
        if (c().announceBuyout) {
            Component msg = n + 1 >= PIECES
                    ? Component.translatable("tcgshop.buyout.announce_final", p.getDisplayName()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    : Component.translatable("tcgshop.buyout.announce", p.getDisplayName(), Component.translatable("tcgshop.buyout.piece." + n),
                    PriceService.format(price)).withStyle(ChatFormatting.GOLD);
            EmpireKit.broadcast(server, msg);
        }
        if (n + 1 >= PIECES) NobleTitles.onCrowned(p);
        Empire.send(p);
    }
}
