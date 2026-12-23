package dev.tcgshop.pack;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.ProductKind;
import dev.masterball.api.pack.PackContents;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.ClientEvents;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 2.2.0 (misc, item 12): products that are not booster packs never open like one. Every set registers the same
 * sealed_ / riped*_ items, but a trainer kit, a promo set or a basic-energy set is not a pack ({@link ProductKind}). The
 * client only opens the pack screen for real packs (TcgShopClient, PackSelectScreen), PackOpener refuses the rest, and this
 * server-side use handler (PlayerEvents.USE_ITEM, before PackItem.use) unboxes them instead, consuming one item:
 * <ul>
 *  <li>{@link ProductKind#KIT}: the kit's whole card list (the catalog set is the kit's deck list), each card once;</li>
 *  <li>{@link ProductKind#PROMO}: ONE promo card (drawn like a pack's cards when the set has pack odds, else uniform);</li>
 *  <li>{@link ProductKind#ENERGY}: a bundle of {@link #ENERGY_BUNDLE} basic Energy cards (random types of the set).</li>
 * </ul>
 * The cards go to the binder (or the inventory), with a sound, a chat summary and a toast on the client (item icon, name,
 * value). Sealed and opened tiers behave the same. Hot (stolen) items are refused, like in PackOpener.
 */
public final class NonPackOpen {
    private NonPackOpen() {}

    /** Basic Energy cards in one energy bundle. */
    public static final int ENERGY_BUNDLE = 10;

    /** Server -> client: what was unboxed, for the toast ({"k": kind, "icon": item id, "n": cards, "v": value, "name": card for promos}). */
    public record Unboxed(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Unboxed> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "nonpack_unboxed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Unboxed> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Unboxed::data, Unboxed::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private static boolean registered;

    /** TcgShop init (both sides): the payload and the server-side use handler. Idempotent. */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        Net.INSTANCE.s2c(Unboxed.ID, Unboxed.CODEC);
        PlayerEvents.USE_ITEM.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (world.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.pass(stack);
            ProductKind kind = ProductKind.of(stack);
            if (kind == null || kind == ProductKind.PACK) return InteractionResultHolder.pass(stack); // real packs: unchanged
            if (dev.tcgshop.entity.CollectorTheft.refuseHot(sp, stack)) return InteractionResultHolder.fail(stack); // 2.1.1 rule, as in PackOpener
            return open(sp, stack, kind) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.fail(stack);
        });
    }

    // ------------------------------------------------------------------ contents (pure)

    /** The cards a non-pack product of that set gives (empty for real packs and unknown sets). */
    public static List<ItemStack> contents(String set, ProductKind kind, RandomSource r) {
        CardCatalog.SetInfo info = CardCatalog.set(set);
        if (info == null || kind == null || kind == ProductKind.PACK) return List.of();
        List<Item> all = new ArrayList<>();
        for (String leaf : info.cards().keySet()) {
            Item it = CardInfo.item(ResourceLocation.fromNamespaceAndPath(CardInfo.NS, set + "/cards/" + leaf));
            if (it != null) all.add(it);
        }
        if (all.isEmpty()) return List.of();
        List<ItemStack> out = new ArrayList<>();
        switch (kind) {
            case KIT -> { for (Item it : all) out.add(new ItemStack(it)); } // the whole deck list, each card once
            case PROMO -> {
                List<ItemStack> drawn = List.of();
                try {
                    drawn = PackContents.open(set, 1, r); // pack odds (and print variants) when the set has them
                } catch (Exception ignored) {
                    // no odds for this set: uniform below
                }
                List<ItemStack> cards = new ArrayList<>();
                for (ItemStack st : drawn) if (CardInfo.isCard(st) && set.equals(CardInfo.setId(CardInfo.id(st)))) cards.add(st.copyWithCount(1));
                out.add(cards.isEmpty() ? new ItemStack(all.get(r.nextInt(all.size()))) : cards.get(r.nextInt(cards.size())));
            }
            case ENERGY -> {
                Map<Item, Integer> n = new LinkedHashMap<>();
                for (int i = 0; i < ENERGY_BUNDLE; i++) n.merge(all.get(r.nextInt(all.size())), 1, Integer::sum);
                n.forEach((it, c) -> out.add(new ItemStack(it, c)));
            }
            default -> {}
        }
        return out;
    }

    /** Number of cards in a contents list (stacks counted by size). */
    public static int cardCount(List<ItemStack> cards) {
        int n = 0;
        for (ItemStack st : cards) n += st.getCount();
        return n;
    }

    // ------------------------------------------------------------------ open

    /** Unboxes one item of the stack the player holds. False (nothing taken) when there is nothing to give. */
    static boolean open(ServerPlayer p, ItemStack stack, ProductKind kind) {
        String set = CardInfo.setId(CardInfo.id(stack));
        List<ItemStack> cards = contents(set, kind, p.getRandom());
        if (cards.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.kind.empty").withStyle(ChatFormatting.RED), true);
            return false;
        }
        ItemStack shown = stack.copyWithCount(1);
        stack.consume(1, p);
        List<Long> prices = new ArrayList<>();
        long value = 0;
        for (ItemStack st : cards) {
            long pr = Math.max(0, PriceService.priceCd(st));
            prices.add(pr);
            value += pr * st.getCount();
        }
        boolean toBinder = CollectionService.hasCardStorage(p);
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack st : cards) copies.add(st.copy());
        if (!toBinder || !CollectionService.store(p, copies)) {
            toBinder = false;
            for (ItemStack st : cards) p.getInventory().placeItemBackInInventory(st.copy());
        }
        feedback(p, shown, kind, cards, prices, value, toBinder);
        TcgShop.LOGGER.info("[pack] {} unboxed {} ({}): {} cards, {}", p.getGameProfile().getName(), CardInfo.id(shown), kind.key,
                cardCount(cards), PriceService.format(value));
        return true;
    }

    private static void feedback(ServerPlayer p, ItemStack product, ProductKind kind, List<ItemStack> cards, List<Long> prices, long value, boolean toBinder) {
        var w = p.serverLevel();
        int n = cardCount(cards);
        Component where = Component.translatable(toBinder ? "tcgshop.kind.to_binder" : "tcgshop.kind.to_inventory").withStyle(ChatFormatting.GRAY);
        Component money = Component.literal(PriceService.format(value)).withStyle(ChatFormatting.GOLD);
        switch (kind) {
            case KIT -> {
                w.playSound(null, p.blockPosition(), SoundEvents.BARREL_OPEN, SoundSource.PLAYERS, 0.8f, 1.2f);
                w.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 0.9f);
                p.displayClientMessage(Component.translatable("tcgshop.kind.kit.opened", product.getHoverName(), n, money).withStyle(ChatFormatting.AQUA), false);
                // the three most valuable cards of the deck
                List<Integer> idx = new ArrayList<>();
                for (int i = 0; i < cards.size(); i++) idx.add(i);
                idx.sort(Comparator.comparingLong((Integer i) -> prices.get(i)).reversed());
                MutableComponent best = Component.empty();
                for (int k = 0; k < Math.min(3, idx.size()); k++) {
                    int i = idx.get(k);
                    if (k > 0) best.append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY));
                    best.append(cards.get(i).getHoverName().copy().withStyle(ChatFormatting.WHITE))
                            .append(Component.literal(" (" + PriceService.format(prices.get(i)) + ")").withStyle(ChatFormatting.GOLD));
                }
                p.displayClientMessage(Component.translatable("tcgshop.kind.kit.best", best).withStyle(ChatFormatting.GRAY), false);
            }
            case PROMO -> {
                w.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 1.3f);
                w.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.4f);
                p.displayClientMessage(Component.translatable("tcgshop.kind.promo.opened", cards.get(0).getHoverName(), money).withStyle(ChatFormatting.LIGHT_PURPLE), false);
            }
            case ENERGY -> {
                w.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.1f);
                w.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.35f, 1.8f);
                MutableComponent list = Component.empty();
                for (int i = 0; i < cards.size(); i++) {
                    if (i > 0) list.append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY));
                    list.append(Component.literal(cards.get(i).getCount() + "x ").withStyle(ChatFormatting.GRAY))
                            .append(cards.get(i).getHoverName().copy().withStyle(ChatFormatting.WHITE));
                }
                p.displayClientMessage(Component.translatable("tcgshop.kind.energy.opened", n, list).withStyle(ChatFormatting.YELLOW), false);
            }
            default -> {}
        }
        p.displayClientMessage(where, true);
        w.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1.1, p.getZ(), 6, 0.35, 0.3, 0.35, 0.02);
        if (Net.INSTANCE.canSend(p, Unboxed.ID)) {
            CompoundTag t = new CompoundTag();
            t.putString("k", kind.key);
            ItemStack icon = kind == ProductKind.PROMO ? cards.get(0) : product;
            t.putString("icon", BuiltInRegistries.ITEM.getKey(icon.getItem()).toString());
            t.putString("product", BuiltInRegistries.ITEM.getKey(product.getItem()).toString());
            t.putInt("n", n);
            t.putLong("v", value);
            Net.INSTANCE.send(p, new Unboxed(t));
        }
    }

    // ------------------------------------------------------------------ client

    /** TcgShopClient.init: the toast and the "what is inside" tooltip line (client-only code lives in {@link Client}). */
    public static void clientInit() {
        Client.init();
    }

    /** 2.2.0: client-only half. */
    public static final class Client {
        private Client() {}

        static void init() {
            ClientPlatform.INSTANCE.receive(Unboxed.ID, p -> net.minecraft.client.Minecraft.getInstance().execute(() -> toast(p.data())));
            ClientEvents.TOOLTIP.register((stack, ctx, flag, lines) -> {
                ProductKind k = ProductKind.of(stack);
                if (k == null || k == ProductKind.PACK) return;
                lines.add(Math.min(lines.size(), 1), Component.translatable(k.descKey()).withStyle(ChatFormatting.DARK_AQUA));
            });
        }

        static void toast(CompoundTag d) {
            ProductKind kind = switch (d.getString("k")) {
                case "kit" -> ProductKind.KIT;
                case "promo" -> ProductKind.PROMO;
                case "energy" -> ProductKind.ENERGY;
                default -> null;
            };
            if (kind == null) return;
            Item icon = item(d.getString("icon")), product = item(d.getString("product"));
            if (icon == null) return;
            ItemStack iconStack = new ItemStack(icon);
            Component title = Component.translatable("tcgshop.kind.toast." + kind.key);
            Component line = switch (kind) {
                case PROMO -> iconStack.getHoverName();
                case KIT -> product == null ? Component.empty() : new ItemStack(product).getHoverName();
                default -> Component.translatable("tcgshop.kind.toast.energy_line", d.getInt("n"));
            };
            Component sub = kind == ProductKind.KIT
                    ? Component.translatable("tcgshop.kind.toast.kit_line", d.getInt("n"), PriceService.format(d.getLong("v")))
                    : Component.literal(PriceService.format(d.getLong("v")));
            net.minecraft.client.Minecraft.getInstance().getToasts().addToast(new UnboxToast(iconStack, title, line, sub, kind));
        }

        private static Item item(String id) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            return rl == null ? null : CardInfo.item(rl);
        }
    }

    /** 2.2.0: the unboxing toast: the item (the promo card itself for promos), what it was and what it is worth. */
    static final class UnboxToast implements net.minecraft.client.gui.components.toasts.Toast {
        private static final int WIDTH = 190, HEIGHT = 40;
        private final ItemStack icon;
        private final Component title, line, sub;
        private final int accent;

        UnboxToast(ItemStack icon, Component title, Component line, Component sub, ProductKind kind) {
            this.icon = icon;
            this.title = title;
            this.line = line;
            this.sub = sub;
            this.accent = switch (kind) {
                case KIT -> 0xFF4FC3F7;
                case PROMO -> 0xFFE57CFF;
                case ENERGY -> 0xFFFFD54F;
                default -> 0xFFFFFFFF;
            };
        }

        @Override
        public int width() { return WIDTH; }

        @Override
        public int height() { return HEIGHT; }

        @Override
        public Visibility render(net.minecraft.client.gui.GuiGraphics ctx, net.minecraft.client.gui.components.toasts.ToastComponent manager, long time) {
            var font = manager.getMinecraft().font;
            // 2.3.0: the HUD layout places the mod's toasts (or hides them)
            if (!dev.tcgshop.client.hud.Hud.beginToast(ctx, WIDTH, HEIGHT)) return Visibility.HIDE;
            try {
            String hid = dev.tcgshop.client.hud.HudElements.TOASTS;
            dev.tcgshop.client.binder.Ui.roundGradient(ctx, 0, 0, WIDTH, HEIGHT, dev.tcgshop.client.hud.Hud.bg(hid, 0xFF262A3C), dev.tcgshop.client.hud.Hud.bg(hid, 0xFF161925));
            dev.tcgshop.client.binder.Ui.outline(ctx, 0, 0, WIDTH, HEIGHT, accent);
            ctx.fill(1, 1, 4, HEIGHT - 1, accent);
            dev.tcgshop.client.binder.Ui.round(ctx, 8, 9, 22, 22, 0xFF0E1019);
            dev.tcgshop.client.binder.Ui.outline(ctx, 8, 9, 22, 22, accent);
            ctx.renderFakeItem(icon, 11, 12);
            ctx.drawString(font, title, 36, 5, accent, false);
            ctx.drawString(font, clip(font, line, WIDTH - 42), 36, 16, 0xFFFFFFFF, true);
            ctx.drawString(font, clip(font, sub, WIDTH - 42), 36, 27, 0xFFFFD34D, false);
            ctx.flush();
            } finally {
                dev.tcgshop.client.hud.Hud.end(ctx);
            }
            return time >= 5000.0 * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
        }

        private static net.minecraft.util.FormattedCharSequence clip(net.minecraft.client.gui.Font font, Component c, int w) {
            if (font.width(c) <= w) return c.getVisualOrderText();
            return net.minecraft.locale.Language.getInstance().getVisualOrder(
                    net.minecraft.network.chat.FormattedText.composite(font.substrByWidth(c, w - font.width("…")), net.minecraft.network.chat.FormattedText.of("…")));
        }
    }
}
