package dev.tcgshop.lategame.bounty;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardsKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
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
 * 1.3 (C3b item 12) Pop bounties (Empire system "popbounty"): hire a scout to find a graded copy of a specific card.
 * Targets: the card you hold, your wishlist and the top cards of the ultimate challenge you have no Grade 10 of
 * (CardsKit.targets); the grade asked is 9.0, 9.5 or 10.
 * <p>
 * Hiring scout s takes the target slab's market value (standard print at the grade asked, today) plus popCommission[s]
 * of it from the wallet. Every in-game day of the hunt (also while you are offline) the scout finds it with
 * popDailyChance[s]: you get a fresh CobbleGrade slab of the card at the grade asked or better (claims box of the panel)
 * and a phone message. After popDays[s] days without success the value part is owed back (paid when you are online),
 * the commission is kept. At most popMaxActive hunts at a time.
 * <p>
 * Save: Empire.data(player, "popbounty") = {day, n, hunts:[{id, card, name, grade, scout, value, comm, left}], claims,
 * owed, found, failed}.
 */
public final class PopBounties implements EmpireSystem {
    public static final String ID = "popbounty";
    public static final int[] GRADES = {90, 95, 100};

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 36; }
    @Override public long defaultUnlockPrice() { return 500_000_000L; }
    @Override public String icon() { return "minecraft:spyglass"; }
    @Override public boolean enabled() { return c().popBountiesEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> {
            if (s.getTickCount() % 200 == 133) tick(s);
        });
    }

    @Override
    public void onUnlock(ServerPlayer player) {
        CompoundTag d = Empire.data(player.getServer(), player.getUUID(), ID);
        d.putLong("day", EmpireKit.today(player.getServer()));
        Empire.dirty(player.getServer());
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
            ListTag hunts = d.getList("hunts", Tag.TAG_COMPOUND);
            for (int k = 0; k < days; k++) {
                for (int i = hunts.size() - 1; i >= 0; i--) {
                    CompoundTag h = hunts.getCompound(i);
                    int s = Math.max(0, Math.min(2, h.getInt("scout")));
                    if (r.nextDouble() < c().popDailyChance[s]) {
                        ItemStack slab = CardsKit.scoutSlab(server, h.getString("card"), h.getInt("grade"), r);
                        if (!slab.isEmpty()) {
                            CardsKit.addClaim(d, slab, server.registryAccess());
                            d.putInt("found", d.getInt("found") + 1);
                            EmpireKit.message(server, uuid, Component.translatable("tcgshop.pop.found", Component.translatable("tcgshop.pop.scout." + s),
                                    slab.getHoverName(), PriceService.format(PriceService.priceCd(slab))));
                            hunts.remove(i);
                            continue;
                        }
                    }
                    int left = h.getInt("left") - 1;
                    h.putInt("left", left);
                    if (left <= 0) {
                        d.putLong("owed", EmpireKit.sat(d.getLong("owed"), h.getLong("value")));
                        d.putInt("failed", d.getInt("failed") + 1);
                        EmpireKit.message(server, uuid, Component.translatable("tcgshop.pop.failed", Component.translatable("tcgshop.pop.scout." + s),
                                h.getString("name"), Grading.format(h.getInt("grade")), PriceService.format(h.getLong("value"))));
                        hunts.remove(i);
                    }
                }
            }
            d.put("hunts", hunts);
            if (p != null) CardsKit.payOwed(p, d);
        });
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        if (d == null) return 0;
        long v = EmpireKit.sat(d.getLong("owed"), CardsKit.claimsValue(server, d));
        ListTag hunts = d.getList("hunts", Tag.TAG_COMPOUND);
        for (int i = 0; i < hunts.size(); i++) v = EmpireKit.sat(v, hunts.getCompound(i).getLong("value"));
        return v;
    }

    static long total(long value, int scout) {
        return EmpireKit.sat(value, EmpireKit.mul(value, c().popCommission[scout]));
    }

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
        out.put("hunts", d.getList("hunts", Tag.TAG_COMPOUND).copy());
        out.put("claims", CardsKit.claimsSync(p, d));
        out.putLong("owed", d.getLong("owed"));
        out.putInt("found", d.getInt("found"));
        out.putInt("failed", d.getInt("failed"));
        out.putInt("max", c().popMaxActive);
        out.putLong("wallet", EmpireKit.wallet(p));
        ListTag sc = new ListTag();
        for (int s = 0; s < 3; s++) {
            CompoundTag t = new CompoundTag();
            t.putDouble("comm", c().popCommission[s]);
            t.putInt("days", c().popDays[s]);
            t.putDouble("chance", c().popDailyChance[s]);
            sc.add(t);
        }
        out.put("scouts", sc);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        String title = "tcgshop.empire.sys.popbounty.name";
        switch (a.getString("op")) {
            case "hire" -> {
                if (!c().popBountiesEnabled) {
                    PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
                    return;
                }
                ListTag hunts = d.getList("hunts", Tag.TAG_COMPOUND);
                if (hunts.size() >= c().popMaxActive) {
                    PhoneApps.notice(p, "error", title, "tcgshop.pop.err.max", c().popMaxActive);
                    return;
                }
                String card = a.getString("card");
                int g = GRADES[Math.max(0, Math.min(GRADES.length - 1, a.getInt("g")))], s = Math.max(0, Math.min(2, a.getInt("scout")));
                ItemStack st = CardsKit.stack(card);
                if (st.isEmpty()) return;
                long value = CardsKit.value(card, g), total = total(value, s), seen = a.getLong("seen");
                if (value <= 0) return;
                if (total > EmpireKit.sat(seen, Math.max(1, seen / 50))) { // values follow the market: 2 % tolerance
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(total));
                    break;
                }
                if (!EmpireKit.hold(p, total, title)) return;
                long comm = total - value;
                EmpireKit.addCost(server, p.getUUID(), comm); // the commission is spent; the value part becomes the slab or comes back
                int id = d.getInt("n") + 1;
                d.putInt("n", id);
                CompoundTag h = new CompoundTag();
                h.putInt("id", id);
                h.putString("card", card);
                h.putString("name", st.getHoverName().getString());
                h.putInt("grade", g);
                h.putInt("scout", s);
                h.putLong("value", value);
                h.putLong("comm", comm);
                h.putInt("left", c().popDays[s]);
                hunts.add(h);
                d.put("hunts", hunts);
                if (!d.contains("day")) d.putLong("day", EmpireKit.today(server));
                PhoneApps.notice(p, "success", title, "tcgshop.pop.hired", PhoneApps.KEY_ARG + "tcgshop.pop.scout." + s, st.getHoverName().getString(),
                        Grading.format(g), PriceService.format(total));
                p.playNotifySound(SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 1f, 1f);
                TcgShop.LOGGER.info("[popbounty] {} hired scout {} for {} at {} ({} paid)", p.getGameProfile().getName(), s, card, g, total);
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
}
