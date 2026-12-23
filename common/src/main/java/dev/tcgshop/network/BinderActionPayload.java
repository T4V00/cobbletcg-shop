package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: binder actions. See the constants. */
public record BinderActionPayload(int action, String arg, int amount) implements CustomPacketPayload {
    public static final int OPEN_GENERAL = 0, WITHDRAW = 1, DEPOSIT_ALL = 2, MARK_SEEN = 3, CLEAR_FRESH = 4, WISH_TOGGLE = 5, TITLE_SET = 6;
    public static final int PERSONAL_PLACE = 10, PERSONAL_REMOVE = 11, PERSONAL_ADD_PAGE = 12, PERSONAL_STYLE = 13;
    /**
     * 1.0. WITHDRAW_MANY: arg = "key=amount;key=amount..." (key = card id, or "#" + signature for a variant / graded card).
     * PERSONAL_REMOVE_MANY: arg = pocket indexes separated by commas. PERSONAL_MOVE: arg = source pocket, amount = target
     * pocket (swaps if occupied). PERSONAL_DEPOSIT: files the inventory cards into free pockets.
     */
    public static final int WITHDRAW_MANY = 7, PERSONAL_REMOVE_MANY = 14, PERSONAL_MOVE = 15, PERSONAL_DEPOSIT = 16;
    /** 1.2: send me my collection again (screens that offer cards show whether you own them). Rate-limited on the server. */
    public static final int SYNC = 20;
    /**
     * 1.3.5 (F1): the player confirmed "store the cards in my hand in my Binder". arg = card id the client saw in that
     * hand (nothing is stored if the hand changed meanwhile), amount = hand (0 main, 1 off). See binder.QuickStore.
     */
    public static final int STORE_HELD = 21;
    /**
     * 2.0.0 (binder polish). PERSONAL_LAYOUT: amount = 4 / 9 / 12 pockets per page. PERSONAL_PAGE_NAME: amount = first
     * pocket of the page, arg = name ("" clears). PERSONAL_AUTOFILL: arg = set id (owned copies from the General Binder in
     * collector-number order into free pockets, missing ones as wish pockets, never duplicates). WISH_MANY: arg = card ids
     * separated by commas, all added to the wishlist (never toggled off).
     */
    public static final int PERSONAL_LAYOUT = 30, PERSONAL_PAGE_NAME = 31, PERSONAL_AUTOFILL = 32, WISH_MANY = 33;

    public static final Type<BinderActionPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "binder_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BinderActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BinderActionPayload::action,
            ByteBufCodecs.stringUtf8(32767), BinderActionPayload::arg,
            ByteBufCodecs.VAR_INT, BinderActionPayload::amount,
            BinderActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
