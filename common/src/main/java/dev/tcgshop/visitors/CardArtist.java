package dev.tcgshop.visitors;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): the Card Artist signs the card in your main hand for a fee (value x signFeeFraction, clamped),
 * signsPerDay per day. Flow: talk -> offer (VisitorPayloads.Open, confirmed on the client) -> {@link #answer}, which
 * re-checks on the server thread that the very same card is still in that slot, the cap, and charges before the swap.
 * Never signs slabs, damaged, counterfeit, hot (stolen) or already signed cards.
 */
public final class CardArtist {
    private CardArtist() {}

    /** Why a card cannot be signed ("" = it can). */
    static String refusal(MinecraftServer s, ItemStack st) {
        if (!CardInfo.isCard(st)) return "bring";
        if (SignedCards.isSigned(st) || dev.tcgshop.partners.PartnerSigned.isSigned(st)) return "already"; // 2.3.0: partner-signed too
        if (dev.tcgshop.grading.Grading.grade(st) > 0 || dev.tcgshop.grading.Grading.isDamaged(st)) return "slab";
        if (dev.tcgshop.lategame.staff.Counterfeits.is(st)) return "fake";
        if (dev.tcgshop.entity.CollectorTheft.isHot(s, st)) return "hot";
        return "";
    }

    /** The fee to sign one copy worth value. */
    public static long fee(long value) {
        VisitorsConfig c = VisitorsConfig.INSTANCE;
        long f = Math.round(Math.max(0, value) * c.signFeeFraction);
        return Math.max(c.signFeeMin, Math.min(c.signFeeMax, f));
    }

    public static void talk(VisitorMob npc, ServerPlayer p) {
        MinecraftServer s = p.getServer();
        if (s == null) return;
        ItemStack st = p.getMainHandItem();
        String why = refusal(s, st);
        if (!why.isEmpty()) {
            npc.say(why, why.equals("bring") ? 3 : 2);
            return;
        }
        Visitors.Data d = Visitors.Data.get(s);
        long day = PhoneMessages.day(s);
        if (d.today(p.getUUID(), "sign", day) >= VisitorsConfig.INSTANCE.signsPerDay) {
            npc.say("tired", 2);
            return;
        }
        ItemStack one = st.copyWithCount(1);
        long value = PriceService.priceCd(one);
        long fee = fee(value);
        String artist = npc.getName().getString();
        CompoundTag shown = new CompoundTag();
        shown.put("card", one.save(p.registryAccess()));
        shown.putLong("fee", fee);
        shown.putLong("value", value);
        shown.putLong("signed", SignedCards.adjustValue(SignedCards.sign(one, artist), value));
        shown.putString("artist", artist);
        CompoundTag data = new CompoundTag();
        data.putInt("slot", p.getInventory().selected);
        data.put("item", one.save(p.registryAccess()));
        data.putLong("fee", fee);
        data.putString("artist", artist);
        npc.setEmote(TcgNpc.EMOTE_THINK);
        Visitors.offer(p, npc, Visitors.CARD_ARTIST, shown, data);
    }

    /** The player's answer (server thread). Everything is checked again before the fee and the card move. */
    static void answer(VisitorMob npc, ServerPlayer p, CompoundTag data, boolean accept) {
        MinecraftServer s = p.getServer();
        if (s == null) return;
        if (!accept) {
            npc.setEmote(TcgNpc.EMOTE_NONE);
            npc.say("decline", 2);
            return;
        }
        int slot = data.getInt("slot");
        ItemStack expected = ItemStack.parse(p.registryAccess(), data.getCompound("item")).orElse(ItemStack.EMPTY);
        if (slot < 0 || slot >= p.getInventory().items.size() || expected.isEmpty()) return;
        ItemStack cur = p.getInventory().getItem(slot);
        if (cur.isEmpty() || !ItemStack.isSameItemSameComponents(cur, expected) || !refusal(s, cur).isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.visitor.changed").withStyle(ChatFormatting.RED), false);
            return;
        }
        Visitors.Data d = Visitors.Data.get(s);
        long day = PhoneMessages.day(s);
        if (d.today(p.getUUID(), "sign", day) >= VisitorsConfig.INSTANCE.signsPerDay) {
            npc.say("tired", 2);
            return;
        }
        long fee = Math.max(0, data.getLong("fee"));
        if (fee > 0 && !CobbleDollarsBridge.tryCharge(p, fee)) {
            p.displayClientMessage(Component.translatable("tcgshop.visitor.card_artist.no_money", PriceService.format(fee)).withStyle(ChatFormatting.RED), false);
            return;
        }
        ItemStack taken = p.getInventory().removeItem(slot, 1);
        if (taken.isEmpty()) { // cannot happen after the check above; give the fee back
            if (fee > 0) CobbleDollarsBridge.add(p, fee);
            return;
        }
        ItemStack signed = SignedCards.sign(taken, data.getString("artist"));
        p.getInventory().placeItemBackInInventory(signed);
        d.bump(p.getUUID(), "sign", day);
        npc.setEmote(TcgNpc.EMOTE_LOVE);
        npc.say("done", 3);
        p.displayClientMessage(Component.translatable("tcgshop.visitor.card_artist.signed", signed.getHoverName(), PriceService.format(fee))
                .withStyle(ChatFormatting.GREEN), false);
        dev.tcgshop.advancement.CardAdvancements.grant(p, "visitor_signed_card");
        TcgShop.LOGGER.info("[visitors] {} had {} signed by {} for {}", p.getGameProfile().getName(), CardInfo.id(signed), data.getString("artist"), fee);
    }
}
