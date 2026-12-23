package dev.tcgshop.visitors.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.MessageKinds;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.UpgradesPanel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.0.0 (Phase 6): phone message kind "deck_recipe" (the Retired Pro's recipes): extra {deck: engine full names,
 * format, name}. Shows the deck name, size and its main cards, and an "Open in Deck Builder" button that loads the list
 * into the League app's deck tab (PhoneScreen.openDeckRecipe; nothing is saved until the player saves it).
 * The parsed view is cached per message id (nothing allocated per frame).
 */
public final class DeckRecipeKind implements MessageKinds.Renderer {
    static final DeckRecipeKind INSTANCE = new DeckRecipeKind();
    private static final int BOX = 0x55302A10, BOX_LINE = 0xFFE0B040, SHOWN = 4;

    /** Parsed message: the card list, its format, and the preview lines ("4x Dreepy TWM"). */
    private record View(List<String> cards, String format, String name, List<String> lines, Component size, Component snippet) {}

    private static final Map<Long, View> CACHE = new HashMap<>();

    private DeckRecipeKind() {}

    static void register() {
        MessageKinds.register("deck_recipe", INSTANCE);
    }

    static void reset() {
        CACHE.clear();
    }

    private static View view(PhoneAppsClient.Msg m) {
        if (CACHE.size() > 64) CACHE.clear();
        return CACHE.computeIfAbsent(m.id(), k -> {
            List<String> cards = new ArrayList<>();
            ListTag l = m.extra().getList("deck", Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) cards.add(l.getString(i));
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (String c : cards) counts.merge(c, 1, Integer::sum);
            List<Map.Entry<String, Integer>> top = new ArrayList<>(counts.entrySet());
            top.sort((a, b) -> b.getValue() - a.getValue());
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < Math.min(SHOWN, top.size()); i++) lines.add(top.get(i).getValue() + "x " + top.get(i).getKey());
            String format = m.extra().getString("format");
            String name = m.extra().getString("name");
            Component size = Component.translatable("tcgshop.visitor.recipe.size", cards.size(),
                    Component.translatable("tcgshop.visitor.recipe.format." + (format.isEmpty() ? "standard" : format)));
            return new View(List.copyOf(cards), format, name, List.copyOf(lines), size, Component.translatable("tcgshop.visitor.recipe.snippet", name));
        });
    }

    @Override
    public Component snippet(PhoneAppsClient.Msg m) {
        return view(m).snippet();
    }

    @Override
    public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
        View v = view(m);
        Font tr = Minecraft.getInstance().font;
        int h = 34 + v.lines().size() * 10 + 22;
        Ui.rounded(g, x, y, w, h, 6, BOX);
        Ui.roundedOutline(g, x, y, w, h, 6, BOX_LINE);
        g.drawString(tr, Ui.ellipsis(v.name(), w - 12), x + 6, y + 6, 0xFFFFE6A0, false);
        g.drawString(tr, v.size(), x + 6, y + 18, 0xFF8A8FA8, false);
        int ly = y + 32;
        for (String s : v.lines()) {
            g.drawString(tr, Ui.ellipsis(s, w - 16), x + 10, ly, 0xFFD8DCE8, false);
            ly += 10;
        }
        int bw = Math.min(w - 16, 150), by = y + h - 20;
        boolean ok = !v.cards().isEmpty();
        Ui.button(g, x + 8, by, bw, 16, Component.translatable("tcgshop.visitor.recipe.open"), mx, my, ok, 0xFFB0702A);
        if (ok) sink.add(x + 8, by, bw, 16, () -> dev.tcgshop.client.screen.PhoneScreen.openDeckRecipe(v.cards(), v.format()));
        return y + h + 4;
    }
}
