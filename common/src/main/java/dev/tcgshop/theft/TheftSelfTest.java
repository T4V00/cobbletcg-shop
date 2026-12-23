package dev.tcgshop.theft;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.MayorBattle;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.entity.LcsGuardEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5) selftest "theft": TheftCase state transitions on a detached instance (steal -> alarm timers ->
 * escape / caught / crime scene / stood down), Wanted bans and expiry, fine math, marks, old (1.0 beta 3) save loading and a
 * save round trip, TrainerBattle spec building / parsing, and a sword + a crossbow guard's stats. Nothing of the real save
 * is touched (the guards are spawned and discarded). Returns a summary; every failure is logged as a FAIL line.
 */
public final class TheftSelfTest {
    private TheftSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        int checks = 0;
        TheftConfig cfg = TheftConfig.INSTANCE;
        long now = 1_000_000L, day = TheftCase.DAY;
        UUID thief = UUID.nameUUIDFromBytes("tcgshop:selftest_thief".getBytes(StandardCharsets.UTF_8));
        String shop = "selftest_" + Long.toString(world.getGameTime(), 36);
        String v = TheftCase.shopVictim(shop), dim = world.dimension().location().toString();
        TheftCase t = new TheftCase();

        // ---- marks
        UUID col = UUID.nameUUIDFromBytes("tcgshop:selftest_collector".getBytes(StandardCharsets.UTF_8));
        checks++; if (!TheftCase.markFor(v).equals(v) || !TheftCase.victimOfMark(TheftCase.markFor(v)).equals(v)) fails.add("shop mark round trip");
        checks++; if (!TheftCase.markFor(TheftCase.collectorVictim(col)).equals(col.toString())
                || !TheftCase.victimOfMark(col.toString()).equals(TheftCase.collectorVictim(col))) fails.add("collector mark must stay the bare UUID");
        ItemStack paper = new ItemStack(Items.PAPER);
        TheftCase.mark(paper, v);
        checks++; if (!v.equals(TheftCase.markOf(paper))) fails.add("stack mark: " + TheftCase.markOf(paper));
        TheftCase.strip(paper);
        checks++; if (TheftCase.markOf(paper) != null) fails.add("strip left the mark");

        // ---- 2.1.1: sealed products, packs and boxes are stealable: marked like cards, labelled, named back, hot
        ItemStack firstSealed = ItemStack.EMPTY;
        for (ItemStack cs : dev.tcgshop.shop.sealed.SealedProducts.creativeStacks())
            if (dev.tcgshop.shop.sealed.SealedProducts.is(cs) && dev.tcgshop.shop.sealed.SealedProducts.kind(cs) != null) { firstSealed = cs; break; }
        if (!firstSealed.isEmpty()) {
            ItemStack etb = firstSealed.copyWithCount(1);
            String label = TheftCase.labelOf(etb);
            checks++; if (!label.startsWith("sealed:")) fails.add("sealed label: " + label);
            checks++; if (TheftCase.stackOfLabel(label).isEmpty()
                    || !TheftCase.labelOf(TheftCase.stackOfLabel(label)).equals(label)) fails.add("sealed label round trip: " + label);
            checks++; if (TheftCase.cardName(label).getString().equals("?") || TheftCase.cardName(label).getString().equals(label))
                fails.add("sealed name: " + TheftCase.cardName(label).getString());
            TheftCase.mark(etb, v);
            checks++; if (!v.equals(TheftCase.markOf(etb)) || dev.tcgshop.shop.sealed.SealedProducts.kind(etb) == null)
                fails.add("sealed mark broke the product");
            TheftCase ts = new TheftCase();
            ts.openRaw(v, thief, label, dev.tcgshop.shop.CardSales.unitValue(etb), now, dim);
            checks++; if (!ts.isHotMark(TheftCase.markOf(etb)) || ts.get(v).value <= 0) fails.add("sealed theft: not hot / no value");
            TheftCase.Effects se = ts.settle(v, TheftCase.Outcome.CAUGHT, now + 5);
            checks++; if (se == null || !label.equals(se.card()) || se.fine() != TheftCase.fine(se.value(), cfg.fineMultiplier) || !ts.isHotMark(TheftCase.markOf(etb)))
                fails.add("sealed caught: " + se);
        } else fails.add("no sealed products to test with");
        ItemStack box = dev.tcgshop.shop.BoosterBox.of("sv1");
        checks++; if (!"box:sv1".equals(TheftCase.labelOf(box)) || !TheftCase.stackOfLabel("box:sv1").is(dev.tcgshop.shop.TcgBlocks.BOOSTER_BOX_ITEM))
            fails.add("box label: " + TheftCase.labelOf(box));
        checks++; if (!TheftCase.labelOf(new ItemStack(Items.PAPER)).equals("item:minecraft:paper")
                || !TheftCase.stackOfLabel("item:minecraft:paper").is(Items.PAPER) || !TheftCase.stackOfLabel("item:nope:missing").isEmpty())
            fails.add("item label");

        // ---- steal: the case opens, the card is hot
        TheftCase.Case c = t.openRaw(v, thief, "selftest:card", 1234, now, dim);
        checks++; if (t.get(v) != c || !t.hasShopCases() || t.byThief(thief).size() != 1) fails.add("open: case not indexed");
        checks++; if (!t.isHotMark(TheftCase.markFor(v))) fails.add("open: card not hot");
        checks++; if (!shop.equals(c.shopId()) || c.collector() != null) fails.add("open: shop id " + c.shopId());

        // ---- alarm timers (escape by distance / by length, reinforcements)
        checks++; if (ShopTheft.timeout(c, now + 10, cfg) != null) fails.add("timeout too early");
        checks++; if (ShopTheft.timeout(c, now + cfg.guardGiveUpTicks + 1, cfg) != TheftCase.Outcome.ESCAPED) fails.add("give-up escape missing");
        c.lastNear = now + cfg.guardHuntTicks; // guards always near: only the hunt length ends it
        checks++; if (ShopTheft.timeout(c, now + cfg.guardHuntTicks, cfg) != null) fails.add("timeout while guards are near");
        checks++; if (ShopTheft.timeout(c, now + cfg.guardHuntTicks + 1, cfg) != TheftCase.Outcome.ESCAPED) fails.add("hunt length escape missing");
        long due = now + cfg.reinforceAfterSeconds * 20L;
        checks++; if (ShopTheft.reinforceDue(c, due - 1, cfg) || !ShopTheft.reinforceDue(c, due, cfg)) fails.add("reinforcement time");
        c.reinforced = true;
        checks++; if (ShopTheft.reinforceDue(c, due + 100, cfg)) fails.add("reinforcements twice");

        // ---- escape -> Wanted + ban + reputation
        TheftCase.Effects e = t.settle(v, TheftCase.Outcome.ESCAPED, now);
        checks++; if (e == null || e.rep() != cfg.escapeRepLoss || e.infamy() != cfg.escapeInfamy || e.wantedDays() != cfg.wantedDays || e.fine() != 0)
            fails.add("escape effects: " + e);
        checks++; if (t.get(v) != null || t.hasShopCases() || t.isHotMark(TheftCase.markFor(v))) fails.add("escape: case still open / card still hot");
        long until = now + cfg.wantedDays * day;
        if (cfg.wantedDays > 0) {
            checks++; if (t.wantedUntilAt(thief, now) != until) fails.add("wanted until " + t.wantedUntilAt(thief, now) + " != " + until);
            checks++; if (!t.isBannedAt(thief, shop, now) || t.isBannedAt(thief, "another_shop", now)) fails.add("ban scope");
            // ---- Wanted expiry
            checks++; if (t.wantedUntilAt(thief, until - 1) == 0 || t.wantedUntilAt(thief, until) != 0) fails.add("wanted end tick");
            checks++; if (!t.expireWanted(until + 1) || !t.wanted.isEmpty() || t.isBannedAt(thief, shop, until + 1)) fails.add("wanted expiry");
        }
        checks++; if (t.settle(v, TheftCase.Outcome.ESCAPED, now) != null) fails.add("closing twice");

        // ---- caught -> voided card + fine
        t.openRaw(v, thief, "selftest:card", 1234, now, dim);
        TheftCase.Effects caught = t.settle(v, TheftCase.Outcome.CAUGHT, now);
        long fine = TheftCase.fine(1234, cfg.fineMultiplier);
        checks++; if (caught == null || caught.fine() != fine || caught.wantedDays() != 0 || caught.rep() != 0) fails.add("caught effects: " + caught);
        checks++; if (t.voided(v) == null || t.voided(v).settled || !t.isHotMark(TheftCase.markFor(v))) fails.add("caught: card not voided / not hot");
        checks++; if (t.wantedUntilAt(thief, now) != 0) fails.add("caught must not make Wanted");

        // ---- fine math
        checks++; if (TheftCase.fine(1000, 2.0) != 2000 || TheftCase.fine(0, 2.0) != 0 || TheftCase.fine(1000, 0) != 0
                || TheftCase.fine(333, 1.5) != 500 || TheftCase.fine(-5, 2) != 0 || TheftCase.fine(Long.MAX_VALUE / 2, 20) <= 0)
            fails.add("fine math");

        // ---- every guard down -> crime scene + 75% of the escape penalty
        t.openRaw(v, thief, "selftest:card", 500, now, dim);
        TheftCase.Effects crime = t.settle(v, TheftCase.Outcome.GUARDS_DEFEATED, now);
        double f = cfg.guardsDefeatedPenaltyFactor;
        checks++; if (crime == null || crime.crimeSceneUntil() != now + cfg.crimeSceneDays * day
                || crime.rep() != Math.min(100, (int) Math.round(cfg.escapeRepLoss * f))
                || crime.wantedDays() != (int) Math.ceil(cfg.wantedDays * f)) fails.add("crime scene effects: " + crime);

        // ---- every guard stood down -> Wanted only
        t.openRaw(v, thief, "selftest:card", 500, now, dim);
        TheftCase.Effects down = t.settle(v, TheftCase.Outcome.STOOD_DOWN, now);
        checks++; if (down == null || down.rep() != 0 || down.fine() != 0 || down.crimeSceneUntil() != 0 || down.wantedDays() != cfg.wantedDays)
            fails.add("stood down effects: " + down);

        // ---- old save (1.0 beta 3 .. 1.8: bare collector UUID keys) and a 1.9.0 round trip
        UUID col2 = UUID.nameUUIDFromBytes("tcgshop:selftest_collector2".getBytes(StandardCharsets.UTF_8));
        CompoundTag old = new CompoundTag(), hs = new CompoundTag(), vs = new CompoundTag(), h = new CompoundTag(), vo = new CompoundTag();
        h.putUUID("thief", thief); h.putString("card", "selftest:a"); h.putLong("start", 5); h.putLong("last_seen", 9);
        hs.put(col.toString(), h);
        hs.put("not-a-uuid", h.copy());
        vo.putUUID("thief", thief); vo.putString("card", "selftest:b"); vo.putLong("time", 7); vo.putBoolean("settled", false);
        vs.put(col2.toString(), vo);
        old.put("hunts", hs);
        old.put("voided", vs);
        TheftCase loaded = TheftCase.fromNbt(old, world.registryAccess());
        TheftCase.Case lc = loaded.get(TheftCase.collectorVictim(col));
        checks++; if (lc == null || lc.lastSeen != 9 || lc.lastNear != 9 || !loaded.collectorHunts().contains(col) || loaded.hasShopCases())
            fails.add("old hunt did not load as a collector victim");
        checks++; if (loaded.cases.size() != 1) fails.add("a broken old key was loaded");
        checks++; if (loaded.voided(TheftCase.collectorVictim(col2)) == null || !loaded.isHotMark(col2.toString())) fails.add("old voided did not load");
        TheftCase.Case sc = loaded.openRaw(v, thief, "selftest:c", 777, now, dim);
        sc.reinforced = true;
        sc.guardsKilled = 2;
        loaded.markWanted(thief, shop, 3, now);
        CompoundTag saved = loaded.save(new CompoundTag(), world.registryAccess());
        checks++; if (!saved.getCompound("hunts").contains(col.toString())) fails.add("collector hunts must keep the bare UUID key");
        TheftCase rt = TheftCase.fromNbt(saved, world.registryAccess());
        TheftCase.Case rc = rt.get(v);
        checks++; if (rc == null || rc.value != 777 || !dim.equals(rc.dim) || !rc.reinforced || rc.guardsKilled != 2 || !rt.hasShopCases())
            fails.add("shop case round trip");
        checks++; if (rt.wantedUntilAt(thief, now) != now + 3 * day || !rt.isBannedAt(thief, shop, now) || rt.get(TheftCase.collectorVictim(col)) == null)
            fails.add("wanted / collector round trip");

        // ---- TrainerBattle specs
        List<String> team = TrainerBattle.teamFromPool(LcsGuards.POOL, RandomSource.create(42), 3, 57);
        Set<String> species = new HashSet<>();
        boolean specsOk = team.size() == 3;
        for (String s : team) {
            TrainerBattle.Spec sp = TrainerBattle.parseSpec(s);
            species.add(sp.species());
            specsOk &= sp.level() == 57 && sp.evs().size() == 2 && sp.props().contains("uncatchable=yes") && !sp.props().contains("|")
                    && sp.props().startsWith(sp.species() + " level=57 ");
        }
        checks++; if (!specsOk || species.size() != 3) fails.add("teamFromPool: " + team);
        checks++; if (TrainerBattle.parseSpec(TrainerBattle.teamFromPool(LcsGuards.POOL, RandomSource.create(1), 1, 250).get(0)).level() != 100)
            fails.add("team level clamp");
        checks++; if (TrainerBattle.teamFromPool(LcsGuards.POOL, RandomSource.create(1), 99, 50).size() != LcsGuards.POOL.size()) fails.add("pool overdraw");
        TrainerBattle.Spec bare = TrainerBattle.parseSpec("pikachu");
        checks++; if (!bare.species().equals("pikachu") || bare.level() != 50 || !bare.evs().isEmpty()) fails.add("bare spec: " + bare);
        TrainerBattle.Spec mayor = TrainerBattle.parseSpec(MayorBattle.teamSpecs(0, 61).get(0));
        checks++; if (mayor.level() != 61 || !mayor.evs().isEmpty()) fails.add("Mayor spec: " + mayor);

        // ---- guards: stats x difficulty, weapons (spawned and removed right away)
        LcsGuardEntity sword = null, bow = null;
        try {
            double scale = cfg.guardScale();
            sword = LcsGuards.spawnAt(world, shop, base.offset(3, 0, 0), false);
            bow = LcsGuards.spawnAt(world, shop, base.offset(5, 0, 0), true);
            checks++; if (Math.abs(sword.getMaxHealth() - cfg.guardHealth * scale) > 0.5) fails.add("guard health " + sword.getMaxHealth());
            checks++; if (Math.abs(sword.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) - Math.max(1, cfg.guardDamage * scale - 7)) > 0.01
                    || Math.abs(bow.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) - Math.max(1, cfg.guardDamage * scale)) > 0.01)
                fails.add("guard damage");
            checks++; if (!sword.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.NETHERITE_SWORD) || !bow.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.CROSSBOW))
                fails.add("guard weapons");
            checks++; if (Math.abs(sword.getAttributeBaseValue(Attributes.KNOCKBACK_RESISTANCE) - cfg.guardKnockbackResistance) > 1e-6
                    || Math.abs(sword.getAttributeBaseValue(Attributes.FOLLOW_RANGE) - Math.min(dev.tcgshop.entity.LcsGuardEntity.PATH_RANGE, cfg.guardFollowRange)) > 1e-6) fails.add("guard attributes");
            checks++; if (sword.isHunting() || sword.maxHuntEdits() != 0 || LcsGuards.active(shop).size() != 2) fails.add("idle guard state");
            sword.chasingThief = true;
            checks++; if (sword.maxHuntEdits() != cfg.guardMaxBlockEdits) fails.add("chasing guard edit budget");
        } catch (Throwable ex) {
            fails.add("guards: " + ex);
        } finally {
            if (sword != null) sword.discard();
            if (bow != null) bow.discard();
        }
        checks++; if (!LcsGuards.loaded(shop).isEmpty()) fails.add("discarded guards still indexed");

        for (String fl : fails) TcgShop.LOGGER.error("[selftest] theft FAIL: {}", fl);
        return String.format(Locale.ROOT, "%d/%d checks OK (cases, timers, Wanted, fines, crime scene, stand-down, old save, specs, guards)%s",
                checks - fails.size(), checks, fails.isEmpty() ? "" : " - " + fails.size() + " FAILED");
    }
}
