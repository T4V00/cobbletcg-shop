package dev.tcgshop.lategame.labs;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.grading.GradingService;
import dev.tcgshop.lategame.CollectorsConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.network.GradePayloads;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3 item 7) your own grading company. Once unlocked the player runs a grading lab with their own certificate
 * brand (LabBrand: their name or one of the preset brands, and a colour; first choice free, later gradingLabRebrandCost).
 * <ul>
 *   <li><b>Grade now</b>: cards of the main inventory / off hand (not graded, not damaged) are graded at once, no waiting,
 *       for gradingLabFeeBase + gradingLabFeePct x value per card, x (1 - gradingLabLevelDiscount x (level - 1)). The
 *       grade is CobbleGrade's roll (owner's tables + decimal, and the server difficulty's second roll), the slab gets a
 *       shared certificate number and the brand; the usual reveal animation shows the result.</li>
 *   <li><b>NPC jobs</b>: every in-game day (offline too, LabKit) NPCs send gradingLabNpcCards x level x demand cards
 *       (demand = 0.5 + renown / 100), each paying gradingLabNpcFee, minus gradingLabUpkeep x level, into the till.</li>
 *   <li><b>Renown</b> (0-100): + gradingLabRenownOwn per own card, + gradingLabRenownNpc per NPC card, - gradingLabRenownDecay
 *       of itself every day.</li>
 * </ul>
 * Save: Empire.data(player, "gradinglab") = LabKit fields + {brand, color, branded (a brand was chosen), own, npc, renown}.
 */
public final class GradingLab implements EmpireSystem {
    public static final String ID = "gradinglab";
    /** Cards graded at most per «Grade now» click (like a CobbleGrade order). */
    public static final int MAX_BATCH = Grading.MAX_PER_ORDER;

    private static CollectorsConfig c() {
        return CollectorsConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 31; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "minecraft:spyglass"; }
    @Override public boolean enabled() { return c().gradingLabEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 61) tick(s); });
    }

    @Override
    public void onUnlock(ServerPlayer player) {
        CompoundTag d = Empire.data(player.getServer(), player.getUUID(), ID);
        d.putInt("lvl", 1);
        d.putLong("day", EmpireKit.today(player.getServer()));
        Empire.dirty(player.getServer());
    }

    static double demand(CompoundTag d) {
        return 0.5 + Math.max(0, Math.min(100, d.getDouble("renown"))) / 100.0;
    }

    static double discount(int lvl) {
        return Math.max(0, 1 - c().gradingLabLevelDiscount * (Math.max(1, lvl) - 1));
    }

    /** Lab fee of one card of that market value at that level. */
    static long fee(long value, int lvl) {
        return EmpireKit.mul(EmpireKit.sat(c().gradingLabFeeBase, EmpireKit.mul(Math.max(0, value), c().gradingLabFeePct)), discount(lvl));
    }

    private static void tick(MinecraftServer server) {
        long today = EmpireKit.today(server), seed = server.overworld().getSeed();
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(server);
            for (int k = 0; k < days; k++) {
                long[] r = LabKit.runDay(d, c().gradingLabNpcCards, c().gradingLabNpcFee, c().gradingLabUpkeep, demand(d), seed, uuid, today - days + 1 + k, 7);
                d.putLong("npc", EmpireKit.sat(d.getLong("npc"), r[0]));
                double ren = d.getDouble("renown") * (1 - c().gradingLabRenownDecay) + r[0] * c().gradingLabRenownNpc;
                d.putDouble("renown", Math.max(0, Math.min(100, ren)));
            }
        });
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : LabKit.assetValue(d);
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        int lvl = LabKit.level(d);
        String player = p.getGameProfile().getName();
        int b = d.getInt("brand");
        out.putInt("lvl", lvl);
        out.putInt("maxLvl", c().gradingLabMaxLevel);
        out.putLong("up", lvl >= c().gradingLabMaxLevel ? -1 : LabKit.upgradeCost(c().gradingLabUpgradeBase, c().gradingLabUpgradeGrowth, lvl));
        out.putLong("till", d.getLong("till"));
        out.putLong("cap", LabKit.tillCap(lvl, c().gradingLabNpcCards, c().gradingLabNpcFee, c().gradingLabUpkeep, demand(d)));
        out.putLong("exp", LabKit.expected(lvl, c().gradingLabNpcCards, c().gradingLabNpcFee, c().gradingLabUpkeep, demand(d)));
        out.putLong("jobs", Math.round((double) c().gradingLabNpcCards * lvl * demand(d)));
        out.putLong("last", d.getLong("last"));
        out.putLong("earned", d.getLong("earned"));
        out.putDouble("renown", d.getDouble("renown"));
        out.putLong("own", d.getLong("own"));
        out.putLong("npc", d.getLong("npc"));
        out.putInt("brand", b);
        out.putInt("color", d.getInt("color"));
        out.putBoolean("branded", d.getBoolean("branded"));
        out.putString("brandName", LabBrand.name(b, player));
        out.putString("code", LabBrand.code(b, player));
        out.putString("player", player);
        out.putInt("brands", LabBrand.brands());
        net.minecraft.nbt.ListTag names = new net.minecraft.nbt.ListTag(), codes = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < LabBrand.brands(); i++) {
            names.add(net.minecraft.nbt.StringTag.valueOf(LabBrand.name(i, player)));
            codes.add(net.minecraft.nbt.StringTag.valueOf(LabBrand.code(i, player)));
        }
        out.put("names", names);
        out.put("codes", codes);
        out.putIntArray("colors", LabBrand.COLORS.clone());
        out.putLong("rebrand", c().gradingLabRebrandCost);
        out.putLong("feeBase", c().gradingLabFeeBase);
        out.putDouble("feePct", c().gradingLabFeePct);
        out.putDouble("disc", discount(lvl));
        out.putInt("batch", MAX_BATCH);
        out.putDouble("decay", c().gradingLabRenownDecay);
        out.putInt("tillDays", c().labTillDays);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        int lvl = LabKit.level(d);
        String title = "tcgshop.empire.sys.gradinglab.name";
        switch (a.getString("op")) {
            case "collect" -> {
                long till = d.getLong("till");
                if (till <= 0 || !EmpireKit.pay(p, till)) break;
                d.putLong("till", 0);
                PhoneApps.notice(p, "success", title, "tcgshop.lab.collected", PriceService.format(till));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            case "upgrade" -> {
                if (lvl >= c().gradingLabMaxLevel) break;
                long cost = LabKit.upgradeCost(c().gradingLabUpgradeBase, c().gradingLabUpgradeGrowth, lvl);
                if (a.getLong("seen") != cost) { priceChanged(p, cost); break; }
                if (!EmpireKit.charge(p, cost, title)) break;
                d.putInt("lvl", lvl + 1);
                d.putLong("inv", EmpireKit.sat(d.getLong("inv"), cost));
                PhoneApps.notice(p, "success", title, "tcgshop.lab.upgraded", lvl + 1);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
            }
            case "brand" -> {
                int b = Math.floorMod(a.getInt("brand"), LabBrand.brands()), col = Math.floorMod(a.getInt("color"), LabBrand.COLORS.length);
                if (d.getBoolean("branded") && b == d.getInt("brand") && col == d.getInt("color")) break;
                long cost = d.getBoolean("branded") ? c().gradingLabRebrandCost : 0;
                if (a.getLong("seen") != cost) { priceChanged(p, cost); break; }
                if (!EmpireKit.charge(p, cost, title)) break;
                d.putInt("brand", b);
                d.putInt("color", col);
                d.putBoolean("branded", true);
                PhoneApps.notice(p, "success", title, "tcgshop.lab.branded", LabBrand.name(b, p.getGameProfile().getName()));
            }
            case "grade" -> grade(p, d, lvl, a);
            default -> { return; }
        }
        Empire.dirty(server);
        Empire.send(p);
    }

    private static void priceChanged(ServerPlayer p, long price) {
        PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
    }

    /** «Grade now»: slots (main inventory 0-35 / off hand 40) and the card ids the player saw in them. */
    private static void grade(ServerPlayer p, CompoundTag d, int lvl, CompoundTag a) {
        String title = "tcgshop.empire.sys.gradinglab.name";
        int[] slots = a.getIntArray("slots");
        ListTag ids = a.getList("ids", Tag.TAG_STRING);
        Set<Integer> unique = new HashSet<>();
        List<Integer> valid = new ArrayList<>();
        long fee = 0;
        for (int i = 0; i < slots.length && valid.size() < MAX_BATCH; i++) {
            int slot = slots[i];
            if (!unique.add(slot) || !Grading.restoreSlot(slot)) continue;
            ItemStack st = p.getInventory().getItem(slot);
            if (!CardInfo.isCard(st) || Grading.isGraded(st) || Grading.isDamaged(st)) continue;
            if (dev.tcgshop.lategame.staff.Counterfeits.is(st)) continue; // 1.3 (C4b): your own lab refuses counterfeits too
            if (i < ids.size() && !ids.getString(i).equals(CardInfo.id(st).toString())) continue; // the slot changed meanwhile
            valid.add(slot);
            fee = EmpireKit.sat(fee, fee(ShopServer.priceOf(st.copyWithCount(1), 1.0), lvl));
        }
        if (valid.isEmpty()) {
            PhoneApps.notice(p, "error", title, "tcgshop.lab.none_selected");
            return;
        }
        long seen = a.getLong("seen");
        if (fee > EmpireKit.sat(seen, Math.max(1, seen / 50))) { // prices moved by more than 2% since the player looked
            priceChanged(p, fee);
            return;
        }
        if (!EmpireKit.charge(p, fee, title)) return;
        MinecraftServer server = p.getServer();
        String player = p.getGameProfile().getName();
        int b = d.getInt("brand");
        String name = LabBrand.name(b, player), code = LabBrand.code(b, player);
        int rgb = LabBrand.color(d.getInt("color"));
        List<ItemStack> graded = new ArrayList<>();
        long before = 0, after = 0;
        for (int slot : valid) {
            ItemStack card = p.getInventory().getItem(slot).split(1);
            if (card.isEmpty()) continue;
            int g = Grading.roll(p.getRandom(), CardInfo.id(card));
            double luck = dev.tcgshop.lategame.difficulty.Difficulty.active().gradeLuck; // same second roll as CobbleGrade orders
            if (luck != 0 && p.getRandom().nextDouble() < Math.abs(luck)) {
                int g2 = Grading.roll(p.getRandom(), CardInfo.id(card));
                g = luck > 0 ? Math.max(g, g2) : Math.min(g, g2);
            }
            ItemStack out = LabBrand.brand(Grading.apply(card, g, GradingService.nextCert(server)), card, name, code, rgb);
            before += PriceService.priceCd(card);
            after += PriceService.priceCd(out);
            graded.add(out);
            if (g >= 100) CardAdvancements.grant(p, "grade_10");
            if (g >= 95) CardAdvancements.grant(p, "grade_95");
            if (g <= 20) CardAdvancements.grant(p, "grade_bad");
        }
        for (ItemStack g : graded) p.getInventory().placeItemBackInInventory(g.copy());
        d.putLong("own", EmpireKit.sat(d.getLong("own"), graded.size()));
        d.putDouble("renown", Math.min(100, d.getDouble("renown") + graded.size() * c().gradingLabRenownOwn));
        CardAdvancements.grant(p, "grade_send");
        p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
        if (Net.INSTANCE.canSend(p, GradePayloads.Reveal.ID)) Net.INSTANCE.send(p, new GradePayloads.Reveal(graded, before, after));
        TcgShop.LOGGER.info("[gradinglab] {} graded {} cards in their lab for {}", player, graded.size(), fee);
    }
}
