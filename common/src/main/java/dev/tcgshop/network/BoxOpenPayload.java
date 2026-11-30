package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server -> client: opening animation of something opened from the hand (the contents are already in the inventory).
 * <ul>
 *   <li>Booster box: {@code set} + {@code packs}, {@code card} empty.</li>
 *   <li>Mystery Box (1.0): {@code card} = the card obtained, {@code cost} = what the box is worth, {@code jackpot} =
 *       the 1-in-10,000 Grade 10 prize. {@code set} is empty and {@code packs} is 0. {@code ownedBefore} (1.2) = copies of
 *       that card the player owned before this one (CollectionService.ownedCopies, counted on the server before the card
 *       was given), -1 when unknown.</li>
 * </ul>
 */
public record BoxOpenPayload(String set, int packs, ItemStack card, long cost, boolean jackpot, int ownedBefore) implements CustomPacketPayload {
    public static final Type<BoxOpenPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "box_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BoxOpenPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, BoxOpenPayload::set, ByteBufCodecs.VAR_INT, BoxOpenPayload::packs,
            ItemStack.OPTIONAL_STREAM_CODEC, BoxOpenPayload::card, ByteBufCodecs.VAR_LONG, BoxOpenPayload::cost,
            ByteBufCodecs.BOOL, BoxOpenPayload::jackpot, ByteBufCodecs.VAR_INT, BoxOpenPayload::ownedBefore, BoxOpenPayload::new);

    /** Booster box opened from the hand. */
    public BoxOpenPayload(String set, int packs) {
        this(set, packs, ItemStack.EMPTY, 0L, false, -1);
    }

    /** Mystery Box opened from the hand; ownedBefore = copies the player had before this one. */
    public static BoxOpenPayload mystery(ItemStack card, long cost, boolean jackpot, int ownedBefore) {
        return new BoxOpenPayload("", 0, card.copyWithCount(1), cost, jackpot, ownedBefore);
    }

    public boolean isMystery() { return !card.isEmpty(); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
