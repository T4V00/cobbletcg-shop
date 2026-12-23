package dev.tcgshop.partners.games;

import dev.masterball.api.card.ArtSources;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.cobblemon.MonProgress;
import dev.tcgshop.cobblemon.MonTrades;
import dev.tcgshop.compat.CobblemonDex;
import dev.tcgshop.entity.CardPools;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** 2.4.0 (partner games): makes a {@link Round} from the installed species, cards and prices. Server thread. */
final class PuzzleMaker {
    private PuzzleMaker() {}

    /**
     * A round of that kind, or of the next kind that can be made (no species data, no card art on the client...); null when
     * not even card prices are available.
     */
    static @Nullable Round make(Partners.Partner partner, String kind, long seed, int level, List<String> recent, boolean art) {
        List<String> tryKinds = new ArrayList<>(List.of(kind));
        for (String k : List.of(Daily.WHO, Daily.LETTERS, Daily.HILO)) if (!tryKinds.contains(k)) tryKinds.add(k);
        Daily.Lean lean = lean(partner);
        for (String k : tryKinds) {
            if (k.equals(Daily.CLOSE) && !art) continue;
            Random r = new Random(Daily.mix(seed, k.hashCode()));
            Round out = switch (k) {
                case Daily.WHO -> species(k, CobblemonDex.playable(), lean, level, recent, r);
                case Daily.LETTERS -> letters(lean, level, recent, r);
                case Daily.CLOSE -> close(lean, level, recent, r);
                default -> hilo(level, r);
            };
            if (out != null) {
                out.level = level;
                return out;
            }
        }
        return null;
    }

    /** The partner's own types: those at least two of their Pokemon share, else their most common one. */
    static Daily.Lean lean(Partners.Partner partner) {
        Map<String, Integer> count = new HashMap<>();
        Set<String> mons = new HashSet<>();
        for (String s : partner.mons()) {
            Mon m = CobblemonDex.find(s);
            if (m == null) continue;
            mons.add(m.id());
            for (String t : m.types()) count.merge(t, 1, Integer::sum);
        }
        int top = count.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        Set<String> types = new HashSet<>();
        count.forEach((t, n) -> { if (n >= Math.min(2, top)) types.add(t); });
        return new Daily.Lean(types, Mon.genOfRegion(partner.region()), mons);
    }

    private static @Nullable Round species(String kind, List<Mon> pool, Daily.Lean lean, int level, List<String> recent, Random r) {
        Mon m = Daily.pick(pool, lean, level, recent, r);
        if (m == null) return null;
        Round out = new Round(kind);
        out.answer = m;
        return out;
    }

    private static @Nullable Round letters(Daily.Lean lean, int level, List<String> recent, Random r) {
        List<Mon> pool = new ArrayList<>();
        for (Mon m : CobblemonDex.playable()) if (Daily.word(m.id()) && Daily.answerLength(m.id(), level)) pool.add(m);
        return species(Daily.LETTERS, pool, lean, level, recent, r);
    }

    private static @Nullable Round close(Daily.Lean lean, int level, List<String> recent, Random r) {
        List<Mon> pool = new ArrayList<>();
        for (Mon m : CobblemonDex.playable()) if (!MonTrades.cardsOf(m.id()).isEmpty()) pool.add(m);
        for (int attempt = 0; attempt < 12; attempt++) {
            Round out = species(Daily.CLOSE, pool, lean, level, recent, r);
            if (out == null) return null;
            List<ResourceLocation> cards = new ArrayList<>();
            for (Item it : MonTrades.cardsOf(out.answer.id())) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
                if (pictured(id)) cards.add(id);
            }
            if (cards.isEmpty()) continue;
            out.card = cards.get(r.nextInt(cards.size())).toString();
            out.focusX = 0.34f + r.nextFloat() * 0.32f;
            out.focusY = 0.24f + r.nextFloat() * 0.16f;
            return out;
        }
        return null;
    }

    /** The card has official art to download and shows one Pokemon only. */
    private static boolean pictured(ResourceLocation id) {
        String set = CardInfo.setId(id), leaf = CardInfo.cardId(id);
        CardCatalog.CardDef def = CardCatalog.card(set, leaf);
        return def != null && !def.name().contains("&") && !ArtSources.card(set, leaf).isEmpty();
    }

    private static @Nullable Round hilo(int level, Random r) {
        List<Item> all = CardPools.cards();
        if (all.size() < Daily.CHAIN) return null;
        // a sample keeps this quick: there are more than twenty thousand cards
        List<ResourceLocation> ids = new ArrayList<>();
        for (int i = 0; i < 400; i++) ids.add(BuiltInRegistries.ITEM.getKey(all.get(r.nextInt(all.size()))));
        ids = new ArrayList<>(new java.util.LinkedHashSet<>(ids));
        long[] prices = new long[ids.size()];
        for (int i = 0; i < prices.length; i++) prices[i] = PriceService.priceCd(ids.get(i), Rarity.of(ids.get(i)));
        int[] chain = Daily.chain(prices, level, r);
        if (chain == null) return null;
        Round out = new Round(Daily.HILO);
        out.prices = new long[chain.length];
        for (int i = 0; i < chain.length; i++) {
            out.cards.add(ids.get(chain[i]).toString());
            out.prices[i] = prices[chain[i]];
        }
        return out;
    }

    /** The species a guess means (any spelling the server knows). */
    static @Nullable Mon find(String guess) {
        return MonProgress.norm(guess).isEmpty() ? null : CobblemonDex.find(guess);
    }
}
