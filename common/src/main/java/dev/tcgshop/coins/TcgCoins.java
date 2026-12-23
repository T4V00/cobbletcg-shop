package dev.tcgshop.coins;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.duel.League;
import dev.tcgshop.shop.sealed.SealedKind;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomModelData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 2.2.1: collector coins (tcgshop:tcg_coin): the metal flip coins real TCG products ship, as items. Component
 * tcgshop:coin_design = the design id (CoinDesigns); minecraft:custom_model_data = index + 1 (models/item/tcg_coin.json
 * overrides -> models/item/coins/&lt;id&gt;.json, a thick disc with its heads / tails art).
 * <ul>
 *   <li>Right-click a coin: registers it in your Coin Case (the League cosmetic "coin:&lt;id&gt;", kept even if the item is
 *       sold or traded) and makes it your duel coin (League entry "coin", synced to the duel view as coinMe / coinOpp).
 *       Right-click your active coin again: a real flip (heads / tails in the action bar). Sneak + right-click: the
 *       Coin Case screen (every design, registered or not; pick the duel coin there too).</li>
 *   <li>Sources: Elite Trainer Boxes, collections, theme decks and Ultra-Premium Collections ({@link #giveSealedCoin}), a rare
 *       drop from booster boxes ({@link #boxDrop}), the Wholesaler / phone Market (energy + Poke Ball coins,
 *       {@link #wholesaleStacks}) and the village event champions ({@link #championCoin}).</li>
 *   <li>AI opponents flip the coin of their deck's main type ({@link #aiCoin}).</li>
 * </ul>
 */
public final class TcgCoins {
    private TcgCoins() {}

    public static final DataComponentType<String> DESIGN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "coin_design"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    public static final Item COIN = Registry.register(BuiltInRegistries.ITEM,
            ResourceKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "tcg_coin")),
            new TcgCoinItem(new Item.Properties().stacksTo(16)));

    /** Chance that an opened booster box also holds a collector coin. */
    public static final double BOX_DROP_CHANCE = 0.06;
    /** Chance that an Elite Trainer Box coin is the shiny variant (when the coin has one). */
    public static final double SHINY_ETB_CHANCE = 0.05;

    /** Forces the static registration above (TcgItems.init). */
    public static void init() {}

    private static boolean registered;

    /** TcgShop.init: Coin Case payloads. */
    public static void register() {
        if (registered) return;
        registered = true;
        Net.INSTANCE.s2c(CoinPayloads.Open.ID, CoinPayloads.Open.CODEC);
        Net.INSTANCE.c2s(CoinPayloads.Act.ID, CoinPayloads.Act.CODEC);
        Net.INSTANCE.receive(CoinPayloads.Act.ID, (pl, player) -> player.server.execute(() -> act(player, pl.data())));
    }

    // ------------------------------------------------------------------ stacks

    public static ItemStack stack(CoinDesigns.Design d) {
        ItemStack st = new ItemStack(COIN);
        st.set(DESIGN, d.id());
        st.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(d.index() + 1));
        st.set(DataComponents.RARITY, rarity(d.tier()));
        return st;
    }

    /** A coin of that design id (the Poke Ball coin for an unknown id). */
    public static ItemStack stack(String id) {
        CoinDesigns.Design d = CoinDesigns.byId(id);
        return stack(d != null ? d : CoinDesigns.byId(CoinDesigns.DEFAULT));
    }

    public static Rarity rarity(int tier) {
        return switch (tier) {
            case 0 -> Rarity.COMMON;
            case 1 -> Rarity.UNCOMMON;
            case 2 -> Rarity.RARE;
            default -> Rarity.EPIC;
        };
    }

    public static boolean isCoin(ItemStack st) {
        return st != null && !st.isEmpty() && st.is(COIN);
    }

    /** The design of a coin stack (component first, then custom_model_data; the default design for a bare item). */
    @Nullable
    public static CoinDesigns.Design designOf(ItemStack st) {
        if (!isCoin(st)) return null;
        CoinDesigns.Design d = CoinDesigns.byId(st.get(DESIGN));
        if (d == null) {
            CustomModelData cmd = st.get(DataComponents.CUSTOM_MODEL_DATA);
            d = cmd == null ? null : CoinDesigns.byModel(cmd.value());
        }
        return d != null ? d : CoinDesigns.byId(CoinDesigns.DEFAULT);
    }

    public static List<ItemStack> creativeStacks() {
        List<ItemStack> out = new ArrayList<>();
        for (CoinDesigns.Design d : CoinDesigns.ALL) out.add(stack(d));
        return out;
    }

    /** The Wholesaler / phone Market coins: the energy series and the Poke Ball coin. */
    public static List<ItemStack> wholesaleStacks() {
        List<ItemStack> out = new ArrayList<>();
        for (CoinDesigns.Design d : CoinDesigns.ALL)
            if (d.series() == CoinDesigns.Series.ENERGY || d.id().equals(CoinDesigns.DEFAULT)) out.add(stack(d));
        return out;
    }

    /** Shop price (CobbleDollars) of one coin: its USD value x PriceService.cdPerUsd x factor (100 minimum). */
    public static long price(ItemStack st, double factor) {
        CoinDesigns.Design d = designOf(st);
        double usd = d == null ? 3 : d.usd();
        double perUsd = dev.tcgshop.pricing.PriceService.cdPerUsd();
        if (!(perUsd > 0)) perUsd = 100;
        return Math.max(100, Math.round(usd * perUsd * factor));
    }

    // ------------------------------------------------------------------ sources

    /** Pure: the coin a sealed product of that kind / set comes with, or null (blisters, tins, bundles...). */
    @Nullable
    public static String sealedCoin(SealedKind kind, @Nullable String set, RandomSource r) {
        if (kind == null) return null;
        int h = Math.floorMod(set == null ? 0 : set.hashCode() * 31 + 7, 1 << 20);
        return switch (kind) {
            case ETB -> { // the set's own coin (every ETB of a set has the same one), rarely its shiny variant
                List<CoinDesigns.Design> pool = CoinDesigns.series(CoinDesigns.Series.ENERGY);
                pool.add(CoinDesigns.byId(CoinDesigns.DEFAULT));
                String id = pool.get(h % pool.size()).id();
                String shiny = CoinDesigns.shinyOf(id);
                yield shiny != null && r.nextDouble() < SHINY_ETB_CHANCE ? shiny : id;
            }
            case PC_ETB -> { // Pokemon Center exclusive: a foil coin
                List<CoinDesigns.Design> pool = CoinDesigns.series(CoinDesigns.Series.FOIL);
                yield pool.get(h % pool.size()).id();
            }
            case UPC -> r.nextBoolean() ? "tcg_master_ball" : "tcg_galaxy";
            case SPC, PREMIUM_COLLECTION -> {
                String[] pool = {"tcg_gem", "tcg_retro_star", "tcg_great_ball", "tcg_ultra_ball", "tcg_galaxy"};
                yield pool[h % pool.length];
            }
            case COLLECTION -> r.nextBoolean() ? (r.nextInt(3) == 0 ? "tcg_ultra_ball" : r.nextBoolean() ? "tcg_great_ball" : CoinDesigns.DEFAULT) : null;
            case DECK, BUILD_BATTLE -> {
                List<CoinDesigns.Design> pool = CoinDesigns.series(CoinDesigns.Series.ENERGY);
                yield pool.get(r.nextInt(pool.size())).id();
            }
            default -> null;
        };
    }

    /** Server: gives the coin of a just-opened sealed product (SealedProducts.openFor) with its chat line. */
    public static void giveSealedCoin(ServerPlayer p, SealedKind kind, String set) {
        try {
            String id = sealedCoin(kind, set, p.getRandom());
            if (id == null) return;
            ItemStack st = stack(id);
            Component name = st.getHoverName();
            p.getInventory().placeItemBackInInventory(st);
            p.displayClientMessage(Component.translatable("tcgshop.tcg_coin.msg.sealed", name.copy().withStyle(ChatFormatting.GOLD))
                    .withStyle(ChatFormatting.YELLOW), false);
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[coins] sealed coin failed: {}", ex.toString());
        }
    }

    /** The designs a booster box may hold, with their weight (rare 6, epic 2; never the basic or champion coins). */
    public static List<CoinDesigns.Design> boxPool() {
        List<CoinDesigns.Design> out = new ArrayList<>();
        for (CoinDesigns.Design d : CoinDesigns.ALL) {
            if (d.tier() < 2 || d.series() == CoinDesigns.Series.EVENT) continue;
            for (int i = 0; i < (d.tier() >= 3 ? 2 : 6); i++) out.add(d);
        }
        return out;
    }

    /** Server: an opened booster box (item or placed block) may hold a collector coin. */
    public static void boxDrop(@Nullable Player user, @Nullable String set) {
        if (!(user instanceof ServerPlayer p)) return;
        try {
            if (p.getRandom().nextDouble() >= BOX_DROP_CHANCE) return;
            List<CoinDesigns.Design> pool = boxPool();
            ItemStack st = stack(pool.get(p.getRandom().nextInt(pool.size())));
            Component name = st.getHoverName();
            p.getInventory().placeItemBackInInventory(st);
            p.displayClientMessage(Component.literal("✦ ").withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.translatable("tcgshop.tcg_coin.msg.box", name.copy().withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.YELLOW)), false);
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.4f);
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[coins] box coin failed: {}", ex.toString());
        }
    }

    /** The coin of a village event champion. */
    public static ItemStack championCoin() {
        return stack(CoinDesigns.CHAMPION);
    }

    // ------------------------------------------------------------------ AI opponents

    /** twinleaf CardType ordinals: 0 any, 1 grass ... 8 metal, 9 colorless, 10 fairy, 11 dragon (as PtcgDuels.TYPE_KEYS). */
    private static final String[] TYPE_KEYS = {"", "grass", "fire", "water", "lightning", "psychic", "fighting", "darkness", "metal", "colorless", "fairy", "dragon"};

    /** The main type of a deck: its Pokemon types count 2 per card, its Energy types 1 (Colorless only when nothing else). */
    public static String mainType(@Nullable List<String> deck) {
        if (deck == null || deck.isEmpty()) return "colorless";
        int[] n = new int[TYPE_KEYS.length];
        for (String f : deck) {
            JsonObject b;
            try {
                b = dev.tcgshop.ptcg.PtcgCards.brief(f);
            } catch (RuntimeException ex) {
                b = null;
            }
            if (b == null) continue;
            if (b.has("prov")) count(n, b.get("prov"), 1);
            else if (b.has("ct")) count(n, b.get("ct"), 2);
        }
        int best = 9;
        for (int i = 1; i < n.length; i++) if (i != 9 && n[i] > 0 && (best == 9 || n[i] > n[best])) best = i;
        return TYPE_KEYS[best];
    }

    private static void count(int[] n, @Nullable JsonElement e, int w) {
        if (e == null || e.isJsonNull()) return;
        try {
            if (e.isJsonArray()) {
                for (JsonElement x : e.getAsJsonArray()) {
                    int t = x.getAsInt();
                    if (t > 0 && t < n.length) n[t] += w;
                }
            } else {
                int t = e.getAsInt();
                if (t > 0 && t < n.length) n[t] += w;
            }
        } catch (RuntimeException ignored) { /* not numbers */ }
    }

    /** The coin an AI opponent flips: its deck's main type; from level 4 (Master) the shiny variant when there is one. */
    public static String aiCoin(@Nullable List<String> deck, int level) {
        return coinForType(mainType(deck), level);
    }

    /** Pure part of {@link #aiCoin} (selftest). */
    public static String coinForType(String type, int level) {
        String id = CoinDesigns.forType(type);
        if (level >= 4) {
            String shiny = CoinDesigns.shinyOf(id);
            if (shiny != null) return shiny;
        }
        return id;
    }

    // ------------------------------------------------------------------ registering / Coin Case

    private static League.Entry entry(ServerPlayer p) {
        return League.get(p.getServer()).entry(p.getUUID(), p.getName().getString());
    }

    public static boolean owns(ServerPlayer p, CoinDesigns.Design d) {
        return Cosmetics.owns(entry(p), d.cosmeticKey());
    }

    public static int ownedCount(ServerPlayer p) {
        League.Entry e = entry(p);
        int n = 0;
        for (CoinDesigns.Design d : CoinDesigns.ALL) if (Cosmetics.owns(e, d.cosmeticKey())) n++;
        return n;
    }

    /**
     * Right-click with a coin: registers it (first time), makes it the duel coin, or (already the duel coin) flips it.
     */
    public static void use(ServerPlayer p, CoinDesigns.Design d) {
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        Component name = Component.translatable(d.nameKey()).withStyle(ChatFormatting.GOLD);
        String key = d.cosmeticKey();
        if (!e.unlocked.contains(key)) {
            e.unlocked.add(key);
            lg.setDirty();
            p.displayClientMessage(Component.literal("✦ ").withStyle(ChatFormatting.YELLOW).append(Component.translatable("tcgshop.tcg_coin.msg.registered",
                    name, ownedCount(p), CoinDesigns.ALL.size()).withStyle(ChatFormatting.YELLOW)), false);
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6f, 1.5f);
        }
        if (!d.id().equals(e.coin)) {
            Cosmetics.equip(p, "coin", d.id());
            p.displayClientMessage(Component.translatable("tcgshop.tcg_coin.msg.active", name).withStyle(ChatFormatting.GREEN), true);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.7f, 1.3f);
            return;
        }
        // already your duel coin: flip it for real
        boolean heads = p.getRandom().nextBoolean();
        p.displayClientMessage(Component.translatable(heads ? "tcgshop.tcg_coin.msg.flip_heads" : "tcgshop.tcg_coin.msg.flip_tails", name)
                .withStyle(heads ? ChatFormatting.GOLD : ChatFormatting.AQUA), true);
        p.level().playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.5f, heads ? 1.6f : 1.1f);
    }

    /** Sends the Coin Case (registered designs + the duel coin) to the player's screen. */
    public static void openCase(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, CoinPayloads.Open.ID)) return;
        Net.INSTANCE.send(p, new CoinPayloads.Open(caseData(p)));
    }

    static CompoundTag caseData(ServerPlayer p) {
        League.Entry e = entry(p);
        CompoundTag t = new CompoundTag();
        ListTag owned = new ListTag();
        for (CoinDesigns.Design d : CoinDesigns.ALL) if (Cosmetics.owns(e, d.cosmeticKey())) owned.add(StringTag.valueOf(d.id()));
        t.put("owned", owned);
        t.putString("active", Cosmetics.coinOf(p));
        return t;
    }

    /** Coin Case answers: {"a": "equip", "id": design id}. */
    static void act(ServerPlayer p, CompoundTag d) {
        if (p == null || d == null) return;
        if ("equip".equals(d.getString("a"))) {
            CoinDesigns.Design des = CoinDesigns.byId(d.getString("id"));
            if (des == null) return;
            if (!owns(p, des)) {
                p.displayClientMessage(Component.translatable("tcgshop.tcg_coin.msg.not_owned").withStyle(ChatFormatting.RED), true);
                return;
            }
            Cosmetics.equip(p, "coin", des.id());
            p.displayClientMessage(Component.translatable("tcgshop.tcg_coin.msg.active", Component.translatable(des.nameKey()).withStyle(ChatFormatting.GOLD))
                    .withStyle(ChatFormatting.GREEN), true);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.7f, 1.3f);
            openCase(p);
        }
    }

    /** Server: gives a village event champion the gold coin (online or later through CompeteHub). */
    public static void giveChampion(MinecraftServer server, UUID who, @Nullable ServerPlayer online) {
        dev.tcgshop.lategame.compete.CompeteHub.give(server, who, championCoin());
        if (online != null)
            online.displayClientMessage(Component.translatable("tcgshop.tcg_coin.msg.champion",
                    Component.translatable("tcgshop.coin." + CoinDesigns.CHAMPION).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.YELLOW), false);
    }
}
