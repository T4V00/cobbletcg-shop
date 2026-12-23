package dev.tcgshop.client.phone.home;

import com.google.gson.JsonObject;
import dev.tcgshop.client.ClientGrading;
import dev.tcgshop.client.ClientPtcg;
import dev.tcgshop.client.ShopClient;
import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.LockIcon;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.client.phone.RankingApp;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.screen.PhoneScreen;
import dev.tcgshop.collection.Titles;
import dev.tcgshop.duel.League;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.world.gym.client.GymsClient;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.4.0: the Info app: one tile per information app (prices, stats, ranking, league, gyms, titles, advancements, grading)
 * with a line of live data. A tile opens the app itself, whose "‹" comes back here; a locked one says what unlocks it.
 */
final class InfoApp implements PhoneApp {
    private static final List<String> KEYS = List.of("prices", "stats", "ranking", "league", "gyms", "titles", "advancements", "grade");

    private double scroll;
    private int advDone, advTotal;

    @Override
    public void onEnter() {
        scroll = 0;
        CompoundTag d = new CompoundTag();
        d.putString("a", "ranking");
        PhoneClient.send(d);
        GymsClient.request();
        ClientGrading.request();
        countAdvancements();
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        var font = Minecraft.getInstance().font;
        List<AppDef> tiles = new ArrayList<>();
        for (String k : KEYS) {
            AppDef a = PhoneAppRegistry.get(k);
            if (a != null && PhoneAppRegistry.visible(a)) tiles.add(a);
        }
        int cols = w >= 400 ? 3 : 2, gap = 6, cw = (w - gap * (cols - 1)) / cols, rows = (tiles.size() + cols - 1) / cols;
        int th = Math.max(38, Math.min(56, (h - gap * (rows - 1)) / Math.max(1, rows)));
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows * (th + gap) - gap - h)));
        g.enableScissor(x, y, x + w, y + h);
        for (int i = 0; i < tiles.size(); i++) {
            AppDef a = tiles.get(i);
            int tx = x + (i % cols) * (cw + gap), ty = y + (i / cols) * (th + gap) - (int) scroll;
            if (ty + th < y || ty > y + h) continue;
            boolean locked = AppLocks.locked(a), hover = Ui.in(mx, my, tx, ty, cw, th) && Ui.in(mx, my, x, y, w, h);
            Ui.roundedGradient(g, tx, ty, cw, th, 8, hover ? 0xFF343A54 : 0xFF252A3E, 0xFF181B28);
            Ui.roundedOutline(g, tx, ty, cw, th, 8, hover ? Ui.brighten(a.color(), 40) : 0x33FFFFFF);
            Ui.rounded(g, tx + 3, ty + 6, 2, th - 12, 1, locked ? 0xFF3A3F55 : a.color());
            int is = Math.min(26, th - 14), ix = tx + 9, iy = ty + (th - is) / 2;
            HomeGrid.drawApp(g, a, PhoneClientConfig.layout().icon(a.key()), ix, iy, is, false, false);
            if (locked) {
                Ui.rounded(g, ix, iy, is, is, 5, 0xA0141620);
                LockIcon.draw(g, ix + is / 2 - 4, iy + is / 2 - 5, 10, AppLocks.color(a.key()));
            }
            int lx = ix + is + 7, lw = tx + cw - lx - 5, ly = ty + th / 2;
            g.drawString(font, Ui.ellipsis(HomeGrid.label(a.key()).getString(), lw), lx, ly - 10, locked ? 0xFFA8AEC2 : 0xFFFFFFFF, false);
            Component sum = locked ? AppLocks.requirement(a.key()) : summary(a.key());
            LockedPage.small(g, (sum == null ? Component.translatable("tcgshop.stats.loading") : sum).getString(), lx, ly + 3, lw, locked ? 0xFF9AA2BC : 0xFFFFD34D);
            int ay = Math.max(ty, y), ah = Math.min(ty + th, y + h) - ay;
            if (ah > 6) sink.add(tx, ay, cw, ah, () -> PhoneScreen.openFromHub(a.key(), "info"));
        }
        g.disableScissor();
    }

    /** The live line of a tile; null = the server has not answered yet. */
    @Nullable
    private Component summary(String key) {
        switch (key) {
            case "prices" -> {
                return Component.translatable("tcgshop.info.prices", Catalog.totalCards(), PriceService.marketDay());
            }
            case "stats" -> {
                return Component.translatable("tcgshop.info.stats", RankingApp.compact(ShopClient.myRevenue - ShopClient.myCosts));
            }
            case "ranking" -> {
                CompoundTag d = PhoneAppsClient.ranking;
                return d == null ? null : Component.translatable("tcgshop.info.ranking", d.getInt("rank"), d.getInt("total"));
            }
            case "league" -> {
                JsonObject l = ClientPtcg.league;
                if (l == null || !l.has("rating")) return null;
                int r = l.get("rating").getAsInt();
                return Component.translatable("tcgshop.info.league", Component.translatable("tcgshop.league.rank." + League.rank(r)), r);
            }
            case "gyms" -> {
                CompoundTag d = GymsClient.data;
                if (d == null) return null;
                ListTag l = d.getList("leaders", Tag.TAG_COMPOUND);
                int won = 0;
                for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getBoolean("badge")) won++;
                return Component.translatable("tcgshop.info.gyms", won, l.size());
            }
            case "titles" -> {
                return ClientCollection.title.isEmpty() ? Component.translatable("tcgshop.info.titles", ClientCollection.titles.size()) : Titles.display(ClientCollection.title);
            }
            case "advancements" -> {
                return Component.translatable("tcgshop.info.advancements", advDone, advTotal);
            }
            default -> {
                int ready = ClientGrading.readyCount();
                return ready > 0 ? Component.translatable("tcgshop.info.grade_ready", ready) : Component.translatable("tcgshop.info.grade", ClientGrading.orders.size());
            }
        }
    }

    /** Counts the advancements that have a page entry (a listener set for a moment gets all of them at once). */
    private void countAdvancements() {
        advDone = advTotal = 0;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        ClientAdvancements adv = player.connection.getAdvancements();
        adv.setListener(new ClientAdvancements.Listener() {
            private void count(AdvancementNode n) { if (n.advancement().display().isPresent()) advTotal++; }

            @Override public void onUpdateAdvancementProgress(AdvancementNode n, AdvancementProgress p) { if (p.isDone() && n.advancement().display().isPresent()) advDone++; }

            @Override public void onSelectedTabChanged(@Nullable AdvancementHolder h) {}

            @Override public void onAddAdvancementRoot(AdvancementNode n) { count(n); }

            @Override public void onRemoveAdvancementRoot(AdvancementNode n) {}

            @Override public void onAddAdvancementTask(AdvancementNode n) { count(n); }

            @Override public void onRemoveAdvancementTask(AdvancementNode n) {}

            @Override public void onAdvancementsCleared() {}
        });
        adv.setListener(null);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double v) {
        scroll -= v * 24;
        return true;
    }
}
