package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.partners.games.GameData;
import dev.tcgshop.partners.games.GamePayloads;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 2.4.0 (partner games): what the partner asked for, how far it is, and the ones already done. */
final class FavoursScreen extends GameScreen {
    private CompoundTag data = new CompoundTag();
    private boolean loaded;
    private Component problem = Component.empty();
    private int asked;
    private double askedAt;

    FavoursScreen(@Nullable Screen back) {
        super(back, Component.translatable("tcgshop.pgames.favours"));
    }

    @Override
    protected void init() {
        super.init();
        if (asked == 0) ask();
    }

    private void ask() {
        asked++;
        askedAt = now();
        send(GamePayloads.FAVOURS, "", 0, false);
    }

    @Override
    void state(String a, CompoundTag t) {
        if (a.equals("none")) problem = Component.translatable("tcgshop.pgames.no_partner");
        if (!a.equals("favours")) return;
        String r = t.getString("r");
        problem = r.isEmpty() ? Component.empty() : Component.translatable("tcgshop.pgames.favours." + r, Component.translatable(Partners.nameKey(partner)));
        if (!loaded && r.isEmpty())
            say(Component.translatable(t.getBoolean("on") ? "tcgshop.pgames.favours.say" : "tcgshop.pgames.favours.say_none"), "smile");
        loaded = true;
        data = t;
    }

    /** "Catch 3 Ghost-type Pokemon". */
    static Component goal(GameData.Favour f) {
        return f.kind().equals(GameData.CATCH) ? Component.translatable("tcgshop.pgames.goal.catch_type", f.n(), Component.translatable("cobblemon.type." + f.arg()))
                : Component.translatable("tcgshop.pgames.goal." + f.kind(), f.n());
    }

    @Override
    void game(GuiGraphics g, int mx, int my, double t) {
        if (!problem.getString().isEmpty()) {
            notice(g, problem);
            return;
        }
        if (!loaded) {
            notice(g, Component.translatable(asked > 4 && !waiting() ? "tcgshop.pgames.no_answer" : "tcgshop.pgames.loading"));
            if (!waiting() && asked <= 4) ask();
            return;
        }
        if (t - askedAt > 10) { // the counter moves while the screen is open (a sale in the shop...)
            askedAt = t;
            PartnerGamesClient.send(GamePayloads.FAVOURS, "", 0, false);
        }
        List<GameData.Favour> all = GameData.of(partner).favours();
        int done = Math.min(all.size(), data.getInt("done")), at = data.getInt("at");
        boolean on = data.getBoolean("on") && done < all.size();
        ListTag money = data.getList("money", Tag.TAG_LONG);
        GamesLayout.Favours l = GamesLayout.favours(frame.game(), all.size());
        // what they asked, in their words
        Rect a = l.ask();
        Ui.rounded(g, a.x(), a.y(), a.w(), a.h(), 6, paper());
        Component text = on ? Component.translatable(all.get(done).ask(), minecraft.getUser().getName())
                : Component.translatable(done >= all.size() ? "tcgshop.pgames.favours.all" : "tcgshop.pgames.favours.tomorrow");
        wrapped(g, text, new Rect(a.x() + 7, a.y() + 5, a.w() - 14, a.h() - 10), 0xFF1F2433, true);
        // the goal
        Rect b = l.goal();
        if (on) {
            GameData.Favour f = all.get(done);
            String count = Math.min(at, f.n()) + "/" + f.n();
            line(g, goal(f), b.x() + 2, b.y() + 3, b.w() - font.width(count) - 12, INK);
            g.drawString(font, count, b.right() - font.width(count) - 2, b.y() + 3, Ui.GOLD, false);
            Ui.progress(g, b.x() + 1, b.y() + 16, b.w() - 2, 9, at / (float) f.n(), accent());
        } else Ui.text(g, Component.translatable("tcgshop.pgames.favours.count", done, all.size()), b.x(), b.y(), b.w(), b.h(), SOFT, false);
        // the list
        Rect r = l.list();
        line(g, Component.translatable("tcgshop.pgames.favours.list"), r.x() + 1, r.y() + 1, r.w(), SOFT);
        for (int i = 0; i < all.size(); i++) {
            Rect row = new Rect(r.x(), r.y() + 12 + i * 15, r.w(), 14);
            boolean was = i < done, now = on && i == done;
            Ui.rounded(g, row.x(), row.y(), row.w(), row.h(), 3, now ? 0xFF3A4670 : 0x28FFFFFF);
            g.drawString(font, was ? "\u2714" : now ? "\u25B6" : "\u2022", row.x() + 4, row.y() + 3, was ? 0xFF7BE0A2 : now ? Ui.GOLD : SOFT, false);
            String pay = i < money.size() && ((LongTag) money.get(i)).getAsLong() > 0 ? "+" + PriceService.format(((LongTag) money.get(i)).getAsLong()) : "";
            int pw = Math.min(font.width(pay), row.w() / 3);
            line(g, was || now ? goal(all.get(i)) : Component.translatable("tcgshop.pgames.favours.later"), row.x() + 16, row.y() + 3, row.w() - 26 - pw, was ? SOFT : INK);
            g.drawString(font, Ui.ellipsis(pay, pw), row.right() - 4 - pw, row.y() + 3, was ? SOFT : Ui.GOLD, false);
        }
    }
}
