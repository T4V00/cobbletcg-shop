package dev.tcgshop.cobblemon;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0: which cards show a shiny Pokémon (CatchCards gives one for a shiny capture). A card is shiny when any of these hold:
 * <ol>
 *  <li>its rarity ({@link Rarity#of}, from the API's TCGplayer data) is a shiny one: Shiny Rare / Shiny Ultra Rare (Paldean
 *      Fates, Shiny Vault "SV" cards of Hidden Fates and Shining Fates: shiny_rare, shiny_rare_gx, shiny_rare_v, shiny_rare_vmax),
 *      TCG Pocket "One / Two Shiny" (pocket_shiny_1/2), Neo / Shining Legends "Shining" Pokémon, Gold Star (&#9734;) and Radiant
 *      Pokémon (both always printed in shiny colors);</li>
 *  <li>its catalog name ({@link CardCatalog#card}) is "Shining &lt;Pokémon&gt;" (Celebrations Classic Collection and SM promo
 *      reprints), "Radiant &lt;Pokémon&gt;" / "&lt;Pokémon&gt; Radiant", or a Gold Star name ("&#9734;" anywhere, or ending in " Star",
 *      except "Prism Star" and "Rising Star");</li>
 *  <li>its printed number starts with "SH" (DP / Platinum shiny subsets: Stormfront, Platinum, Supreme Victors, Arceus) or "SL"
 *      (Call of Legends "Shiny Legends").</li>
 * </ol>
 * The "SV" number prefix alone is not used: Sun &amp; Moon and Guardians Rising number some secret rares "SV" too (not shiny);
 * the real Shiny Vault cards already have a shiny rarity.
 */
public final class ShinyCards {
    private ShinyCards() {}

    /** Rarities that always mean a shiny-colored Pokémon. */
    public static final Set<Rarity> SHINY_RARITIES = EnumSet.of(Rarity.SHINY_RARE, Rarity.SHINY_ULTRA_RARE, Rarity.SHINY_RARE_GX,
            Rarity.SHINY_RARE_V, Rarity.SHINY_RARE_VMAX, Rarity.POCKET_SHINY_1, Rarity.POCKET_SHINY_2, Rarity.SHINING,
            Rarity.GOLD_STAR, Rarity.RADIANT_RARE);

    /** Pure: the shiny rule above, from the card's rarity, catalog name and printed number (null = unknown). */
    public static boolean isShiny(@Nullable Rarity rarity, @Nullable String name, @Nullable String number) {
        if (rarity != null && SHINY_RARITIES.contains(rarity)) return true;
        if (name != null) {
            String n = name.trim();
            if (n.startsWith("Shining ") || n.startsWith("Radiant ") || n.endsWith(" Radiant")) return true;
            if (n.indexOf('\u2606') >= 0) return true; // Gold Star "☆"
            if (n.endsWith(" Star") && !n.endsWith(" Prism Star") && !n.equals("Prism Star") && !n.endsWith("Rising Star")) return true;
        }
        if (number != null) {
            String no = number.trim();
            if (no.length() > 2 && (no.startsWith("SH") || no.startsWith("SL")) && Character.isDigit(no.charAt(2))) return true;
        }
        return false;
    }

    /** The shiny rule for a card id (rarity data + catalog entry; false for anything that is not a card). */
    public static boolean isShiny(@Nullable ResourceLocation id) {
        if (id == null || !CardInfo.isCard(id)) return false;
        CardCatalog.CardDef def = CardCatalog.card(CardInfo.setId(id), CardInfo.cardId(id));
        return isShiny(Rarity.of(id), def == null ? null : def.name(), def == null ? null : def.number());
    }

    public static boolean isShiny(Item item) {
        return isShiny(BuiltInRegistries.ITEM.getKey(item));
    }

    /** Shiny flag per card of a pool (same order). */
    public static boolean[] flags(List<Item> pool) {
        boolean[] out = new boolean[pool.size()];
        for (int i = 0; i < out.length; i++) out[i] = isShiny(pool.get(i));
        return out;
    }
}
