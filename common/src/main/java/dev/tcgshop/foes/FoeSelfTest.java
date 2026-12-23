package dev.tcgshop.foes;

import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.entity.TcgEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/** 2.7.0: every attacker spawns, hits, throws, sends real species out, and calls them back when it falls; waves; texts. */
public final class FoeSelfTest {
    private FoeSelfTest() {}

    private static void check(boolean ok, String msg) { if (!ok) throw new IllegalStateException(msg); }

    public static String run(ServerLevel w, BlockPos at) {
        Language l = Language.getInstance();
        for (String s : new String[]{"don", "scalper"}) for (String c : new String[]{"send", "fight", "arrive", "beaten"}) for (int i = 0; i < 3; i++)
            check(l.has("tcgshop.foe.line." + s + "." + c + "." + i), "no text " + s + " " + c + " " + i);
        for (String s : new String[]{"don", "scalpers"}) for (String c : new String[]{"bar", "warning", "won", "lost"}) check(l.has("tcgshop.foe.raid." + s + "." + c), "no raid text " + c);
        int sent = 0, thrown = 0;
        boolean cobblemon = CobblemonActors.available();
        for (FoeKind k : FoeKind.values()) {
            check(l.has("tcgshop.foe." + k.key) && l.has("tcgshop.role.foe." + k.key), "no name for " + k.key);
            check(k.damage > 0 && k.pokemon > 0 && !k.mons.isEmpty(), k.key + " is harmless");
            for (String m : k.mons) check(!cobblemon || CobblemonActors.speciesOk(m.substring(0, m.indexOf('/'))), "unknown species " + m);
            FoeEntity f = TcgEntities.FOE.create(w);
            Mob dummy = EntityType.IRON_GOLEM.create(w);
            f.setup(k, null);
            f.moveTo(at.getX() + 0.5, at.getY() + 4, at.getZ() + 0.5, 0, 0);
            dummy.moveTo(at.getX() + 2.5, at.getY() + 4, at.getZ() + 0.5, 0, 0);
            dummy.setNoAi(true);
            check(w.addFreshEntity(f) && w.addFreshEntity(dummy), k.key + " was not added");
            check(!f.getType().canSerialize(), k.key + " would be saved");
            float before = dummy.getHealth();
            f.doHurtTarget(dummy);
            check(dummy.getHealth() < before, k.key + " does no damage");
            if (k.ranged()) {
                int n = w.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class, f.getBoundingBox().inflate(6)).size();
                f.performRangedAttack(dummy, 1);
                List<net.minecraft.world.entity.projectile.Projectile> p = w.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class, f.getBoundingBox().inflate(6));
                check(p.size() > n, k.key + " throws nothing");
                p.forEach(net.minecraft.world.entity.Entity::discard);
                thrown++;
            }
            if (cobblemon) {
                FoeMons m = new FoeMons(f);
                dummy.invulnerableTime = 0;
                float hp = dummy.getHealth();
                boolean hurt = false;
                for (int i = 0; i < 260 && !hurt; i++) {
                    m.tick(w, dummy);
                    hurt = dummy.getHealth() < hp;
                    dummy.invulnerableTime = 0;
                }
                check(m.alive() == 1, k.key + " sent nobody out");
                check(hurt, k.key + ": their Pokemon does no damage");
                m.recall();
                check(m.alive() == 0 && w.getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(12), e -> e.isAlive() && e.getTags().contains("tcgshop_foe_mon")).isEmpty(), k.key + ": a Pokemon stayed behind");
                sent++;
            }
            f.discard();
            dummy.discard();
        }
        for (FoeKind.Side s : FoeKind.Side.values()) for (int c = 1; c <= 6; c++)
            for (List<FoeKind> wave : Foes.waves(s, c)) {
                check(!wave.isEmpty(), "empty wave " + s + " chapter " + c);
                for (FoeKind k : wave) check(k.side == s && Foes.fits(k, Math.max(2, c)), "bad wave " + s + " chapter " + c);
            }
        FoeConfig cfg = new FoeConfig();
        cfg.stealShare = 9;
        cfg.damageMultiplier = -1;
        cfg.sanitize();
        check(cfg.stealShare == 1 && cfg.damageMultiplier == 0, "config not clamped");
        return FoeKind.values().length + " attackers, " + thrown + " that throw, " + sent + " that send Pokemon";
    }
}
