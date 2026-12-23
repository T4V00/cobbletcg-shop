package dev.tcgshop.visitors;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * 2.0.0 (Phase 6): the Retired Pro. Talk to him: once per player per in-game week (proRecipesPerWeek) he sends a
 * competitive deck recipe to your phone (message kind "deck_recipe", extra {deck: engine full names, format, name});
 * the Messages app shows "Open in Deck Builder" (client DeckRecipeKind). Otherwise he shares a playing tip.
 */
public final class RetiredPro {
    private RetiredPro() {}

    public static final String KIND = "deck_recipe";
    static final int TIPS = 8, GIVE_LINES = 3;

    public static int recipesThisWeek(Visitors.Data d, UUID p, long day) {
        CompoundTag t = d.player(p);
        return t.getLong("proWeek") == day / 7 ? t.getInt("proN") : 0;
    }

    public static void talk(VisitorMob npc, ServerPlayer p) {
        MinecraftServer s = p.getServer();
        if (s == null) return;
        Visitors.Data d = Visitors.Data.get(s);
        long day = PhoneMessages.day(s);
        int n = recipesThisWeek(d, p.getUUID(), day);
        if (n >= VisitorsConfig.INSTANCE.proRecipesPerWeek) {
            npc.say("tip", TIPS);
            return;
        }
        DeckRecipes.Recipe r = DeckRecipes.pick(p.getUUID(), day / 7, n);
        if (r == null) {
            npc.say("tip", TIPS);
            return;
        }
        if (!send(s, p.getUUID(), r)) return;
        CompoundTag t = d.player(p.getUUID());
        t.putLong("proWeek", day / 7);
        t.putInt("proN", n + 1);
        d.setDirty();
        npc.setEmote(TcgNpc.EMOTE_DEAL);
        npc.say("give", GIVE_LINES, r.name());
        p.displayClientMessage(Component.translatable("tcgshop.visitor.retired_pro.sent", r.name()).withStyle(ChatFormatting.GREEN), false);
        TcgShop.LOGGER.info("[visitors] Retired Pro sent the {} recipe to {}", r.id(), p.getGameProfile().getName());
        Visitors.endVisit(s, npc.visitId);
    }

    /** The phone message with the recipe. */
    static boolean send(MinecraftServer s, UUID to, DeckRecipes.Recipe r) {
        CompoundTag x = new CompoundTag();
        ListTag deck = new ListTag();
        for (String c : r.cards()) deck.add(StringTag.valueOf(c));
        x.put("deck", deck);
        x.putString("format", DeckRecipes.FORMAT);
        x.putString("name", r.name());
        return PhoneMessages.sendFull(s, to, "tcgshop.visitor.retired_pro.sender", "", null, "",
                Component.translatable("tcgshop.visitor.retired_pro.msg", r.name(), r.cards().size()), false, KIND, x) != null;
    }
}
