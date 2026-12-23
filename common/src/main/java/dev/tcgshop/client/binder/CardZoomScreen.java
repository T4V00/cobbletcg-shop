package dev.tcgshop.client.binder;

import dev.tcgshop.client.gamepad.Hotspots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: the binder's {@link CardZoom} as a standalone overlay screen (opened from Messages shares, a friend's page, the
 * Trade app...). The parent screen stays drawn underneath; ESC, right-click or a click outside the card return to it.
 */
public final class CardZoomScreen extends Screen {
    @Nullable private final Screen parent;
    private final CardZoom zoom = new CardZoom();
    private boolean parentFailed;

    private CardZoomScreen(@Nullable Screen parent) {
        super(Component.translatable("tcgshop.binderui.zoom_title"));
        this.parent = parent;
    }

    /** Standalone overlay; ESC returns to parent (or closes when parent is null). */
    public static void open(Catalog.Card c, boolean owned, CardZoom.Context ctx, @Nullable Screen parent) {
        if (c == null) return;
        CardZoomScreen s = new CardZoomScreen(parent);
        s.zoom.open(c, owned, ctx);
        Minecraft.getInstance().setScreen(s);
    }

    @Override
    protected void init() {
        if (parent != null) parent.init(minecraft, width, height); // the parent keeps its own layout under the overlay
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // the zoom dims everything itself
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (!zoom.isOpen()) { back(); return; }
        if (parent != null && !parentFailed) {
            try {
                parent.render(g, -10000, -10000, delta); // no hover or tooltips underneath
            } catch (RuntimeException e) {
                parentFailed = true; // 2.0.0: a parent that cannot draw outside its own screen is skipped from now on
            }
        } else g.fillGradient(0, 0, width, height, 0xB0101018, 0xD0050508);
        Hotspots.cover(); // 2.3.0: the parent's controller targets (also of a parent that threw half-way) lie under the zoom
        zoom.render(g, width, height, mouseX, mouseY);
    }

    private void back() {
        if (minecraft == null) return;
        minecraft.setScreen(parent);
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        zoom.mouseClicked(mx, my, button);
        if (!zoom.isOpen()) back();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        zoom.keyPressed(key, scan);
        if (!zoom.isOpen()) back();
        return true;
    }
}
