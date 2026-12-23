package dev.tcgshop.social.friends.client;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.phone.home.PhoneApp;
import dev.tcgshop.client.screen.TradeSummary;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 2.0.0 (Phase 6): the phone «Trade» app (server: RemoteTrades). No trade: friends (online ones can be invited from
 * anywhere), nearby players and incoming invites. Waiting: Cancel. Open: my offer (click to take back), their offer,
 * the TradeMeter verdict and values, my cards (inventory + General Binder, searchable) and Confirm / Cancel. Any change
 * voids both confirmations; Confirm sends the table revision on screen, so you never confirm a table you did not see.
 */
public final class TradeApp implements PhoneApp {
    public static final int COLOR = 0xFF3FA7D6;
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;

    // ------------------------------------------------------------------ synced view (static: one per client)

    record Line(String key, ItemStack stack, long value) {}

    record Invite(int id, UUID from, String name, String want) {}

    private static String state = "none", msg = "", pname = "", want = "", verdict = "fair";
    private static int sid, rev, left, cap, max = 5, range = 12;
    private static boolean okMe, okThem, friends, iWant, remote = true, done;
    private static long give, get;
    @Nullable private static UUID partner;
    private static List<Line> mine = List.of(), theirs = List.of(), got = List.of();
    private static List<Invite> incoming = List.of();
    private static boolean synced;

    // prepared from outside (Offer / Make offer), used once the app is open
    private static List<String> prepKeys = List.of();
    @Nullable private static UUID prepFriend;
    private static String prepWant = "";

    static void prepare(List<String> keys, @Nullable UUID friend, String wantId) {
        prepKeys = List.copyOf(keys);
        prepFriend = friend;
        prepWant = wantId;
    }

    static void reset() {
        state = "none";
        msg = pname = want = "";
        mine = theirs = got = List.of();
        incoming = List.of();
        partner = null;
        synced = done = false;
        prepKeys = List.of();
        prepFriend = null;
        prepWant = "";
    }

    static void accept(CompoundTag d) {
        synced = true;
        state = d.getString("state");
        msg = d.getString("msg");
        left = d.getInt("left");
        cap = d.getInt("cap");
        max = Math.max(1, d.getInt("max"));
        remote = d.getBoolean("remote");
        range = d.getInt("range");
        List<Invite> in = new ArrayList<>();
        ListTag il = d.getList("incoming", Tag.TAG_COMPOUND);
        for (int i = 0; i < il.size(); i++) {
            CompoundTag c = il.getCompound(i);
            if (c.hasUUID("u")) in.add(new Invite(c.getInt("id"), c.getUUID("u"), c.getString("n"), c.getString("want")));
        }
        incoming = List.copyOf(in);
        done = d.getBoolean("done");
        if (done) {
            got = lines(d.getList("got", Tag.TAG_COMPOUND), false);
            if (!msg.isEmpty()) msg = "";
        }
        sid = d.getInt("sid");
        partner = d.hasUUID("partner") ? d.getUUID("partner") : null;
        pname = d.getString("pname");
        friends = d.getBoolean("friends");
        rev = d.getInt("rev");
        okMe = d.getBoolean("okMe");
        okThem = d.getBoolean("okThem");
        want = d.getString("want");
        iWant = d.getBoolean("iWant");
        mine = lines(d.getList("mine", Tag.TAG_COMPOUND), true);
        theirs = lines(d.getList("theirs", Tag.TAG_COMPOUND), true);
        give = d.getLong("give");
        get = d.getLong("get");
        verdict = d.getString("verdict");
        wantCache = null;
    }

    private static List<Line> lines(ListTag l, boolean compound) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            if (compound) out.add(new Line(c.getString("key"), SocialClientApi.load(c.getCompound("st")), c.getLong("v")));
            else out.add(new Line("", SocialClientApi.load(c), 0));
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ instance (UI state)

    private double pickScroll, listScroll;
    private EditBox search;
    private List<Line> picks = new ArrayList<>();
    private int picksRev = Integer.MIN_VALUE, picksInvHash;
    private String picksFilter = "";
    private long lastPickBuild, lastState;
    private static Component wantCache;

    private Font tr() { return Minecraft.getInstance().font; }

    @Override
    public void onEnter() {
        SocialClientApi.refresh();
        state();
        pickScroll = listScroll = 0;
        if (prepFriend != null) { // Make offer: invite right away
            invite(prepFriend, prepWant);
            prepFriend = null;
            prepWant = "";
        }
    }

    private void state() {
        lastState = System.currentTimeMillis();
        SocialClientApi.send(SocialClientApi.act("trade_state"));
    }

    private static void invite(UUID to, String wantId) {
        CompoundTag d = SocialClientApi.act("trade_invite");
        d.putUUID("to", to);
        if (wantId != null && !wantId.isEmpty()) d.putString("want", wantId);
        ListTag e = new ListTag();
        for (String k : prepKeys) e.add(StringTag.valueOf(k));
        d.put("e", e);
        prepKeys = List.of();
        SocialClientApi.send(d);
    }

    private static void simple(String a, int session) {
        CompoundTag d = SocialClientApi.act(a);
        d.putInt("session", session);
        SocialClientApi.send(d);
    }

    private static void setSide(List<String> keys) {
        CompoundTag d = SocialClientApi.act("trade_set");
        ListTag l = new ListTag();
        for (String k : keys) l.add(StringTag.valueOf(k));
        d.put("e", l);
        SocialClientApi.send(d);
    }

    private static List<String> myKeys() {
        List<String> k = new ArrayList<>();
        for (Line l : mine) k.add(l.key());
        return k;
    }

    // ------------------------------------------------------------------ render

    private static void card(GuiGraphics g, int x, int y, int w, int h) {
        Ui.roundedGradient(g, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(g, x, y, w, h, 8, LINE);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        if (System.currentTimeMillis() - lastState > 5000) state(); // also catches a partner who went away
        if (!synced) {
            Ui.text(g, Component.translatable("tcgshop.stats.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        if (done) { doneView(g, x, y, w, h, mx, my, sink); return; }
        switch (state) {
            case "open" -> tableView(g, x, y, w, h, mx, my, delta, sink);
            case "out" -> waitingView(g, x, y, w, h, mx, my, sink);
            default -> lobbyView(g, x, y, w, h, mx, my, sink);
        }
    }

    private void statusLine(GuiGraphics g, int x, int y, int w) {
        if (msg.isEmpty()) return;
        Ui.text(g, Component.translatable(msg), x, y, w, 10, 0xFFFF9F6B, false);
    }

    /** No trade: incoming invites, then friends and nearby players to invite. */
    private void lobbyView(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        Font tr = tr();
        card(g, x, y, w, h);
        g.drawString(tr, Component.translatable("tcgshop.social.trade.title").withStyle(ChatFormatting.BOLD), x + 10, y + 7, 0xFFFFFFFF, true);
        String lt = Component.translatable("tcgshop.social.trade.left", left, cap).getString();
        g.drawString(tr, lt, x + w - 10 - tr.width(lt), y + 7, left > 0 ? 0xFF8FD3FF : 0xFFFF7A6B, false);
        if (!prepKeys.isEmpty())
            Ui.text(g, Component.translatable("tcgshop.social.trade.prepared", prepKeys.size()), x, y + 19, w, 10, Ui.GOLD, false);
        int top = y + 32, bottom = y + h - 16;
        List<Object[]> rows = new ArrayList<>(); // {kind, label, uuid/id, enabled}
        for (Invite iv : incoming) rows.add(new Object[]{"in", iv});
        for (SocialClientApi.Friend f : SocialClientApi.friends()) rows.add(new Object[]{"friend", f});
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            for (Player pl : mc.level.players()) {
                if (pl == mc.player || isFriend(pl.getUUID()) || pl.distanceToSqr(mc.player) > (double) range * range) continue;
                rows.add(new Object[]{"near", pl});
            }
        }
        int rowH = 20;
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, rows.size() * rowH - (bottom - top)));
        if (rows.size() == 0) Ui.text(g, Component.translatable("tcgshop.social.trade.no_one"), x, top + 20, w, 10, Ui.MUTED, false);
        g.enableScissor(x + 1, top, x + w - 1, bottom);
        for (int i = 0; i < rows.size(); i++) {
            int ry = top + i * rowH - (int) listScroll;
            if (ry + rowH < top || ry > bottom) continue;
            Object[] r = rows.get(i);
            Ui.rounded(g, x + 6, ry, w - 12, rowH - 2, 5, 0xFF1F2436);
            int bw = 64, bx = x + w - 10 - bw;
            boolean visible = ry >= top && ry + rowH - 2 <= bottom;
            switch ((String) r[0]) {
                case "in" -> {
                    Invite iv = (Invite) r[1];
                    g.drawString(tr, Component.translatable("tcgshop.social.trade.invite_from", iv.name()), x + 12, ry + 5, Ui.GOLD, false);
                    Ui.button(g, bx - bw - 4, ry + 1, bw, 15, Component.translatable("tcgshop.social.accept"), mx, my, true, 0xFF2E8A4A);
                    Ui.button(g, bx, ry + 1, bw, 15, Component.translatable("tcgshop.social.decline"), mx, my, true, 0xFF7A2A3A);
                    if (visible) {
                        sink.add(bx - bw - 4, ry + 1, bw, 15, () -> simple("trade_accept", iv.id()));
                        sink.add(bx, ry + 1, bw, 15, () -> simple("trade_decline", iv.id()));
                    }
                }
                case "friend" -> {
                    SocialClientApi.Friend f = (SocialClientApi.Friend) r[1];
                    boolean can = f.online() && left > 0 && (remote || nearby(f.id()));
                    g.drawString(tr, (f.online() ? "● " : "○ ") + f.name(), x + 12, ry + 5, f.online() ? 0xFF6BE07B : 0xFF8A8FA8, false);
                    Ui.button(g, bx, ry + 1, bw, 15, Component.translatable("tcgshop.social.trade.invite"), mx, my, can, COLOR);
                    if (can && visible) sink.add(bx, ry + 1, bw, 15, () -> invite(f.id(), ""));
                }
                default -> {
                    Player pl = (Player) r[1];
                    g.drawString(tr, "• " + pl.getGameProfile().getName(), x + 12, ry + 5, 0xFFCCD2E6, false);
                    String near = Component.translatable("tcgshop.social.trade.nearby").getString();
                    g.drawString(tr, near, bx - 6 - tr.width(near), ry + 5, 0xFF8A8FA8, false);
                    Ui.button(g, bx, ry + 1, bw, 15, Component.translatable("tcgshop.social.trade.invite"), mx, my, left > 0, COLOR);
                    UUID id = pl.getUUID();
                    if (left > 0 && visible) sink.add(bx, ry + 1, bw, 15, () -> invite(id, ""));
                }
            }
        }
        g.disableScissor();
        statusLine(g, x, y + h - 13, w);
    }

    private static boolean isFriend(UUID u) {
        for (SocialClientApi.Friend f : SocialClientApi.friends()) if (f.id().equals(u)) return true;
        return false;
    }

    private boolean nearby(UUID u) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        Player pl = mc.level.getPlayerByUUID(u);
        return pl != null && pl.distanceToSqr(mc.player) <= (double) range * range;
    }

    private void waitingView(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        card(g, x, y, w, h);
        Ui.text(g, Component.translatable("tcgshop.social.trade.waiting", pname), x, y + h / 2 - 20, w, 10, 0xFFFFFFFF, true);
        if (!mine.isEmpty()) Ui.text(g, Component.translatable("tcgshop.social.trade.prepared", mine.size()), x, y + h / 2 - 6, w, 10, Ui.GOLD, false);
        int bw = 90;
        Ui.button(g, x + (w - bw) / 2, y + h / 2 + 10, bw, 16, Component.translatable("gui.cancel"), mx, my, true, 0xFF7A2A3A);
        sink.add(x + (w - bw) / 2, y + h / 2 + 10, bw, 16, () -> SocialClientApi.send(SocialClientApi.act("trade_cancel")));
        statusLine(g, x, y + h - 13, w);
    }

    private void doneView(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        card(g, x, y, w, h);
        Ui.text(g, Component.translatable("tcgshop.social.trade.done").withStyle(ChatFormatting.BOLD), x, y + 12, w, 10, 0xFF6BE07B, true);
        Ui.text(g, Component.translatable("tcgshop.social.trade.you_got"), x, y + 30, w, 10, Ui.MUTED, false);
        int n = got.size(), cw = 20, gx = x + (w - n * cw) / 2;
        for (int i = 0; i < n; i++) {
            g.renderItem(got.get(i).stack(), gx + i * cw + 2, y + 44);
            if (Ui.in(mx, my, gx + i * cw + 2, y + 44, 16, 16)) g.renderTooltip(tr(), got.get(i).stack(), mx, my);
        }
        int bw = 80;
        Ui.button(g, x + (w - bw) / 2, y + h - 26, bw, 16, Component.translatable("gui.ok"), mx, my, true, COLOR);
        sink.add(x + (w - bw) / 2, y + h - 26, bw, 16, () -> { done = false; got = List.of(); state(); });
    }

    /** The open trade: my offer | their offer + meter | my cards. */
    private void tableView(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        Font tr = tr();
        int colW = (w - 8) / 3;
        int ax = x, bx = x + colW + 4, cx = x + 2 * (colW + 4);
        int bottom = y + h - 22;
        // my offer
        card(g, ax, y, colW, bottom - y);
        g.drawString(tr, Component.translatable("tcgshop.social.trade.mine", mine.size(), max).withStyle(ChatFormatting.BOLD), ax + 6, y + 5, okMe ? 0xFF6BE07B : 0xFFFFFFFF, false);
        List<String> keys = myKeys();
        for (int i = 0; i < mine.size(); i++) {
            Line l = mine.get(i);
            int ry = y + 18 + i * 19;
            if (ry + 18 > bottom) break;
            row(g, ax + 4, ry, colW - 8, l, mx, my);
            final int idx = i;
            sink.add(ax + 4, ry, colW - 8, 18, () -> {
                List<String> k = new ArrayList<>(keys);
                k.remove(idx);
                setSide(k);
            });
        }
        // their offer + meter
        card(g, bx, y, colW, bottom - y);
        g.drawString(tr, Component.literal(Ui.ellipsis(pname, colW - 14)).withStyle(ChatFormatting.BOLD), bx + 6, y + 5, okThem ? 0xFF6BE07B : 0xFFFFFFFF, false);
        for (int i = 0; i < theirs.size(); i++) {
            int ry = y + 18 + i * 19;
            if (ry + 18 > bottom - 46) break;
            row(g, bx + 4, ry, colW - 8, theirs.get(i), mx, my);
        }
        if (!want.isEmpty()) {
            if (wantCache == null) {
                ItemStack ws = dev.tcgshop.collection.BinderSlots.stackFor(want, 1);
                wantCache = Component.translatable(iWant ? "tcgshop.social.trade.you_want" : "tcgshop.social.trade.they_want",
                        ws.isEmpty() ? Component.literal(want) : ws.getHoverName());
            }
            Ui.text(g, wantCache, bx, bottom - 58, colW, 10, Ui.GOLD, false);
        }
        int mxw = colW - 16;
        TradeSummary.meter(g, bx + 8, bottom - 42, mxw, give, get, 0, false);
        Ui.text(g, Component.translatable("tcgshop.tmeter." + verdict), bx, bottom - 30, colW, 10, 0xFFE4E8F4, false);
        Ui.text(g, Component.literal(PriceService.format(give) + "  ⇄  " + PriceService.format(get)), bx, bottom - 18, colW, 10, Ui.MUTED, false);
        // my cards
        pickerView(g, cx, y, w - (cx - x), bottom - y, mx, my, delta, sink, keys);
        // buttons
        int bw = Math.min(110, (w - 12) / 3), by = y + h - 18;
        boolean canConfirm = !okMe && !mine.isEmpty() && !theirs.isEmpty();
        Ui.button(g, x + 4, by, bw, 16, Component.translatable("gui.cancel"), mx, my, true, 0xFF7A2A3A);
        sink.add(x + 4, by, bw, 16, () -> SocialClientApi.send(SocialClientApi.act("trade_cancel")));
        Component cl = Component.translatable(okMe ? (okThem ? "tcgshop.social.trade.confirmed" : "tcgshop.social.trade.waiting_them") : "tcgshop.social.trade.confirm");
        Ui.button(g, x + w - 4 - bw, by, bw, 16, cl, mx, my, canConfirm, 0xFF2E8A4A);
        if (canConfirm) {
            int seen = rev;
            sink.add(x + w - 4 - bw, by, bw, 16, () -> {
                CompoundTag d = SocialClientApi.act("trade_confirm");
                d.putInt("rev", seen);
                SocialClientApi.send(d);
            });
        }
        String st = msg.isEmpty() ? (friends ? "" : Component.translatable("tcgshop.social.trade.not_friends").getString()) : Component.translatable(msg).getString();
        if (!st.isEmpty()) g.drawString(tr, Ui.ellipsis(st, w - 2 * bw - 20), x + bw + 10, by + 4, 0xFFFF9F6B, false);
    }

    private void row(GuiGraphics g, int x, int y, int w, Line l, int mx, int my) {
        boolean hover = Ui.in(mx, my, x, y, w, 18);
        Ui.rounded(g, x, y, w, 18, 4, hover ? 0xFF2E3348 : 0xFF1F2436);
        g.renderItem(l.stack(), x + 1, y + 1);
        Font tr = tr();
        g.drawString(tr, Ui.ellipsis(l.stack().getHoverName().getString(), w - 22), x + 19, y + 1, 0xFFE4E8F4, false);
        g.drawString(tr, PriceService.format(l.value()), x + 19, y + 10, Ui.GOLD, false);
        if (hover) g.renderTooltip(tr, l.stack(), mx, my);
    }

    // ------------------------------------------------------------------ my cards

    /** Rebuilt only when the collection, the inventory or the filter changed (at most 4 times a second). */
    private void rebuildPicks() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int invHash = 1;
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            invHash = invHash * 31 + (st.isEmpty() ? 0 : st.getItem().hashCode() * 7 + st.getCount());
        }
        String f = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        if (picksRev == ClientCollection.revision && invHash == picksInvHash && f.equals(picksFilter)) return;
        if (now - lastPickBuild < 250 && picksRev != Integer.MIN_VALUE) return;
        lastPickBuild = now;
        picksRev = ClientCollection.revision;
        picksInvHash = invHash;
        picksFilter = f;
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (st.isEmpty() || !CardInfo.isCard(st) || !match(st, f)) continue;
            out.add(new Line("inv:" + i, st.copyWithCount(1), st.getCount()));
        }
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, Integer> e : ClientCollection.counts.entrySet()) if (e.getValue() != null && e.getValue() > 0) ids.add(e.getKey());
        java.util.Collections.sort(ids);
        for (String id : ids) {
            ItemStack st = dev.tcgshop.collection.BinderSlots.stackFor(id, 1);
            if (st.isEmpty() || !match(st, f)) continue;
            out.add(new Line("binder:" + id, st, ClientCollection.counts.getOrDefault(id, 0)));
        }
        for (int i = 0; i < ClientCollection.specials.size(); i++) {
            ItemStack st = ClientCollection.specials.get(i);
            if (st.isEmpty() || !match(st, f)) continue;
            int n = i < ClientCollection.specialCounts.size() ? ClientCollection.specialCounts.get(i) : 1;
            out.add(new Line("binder:" + BinderData.signature(st), st.copyWithCount(1), n));
        }
        picks = out;
    }

    private static boolean match(ItemStack st, String f) {
        return f.isEmpty() || st.getHoverName().getString().toLowerCase(Locale.ROOT).contains(f);
    }

    private void pickerView(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink, List<String> keys) {
        Font tr = tr();
        card(g, x, y, w, h);
        if (search == null) {
            search = new EditBox(tr, 0, 0, 100, 12, Component.translatable("tcgshop.social.trade.search"));
            search.setMaxLength(40);
            search.setBordered(false);
            search.setHint(Component.translatable("tcgshop.social.trade.search").withStyle(ChatFormatting.DARK_GRAY));
        }
        Ui.round(g, x + 4, y + 4, w - 8, 14, search.isFocused() ? 0xEE0E1018 : 0xAA0E1018);
        search.setX(x + 8);
        search.setY(y + 7);
        search.setWidth(w - 16);
        search.render(g, mx, my, delta);
        if ("open".equals(state) && !done) // 2.3.0: controller hotspot, the rect mouseClicked focuses
            dev.tcgshop.client.gamepad.Hotspots.add(g, search.getX() - 4, search.getY() - 3, search.getWidth() + 8, 14);
        rebuildPicks();
        int top = y + 22, bottom = y + h - 3, rowH = 19;
        pickScroll = Mth.clamp(pickScroll, 0, Math.max(0, picks.size() * rowH - (bottom - top)));
        boolean full = keys.size() >= max;
        g.enableScissor(x + 1, top, x + w - 1, bottom);
        int first = Math.max(0, (int) (pickScroll / rowH));
        ItemStack tip = ItemStack.EMPTY;
        for (int i = first; i < picks.size(); i++) {
            int ry = top + i * rowH - (int) pickScroll;
            if (ry > bottom) break;
            Line l = picks.get(i);
            int used = 0;
            for (String k : keys) if (k.equals(l.key())) used++;
            boolean can = !full && used < (l.key().startsWith("inv:") ? 1 : (int) l.value());
            boolean hover = Ui.in(mx, my, x + 3, ry, w - 6, rowH - 1) && my >= top && my < bottom;
            Ui.rounded(g, x + 3, ry, w - 6, rowH - 1, 4, hover && can ? 0xFF2E3348 : used > 0 ? 0xFF233A2E : 0xFF1B1E2C);
            g.renderItem(l.stack(), x + 4, ry + 1);
            g.drawString(tr, Ui.ellipsis(l.stack().getHoverName().getString(), w - 50), x + 22, ry + 1, can ? 0xFFE4E8F4 : 0xFF6F7590, false);
            String where = (l.key().startsWith("inv:") ? "⌂ " : "▤ ") + "x" + l.value();
            g.drawString(tr, where, x + 22, ry + 10, 0xFF8A8FA8, false);
            if (hover) tip = l.stack();
            if (can && ry >= top && ry + rowH - 1 <= bottom) {
                String key = l.key();
                sink.add(x + 3, ry, w - 6, rowH - 1, () -> {
                    List<String> k = new ArrayList<>(keys);
                    k.add(key);
                    setSide(k);
                });
            }
        }
        g.disableScissor();
        if (!tip.isEmpty()) g.renderTooltip(tr, tip, mx, my); // outside the scissor
        if (picks.isEmpty()) Ui.text(g, Component.translatable("tcgshop.social.trade.no_cards"), x, top + 20, w, 10, Ui.MUTED, false);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (search != null && "open".equals(state) && !done) {
            boolean in = Ui.in(mx, my, search.getX() - 4, search.getY() - 3, search.getWidth() + 8, 14);
            search.setFocused(in);
            if (in) { search.mouseClicked(mx, my, button); return true; }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double v) {
        if ("open".equals(state)) pickScroll -= v * 19;
        else listScroll -= v * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (search == null || !search.isFocused()) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) { search.setFocused(false); return true; }
        search.keyPressed(key, scan, mods);
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return search != null && search.isFocused() && search.charTyped(c, mods);
    }

    @Override
    public void onLeave() {
        if (search != null) search.setFocused(false);
    }
}
