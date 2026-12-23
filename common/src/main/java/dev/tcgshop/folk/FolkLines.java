package dev.tcgshop.folk;

import dev.tcgshop.foes.FoeEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/** 2.7.0: which line somebody says: about their work, a piece of advice, or what is going on around them. */
public final class FolkLines {
    private FolkLines() {}

    /** Lines per set (tools/lang_fragments/zzzz_270.json; the selftest checks them). */
    static final int OWN = 4, TIPS = 36, GIFT = 4, NIGHT = 5, RAIN = 5, DANGER = 4, SHOP = 4;

    static String pick(TownsfolkEntity e, ServerPlayer p, int last) {
        ServerLevel w = (ServerLevel) e.level();
        RandomSource r = e.getRandom();
        if (!w.getEntitiesOfClass(FoeEntity.class, e.getBoundingBox().inflate(24), f -> !f.out()).isEmpty()) return "tcgshop.folk.line.danger." + r.nextInt(DANGER);
        List<String> pool = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            pool.add("tcgshop.folk.line." + e.role().key + "." + r.nextInt(OWN));
            pool.add("tcgshop.folk.tip." + r.nextInt(TIPS));
        }
        if (w.isNight()) pool.add("tcgshop.folk.line.night." + r.nextInt(NIGHT));
        if (w.isRainingAt(e.blockPosition().above())) pool.add("tcgshop.folk.line.rain." + r.nextInt(RAIN));
        if (!dev.tcgshop.shop.ShopZones.ownedBy(p.server, p.getUUID()).isEmpty()) pool.add("tcgshop.folk.line.shop." + r.nextInt(SHOP));
        String k = pool.get(r.nextInt(pool.size()));
        return k.hashCode() == last ? "tcgshop.folk.tip." + r.nextInt(TIPS) : k;
    }

    /** Every key a line can have (selftest). */
    static List<String> all() {
        List<String> out = new ArrayList<>();
        for (FolkRole r : FolkRole.values()) {
            out.add("tcgshop.folk." + r.key);
            out.add("tcgshop.folk." + r.key + ".f");
            out.add("tcgshop.role.folk." + r.key);
            for (int i = 0; i < OWN; i++) out.add("tcgshop.folk.line." + r.key + "." + i);
        }
        for (int i = 0; i < TIPS; i++) out.add("tcgshop.folk.tip." + i);
        String[] sets = {"gift", "night", "rain", "danger", "shop"};
        int[] n = {GIFT, NIGHT, RAIN, DANGER, SHOP};
        for (int s = 0; s < n.length; s++) for (int i = 0; i < n[s]; i++) out.add("tcgshop.folk.line." + sets[s] + "." + i);
        return out;
    }
}
