package dev.tcgshop.client.calls;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.CallSounds;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.PartnerLines;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * 2.2.0: the professor video call (Pokémon Black 2 / White 2 Xtransceiver style). A device bezel with, on top, the
 * video feed (the professor's lab with a slow parallax, the animated bust: blinking, talking mouth frames while the text
 * types, a 1 px breathing bob, the "thinking" pose for questions; scanlines, a little noise, a rolling glitch band, a
 * LIVE dot, the professor's name and lab, the call timer, signal bars and your own self-view), below it the dialogue box
 * (typewriter, talk blips, ▼ prompt) and the controls (mic = talk sounds, hang up, camera = self-view).
 * <p>
 * After the script's lines and a status line the question menu appears over the bottom of the feed (2 columns, mouse,
 * arrows/WASD + Enter, or the number keys). Answers come from qa.json with the call context as placeholders and may
 * offer one follow-up. «Goodbye» or Esc plays the hang-up animation (the feed collapses to a line) and shows
 * "Call ended mm:ss". The game is not paused.
 */
public class CallScreen extends Screen {
    public enum Mode { INCOMING, DIALING }

    private enum Phase { DIALING, NO_ANSWER, CONNECTING, TALKING, THINKING, MENU, CHOICE, ENDING, ENDED }

    private static final int TEXT = 0xFF262A36, TEXT_DIM = 0xFF6A7088;
    private static final double CONNECT_S = 0.7, DIAL_S = 1.6, THINK_S = 0.65, END_S = 0.55, ENDED_S = 1.4;

    private final CallQueue.Call call;
    private final CompoundTag ctx;
    private final String prof;
    /** 2.3.0: the caller's partner id ("" = the professor of the call). */
    private final String partner;
    private final Random rnd = new Random();
    private Phase phase;
    private double phaseAt;
    private double connectedAt = -1;
    private boolean hungUp, answeredSent;

    // dialogue
    private final Deque<Component> pending = new ArrayDeque<>();
    private String line = "";
    private List<String> wrapped = List.of();
    private float wrapScale = 1f;
    private int wrapWidth = -1;
    private double lineAt;
    private int lastShown;
    private String mood = "neutral";
    private boolean byeAfter;
    /** 2.3.0 (phase 4): lines spoken so far (the expression rotation seed). */
    private int spoken;

    // menu
    private final List<CallDialog.Question> options = new ArrayList<>();
    private int selected;
    private String followup = "";

    /** The replies on screen. */
    private final List<String> chatLabels = new ArrayList<>();
    private double bondAt = -10;
    private int bondDelta;

    // 2.4.0: a branching conversation: the server sends what they say and the replies on offer (scene.SceneRunner)
    private record SceneLine(String key, String mood, String show) {}

    private final boolean scene;
    private final Deque<SceneLine> sceneLines = new ArrayDeque<>();
    private int sceneStep;
    private boolean sceneReady, sceneEnd;
    /** The species in front of the camera ("" = the caller). */
    private String showing = "";

    // portrait
    private double nextBlink;
    private boolean muted, camera = true;

    // layout
    private int dx, dy, dw, dh, vx, vy, vw, vh, tx, ty, tw, th, cy;

    public CallScreen(CallQueue.Call call, CompoundTag ctx, Mode mode) {
        super(Component.translatable("tcgshop.call.incoming"));
        this.call = call;
        this.ctx = ctx == null ? new CompoundTag() : ctx;
        this.scene = this.ctx.getBoolean("scene"); // 2.4.0
        this.partner = dev.tcgshop.client.partners.ContactArt.face(this.ctx);
        // 2.3.0: a legacy professor partner is the professor of the call (the call may have been queued for another one)
        this.prof = dev.tcgshop.calls.CallScripts.PROFS.contains(partner) ? partner : call.prof().isEmpty() ? "oak" : call.prof();
        this.phase = mode == Mode.DIALING ? Phase.DIALING : Phase.CONNECTING;
        this.phaseAt = now();
        this.muted = !CallsConfig.INSTANCE.talkBlips;
        if (mode == Mode.INCOMING) answeredSent = true; // ClientCall.answer / the chat button already told the server
        nextBlink = now() + 2;
    }

    private static double now() {
        return Util.getMillis() / 1000.0;
    }

    public long callId() {
        return call.id();
    }

    public boolean dialing() {
        return phase == Phase.DIALING;
    }

    /** The server refused the call (cooldown, calls off). */
    void noAnswer() {
        if (phase == Phase.DIALING || phase == Phase.CONNECTING) setPhase(Phase.NO_ANSWER);
    }

    /** The server ended the ring before we connected (timeout). */
    void serverEnded() {
        if (phase == Phase.DIALING) setPhase(Phase.NO_ANSWER);
    }

    private void setPhase(Phase p) {
        phase = p;
        phaseAt = now();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        dw = Math.min(width - 16, 360);
        dh = Math.min(height - 12, 276);
        dx = (width - dw) / 2;
        dy = (height - dh) / 2;
        int pad = 9, top = 7, ctl = 22, dlg = 52;
        vx = dx + pad;
        vy = dy + pad + top;
        vw = dw - 2 * pad;
        vh = Math.min(Math.round(vw * 9 / 16f), dh - 2 * pad - top - dlg - 6 - ctl - 4);
        vh = Math.max(60, vh);
        tx = vx;
        ty = vy + vh + 6;
        tw = vw;
        th = dlg;
        cy = ty + th + 4;
        wrapWidth = -1; // re-wrap at the new width
    }

    // ------------------------------------------------------------------ dialogue flow

    private void connect() {
        connectedAt = now();
        setPhase(Phase.TALKING);
        ClientCall.ui(CallSounds.ANSWER, 1.2f, 0.6f);
        if (scene) { // 2.4.0: they start talking as soon as the server's first lines are here
            line = "";
            if (sceneReady) nextSceneLine();
            else setPhase(Phase.THINKING);
            return;
        }
        CallDialog.Data d = ClientDialog.data();
        Component name = playerName();
        int variant = 1 + rnd.nextInt(2);
        // 2.3.0 (story phase 3): the server picked the variants (lv); older servers / missing keys: the 2.3.0 phase 2 rules
        String lvGreet = lvLine("greet");
        String own = lvGreet != null ? lvGreet : PartnerLines.ui(partner, PartnerLines.GREET, variant, I18n::exists); // 2.3.0: the partner's own greeting
        if (own != null) pending.add(Component.translatable(own, name, callerName()));
        else if (ownLines()) pending.add(Component.translatable("tcgshop.call.greet." + prof + "." + variant, name));
        else pending.add(Component.translatable("tcgshop.partner.greet." + variant, name, callerName())); // 2.3.0
        CallDialog.Script s = d.scripts().get(call.script());
        Object[] args = ClientDialog.serverArgs(react() ? java.util.Arrays.copyOfRange(call.args(), Math.min(2, call.args().length), call.args().length)
                : call.args()); // 2.3.0 (story phase 3): a reaction call's args start after its topic and tags
        List<String> body = lvLines("body");
        String daily = dailyCall() ? PartnerLines.bond(partner, PartnerLines.DAILY, I18n::exists) : null; // 2.3.0 (phase 3)
        if (birthdayCall()) { // 2.3.0 (phase 4): the partner's birthday call (double bond today)
            if (!body.isEmpty()) for (String k : body) pending.add(Component.translatable(k));
            else pending.add(Component.translatable(PartnerLines.bondOrGeneric(partner, PartnerLines.BIRTHDAY, I18n::exists)));
            pending.add(Component.translatable("tcgshop.hangout.birthday.double", callerName()));
            mood = "smile";
        } else if (dailyCall() && !body.isEmpty()) { // 2.3.0 (story phase 3): a daily check-in variant
            for (String k : body) pending.add(Component.translatable(k));
            mood = "smile";
        } else if (daily != null) {
            pending.add(Component.translatable(daily));
            mood = "smile";
        } else if (!body.isEmpty()) { // 2.3.0 (story phase 3): the variant the server picked (partner, generic or professor lines)
            for (String k : body) pending.add(Component.translatable(k, args));
            boolean ownBody = lv().getString("body").startsWith(PartnerLines.PREFIX);
            mood = PartnerLines.mood(partner, call.script(), s != null ? s.mood() : "smile", ownBody);
        } else if (s != null) {
            // 2.3.0: a voiced partner's own lines for this topic replace the generic ones (same args)
            for (String k : PartnerLines.scriptLines(partner, call.script(), s.lines(), I18n::exists)) pending.add(Component.translatable(k, args));
            mood = PartnerLines.mood(partner, call.script(), s.mood(), PartnerLines.ownScript(partner, call.script(), I18n::exists));
        }
        // 2.3.0 (story): Oak's story calls end on their own words (no status line)
        if (!"intro".equals(call.script()) && !"vevent_announce".equals(call.script()) && !story() && !react() && ctx.getInt("total") > 0) {
            if (ctx.getBoolean("end")) pending.add(Component.translatable("tcgshop.call.status.end"));
            else pending.add(Component.translatable("tcgshop.call.status.progress", ctx.getInt("done"), ctx.getInt("total"))); // 2.3.0: no pace grade
        }
        nextLine();
    }

    // ------------------------------------------------------------------ 2.4.0: conversations

    /** Server: the next part of the conversation. */
    void onScene(CompoundTag t) {
        if (!scene || t.getInt("n") <= sceneStep) return;
        sceneStep = t.getInt("n");
        sceneLines.clear();
        net.minecraft.nbt.ListTag l = t.getList("lines", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            sceneLines.add(new SceneLine(c.getString("k"), c.getString("m"), c.getString("s")));
        }
        chatLabels.clear();
        net.minecraft.nbt.ListTag ch = t.getList("ch", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < ch.size(); i++) chatLabels.add(Component.translatable(ch.getString(i), playerName()).getString());
        sceneEnd = t.getBoolean("end");
        sceneReady = true;
    }

    private void nextSceneLine() {
        SceneLine s = sceneLines.poll();
        if (s == null) {
            sceneReady = false;
            if (sceneEnd || chatLabels.isEmpty()) {
                byeAfter = true;
                startHangup();
            } else { // the last line stays in the box while you decide
                setPhase(Phase.CHOICE);
                selected = 0;
            }
            return;
        }
        if (phase != Phase.TALKING) setPhase(Phase.TALKING);
        if (!s.mood().isEmpty()) mood = s.mood();
        showing = s.show();
        line = Component.translatable(s.key(), playerName()).getString();
        lineAt = now();
        lastShown = 0;
        wrapWidth = -1;
        dev.tcgshop.client.partners.PartnerPortrait.rotate(dev.tcgshop.partners.Expressions.seed(call.id(), ++spoken));
    }

    private void nextLine() {
        if (scene) {
            nextSceneLine();
            return;
        }
        while (!pending.isEmpty()) {
            String s = pending.poll().getString().trim();
            if (!s.isEmpty()) {
                line = s;
                lineAt = now();
                lastShown = 0;
                wrapWidth = -1;
                // 2.3.0 (phase 4): expression rotation: another card of the mood for every line (fixed per call + line)
                dev.tcgshop.client.partners.PartnerPortrait.rotate(dev.tcgshop.partners.Expressions.seed(call.id(), ++spoken));
                return;
            }
        }
        line = "";
        afterLines();
    }

    private void afterLines() {
        if (byeAfter) {
            startHangup();
            return;
        }
        buildMenu();
        setPhase(Phase.MENU);
        String ask = lvLine("ask"); // 2.3.0 (story phase 3)
        if (ask == null) ask = PartnerLines.ui(partner, PartnerLines.ASK, 1, I18n::exists); // 2.3.0
        line = Component.translatable(ask != null ? ask : "tcgshop.call.ask").getString();
        lineAt = now() - 10; // shown at once
        wrapWidth = -1;
    }

    private void buildMenu() {
        options.clear();
        CallDialog.Data d = ClientDialog.data();
        CallDialog.Question f = followup.isEmpty() ? null : d.questions().get(followup);
        if (f != null && f.show().test(ctx)) options.add(f);
        for (String id : d.menu()) {
            CallDialog.Question q = d.questions().get(id);
            if (q != null && q.show().test(ctx) && !options.contains(q)) options.add(q);
        }
        if (options.isEmpty()) { // broken data: at least a way out
            CallDialog.Question bye = d.questions().get("bye");
            if (bye != null) options.add(bye);
        }
        selected = 0;
    }

    private void choose(int i) {
        if (phase != Phase.MENU || i < 0 || i >= options.size()) return;
        CallDialog.Question q = options.get(i);
        ClientCall.ui(dev.tcgshop.TcgSounds.PHONE_TAP, 1.4f, 0.5f);
        if (q.bye()) {
            pending.clear();
            String own = lvLine("bye"); // 2.3.0 (story phase 3)
            if (own == null) own = PartnerLines.ui(partner, PartnerLines.BYE, 1 + rnd.nextInt(2), I18n::exists); // 2.3.0
            if (own != null) pending.add(Component.translatable(own, playerName(), callerName()));
            else pending.add(ownLines() ? Component.translatable("tcgshop.call.bye." + prof) : Component.translatable("tcgshop.partner.bye", callerName()));
            mood = "smile";
            byeAfter = true;
            followup = "";
            setPhase(Phase.TALKING);
            nextLine();
            return;
        }
        CompoundTag t = CallPayloads.act("asked", call.id());
        t.putString("q", q.id());
        ClientCall.send(t);
        CallDialog.Answer a = q.pick(ctx);
        pending.clear();
        if (a != null) {
            Object[] args = ClientDialog.tokens(a.args(), ctx);
            for (String k : a.lines()) pending.add(Component.translatable(k, args));
            mood = a.mood();
        }
        followup = q.followup();
        line = "";
        setPhase(Phase.THINKING);
    }

    // ------------------------------------------------------------------ picked lines

    /** 2.3.0 (story phase 3): the line variants the server picked for this call. */
    private CompoundTag lv() {
        return ctx.getCompound("lv");
    }

    /** 2.3.0 (story phase 3): line 1 of a picked single-line variant (greet / bye / ask), or null (missing: the old rules). */
    private @org.jetbrains.annotations.Nullable String lvLine(String what) {
        String base = lv().getString(what);
        if (base.isEmpty()) return null;
        String k = dev.tcgshop.partners.LineVariants.first(base, "");
        return I18n.exists(k) ? k : null;
    }

    /** 2.3.0 (story phase 3): the consecutive lines of the picked body variant (empty = none / missing on this client). */
    private List<String> lvLines(String what) {
        List<String> out = new java.util.ArrayList<>();
        String base = lv().getString(what);
        if (base.isEmpty()) return out;
        for (int n = 1; n <= PartnerLines.MAX_LINES; n++) {
            String k = dev.tcgshop.partners.LineVariants.line(base, "", n);
            if (!I18n.exists(k)) break;
            out.add(k);
            if (!dev.tcgshop.partners.LineVariants.numbered(base)) break; // a single-line family
        }
        return out;
    }

    /** 2.3.0 (story phase 3): a partner's reaction call (PartnerReactions#react). */
    private boolean react() {
        return PartnerLines.REACT_SCRIPT.equals(call.script());
    }

    /** 2.3.0 (story): one of Prof. Oak's story calls. */
    private boolean story() {
        return dev.tcgshop.story.StoryLogic.storyScript(call.script());
    }

    /** A partner-initiated daily check-in (the server's "checkin" call with the "daily" arg). */
    private boolean dailyCall() {
        return "checkin".equals(call.script()) && !call.direct() && call.args().length > 0
                && dev.tcgshop.partners.PartnerBond.DAILY_ARG.equals(call.args()[0]);
    }

    /** 2.3.0 (phase 4): the partner's birthday call (the server's "checkin" call with the "birthday" arg). */
    private boolean birthdayCall() {
        return "checkin".equals(call.script()) && !call.direct() && call.args().length > 0 && !partner.isEmpty()
                && dev.tcgshop.partners.PartnerRewards.BIRTHDAY_ARG.equals(call.args()[0]);
    }

    /** 2.4.0: the reply at position i: the server answers with what they say next. */
    private void reply(int i) {
        if (!scene || phase != Phase.CHOICE || i < 0 || i >= chatLabels.size()) return;
        ClientCall.ui(dev.tcgshop.TcgSounds.PHONE_TAP, 1.4f, 0.5f);
        CompoundTag t = CallPayloads.act("scene_pick", call.id());
        t.putInt("n", sceneStep);
        t.putInt("i", i);
        ClientCall.send(t);
        line = "";
        setPhase(Phase.THINKING);
    }

    /** Server: bond went up by d (shown as "+d" with a heart over the feed). */
    void bondGained(int d) {
        if (d <= 0) return;
        bondDelta = (now() - bondAt < 2.5 ? bondDelta : 0) + d;
        bondAt = now();
    }

    private void advance() {
        switch (phase) {
            case TALKING -> {
                if (shownChars() < line.length()) lineAt = now() - 1000; // finish the line
                else nextLine();
            }
            case MENU -> choose(selected);
            case CHOICE -> reply(selected); // 2.3.0 (phase 3)
            case ENDING, ENDED -> onClose();
            case NO_ANSWER -> onClose();
            default -> {}
        }
    }

    private void startHangup() {
        if (phase == Phase.ENDING || phase == Phase.ENDED) return;
        sendHangup(byeAfter); // 2.3.0 (phase 3): «Goodbye» = finished (bond)
        ClientCall.ui(CallSounds.HANGUP, 1f, 0.7f);
        setPhase(Phase.ENDING);
    }

    private void sendHangup(boolean done) {
        if (hungUp) return;
        hungUp = true;
        CompoundTag t = CallPayloads.act("hangup", call.id()); // 2.4.1: also before they pick up, or the line stays busy
        if (done) t.putBoolean("done", true); // 2.3.0 (phase 3)
        ClientCall.send(t);
    }

    private int shownChars() {
        if (phase == Phase.MENU || phase == Phase.CHOICE) return line.length();
        double cps = Math.max(10, CallsConfig.INSTANCE.textSpeed) * PartnerLines.speed(partner); // 2.3.0: the partner's pace
        return (int) Math.min(line.length(), Math.max(0, (now() - lineAt) * cps));
    }

    // ------------------------------------------------------------------ tick

    @Override
    public void tick() {
        double t = now() - phaseAt;
        switch (phase) {
            case DIALING -> {
                if (t > DIAL_S && !answeredSent) {
                    answeredSent = true;
                    ClientCall.send(CallPayloads.act("answer", call.id()));
                }
                if (t > DIAL_S + 0.25) setPhase(Phase.CONNECTING);
            }
            case CONNECTING -> { if (t > CONNECT_S) connect(); }
            case THINKING -> {
                if (scene && !sceneReady && t > 12) startHangup(); // 2.4.0: the server never answered
                else if (t > THINK_S && (!scene || sceneReady)) {
                    setPhase(Phase.TALKING);
                    nextLine();
                }
            }
            case ENDING -> { if (t > END_S) setPhase(Phase.ENDED); }
            case ENDED -> { if (t > ENDED_S) onClose(); }
            case NO_ANSWER -> { if (t > 1.6) onClose(); }
            default -> {}
        }
        // talk blips: one every second new visible letter
        if (phase == Phase.TALKING) {
            int shown = shownChars();
            if (shown > lastShown) {
                for (int i = lastShown; i < shown; i++) {
                    char c = line.charAt(i);
                    if (i % 2 == 0 && Character.isLetterOrDigit(c) && !muted) {
                        ClientCall.ui(CallSounds.BLIP, blipPitch() + (rnd.nextFloat() - 0.5f) * 0.08f, 0.22f);
                        break;
                    }
                }
                lastShown = shown;
            }
        }
    }

    // ------------------------------------------------------------------ 2.3.0: partner identity

    /** No partner, or the partner is this call's legacy professor: the professor's own greet / bye lines. */
    private boolean ownLines() {
        return partner.isEmpty() || partner.equals(prof);
    }

    /** 2.3.0: the player's name (greet / bye argument). */
    private Component playerName() {
        return Component.literal(ctx.getString("name").isEmpty() && minecraft != null && minecraft.player != null
                ? minecraft.player.getGameProfile().getName() : ctx.getString("name"));
    }

    private Component callerName() {
        return dev.tcgshop.client.partners.PartnerPortrait.name(partner, prof);
    }

    private int accent() {
        return dev.tcgshop.client.partners.PartnerPortrait.accent(partner, prof);
    }

    /** The partner's picture replaces the lab + pixel professor (official art, or a partner without a sprite). */
    private boolean partnerFeed() {
        return !partner.isEmpty() && !dev.tcgshop.client.partners.PartnerPortrait.legacyLook(partner, dev.tcgshop.client.partners.PartnerPortrait.mood(mood));
    }

    private float blipPitch() {
        dev.tcgshop.partners.Partners.Partner pp = dev.tcgshop.partners.Partners.find(partner);
        if (pp != null && !ownLines()) return pp.pitch(); // 2.3.0
        return switch (prof) {
            case "elm" -> 1.25f;
            case "birch" -> 1.1f;
            case "rowan" -> 0.78f;
            default -> partner.equals("wholesaler") ? 0.7f : partner.equals("don") || partner.equals("stranger") ? 0.6f : partner.equals("looker") ? 0.8f : partner.equals("emma") ? 1.02f : partner.equals("jenny") ? 0.95f : 0.92f; // 2.4.0
        };
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (phase == Phase.ENDING || phase == Phase.ENDED || phase == Phase.NO_ANSWER) onClose();
            else startHangup();
            return true;
        }
        if (phase == Phase.MENU) {
            int n = options.size();
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_W) { selected = (selected - 2 + n * 2) % Math.max(1, n); return true; }
            if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_S) { selected = (selected + 2) % Math.max(1, n); return true; }
            if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_A) { selected = (selected - 1 + n) % Math.max(1, n); return true; }
            if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_D) { selected = (selected + 1) % Math.max(1, n); return true; }
            if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) { choose(key - GLFW.GLFW_KEY_1); return true; }
        }
        if (phase == Phase.CHOICE) { // 2.3.0 (phase 3): one column of replies
            int n = Math.max(1, chatLabels.size());
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_W) { selected = (selected - 1 + n) % n; return true; }
            if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_S) { selected = (selected + 1) % n; return true; }
            if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) { reply(key - GLFW.GLFW_KEY_1); return true; }
        }
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_E) {
            advance();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        // controls
        int bx = dx + dw / 2;
        if (Ui.in(mx, my, bx - 22, cy, 44, 20)) { startHangup(); return true; }
        if (Ui.in(mx, my, bx - 52, cy, 20, 20)) {
            muted = !muted;
            ClientCall.ui(dev.tcgshop.TcgSounds.PHONE_TAP, 1.6f, 0.4f);
            return true;
        }
        if (Ui.in(mx, my, bx + 32, cy, 20, 20)) {
            camera = !camera;
            ClientCall.ui(dev.tcgshop.TcgSounds.PHONE_TAP, 1.6f, 0.4f);
            return true;
        }
        if (phase == Phase.MENU) {
            for (int i = 0; i < options.size(); i++) {
                int[] r = optionRect(i);
                if (Ui.in(mx, my, r[0], r[1], r[2], r[3])) { choose(i); return true; }
            }
            return true;
        }
        if (phase == Phase.CHOICE) { // 2.3.0 (phase 3)
            for (int i = 0; i < chatLabels.size(); i++) {
                int[] r = replyRect(i);
                if (Ui.in(mx, my, r[0], r[1], r[2], r[3])) { reply(i); return true; }
            }
            return true;
        }
        if (Ui.in(mx, my, dx, dy, dw, dh)) { advance(); return true; }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void onClose() {
        if (phase != Phase.ENDED && phase != Phase.NO_ANSWER) sendHangup(false);
        super.onClose();
    }

    @Override
    public void removed() {
        super.removed();
        if (phase != Phase.NO_ANSWER) sendHangup(false); // closed some other way (another screen opened, disconnect)
    }

    // ------------------------------------------------------------------ render

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0x90060810, 0xC0060810);
        dev.tcgshop.client.ui.NightMode.veil(g, 0, 0, width, height); // 2.2.1: night mode
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        double t = now();
        // device
        g.fill(dx + 3, dy + 5, dx + dw + 3, dy + dh + 5, 0x55000000);
        CallArt.bezel(g, dx, dy, dw, dh);
        Ui.rounded(g, dx + dw / 2 - 18, dy + 5, 36, 4, 2, 0xFF0E1015); // speaker slot
        Ui.rounded(g, dx + dw / 2 + 24, dy + 5, 4, 4, 2, 0xFF1C2A3E); // front camera
        g.fill(dx + 12, dy + dh - 3, dx + dw - 12, dy + dh - 2, Draw.withAlpha(accent(), 0.7f));

        renderVideo(g, mx, my, t);
        renderDialog(g, t);
        renderControls(g, mx, my);
    }

    private int frame(double t) {
        if (phase == Phase.THINKING) return CallArt.THINK;
        boolean blink = t >= nextBlink && t < nextBlink + 0.13;
        if (t >= nextBlink + 0.13) nextBlink = t + 3 + rnd.nextDouble() * 2;
        if (phase == Phase.TALKING) {
            int shown = shownChars();
            if (shown < line.length()) {
                char c = line.charAt(Math.max(0, shown - 1));
                if (Character.isLetterOrDigit(c)) return ((int) (shown / 2.5)) % 2 == 0 ? CallArt.TALK_A : CallArt.TALK_B;
                return CallArt.NEUTRAL;
            }
        }
        if (blink) return CallArt.BLINK;
        return switch (mood) {
            case "smile" -> CallArt.SMILE;
            case "thinking" -> phase == Phase.MENU ? CallArt.NEUTRAL : CallArt.THINK;
            default -> CallArt.NEUTRAL;
        };
    }

    private void renderVideo(GuiGraphics g, int mx, int my, double t) {
        g.fill(vx - 1, vy - 1, vx + vw + 1, vy + vh + 1, 0xFF000000);
        double pt = now() - phaseAt;
        boolean live = phase == Phase.TALKING || phase == Phase.THINKING || phase == Phase.MENU || phase == Phase.CHOICE;
        boolean feed = live || phase == Phase.CONNECTING || phase == Phase.ENDING;
        g.enableScissor(vx, vy, vx + vw, vy + vh);
        if (feed && partnerFeed()) { // 2.3.0: the partner's official crop (slow pan, pulse while talking) or placeholder
            boolean talking = phase == Phase.TALKING && shownChars() < line.length();
            if (showing.isEmpty() || !dev.tcgshop.client.partners.PartnerPortrait.drawMon(g, partner, showing, vx, vy, vw, vh, t)) // 2.4.0
                dev.tcgshop.client.partners.PartnerPortrait.drawAnimated(g, partner, dev.tcgshop.client.partners.PartnerPortrait.mood(mood), vx, vy, vw, vh, t, talking ? 1f : 0f);
        }
        if (feed) {
            if (!partnerFeed()) {
            // lab background, scaled to cover, slow parallax pan
            float s = Math.max(vw / (float) CallArt.LAB_W, vh / (float) CallArt.LAB_H) * 1.08f;
            float bw = CallArt.LAB_W * s, bh = CallArt.LAB_H * s;
            float px = (float) Math.sin(t * 0.21) * (bw - vw) * 0.45f, py = (float) Math.cos(t * 0.17) * Math.max(0, bh - vh) * 0.3f;
            var pose = g.pose();
            pose.pushPose();
            pose.translate(vx + (vw - bw) / 2f + px, vy + (vh - bh) / 2f + py, 0);
            pose.scale(s, s, 1);
            g.blit(CallArt.lab(prof), 0, 0, 0, 0, CallArt.LAB_W, CallArt.LAB_H, CallArt.LAB_W, CallArt.LAB_H);
            pose.popPose();
            // the professor (depth: moves a little against the background)
            float size = Math.min(vh * 1.02f, vw * 0.7f);
            float bob = (float) Math.sin(t * 1.7) * size / 96f;
            float ox = (float) -Math.sin(t * 0.21) * size / 96f * 2;
            CallArt.portrait(g, prof, frame(t), vx + (vw - size) / 2f + ox, vy + vh - size + size / 96f * 3 + bob, size);
            }
            // self-view (top right, under the bar)
            if (camera && minecraft != null && minecraft.player != null) {
                int iw = 38, ih = 30, ix = vx + vw - iw - 5, iy = vy + 17;
                Ui.rounded(g, ix - 1, iy - 1, iw + 2, ih + 2, 4, 0xFFFFFFFF);
                Ui.roundedGradient(g, ix, iy, iw, ih, 3, 0xFF8FC8F0, 0xFF5E9A4E);
                PlayerFaceRenderer.draw(g, minecraft.player.getSkin(), ix + (iw - 18) / 2, iy + 4, 18);
                g.pose().pushPose();
                g.pose().translate(ix + 3, iy + ih - 7, 0);
                g.pose().scale(0.5f, 0.5f, 1);
                g.drawString(font, Component.translatable("tcgshop.call.you"), 0, 0, 0xFFFFFFFF, true);
                g.pose().popPose();
            }
            // scanlines + vignette
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1, 1, 1, 0.6f);
            g.blit(CallArt.SCANLINES, vx, vy, vw, vh, 0, 0, CallArt.LAB_W, CallArt.LAB_H, CallArt.LAB_W, CallArt.LAB_H);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            // rolling glitch band + light noise
            int band = (int) ((t * 24) % (vh + 40)) - 20;
            g.fill(vx, vy + band, vx + vw, vy + band + 3, 0x14FFFFFF);
            Draw.managed(g, () -> {
                for (int i = 0; i < 18; i++) {
                    int nx = vx + rnd.nextInt(Math.max(1, vw - 1)), ny = vy + rnd.nextInt(Math.max(1, vh - 1));
                    g.fill(nx, ny, nx + 1, ny + 1, 0x22FFFFFF);
                }
            });
        }
        // static (connecting / dialing / no answer)
        if (phase == Phase.CONNECTING || phase == Phase.DIALING || phase == Phase.NO_ANSWER) {
            float a = phase == Phase.CONNECTING ? (float) Math.max(0, 1 - pt / CONNECT_S) : 1f;
            if (!feed) g.fill(vx, vy, vx + vw, vy + vh, 0xFF0B0D14);
            int cell = 3, al = (int) (a * 200);
            if (al > 4) Draw.managed(g, () -> {
                for (int yy = vy; yy < vy + vh; yy += cell)
                    for (int xx = vx; xx < vx + vw; xx += cell * 2) {
                        int v = rnd.nextInt(200);
                        int c = (al << 24) | (v << 16) | (v << 8) | v;
                        g.fill(xx + rnd.nextInt(cell), yy, xx + rnd.nextInt(cell) + cell, yy + cell, c);
                    }
            });
            if (phase == Phase.DIALING || phase == Phase.NO_ANSWER) {
                g.fill(vx, vy, vx + vw, vy + vh, 0xA00B0D14);
                int cx = vx + vw / 2, ccy = vy + vh / 2 - 8;
                if (phase == Phase.DIALING) for (int r = 0; r < 3; r++) { // pulsing rings
                    double f = ((pt * 0.9) + r / 3.0) % 1.0;
                    int rr = (int) (18 + f * 34);
                    Ui.roundedOutline(g, cx - rr, ccy - rr, rr * 2, rr * 2, rr, Draw.withAlpha(accent(), (float) (1 - f)));
                }
                Ui.rounded(g, cx - 17, ccy - 17, 34, 34, 17, 0xFFFFFFFF);
                Ui.rounded(g, cx - 16, ccy - 16, 32, 32, 16, 0xFF20263A);
                if (partner.isEmpty()) CallArt.head(g, prof, CallArt.NEUTRAL, cx - 15, ccy - 15, 30);
                else dev.tcgshop.client.partners.PartnerPortrait.head(g, partner, cx, ccy, 15); // 2.3.0
                Ui.cornerMask(g, cx - 16, ccy - 16, 32, 32, 16, 0xFF20263A);
                Component msg = phase == Phase.DIALING
                        ? Component.translatable("tcgshop.call.dialing", callerName())
                        : Component.translatable("tcgshop.call.no_answer");
                g.drawCenteredString(font, msg, cx, ccy + 26, phase == Phase.DIALING ? 0xFFE8ECF8 : 0xFFFF8A80);
            } else {
                g.drawCenteredString(font, Component.translatable("tcgshop.call.connecting"), vx + vw / 2, vy + vh / 2 - 4,
                        Draw.withAlpha(0xFFFFFFFF, Math.max(0.2f, a)));
            }
        }
        // hang-up: the picture closes to a line, then the line shrinks to a dot
        if (phase == Phase.ENDING) {
            float p = (float) Mth.clamp(pt / 0.32, 0, 1);
            float e = p * p * (3 - 2 * p);
            int band = Math.max(1, Math.round(vh * (1 - e)));
            int top = vy + (vh - band) / 2;
            g.fill(vx, vy, vx + vw, top, 0xFF000000);
            g.fill(vx, top + band, vx + vw, vy + vh, 0xFF000000);
            if (p >= 1) {
                float q = (float) Mth.clamp((pt - 0.32) / 0.2, 0, 1);
                int lw = Math.max(1, Math.round(vw * (1 - q)));
                g.fill(vx, vy, vx + vw, vy + vh, 0xFF000000);
                g.fill(vx + (vw - lw) / 2, vy + vh / 2, vx + (vw + lw) / 2, vy + vh / 2 + 1, 0xFFFFFFFF);
            }
        }
        if (phase == Phase.ENDED) {
            g.fill(vx, vy, vx + vw, vy + vh, 0xFF050608);
            CallArt.icon(g, CallArt.ICON_DECLINE, vx + vw / 2 - 8, vy + vh / 2 - 18, 16);
            g.drawCenteredString(font, Component.translatable("tcgshop.call.ended", timer()), vx + vw / 2, vy + vh / 2 + 2, 0xFFD8DCE8);
        }
        // top bar
        if (live || phase == Phase.CONNECTING) {
            g.fillGradient(vx, vy, vx + vw, vy + 15, 0xC0000000, 0x00000000);
            boolean dot = ((long) (t * 2)) % 2 == 0;
            Ui.rounded(g, vx + 5, vy + 4, 5, 5, 2, dot ? 0xFFFF3B30 : 0xFF7A1F1A);
            g.drawString(font, Component.translatable("tcgshop.call.live"), vx + 13, vy + 3, 0xFFFFFFFF, true);
            int lx = vx + 16 + font.width(Component.translatable("tcgshop.call.live"));
            Component who = callerName().copy().append(Component.literal("  ·  ").withStyle(s -> s.withColor(0xFFB0B4C4)))
                    .append(place().withStyle(s -> s.withColor(0xFFB0B4C4)));
            String tm = timer();
            int tmW = font.width(tm);
            g.drawString(font, Ui.ellipsis(who.getString(), Math.max(10, vw - (lx - vx) - tmW - 30)), lx, vy + 3, 0xFFFFFFFF, true);
            g.drawString(font, tm, vx + vw - tmW - 5, vy + 3, 0xFFFFFFFF, true);
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1, 1, 1, 0.9f);
            CallArt.icon(g, CallArt.ICON_SIGNAL, vx + vw - tmW - 18, vy + 2, 10);
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
        // question menu over the bottom of the feed
        if (phase == Phase.MENU) {
            int rows = (options.size() + 1) / 2, ph = rows * 15 + 8, py = vy + vh - ph;
            g.fillGradient(vx, py - 10, vx + vw, py, 0x00000000, 0xC0101420);
            g.fill(vx, py, vx + vw, vy + vh, 0xD8101420);
            g.fill(vx, py, vx + vw, py + 1, Draw.withAlpha(accent(), 0.8f));
            for (int i = 0; i < options.size(); i++) {
                int[] r = optionRect(i);
                boolean hover = Ui.in(mx, my, r[0], r[1], r[2], r[3]);
                if (hover) selected = i;
                boolean sel = i == selected;
                CallDialog.Question q = options.get(i);
                boolean isFollow = i == 0 && !followup.isEmpty() && q.id().equals(followup);
                int acc = q.bye() ? 0xFFC0453A : accent();
                Ui.roundedGradient(g, r[0], r[1], r[2], r[3], 4, sel ? Ui.brighten(acc, 30) : 0xFF2A3044, sel ? Ui.darken(acc, 30) : 0xFF1C2131);
                Ui.roundedOutline(g, r[0], r[1], r[2], r[3], 4, sel ? 0xFFFFFFFF : Draw.withAlpha(acc, 0.6f));
                String label = (i + 1) + ". " + (isFollow ? "↳ " : "") + Component.translatable(q.label()).getString();
                g.drawString(font, Ui.ellipsis(label, r[2] - 8), r[0] + 5, r[1] + 3, sel ? 0xFFFFFFFF : 0xFFD8DCE8, sel);
                Hotspots.add(g, r[0], r[1], r[2], r[3]); // 2.3.0: controller: question option
            }
        }
        // 2.3.0 (phase 3): bond chat replies (one column over the bottom of the feed)
        if (phase == Phase.CHOICE) {
            layoutReplies(); // 2.4.0: a long reply takes two lines
            g.pose().pushPose();
            g.pose().translate(0, 0, 2); // over the name on a placeholder (text is drawn slightly in front)
            int rows = chatLabels.size(), ph = repliesH + 8, py = vy + vh - ph;
            g.fillGradient(vx, py - 10, vx + vw, py, 0x00000000, 0xC0101420);
            g.fill(vx, py, vx + vw, vy + vh, 0xD8101420);
            g.fill(vx, py, vx + vw, py + 1, Draw.withAlpha(scene ? accent() : 0xFFFF6FA8, 0.9f));
            for (int i = 0; i < rows; i++) {
                int[] r = replyRect(i);
                boolean hover = Ui.in(mx, my, r[0], r[1], r[2], r[3]);
                if (hover) selected = i;
                boolean sel = i == selected;
                int acc = accent();
                Ui.roundedGradient(g, r[0], r[1], r[2], r[3], 4, sel ? Ui.brighten(acc, 30) : 0xFF2A3044, sel ? Ui.darken(acc, 30) : 0xFF1C2131);
                Ui.roundedOutline(g, r[0], r[1], r[2], r[3], 4, sel ? 0xFFFFFFFF : Draw.withAlpha(scene ? acc : 0xFFFF6FA8, 0.6f));
                if (r[3] > 13) { // 2.4.0
                    int yy = r[1] + 3;
                    for (var l : font.split(Component.literal(chatLabels.get(i)), r[2] - 12)) {
                        g.drawString(font, l, r[0] + 5, yy, sel ? 0xFFFFFFFF : 0xFFD8DCE8, sel);
                        yy += 10;
                    }
                } else g.drawString(font, Ui.ellipsis(chatLabels.get(i), r[2] - 18), r[0] + 5, r[1] + 3, sel ? 0xFFFFFFFF : 0xFFD8DCE8, sel);
                if (!scene) g.drawString(font, "\u2665", r[0] + r[2] - 11, r[1] + 3, sel ? 0xFFFFC0DA : 0x80FF6FA8, false);
                Hotspots.add(g, r[0], r[1], r[2], r[3]); // 2.3.0: controller: bond chat reply
            }
            g.pose().popPose();
        }
        // 2.3.0 (phase 3): "+N heart" when the bond grew
        double ba = t - bondAt;
        if (bondDelta > 0 && ba >= 0 && ba < 2.5 && (live || phase == Phase.ENDING)) {
            float a = (float) Math.min(1, (2.5 - ba) / 0.6);
            String txt = "+" + bondDelta + " \u2665";
            int bx = vx + 6, by = vy + 18 - (int) (ba * 4);
            Ui.rounded(g, bx - 2, by - 2, font.width(txt) + 6, 12, 4, Draw.withAlpha(0xFF2A1020, 0.75f * a));
            g.drawString(font, txt, bx + 1, by, Draw.withAlpha(0xFFFF8AC0, a), true);
        }
        g.disableScissor();
        // glass edge of the screen
        Ui.roundedOutline(g, vx - 1, vy - 1, vw + 2, vh + 2, 3, 0x60FFFFFF);
    }

    /** 2.3.0: the top bar's place: the professor's lab, or the partner's group (and region). */
    private net.minecraft.network.chat.MutableComponent place() {
        dev.tcgshop.partners.Partners.Partner pp = dev.tcgshop.partners.Partners.find(partner);
        if (dev.tcgshop.client.partners.ContactArt.is(partner)) return Component.translatable("tcgshop.contact." + partner + ".place"); // 2.4.0
        if (pp == null || dev.tcgshop.calls.CallScripts.PROFS.contains(partner)) return Component.translatable("tcgshop.prof." + prof + ".lab");
        return Component.translatable(dev.tcgshop.partners.Partners.groupKey(pp.group()));
    }

    /** x, y, w, h of menu option i (2 columns, bottom of the feed). */
    private int[] optionRect(int i) {
        int rows = (options.size() + 1) / 2, ph = rows * 15 + 8, py = vy + vh - ph + 5;
        int cw = (vw - 15) / 2;
        int col = i % 2, row = i / 2;
        return new int[]{vx + 5 + col * (cw + 5), py + row * 15, cw, 13};
    }

    /** 2.3.0 (phase 3): x, y, w, h of bond chat reply i (one full-width column, bottom of the feed). */
    private int[] replyRect(int i) {
        layoutReplies();
        int py = vy + vh - repliesH - 3;
        for (int k = 0; k < i; k++) py += replyH[k] + 2;
        return new int[]{vx + 5, py, vw - 10, replyH[i]};
    }

    // 2.4.0: heights of the replies (13 = one line, 23 = two) and of the whole block
    private int[] replyH = new int[0];
    private int repliesH;

    private void layoutReplies() {
        int n = chatLabels.size();
        replyH = new int[n];
        repliesH = 0;
        for (int i = 0; i < n; i++) {
            int lines = scene ? font.split(Component.literal(chatLabels.get(i)), vw - 22).size() : 1; // as many lines as it needs
            replyH[i] = 3 + 10 * Math.max(1, lines);
            repliesH += replyH[i] + 2;
        }
        if (repliesH > vh - 24) { // a tiny window: one line each
            java.util.Arrays.fill(replyH, 13);
            repliesH = n * 15;
        }
    }

    private String timer() {
        if (connectedAt < 0) return "00:00";
        double end = phase == Phase.ENDING || phase == Phase.ENDED ? phaseAt : now();
        int s = (int) Math.max(0, end - connectedAt);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    private void renderDialog(GuiGraphics g, double t) {
        int acc = accent();
        // BW2-style box: soft white, a coloured double border, a name tag over the top-left
        Ui.rounded(g, tx + 1, ty + 2, tw, th, 6, 0x55000000);
        Ui.rounded(g, tx, ty, tw, th, 6, acc);
        Ui.roundedGradient(g, tx + 2, ty + 2, tw - 4, th - 4, 5, 0xFFFAFCFF, 0xFFE4EAF6);
        Ui.roundedOutline(g, tx + 4, ty + 4, tw - 8, th - 8, 4, Draw.withAlpha(acc, 0.35f));
        // 2.3.0: controller: the dialogue box advances the call (a click anywhere on the device does, outside the menus)
        if (phase != Phase.MENU && phase != Phase.CHOICE) Hotspots.add(g, tx, ty, tw, th);
        Component name = callerName();
        int nw = font.width(name) + 12;
        Ui.rounded(g, tx + 8, ty - 6, nw, 12, 4, Ui.darken(acc, 20));
        Ui.roundedGradient(g, tx + 9, ty - 5, nw - 2, 10, 3, Ui.brighten(acc, 25), acc);
        g.drawString(font, name, tx + 14, ty - 4, 0xFFFFFFFF, true);

        String txt;
        int col = TEXT;
        if (phase == Phase.DIALING || phase == Phase.CONNECTING || phase == Phase.NO_ANSWER) {
            txt = Component.translatable("tcgshop.call.connecting").getString();
            col = TEXT_DIM;
        } else if (phase == Phase.THINKING) {
            int dots = 1 + (int) ((t * 3) % 3);
            txt = "…".repeat(dots);
            col = TEXT_DIM;
        } else if (phase == Phase.ENDING || phase == Phase.ENDED) {
            txt = Component.translatable("tcgshop.call.ended", timer()).getString();
            col = TEXT_DIM;
        } else txt = line;
        int areaW = tw - 20, areaX = tx + 10, areaY = ty + 9;
        if (!txt.equals(wrappedFor) || wrapWidth != areaW) wrap(txt, areaW);
        int shown = phase == Phase.TALKING ? shownChars() : txt.length();
        var pose = g.pose();
        pose.pushPose();
        pose.translate(areaX, areaY, 0);
        pose.scale(wrapScale, wrapScale, 1);
        int left = shown, y = 0;
        for (String w : wrapped) {
            if (left <= 0) break;
            String part = w.length() <= left ? w : w.substring(0, left);
            g.drawString(font, part, 0, y, col, false);
            left -= w.length() + 1;
            y += 11;
        }
        pose.popPose();
        // ▼ prompt when the line is complete
        if (phase == Phase.TALKING && shown >= line.length() && ((long) (t * 2.5)) % 2 == 0) {
            int px = tx + tw - 16, py = ty + th - 13;
            for (int i = 0; i < 4; i++) g.fill(px + i, py + i, px + 7 - i, py + i + 1, acc);
        }
        if (phase == Phase.TALKING && shown >= line.length()) {
            g.pose().pushPose();
            g.pose().translate(tx + tw - 22 - font.width(Component.translatable("tcgshop.call.next_hint")) * 0.5f, ty + th - 10, 0);
            g.pose().scale(0.5f, 0.5f, 1);
            g.drawString(font, Component.translatable("tcgshop.call.next_hint"), 0, 0, TEXT_DIM, false);
            g.pose().popPose();
        }
    }

    private String wrappedFor = null;

    private void wrap(String txt, int areaW) {
        wrappedFor = txt;
        wrapWidth = areaW;
        wrapScale = 1f;
        for (int pass = 0; pass < 4; pass++) {
            int w = Math.round(areaW / wrapScale);
            List<String> out = new ArrayList<>();
            for (FormattedText ft : font.getSplitter().splitLines(txt, w, Style.EMPTY)) out.add(ft.getString());
            wrapped = out;
            if (out.size() * 11 * wrapScale <= th - 14) break;
            wrapScale -= 0.12f;
        }
    }

    private void renderControls(GuiGraphics g, int mx, int my) {
        int bx = dx + dw / 2;
        // mic (talk sounds)
        boolean hm = Ui.in(mx, my, bx - 52, cy, 20, 20);
        Ui.rounded(g, bx - 52, cy, 20, 20, 10, hm ? 0xFF4A5068 : 0xFF2E3346);
        CallArt.icon(g, muted ? CallArt.ICON_MIC_OFF : CallArt.ICON_MIC, bx - 50, cy + 2, 16);
        // hang up
        boolean hh = Ui.in(mx, my, bx - 22, cy, 44, 20);
        Ui.rounded(g, bx - 22, cy + 1, 44, 20, 10, 0x55000000);
        Ui.roundedGradient(g, bx - 22, cy, 44, 20, 10, hh ? 0xFFFF6A5E : 0xFFE5483D, hh ? 0xFFC8352C : 0xFFA82A22);
        CallArt.icon(g, CallArt.ICON_DECLINE, bx - 8, cy + 2, 16);
        // camera (self-view)
        boolean hc = Ui.in(mx, my, bx + 32, cy, 20, 20);
        Ui.rounded(g, bx + 32, cy, 20, 20, 10, hc ? 0xFF4A5068 : 0xFF2E3346);
        CallArt.icon(g, camera ? CallArt.ICON_CAM : CallArt.ICON_CAM_OFF, bx + 34, cy + 2, 16);
        // 2.3.0: controller: mic, hang up, camera
        Hotspots.add(g, bx - 52, cy, 20, 20);
        Hotspots.add(g, bx - 22, cy, 44, 20);
        Hotspots.add(g, bx + 32, cy, 20, 20);
        if (hm) g.renderTooltip(font, Component.translatable(muted ? "tcgshop.call.mic.off" : "tcgshop.call.mic.on"), mx, my);
        else if (hh) g.renderTooltip(font, Component.translatable("tcgshop.call.hangup"), mx, my);
        else if (hc) g.renderTooltip(font, Component.translatable(camera ? "tcgshop.call.cam.on" : "tcgshop.call.cam.off"), mx, my);
    }
}
