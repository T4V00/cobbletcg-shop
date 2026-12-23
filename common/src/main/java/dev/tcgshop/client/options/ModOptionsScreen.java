package dev.tcgshop.client.options;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.client.art.CardArt;
import dev.masterball.api.client.images.OfficialArt;
import dev.tcgshop.TcgShopConfig;
import dev.tcgshop.client.ClientSettings;
import dev.tcgshop.client.phone.PhoneWallpaper;
import dev.tcgshop.client.screen.Draw;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.0: MasterBall Traders Co. options (key O by default): the card art (original / official) with a live preview,
 * 1.0.1: the official art download (status, download / cancel / delete, via the API's ImageDownloader), and
 * art (2.0): that row now shows the on-demand official art status (API OfficialArt: opt-in, per set as you view it) with
 * "Official art…" (the API's settings screen) and a quick on/off button,
 * the client settings that the phone's Settings app also edits (speech bubbles, patience wheel, pack animation, prices
 * in tooltips, wallpaper). Everything here is client-side and saved at once.
 */
public class ModOptionsScreen extends Screen {
    private static final ResourceLocation[] SAMPLES = {
            ResourceLocation.fromNamespaceAndPath(CardInfo.NS, "baseset/cards/bs004"), ResourceLocation.fromNamespaceAndPath(CardInfo.NS, "baseset/cards/bs088")};
    private static final int ROW = 24, COL_W = 150, GAP = 10, FULL_W = COL_W * 2 + GAP;

    @Nullable
    private final Screen parent;
    private int top, officialY, generalY, bottomY;
    private CardArt.Mode shownMode;
    @Nullable
    private Button artOpen, artToggle;
    private OfficialArt.Consent shownConsent;

    /** 2.2.0 (misc): the server droppings switch as shown (null = row hidden: not an operator, or no answer yet). */
    @Nullable
    private Boolean shownServerDrops;

    public ModOptionsScreen(@Nullable Screen parent) {
        super(Component.translatable("tcgshop.options.title"));
        this.parent = parent;
        // 2.2.0 (misc): ask once per screen whether this player may edit the server droppings switch (operators / host);
        // the answer rebuilds the widgets when it changes what is shown
        dev.tcgshop.shop.DroppingsToggle.clientListener = () -> {
            if (minecraft != null && minecraft.screen == this && !java.util.Objects.equals(serverDropsRow(), shownServerDrops)) rebuildWidgets();
        };
        net.minecraft.nbt.CompoundTag q = new net.minecraft.nbt.CompoundTag();
        q.putString("a", "query");
        dev.tcgshop.shop.DroppingsToggle.clientSend(q);
    }

    /** 2.2.0: the value the server droppings row should show, or null when the row is hidden. */
    @Nullable
    private static Boolean serverDropsRow() {
        return Boolean.TRUE.equals(dev.tcgshop.shop.DroppingsToggle.clientOp) ? dev.tcgshop.shop.DroppingsToggle.clientServerOn : null;
    }

    @Override
    protected void init() {
        ClientSettings cs = ClientSettings.INSTANCE;
        TcgShopConfig gc = TcgShopConfig.INSTANCE;
        int x0 = width / 2 - FULL_W / 2;
        top = Math.max(28, height / 2 - 148);
        int y = top;

        shownMode = CardArt.mode();
        addRenderableWidget(CycleButton.<CardArt.Mode>builder(m -> Component.translatable("tcgshop.options.art." + m.key))
                .withValues(CardArt.Mode.values())
                .withInitialValue(CardArt.mode())
                .withTooltip(m -> Tooltip.create(Component.translatable(m == CardArt.Mode.OFFICIAL
                        ? "tcgshop.options.art.official.tip_v3" : "tcgshop.options.art." + m.key + ".tip")))
                .create(x0, y, FULL_W, 20, Component.translatable("tcgshop.options.art"), (b, v) -> {
                    CardArt.setMode(v);
                    shownMode = v;
                }));
        y += ROW + 14; // room for the art hint line

        // art: official art (MasterBall Traders API, on demand per set, opt-in): header + status line + progress bar, then
        // "Official art…" (the API's settings screen) and a quick on/off (a click on "Turn on" is the player's consent)
        officialY = y;
        y += 34; // header, status line and the 10 px progress bar
        shownConsent = OfficialArt.consent();
        artOpen = addRenderableWidget(Button.builder(Component.translatable("tcgshop.options.art.open"),
                        b -> minecraft.setScreen(OfficialArt.settingsScreen(this)))
                .tooltip(Tooltip.create(Component.translatable("tcgshop.options.art.open.tip")))
                .bounds(x0, y, COL_W, 20).build());
        boolean on = OfficialArt.enabled();
        artToggle = addRenderableWidget(Button.builder(Component.translatable(on ? "tcgshop.options.art.turn_off" : "tcgshop.options.art.turn_on"), b -> {
                    OfficialArt.setConsent(OfficialArt.enabled() ? OfficialArt.Consent.OFF : OfficialArt.Consent.ALL); // tick() rebuilds
                })
                .tooltip(Tooltip.create(Component.translatable(on ? "tcgshop.options.art.turn_off.tip" : "tcgshop.options.art.turn_on.tip")))
                .bounds(x0 + COL_W + GAP, y, COL_W, 20).build());
        y += ROW;
        generalY = y;

        List<net.minecraft.client.gui.components.AbstractWidget> general = new ArrayList<>();
        general.add(onOff("tcgshop.settings.bubbles", cs.bubbles, v -> cs.bubbles = v, null));
        general.add(choice("tcgshop.settings.size", ClientSettings.SIZES.length, cs.bubbleSize,
                i -> Component.translatable("tcgshop.settings.sz." + i), i -> cs.bubbleSize = i));
        general.add(choice("tcgshop.settings.text_color", ClientSettings.TEXT_COLORS.length, cs.bubbleTextColor,
                i -> Component.translatable("tcgshop.settings.tc." + i), i -> cs.bubbleTextColor = i));
        general.add(choice("tcgshop.settings.background", ClientSettings.BG_COLORS.length, cs.bubbleBackground,
                i -> Component.translatable("tcgshop.settings.bg." + i), i -> cs.bubbleBackground = i));
        general.add(onOff("tcgshop.settings.bars", cs.patienceBars, v -> cs.patienceBars = v, null));
        general.add(onOff("tcgshop.settings.pack_anim", gc.packOpeningAnimation, v -> {
            gc.packOpeningAnimation = v;
            TcgShopConfig.save();
        }, null));
        general.add(onOff("tcgshop.settings.allow_watch", cs.allowPackSpectators, v -> { // 1.2: pack-opening spectators
            cs.allowPackSpectators = v;
            if (minecraft != null && minecraft.player != null && dev.masterball.api.platform.ClientPlatform.INSTANCE.canSend(dev.tcgshop.network.PackWatchPayloads.Act.ID))
                dev.masterball.api.platform.ClientPlatform.INSTANCE.send(new dev.tcgshop.network.PackWatchPayloads.Act(dev.tcgshop.network.PackWatchPayloads.PREF, 0, 0, 0, v));
        }, "tcgshop.settings.allow_watch.tip"));
        general.add(onOff("tcgshop.settings.tooltip_price", gc.showPriceInTooltip, v -> {
            gc.showPriceInTooltip = v;
            TcgShopConfig.save();
        }, null));
        general.add(onOff("tcgshop.settings.real_price", cs.showRealPrice, v -> cs.showRealPrice = v, // 2.1.1: real-world USD price
                "tcgshop.settings.real_price.tip"));
        general.add(CycleButton.<Integer>builder(PhoneWallpaper::name)
                .withValues(range(PhoneWallpaper.KEYS.length))
                .withInitialValue(Math.floorMod(PhoneWallpaper.INSTANCE.wallpaper, PhoneWallpaper.KEYS.length))
                .create(0, 0, COL_W, 20, Component.translatable("tcgshop.options.wallpaper"), (b, v) -> PhoneWallpaper.select(v)));
        shownServerDrops = serverDropsRow();
        if (shownServerDrops != null) { // 2.2.0 (misc): operators / single-player host only; the server checks again and saves
            general.add(CycleButton.onOffBuilder(shownServerDrops.booleanValue())
                    .withTooltip(v -> Tooltip.create(Component.translatable("tcgshop.misc22.poop.server_row.tip")))
                    .create(0, 0, COL_W, 20, Component.translatable("tcgshop.misc22.poop.server_row"), (w, v) -> {
                        net.minecraft.nbt.CompoundTag a = new net.minecraft.nbt.CompoundTag();
                        a.putString("a", "server");
                        a.putBoolean("on", v);
                        dev.tcgshop.shop.DroppingsToggle.clientSend(a);
                        dev.tcgshop.shop.DroppingsToggle.clientServerOn = v;
                        shownServerDrops = v;
                    }));
        }

        // 2.3.0: every HUD element: drag-and-drop layout editor and the detailed list (size, opacity, anchor, offsets, on/off)
        general.add(Button.builder(Component.translatable("tcgshop.options.hud_editor"),
                        b -> minecraft.setScreen(new dev.tcgshop.client.progress.HudEditScreen(this)))
                .tooltip(Tooltip.create(Component.translatable("tcgshop.options.hud_editor.tip")))
                .bounds(0, 0, COL_W, 20).build());
        general.add(Button.builder(Component.translatable("tcgshop.options.hud_settings"),
                        b -> minecraft.setScreen(new dev.tcgshop.client.hud.HudLayoutScreen(this)))
                .tooltip(Tooltip.create(Component.translatable("tcgshop.options.hud_settings.tip")))
                .bounds(0, 0, COL_W, 20).build());
        // 2.3.0: built-in controller support settings (mode, sensitivity, every button binding)
        general.add(Button.builder(Component.translatable("tcgshop.options.controller"),
                        b -> minecraft.setScreen(new dev.tcgshop.client.gamepad.GamepadScreen(this)))
                .tooltip(Tooltip.create(Component.translatable("tcgshop.options.controller.tip")))
                .bounds(0, 0, COL_W, 20).build());
        // 2.3.0: Pack Hard Mode (one click: vanilla mobs, hunger, the dragon, real deaths; restart needed)
        general.add(Button.builder(Component.translatable("tcgshop.options.packhard"), b -> dev.tcgshop.client.packhard.PackHardScreen.open(this))
                .tooltip(Tooltip.create(Component.translatable("tcgshop.options.packhard.tip")))
                .bounds(0, 0, COL_W, 20).build());
        // 2.2.1: night mode of the mod's UI (Off / On / Auto: dusk to dawn and dark dimensions); also in the phone's Settings
        general.add(CycleButton.<Integer>builder(i -> dev.tcgshop.client.ui.NightMode.label(i, true))
                .withValues(range(dev.tcgshop.client.ui.NightPalette.MODES))
                .withInitialValue(dev.tcgshop.client.ui.NightMode.mode())
                .withTooltip(i -> Tooltip.create(Component.translatable("tcgshop.night.tip")))
                .create(0, 0, COL_W, 20, Component.translatable("tcgshop.night.option"), (b, v) -> dev.tcgshop.client.ui.NightMode.setMode(v)));

        y += 12; // "General" header (drawn at generalY)
        for (int i = 0; i < general.size(); i++) {
            net.minecraft.client.gui.components.AbstractWidget w = general.get(i);
            w.setPosition(x0 + (i % 2) * (COL_W + GAP), y + (i / 2) * ROW);
            addRenderableWidget(w);
        }
        y += ((general.size() + 1) / 2) * ROW + 6;

        addRenderableWidget(Button.builder(Component.translatable("tcgshop.options.controls"),
                b -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options))).bounds(x0, y, COL_W, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x0 + COL_W + GAP, y, COL_W, 20).build());
        bottomY = y + 26;
    }

    @Override
    public void tick() {
        super.tick();
        // the art mode or the official art consent changed (here or in the API's screen): show the new state
        if (CardArt.mode() != shownMode || OfficialArt.consent() != shownConsent) rebuildWidgets();
    }

    private static List<Integer> range(int n) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(i);
        return out;
    }

    private CycleButton<Boolean> onOff(String key, boolean value, java.util.function.Consumer<Boolean> set, @Nullable String tipKey) {
        CycleButton.Builder<Boolean> b = CycleButton.onOffBuilder(value);
        if (tipKey != null) b.withTooltip(v -> Tooltip.create(Component.translatable(tipKey)));
        return b.create(0, 0, COL_W, 20, Component.translatable(key), (w, v) -> {
            set.accept(v);
            ClientSettings.save();
        });
    }

    private CycleButton<Integer> choice(String key, int count, int value, IntFunction<Component> label, IntConsumer set) {
        return CycleButton.<Integer>builder(label::apply)
                .withValues(range(count))
                .withInitialValue(Math.floorMod(value, count))
                .create(0, 0, COL_W, 20, Component.translatable(key), (w, v) -> {
                    set.accept(v);
                    ClientSettings.save();
                });
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int cx = width / 2, x0 = cx - FULL_W / 2;
        ctx.drawCenteredString(font, title, cx, top - 18, 0xFFFFD34D);
        Component hint = Component.translatable(CardArt.original() ? "tcgshop.options.art.hint.original" : "tcgshop.options.art.hint.official_v2")
                .withStyle(ChatFormatting.GRAY);
        ctx.drawCenteredString(font, hint, cx, top + 24, 0xFFAAAAAA);
        officialArt(ctx, x0);
        ctx.drawString(font, Component.translatable("tcgshop.options.general").withStyle(ChatFormatting.BOLD),
                x0, generalY, 0xFFFFE680);
        ctx.drawCenteredString(font, ModOptions.howToOpen().copy().withStyle(ChatFormatting.DARK_GRAY),
                cx, Math.min(height - 12, bottomY), 0xFF777777);
        preview(ctx);
    }

    /** art: "Official art" header, its status (off / not set up / on: downloaded size, or the running set) and progress. */
    private void officialArt(GuiGraphics ctx, int x0) {
        ctx.drawString(font, Component.translatable("tcgshop.options.official").withStyle(ChatFormatting.BOLD),
                x0, officialY, 0xFFFFE680);
        OfficialArt.Consent c = OfficialArt.consent();
        Component line = OfficialArt.overlayLine();
        int color = OfficialArt.offline() || OfficialArt.diskFull() ? 0xFFFF9060 : 0xFFFFE070;
        if (line.getString().isEmpty()) {
            String size = dev.masterball.api.client.images.OfficialArtScreen.size(OfficialArt.cacheBytes());
            line = switch (c) {
                case ALL -> Component.translatable("tcgshop.options.art.status.all", size);
                case SETS -> Component.translatable("tcgshop.options.art.status.sets",
                        dev.masterball.api.ApiConfig.INSTANCE.officialArtSets.size(), size);
                case OFF -> Component.translatable("tcgshop.options.art.status.off");
                case ASK -> Component.translatable("tcgshop.options.art.status.ask");
            };
            color = c == OfficialArt.Consent.ALL || c == OfficialArt.Consent.SETS ? 0xFF80E080 : 0xFFAAAAAA;
        }
        List<FormattedCharSequence> status = font.split(line, FULL_W);
        if (!status.isEmpty()) ctx.drawString(font, status.get(0), x0, officialY + 11, color);
        if (OfficialArt.busy()) {
            // shared framed bar with the percentage (status line already drawn above)
            dev.masterball.api.client.images.DownloadBar.draw(ctx, font, null, x0, officialY + 21, FULL_W);
        }
    }

    /** Sample card face on the left and card back on the right, in the current art mode (only if there is room). */
    private void preview(GuiGraphics ctx) {
        int side = (width - FULL_W) / 2;
        if (side < 70) return;
        float ch = Math.min(150, Math.min(height - 70, (side - 16) / Draw.CARD_RATIO));
        float cw = ch * Draw.CARD_RATIO;
        float cy = top + 10;
        ItemStack face = sample();
        if (!face.isEmpty()) {
            float x = side / 2f - cw / 2f;
            Draw.cardFace(ctx, CardArt.texture(CardInfo.id(face)), face, x, cy, cw, ch, 1f);
            if (!CardArt.original() && !Draw.textureExists(CardArt.texture(CardInfo.id(face))))
                ctx.drawWordWrap(font, Component.translatable("tcgshop.options.art.no_images").withStyle(ChatFormatting.RED),
                        Math.round(x), Math.round(cy + ch + 4), Math.max(60, Math.round(cw)), 0xFFFF7070);
        }
        var m = ctx.pose();
        m.pushPose();
        m.translate(width - side / 2f, cy + ch / 2f, 0);
        Draw.cardBack(ctx, cw, ch, 1f, 0, 0);
        m.popPose();
    }

    /** A sample card that exists in this game (the samples, or any card of the first set). */
    private static ItemStack sample() {
        for (ResourceLocation id : SAMPLES) {
            Item it = CardInfo.item(id);
            if (it != null) return new ItemStack(it);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void onClose() {
        dev.tcgshop.shop.DroppingsToggle.clientListener = null; // 2.2.0
        ClientSettings.save();
        dev.tcgshop.client.hud.HudConfig.save(); // 2.3.0: the HUD layout
        minecraft.setScreen(parent);
    }
}
