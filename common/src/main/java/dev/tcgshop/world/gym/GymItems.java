package dev.tcgshop.world.gym;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.tcgshop.TcgShop;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 1.9.0 (Phase 5b): the gym items. tcg_badge_&lt;type&gt; x15 (one per leader, given with the win), the TCG Badge Case
 * (use: stores every badge in your inventory, sneak-use: takes them out; CUSTOM_DATA "tcgshop_badges" = the stored
 * types) and the TCG Gym Map (GymMapItem). Also the signature promo: a card of the leader's signature Pokémon with the
 * EXPANSION_STAMP print and CUSTOM_DATA "tcgshop_gym_signature" = the type.
 */
public final class GymItems {
    private GymItems() {}

    public static final String BADGES_KEY = "tcgshop_badges", SIGNATURE_KEY = "tcgshop_gym_signature";

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    public static final Map<String, Item> BADGES = new LinkedHashMap<>();

    static {
        for (GymLeaders.Leader l : GymLeaders.ALL)
            BADGES.put(l.type(), Registry.register(BuiltInRegistries.ITEM, id("tcg_badge_" + l.type()),
                    new BadgeItem(l.type(), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant())));
    }

    public static final Item BADGE_CASE = Registry.register(BuiltInRegistries.ITEM, id("tcg_badge_case"),
            new BadgeCaseItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE).fireResistant()));
    public static final GymMapItem GYM_MAP = Registry.register(BuiltInRegistries.ITEM, id("tcg_gym_map"),
            new GymMapItem(new Item.Properties().stacksTo(16)));

    /** Shop prices (ShopServer.FIXED; itemPrices in tcgshop-economy.json override them). */
    public static final Map<Item, Long> PRICES = Map.of(GYM_MAP, 6_000L);

    /** Creative tab order: the case, the 15 badges, the map. */
    public static List<Item> items() {
        List<Item> l = new ArrayList<>();
        l.add(BADGE_CASE);
        l.addAll(BADGES.values());
        l.add(GYM_MAP);
        return l;
    }

    public static void init() {} // 1.9.0: forces the static registration above

    @Nullable
    public static String badgeType(ItemStack st) {
        return st.getItem() instanceof BadgeItem b ? b.type : null;
    }

    // ------------------------------------------------------------------ signature promo

    /** Signature card id per type (resolved once from the catalog; "" = none found). */
    private static final Map<String, String> SIGNATURE = new HashMap<>();

    /** The card id of a leader's signature promo, or null when the catalog has no such Pokémon. */
    @Nullable
    public static ResourceLocation signatureCard(GymLeaders.Leader l) {
        String found = SIGNATURE.computeIfAbsent(l.type(), k -> {
            String want = l.signature().toLowerCase(Locale.ROOT);
            CardCatalog.SetInfo bestSet = null;
            CardCatalog.CardDef best = null;
            for (CardCatalog.SetInfo s : CardCatalog.sets()) {
                if (s.pocket()) continue;
                for (CardCatalog.CardDef c : s.cards().values()) {
                    String n = c.name().toLowerCase(Locale.ROOT);
                    if (!n.equals(want) && !n.startsWith(want + " ") && !n.startsWith(want + "-")) continue;
                    // newest set wins; within a set the first card found
                    if (best == null || s.release().compareTo(bestSet.release()) > 0) {
                        best = c;
                        bestSet = s;
                    }
                }
            }
            return best == null ? "" : ResourceLocation.fromNamespaceAndPath(CardInfo.NS, best.set() + "/cards/" + best.leaf()).toString();
        });
        return found.isEmpty() ? null : ResourceLocation.parse(found);
    }

    /** The signature promo card stack of a leader, or EMPTY. */
    public static ItemStack signaturePromo(GymLeaders.Leader l) {
        ResourceLocation id = signatureCard(l);
        Item it = id == null ? null : CardInfo.item(id);
        if (it == null) return ItemStack.EMPTY;
        ItemStack st = PrintVariant.apply(new ItemStack(it), PrintVariant.EXPANSION_STAMP);
        CustomData.update(DataComponents.CUSTOM_DATA, st, nbt -> nbt.putString(SIGNATURE_KEY, l.type()));
        return st;
    }

    // ------------------------------------------------------------------ items

    /** One leader's badge. */
    public static class BadgeItem extends Item {
        public final String type;

        public BadgeItem(String type, Properties settings) {
            super(settings);
            this.type = type;
        }

        @Override
        public boolean isFoil(ItemStack stack) { return true; }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            GymLeaders.Leader l = GymLeaders.byType(type);
            if (l == null) return;
            tooltip.add(Component.translatable("tcgshop.tcg_gym.badge.tip", Component.translatable(l.gymKey()), l.name()).withStyle(ChatFormatting.GRAY));
        }
    }

    /** The badge case: keeps the badges in one slot. */
    public static class BadgeCaseItem extends Item {
        public BadgeCaseItem(Properties settings) {
            super(settings);
        }

        public static List<String> stored(ItemStack st) {
            List<String> out = new ArrayList<>();
            CustomData c = st.get(DataComponents.CUSTOM_DATA);
            if (c == null) return out;
            CompoundTag t = c.copyTag();
            ListTag l = t.getList(BADGES_KEY, Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
            return out;
        }

        static void store(ItemStack st, List<String> types) {
            CustomData.update(DataComponents.CUSTOM_DATA, st, nbt -> {
                ListTag l = new ListTag();
                for (String t : types) l.add(StringTag.valueOf(t));
                nbt.put(BADGES_KEY, l);
            });
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack st = player.getItemInHand(hand);
            if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(st);
            List<String> in = stored(st);
            int moved = 0;
            if (sp.isShiftKeyDown()) { // take every badge out
                for (String t : in) {
                    Item b = BADGES.get(t);
                    if (b == null) continue;
                    ItemStack out = new ItemStack(b);
                    if (!sp.getInventory().add(out)) sp.drop(out, false);
                    moved++;
                }
                in.clear();
            } else { // put every badge of the inventory in (one of each type)
                for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
                    ItemStack s = sp.getInventory().getItem(i);
                    String t = badgeType(s);
                    if (t == null || in.contains(t)) continue;
                    in.add(t);
                    s.shrink(1);
                    moved++;
                }
                in.sort((a, b) -> Integer.compare(GymLeaders.TYPES.indexOf(a), GymLeaders.TYPES.indexOf(b)));
                if (moved == 0 && openCase(sp, in)) return InteractionResultHolder.consume(st); // 2.0.0: nothing to move = open the case
            }
            store(st, in);
            if (moved > 0) sp.playNotifySound(SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
            sp.displayClientMessage(Component.translatable("tcgshop.tcg_gym.case.count", in.size(), GymLeaders.ALL.size()).withStyle(ChatFormatting.GOLD), true);
            return InteractionResultHolder.consume(st);
        }

        /**
         * 2.0.0: sends the Badge Case screen data (PhonePayloads.Apps k="badge_case": "stored" = the case's badges,
         * "earned" = every badge won (GymState), "champion"). False when the client can't receive it (old behaviour then).
         */
        static boolean openCase(ServerPlayer sp, List<String> in) {
            if (!dev.masterball.api.platform.Net.INSTANCE.canSend(sp, dev.tcgshop.phone.PhonePayloads.Apps.ID)) return false;
            CompoundTag d = new CompoundTag();
            d.putString("k", "badge_case");
            ListTag s = new ListTag();
            for (String t : in) s.add(StringTag.valueOf(t));
            d.put("stored", s);
            ListTag e = new ListTag();
            GymState.Player gp = GymState.get(sp.server).peek(sp.getUUID());
            if (gp != null) for (String t : gp.badges) e.add(StringTag.valueOf(t));
            d.put("earned", e);
            d.putBoolean("champion", gp != null && gp.champion);
            dev.masterball.api.platform.Net.INSTANCE.send(sp, new dev.tcgshop.phone.PhonePayloads.Apps(d));
            sp.playNotifySound(SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 0.5f, 1.5f);
            return true;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            List<String> in = stored(stack);
            tooltip.add(Component.translatable("tcgshop.tcg_gym.case.count", in.size(), GymLeaders.ALL.size()).withStyle(ChatFormatting.GOLD));
            for (String t : in) {
                Item b = BADGES.get(t);
                if (b != null) tooltip.add(Component.literal(" ✦ ").withStyle(ChatFormatting.YELLOW).append(Component.translatable(b.getDescriptionId()).withStyle(ChatFormatting.GRAY)));
            }
            tooltip.add(Component.translatable("tcgshop.tcg_gym.case.tip").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
