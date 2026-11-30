package dev.tcgshop.lategame.finish;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardExtras;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 43) Premium slab finishes (Empire system "finishes"): gold-plated, holographic and black diamond slab
 * finishes for the graded card held in a hand (main hand, or the off hand while the phone is in the main hand). Fee = finishFeeBase + finishFeeShare x the slab's value without any
 * finish; the slab must be at least finishMinGrade; its value is then multiplied by finishMult (stored on the slab,
 * CardExtras.FINISH). One finish per slab: a better one replaces it (full fee again), a lower or equal one is refused.
 * Cracking the slab removes the finish. Only stacks of one slab are finished.
 * <p>
 * Save: Empire.data(player, "finishes") = {done: [count per finish], spent}.
 */
public final class SlabFinishes implements EmpireSystem {
    public static final String ID = "finishes";

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 37; }
    @Override public long defaultUnlockPrice() { return 2_000_000_000L; }
    @Override public String icon() { return "minecraft:gold_ingot"; }
    @Override public boolean enabled() { return c().finishesEnabled; }

    static long baseValue(ItemStack slab) {
        ItemStack bare = slab.copyWithCount(1);
        bare.remove(CardExtras.FINISH);
        return PriceService.priceCd(bare);
    }

    static long fee(int f, long base) {
        return EmpireKit.sat(c().finishFeeBase[f], EmpireKit.mul(base, c().finishFeeShare[f]));
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putLong("spent", d.getLong("spent"));
        ItemStack hand = dev.tcgshop.lategame.cards.CardsKit.held(p);
        boolean slab = CardInfo.isCard(hand) && Grading.isGraded(hand);
        out.putBoolean("slab", slab);
        if (CardInfo.isCard(hand)) out.put("item", hand.copyWithCount(1).save(p.registryAccess()));
        ListTag l = new ListTag();
        long base = slab ? baseValue(hand) : 0;
        int cur = slab ? CardExtras.finish(hand) : -1;
        if (slab) {
            out.putInt("grade", Grading.grade(hand));
            out.putInt("cert", Grading.cert(hand));
            out.putInt("count", hand.getCount());
            out.putLong("base", base);
            out.putLong("now", PriceService.priceCd(hand));
            out.putInt("cur", cur);
        }
        for (int f = 0; f < CardExtras.FINISHES.length; f++) {
            CompoundTag t = new CompoundTag();
            t.putDouble("mult", c().finishMult[f]);
            t.putInt("min", c().finishMinGrade[f]);
            t.putLong("feeBase", c().finishFeeBase[f]);
            t.putDouble("feeShare", c().finishFeeShare[f]);
            if (slab) {
                t.putLong("fee", fee(f, base));
                t.putLong("after", EmpireKit.mul(base, c().finishMult[f]));
                t.putBoolean("ok", Grading.grade(hand) >= c().finishMinGrade[f] && f > cur && hand.getCount() == 1);
            }
            l.add(t);
        }
        out.put("finishes", l);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"apply".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.finishes.name";
        if (!c().finishesEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            return;
        }
        int f = a.getInt("f");
        if (f < 0 || f >= CardExtras.FINISHES.length) return;
        ItemStack hand = dev.tcgshop.lategame.cards.CardsKit.held(p);
        if (!CardInfo.isCard(hand) || !Grading.isGraded(hand) || Grading.cert(hand) != a.getInt("cert")) {
            PhoneApps.notice(p, "error", title, "tcgshop.finish.err.hand");
            Empire.send(p);
            return;
        }
        if (hand.getCount() != 1) {
            PhoneApps.notice(p, "error", title, "tcgshop.finish.err.stack");
            return;
        }
        if (Grading.grade(hand) < c().finishMinGrade[f]) {
            PhoneApps.notice(p, "error", title, "tcgshop.finish.err.grade", Grading.format(c().finishMinGrade[f]));
            return;
        }
        if (CardExtras.finish(hand) >= f) {
            PhoneApps.notice(p, "error", title, "tcgshop.finish.err.better");
            return;
        }
        long fee = fee(f, baseValue(hand)), seen = a.getLong("seen");
        if (fee > EmpireKit.sat(seen, Math.max(1, seen / 50))) { // the slab's value follows the market: 2 % tolerance
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(fee));
            Empire.send(p);
            return;
        }
        if (!EmpireKit.charge(p, fee, title)) return;
        CardExtras.applyFinish(hand, f, c().finishMult[f]);
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        int[] done = d.getIntArray("done");
        if (done.length < CardExtras.FINISHES.length) done = java.util.Arrays.copyOf(done, CardExtras.FINISHES.length);
        done[f]++;
        d.putIntArray("done", done);
        d.putLong("spent", EmpireKit.sat(d.getLong("spent"), fee));
        Empire.dirty(p.getServer());
        PhoneApps.notice(p, "success", title, "tcgshop.finish.done", PhoneApps.KEY_ARG + "tcgshop.finish." + CardExtras.FINISHES[f], PriceService.format(fee),
                PriceService.format(PriceService.priceCd(hand)));
        var w = p.serverLevel();
        w.sendParticles(f == 2 ? ParticleTypes.GLOW : ParticleTypes.WAX_ON, p.getX(), p.getY() + 1.2, p.getZ(), 30, 0.4, 0.4, 0.4, 0.1);
        w.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.2f);
        p.displayClientMessage(Component.translatable("tcgshop.finish.chat", hand.getHoverName(), Component.translatable("tcgshop.finish." + CardExtras.FINISHES[f]))
                .withColor(CardExtras.FINISH_COLORS[f] & 0xFFFFFF).withStyle(ChatFormatting.BOLD), false);
        TcgShop.LOGGER.info("[finishes] {} applied {} to cert {} for {}", p.getGameProfile().getName(), CardExtras.FINISHES[f], Grading.cert(hand), fee);
        Empire.send(p);
    }
}
