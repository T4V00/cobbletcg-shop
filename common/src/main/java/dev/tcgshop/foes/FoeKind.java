package dev.tcgshop.foes;

import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * 2.7.0: the people who come to hurt you. Everybody is unnamed; the look comes from the skin role of the same key.
 * mons: "species/style" they send out, style = what its hits do ({@link FoeMons}). minChapter: story chapter from which
 * they may show up on their own.
 */
public enum FoeKind {
    ROCKET_GRUNT("rocket_grunt", Side.DON, 24, 4, 0.31, 1, Items.IRON_SWORD, 2, List.of("koffing/poison", "zubat/drain", "ekans/poison", "rattata/hit")),
    ROCKET_POACHER("rocket_poacher", Side.DON, 22, 3, 0.29, 1, Items.BOW, 2, List.of("houndour/fire", "sneasel/ice", "mightyena/hit")),
    ROCKET_SCIENTIST("rocket_scientist", Side.DON, 22, 3, 0.28, 1, Items.SPLASH_POTION, 3, List.of("magnemite/shock", "voltorb/shock", "grimer/poison", "porygon/shock")),
    DON_ENFORCER("don_enforcer", Side.DON, 46, 7, 0.26, 1, Items.IRON_AXE, 3, List.of("bisharp/hit", "machoke/hit", "granbull/hit")),
    DON_COLLECTOR("don_collector", Side.DON, 28, 4, 0.34, 1, Items.STICK, 3, List.of("persian/hit", "murkrow/dark", "liepard/dark")),
    ROCKET_ELITE("rocket_elite", Side.DON, 60, 7, 0.33, 2, Items.DIAMOND_SWORD, 4, List.of("houndoom/fire", "weezing/poison", "crobat/drain", "arbok/poison")),
    SCALPER_THUG("scalper_thug", Side.SCALPERS, 20, 4, 0.33, 1, Items.WOODEN_SWORD, 1, List.of("meowth/hit", "purrloin/dark", "scraggy/hit", "poochyena/hit")),
    SCALPER_THROWER("scalper_thrower", Side.SCALPERS, 18, 2, 0.30, 1, Items.BRICK, 1, List.of("nickit/dark", "croagunk/poison", "trubbish/poison")),
    SCALPER_BOSS("scalper_boss", Side.SCALPERS, 90, 8, 0.30, 3, Items.GOLDEN_AXE, 1, List.of("krookodile/hit", "drapion/poison", "honchkrow/dark", "obstagoon/dark"));

    public enum Side { DON, SCALPERS }

    public final String key;
    public final Side side;
    public final double health, damage, speed;
    public final int pokemon;
    public final Item weapon;
    public final int minChapter;
    public final List<String> mons;

    FoeKind(String key, Side side, double health, double damage, double speed, int pokemon, Item weapon, int minChapter, List<String> mons) {
        this.key = key;
        this.side = side;
        this.health = health;
        this.damage = damage;
        this.speed = speed;
        this.pokemon = pokemon;
        this.weapon = weapon;
        this.minChapter = minChapter;
        this.mons = mons;
    }

    public boolean boss() { return this == SCALPER_BOSS || this == ROCKET_ELITE; }

    /** Name shown in a Pokemon battle (Cobblemon wants plain text). */
    public String trainerName() {
        StringBuilder b = new StringBuilder();
        for (String w : key.split("_")) b.append(b.isEmpty() ? "" : " ").append(w.equals("don") ? "Don's" : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        return b.toString();
    }

    public boolean ranged() { return this == ROCKET_POACHER || this == ROCKET_SCIENTIST || this == SCALPER_THROWER; }

    public static FoeKind byKey(String k) {
        for (FoeKind f : values()) if (f.key.equals(k)) return f;
        return ROCKET_GRUNT;
    }
}
