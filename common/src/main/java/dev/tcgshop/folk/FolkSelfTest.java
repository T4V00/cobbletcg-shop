package dev.tcgshop.folk;

import dev.tcgshop.entity.TcgEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;

/** 2.7.0: every neighbour has all their texts and spawns; residents are saved with role and home, passers-by are not; the armed ones attack. */
public final class FolkSelfTest {
    private FolkSelfTest() {}

    private static void check(boolean ok, String msg) { if (!ok) throw new IllegalStateException(msg); }

    public static String run(ServerLevel w, BlockPos at) {
        for (String k : FolkLines.all()) check(Language.getInstance().has(k), "no text " + k);
        check(!Language.getInstance().has("tcgshop.folk.tip." + FolkLines.TIPS), "more tips than FolkLines.TIPS");
        int armed = 0;
        for (FolkRole r : FolkRole.values()) {
            TownsfolkEntity e = TcgEntities.TOWNSFOLK.create(w);
            e.setup(r);
            e.moveTo(at.getX() + 0.5, at.getY() + 4, at.getZ() + 0.5, 0, 0);
            check(w.addFreshEntity(e), r + " was not added");
            check(!e.shouldBeSaved(), r + ": a passer-by would be saved");
            e.settle(at);
            check(e.shouldBeSaved(), r + ": a resident would be lost");
            CompoundTag t = new CompoundTag();
            e.saveWithoutId(t);
            TownsfolkEntity b = TcgEntities.TOWNSFOLK.create(w);
            b.load(t);
            check(b.role() == r && b.settled() && b.npcSkin() == e.npcSkin(), r + " changed after loading");
            if (r.armed) {
                Zombie z = EntityType.ZOMBIE.create(w);
                z.moveTo(e.getX() + 1, e.getY(), e.getZ(), 0, 0);
                w.addFreshEntity(z);
                float hp = z.getHealth();
                e.doHurtTarget(z);
                check(z.getHealth() < hp, r + " cannot defend anybody");
                z.discard();
                armed++;
            }
            e.discard();
            b.discard();
        }
        return FolkRole.values().length + " neighbours (" + armed + " armed), " + FolkLines.all().size() + " texts";
    }
}
