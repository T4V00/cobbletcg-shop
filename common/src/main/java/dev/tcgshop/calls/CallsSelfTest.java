package dev.tcgshop.calls;

import com.google.gson.JsonObject;
import dev.tcgshop.item.TcgItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 2.2.0 selftest "calls": scheduler math (cooldown, priority replacement, one queued call, ring timeout -> missed,
 * answer / decline / hang-up, the player's own calls), hasAnyPhone for the TCG and Basic phones (and none), request()
 * gating, every script id <-> scripts.json, every line / label key in en_us and es_es, qa.json conditions + tokens +
 * follow-ups, the art sizes (PNG headers from the jar), the text fit of every dialogue line (<= 3 lines of 52 chars),
 * payload and saved-state NBT round trips, sounds registered, the dialogue context without rctmod / progress data.
 */
public final class CallsSelfTest {
    private CallsSelfTest() {}

    private static void check(boolean ok, String what, List<String> fails) {
        if (!ok) fails.add(what);
    }

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        int checks = 0;

        // ---------------------------------------------------------------- scheduler (fake clock)
        long cd = 20 * 60_000L;
        CallQueue.Line l = new CallQueue.Line();
        CallQueue.Call adv = new CallQueue.Call(1, "stuck_money", "oak", 0, new String[0], false);
        CallQueue.Call prog = new CallQueue.Call(2, "first_shop", "oak", 1, new String[0], false);
        CallQueue.Call low = new CallQueue.Call(3, "stuck_generic", "oak", 0, new String[0], false);
        CallQueue.Call mile = new CallQueue.Call(4, "chapter_1_done", "oak", 2, new String[]{"1"}, false);
        { // 2.4.1: two different conversations are two calls; calling first beats the same call waiting; closed early = free line
            CallQueue.Line q = new CallQueue.Line();
            CallQueue.Call a = new CallQueue.Call(1, "scene", "oak", CallQueue.PROGRESS, new String[]{"iono", "arc1"}, false);
            check(CallQueue.offer(q, a) && !CallQueue.offer(q, a), "2.4.1: same conversation twice", fails);
            check(CallQueue.offer(q, new CallQueue.Call(2, "scene", "oak", CallQueue.PROGRESS, new String[]{"wholesaler", "x"}, false)), "2.4.1: another conversation refused", fails);
            check(CallQueue.tryDial(q, 5_000_000, 30_000) && CallQueue.offer(q, new CallQueue.Call(3, "scene", "oak", CallQueue.PROGRESS, new String[]{"iono", "arc1"}, true)), "2.4.1: dialing someone about to call", fails);
            check(CallQueue.startRing(q, 5_000_000, 20_000).id() == 3 && CallQueue.dialWait(q, 5_010_000, 30_000) == 20_000, "2.4.1: dial wait", fails);
            check(CallQueue.cancelDial(q, 3) && !q.busy() && CallQueue.tryDial(q, 5_001_000, 30_000), "2.4.1: closed before answering", fails);
        }
        check(CallQueue.offer(l, adv), "offer advice", fails);
        check(!CallQueue.offer(l, adv), "same script twice", fails);
        check(CallQueue.offer(l, prog), "higher priority replaces", fails);
        check(l.queued() == prog, "queued = progress", fails);
        check(!CallQueue.offer(l, low), "lower priority refused", fails);
        l.lastCallMs(1_000_000);
        check(!CallQueue.canRing(l, 1_000_000 + cd - 1, cd), "cooldown holds progress", fails);
        check(CallQueue.canRing(l, 1_000_000 + cd, cd), "cooldown over", fails);
        check(CallQueue.offer(l, mile), "milestone replaces progress", fails);
        check(l.queued() == mile && l.backlog().equals(List.of(prog)), "2.2.0: replaced progress call waits", fails);
        check(CallQueue.canRing(l, 1_000_001, cd), "milestone ignores cooldown", fails);
        CallQueue.Call r = CallQueue.startRing(l, 2_000_000, 20_000);
        check(r == mile && l.ringing() == mile && l.queued() == prog && l.backlog().isEmpty(), "start ring (waiting call queued)", fails);
        check(!CallQueue.offer(l, mile), "ringing script not queued again", fails);
        check(!CallQueue.offer(l, prog), "queued script not queued again", fails);
        check(!CallQueue.offer(l, adv), "advice under a progress call dropped", fails);
        check(!CallQueue.canRing(l, 9_000_000, cd), "never two rings", fails);
        check(CallQueue.timeout(l, 2_019_999) == null, "no timeout early", fails);
        CallQueue.Call missed = CallQueue.timeout(l, 2_020_000);
        check(missed == mile && l.ringing() == null && l.lastCallMs() == 2_020_000, "timeout -> missed", fails);
        check(!CallQueue.canRing(l, 2_020_001, cd), "missed call starts the cooldown", fails);
        CallQueue.Call r2 = CallQueue.startRing(l, 5_000_000, 20_000);
        check(r2 == prog, "replaced progress call rings later", fails);
        check(CallQueue.answer(l, 999, 5_000_100) == null, "answer wrong id", fails);
        check(CallQueue.answer(l, prog.id(), 5_000_100) == prog && l.active() == prog, "answer", fails);
        check(l.busy(), "busy in call", fails);
        check(CallQueue.hangup(l, prog.id(), 5_100_000) == prog && !l.busy(), "hang up", fails);
        CallQueue.offer(l, prog);
        CallQueue.startRing(l, 6_000_000, 20_000);
        check(CallQueue.decline(l, prog.id(), 6_000_500) == prog && l.ringing() == null, "decline", fails);
        CallQueue.Call direct = new CallQueue.Call(9, "checkin", "elm", 1, new String[0], true);
        check(CallQueue.offer(l, direct) && CallQueue.canRing(l, 6_000_600, cd), "own call ignores cooldown", fails);
        CallQueue.Call ch2 = new CallQueue.Call(10, "chapter_2_done", "oak", 2, new String[0], false);
        CallQueue.Call hard = new CallQueue.Call(11, "hard_gym_beaten", "oak", 2, new String[]{"x"}, false);
        check(CallQueue.offer(l, ch2) && l.queued() == direct, "own call never replaced (milestone waits)", fails);
        check(CallQueue.offer(l, hard) && l.backlog().equals(List.of(ch2, hard)), "2.2.0: equal milestone waits too", fails);
        CallQueue.startRing(l, 6_000_700, 20_000);
        check(l.ringing() == direct && l.queued() == ch2 && l.backlog().equals(List.of(hard)), "waiting milestones follow in order", fails);
        CallQueue.clear(l);
        check(l.queued() == null && l.backlog().isEmpty(), "clear drops the backlog", fails);
        check(CallQueue.tryDial(l, 10_000, 30_000) && !CallQueue.tryDial(l, 20_000, 30_000) && CallQueue.tryDial(l, 40_000, 30_000), "dial cooldown", fails);
        // 2.4.0: silent mode: the queued call is over without ringing, the next one takes its place
        CallQueue.Line sl = new CallQueue.Line();
        CallQueue.offer(sl, ch2);
        CallQueue.offer(sl, hard);
        check(CallQueue.silence(sl, 50_000) == ch2 && sl.ringing() == null && sl.queued() == hard && sl.lastCallMs() == 50_000, "silence", fails);
        check(CallQueue.silence(sl, 51_000) == hard && CallQueue.silence(sl, 52_000) == null, "silence the next, then nothing", fails);
        CallQueue.offer(sl, direct);
        check(CallQueue.silence(sl, 53_000) == null && sl.queued() == direct, "own call never silenced", fails);
        checks += 39;

        // ---------------------------------------------------------------- pure helpers
        check(CallScripts.profFor("kanto").equals("oak") && CallScripts.profFor("johto").equals("elm") && CallScripts.profFor("hoenn").equals("birch")
                && CallScripts.profFor("sinnoh").equals("rowan") && CallScripts.profFor("").equals("oak") && CallScripts.profFor("galar").equals("oak"), "profFor", fails);
        check(CallScripts.resolveProf("rowan", "kanto").equals("rowan") && CallScripts.resolveProf("auto", "johto").equals("elm"), "resolveProf", fails);
        check(CallScripts.stuckScript("rct_kanto_8").equals("stuck_gyms") && CallScripts.stuckScript("tcg_badges_4").equals("stuck_badges")
                && CallScripts.stuckScript("shop_gold").equals("stuck_shop_tier") && CallScripts.stuckScript("money_100k").equals("stuck_money")
                && CallScripts.stuckScript("league_silver").equals("stuck_duels") && CallScripts.stuckScript("catch_10").equals("stuck_catch")
                && CallScripts.stuckScript("unique_500").equals("stuck_collection") && CallScripts.stuckScript("").equals("stuck_generic")
                && CallScripts.stuckScript("zzz").equals("stuck_generic"), "stuckScript", fails);
        for (String s : CallScripts.STUCK) check(CallScripts.valid(s), "stuck id " + s, fails);
        // 2.3.0: + Prof. Oak's story calls and (story phase 3) the partner's reaction call
        int ids = 28 + dev.tcgshop.story.StoryLogic.SCRIPTS.size() + 2; // 2.4.0: + scene
        check(CallScripts.IDS.size() == ids, ids + " script ids (" + CallScripts.IDS.size() + ")", fails);
        checks += 5;

        // ---------------------------------------------------------------- dialogue data + lang
        try {
            CallDialog.Data d = CallDialog.loadBuiltin();
            JsonObject en = lang("en_us"), es = lang("es_es");
            for (String id : CallScripts.IDS) check(d.scripts().containsKey(id), "scripts.json lacks " + id, fails);
            for (String id : d.scripts().keySet()) check(CallScripts.IDS.contains(id), "scripts.json has unknown " + id, fails);
            List<String> lineKeys = new ArrayList<>();
            for (CallDialog.Script s : d.scripts().values()) {
                check(!s.lines().isEmpty(), "script without lines " + s.id(), fails);
                check(s.prof().equals("auto") || CallScripts.PROFS.contains(s.prof()), "script prof " + s.id(), fails);
                lineKeys.addAll(s.lines());
            }
            for (String p : CallScripts.PROFS) {
                lineKeys.add("tcgshop.call.greet." + p + ".1");
                lineKeys.add("tcgshop.call.greet." + p + ".2");
                lineKeys.add("tcgshop.call.bye." + p);
                for (String k : new String[]{"tcgshop.prof." + p, "tcgshop.prof." + p + ".lab"})
                    check(en.has(k) && es.has(k), "lang " + k, fails);
            }
            for (String g : new String[]{"progress", "end"}) lineKeys.add("tcgshop.call.status." + g);
            for (String rg : CallScripts.REGIONS) check(en.has("tcgshop.call.region." + rg) && es.has("tcgshop.call.region." + rg), "region " + rg, fails);
            // questions
            check(!d.menu().isEmpty(), "qa menu", fails);
            boolean hasBye = false;
            for (String id : d.menu()) check(d.questions().containsKey(id), "menu id " + id, fails);
            for (CallDialog.Question q : d.questions().values()) {
                check(en.has(q.label()) && es.has(q.label()), "label " + q.label(), fails);
                if (!q.followup().isEmpty()) check(d.questions().containsKey(q.followup()), "followup " + q.followup(), fails);
                if (q.bye()) { hasBye = true; continue; }
                check(!q.answers().isEmpty() && q.answers().get(q.answers().size() - 1).cond().terms().isEmpty(),
                        "question " + q.id() + " needs a final always-true answer", fails);
                for (CallDialog.Answer a : q.answers()) {
                    for (String tok : a.args()) check(CallDialog.TOKENS.contains(tok), "token " + tok + " in " + q.id(), fails);
                    lineKeys.addAll(a.lines());
                }
            }
            check(hasBye && d.menu().contains("bye"), "a Goodbye option", fails);
            for (String k : lineKeys) {
                boolean in = en.has(k) && es.has(k);
                check(in, "line key " + k, fails);
                if (in) {
                    check(CallDialog.fits(en.get(k).getAsString()), "too long (en) " + k, fails);
                    check(CallDialog.fits(es.get(k).getAsString()), "too long (es) " + k, fails);
                }
            }
            for (String k : new String[]{"key.tcgshop.answer_call", "tcgshop.phone.calls", "tcgshop.call.silenced.body", "tcgshop.call.calling", "tcgshop.call.kind.button",
                    "tcgshop.call.missed.body", "tcgshop.call.declined.body", "tcgshop.call.chat.ringing", "tcgshop.call.ended",
                    "subtitles.tcgshop.phone.vibrate", "subtitles.tcgshop.phone.ring", "subtitles.tcgshop.phone.hangup", "subtitles.tcgshop.phone.answer"})
                check(en.has(k) && es.has(k), "lang " + k, fails);
            checks += lineKeys.size() + d.questions().size();
        } catch (Exception e) {
            fails.add("dialogue data: " + e);
        }

        // ---------------------------------------------------------------- conditions (fixed points)
        try {
            CompoundTag ctx = new CompoundTag();
            ctx.putInt("badges", 0);
            ctx.putInt("rbadges", 8);
            ctx.putString("next", "");
            ctx.putString("shop", "iron");
            ctx.putBoolean("rct", false);
            ctx.putInt("shopRank", -1);
            check(CallDialog.parseCond("badges=0").test(ctx), "cond =", fails);
            check(CallDialog.parseCond("rbadges>=8 & !rct").test(ctx), "cond >= & !", fails);
            check(!CallDialog.parseCond("rct").test(ctx), "cond truthy", fails);
            check(CallDialog.parseCond("next=").test(ctx), "cond empty string", fails);
            check(CallDialog.parseCond("shop=IRON").test(ctx) && CallDialog.parseCond("shop!=gold").test(ctx), "cond string", fails);
            check(CallDialog.parseCond("shopRank<0").test(ctx) && !CallDialog.parseCond("missing>1").test(ctx), "cond numbers", fails);
            check(CallDialog.parseCond("").test(ctx), "empty cond", fails);
            boolean threw = false;
            try {
                CallDialog.parseCond("a & & b");
            } catch (IllegalArgumentException e) {
                threw = true;
            }
            check(threw, "malformed cond rejected", fails);
            checks += 8;
        } catch (Exception e) {
            fails.add("conditions: " + e);
        }

        // ---------------------------------------------------------------- art (PNG headers)
        for (String p : CallScripts.PROFS) {
            checkPng("prof_" + p, 576, 96, fails);
            checkPng("lab_" + p, 192, 108, fails);
        }
        checkPng("frame", 32, 32, fails);
        checkPng("scanlines", 192, 108, fails);
        checkPng("icons", 128, 16, fails);
        checks += 11;

        // ---------------------------------------------------------------- payload + saved state
        CallQueue.Call c = new CallQueue.Call(77, "hard_gym_beaten", "birch", 2, new String[]{"tcgshop.leader.x", "two"}, false);
        CompoundTag ctx = new CompoundTag();
        ctx.putString("region", "johto");
        CompoundTag ring = CallPayloads.ringTag(c, 400, ctx);
        check(CallPayloads.readCall(ring).equals(c) && ring.getInt("ringTicks") == 400 && ring.getCompound("ctx").getString("region").equals("johto"), "ring NBT round trip", fails);
        CompoundTag act = CallPayloads.act("asked", 77);
        check(act.getString("a").equals("asked") && act.getLong("id") == 77, "act NBT", fails);
        CallState.Entry e = new CallState.Entry();
        e.fired.add("intro");
        e.fired.add("pending:end_goal");
        e.answered = 3;
        e.missedScript = "first_shop";
        e.missedArgs.add("x");
        e.phoneSince = 1234;
        CallState.Entry e2 = CallState.roundTrip(e);
        check(e2.fired.equals(e.fired) && e2.answered == 3 && e2.missedScript.equals("first_shop") && e2.missedArgs.equals(List.of("x"))
                && e2.phoneSince == 1234 && e2.lastStuckDone == -1, "state NBT round trip", fails);
        // 2.4.0: silent mode and the call log
        check(!CallState.roundTrip(new CallState.Entry()).silent && CallState.roundTrip(new CallState.Entry()).log.isEmpty(), "older save: not silent, no log", fails);
        e.silent = true;
        for (int i = 0; i < CallState.LOG_MAX + 5; i++) e.log(i % 2 == 0 ? CallState.SILENCED : CallState.IN, "partner:oak", "s" + i, List.of("a", "b"), 1000 + i);
        e.returned("s34");
        e.seenRec = 7;
        CallState.Entry e3 = CallState.roundTrip(e);
        check(e3.silent && e3.log.size() == CallState.LOG_MAX && e3.nextRec == 36 && e3.seenRec == 7 && e3.rec(5) == null, "log capped and kept", fails);
        CallState.Rec last = e3.rec(35);
        check(last != null && last.returned && last.unanswered() && last.script.equals("s34") && last.args.equals(List.of("a", "b")) && last.ms == 1034, "log entry round trip", fails);
        check(PhoneContacts.writeLog(e3, 61_034).getCompound(0).getLong("age") == 60 && PhoneContacts.writeLog(e3, 0).getCompound(0).getLong("id") == 35, "log for the client: newest first, ages", fails);
        checks += 4;
        for (String s : new String[]{"phone.vibrate", "phone.ring", "phone.answer", "phone.hangup", "phone.blip"})
            check(BuiltInRegistries.SOUND_EVENT.containsKey(ResourceLocation.fromNamespaceAndPath("tcgshop", s)), "sound " + s, fails);
        checks += 8;

        // ---------------------------------------------------------------- live: phones, request gating, context
        UUID id = UUID.nameUUIDFromBytes("tcgshop-calls-selftest".getBytes());
        try {
            ServerPlayer sp = dev.tcgshop.shop.ShopCoreSelfTest.fakePlayer(world, id, "CallsTest");
            check(!Calls.hasAnyPhone(sp), "no phone", fails);
            check(!Calls.request(sp, "first_shop", 1), "no phone -> no call", fails);
            sp.getInventory().add(new ItemStack(TcgItems.BASIC_PHONE));
            check(Calls.hasAnyPhone(sp), "basic phone", fails);
            sp.getInventory().clearContent();
            sp.getInventory().offhand.set(0, new ItemStack(TcgItems.TCG_PHONE));
            check(Calls.hasAnyPhone(sp), "tcg phone (off-hand)", fails);
            // 2.3.0: calls need the story on (prologue seen) for this player
            { dev.tcgshop.story.StoryState.Entry se = dev.tcgshop.story.StoryState.get(world.getServer()).entry(id);
              se.mode = dev.tcgshop.story.StoryLogic.ON; se.prologue = true; }
            boolean was = CallsConfig.INSTANCE.enabled;
            CallsConfig.INSTANCE.enabled = true;
            check(!Calls.request(sp, "not_a_script", 1), "unknown script refused", fails);
            check(Calls.request(sp, "first_shop", 1, "a"), "request queues", fails);
            check(!Calls.request(sp, "first_shop", 1), "same script refused", fails);
            check(Calls.request(sp, "chapter_2_done", 2, "2"), "milestone replaces", fails);
            CallQueue.Line live = Calls.peek(id);
            check(live != null && live.queued() != null && live.queued().script().equals("chapter_2_done"), "queued milestone", fails);
            // 2.4.0: silent mode and contacts
            check(!Calls.silent(sp), "not silent by default", fails);
            Calls.setSilent(sp, true);
            check(Calls.silent(sp) && !Calls.reactCall(sp, true, "react_badge", ""), "silent: reactions are texts", fails);
            check(Calls.request(sp, "vevent_won", 1), "silent: calls are still queued (they become messages)", fails);
            Calls.setSilent(sp, false);
            check(PhoneContacts.state(sp, "nobody").why().equals("hidden"), "unknown contact", fails);
            for (String k : PhoneContacts.KEYS) check(PhoneContacts.state(sp, k) != null && PhoneContacts.who(sp, k).contains(":"), "contact " + k, fails);
            checks += 9;
            CallsConfig.INSTANCE.enabled = false;
            check(!Calls.request(sp, "intro", 2), "disabled -> refused", fails);
            CallsConfig.INSTANCE.enabled = was;
            CompoundTag cx = Calls.context(sp);
            check(cx.contains("ch") && cx.contains("region") && !cx.contains("grade") && cx.contains("rct") && cx.getString("name").equals("CallsTest"), "context", fails);
            if (!dev.masterball.api.platform.Platform.INSTANCE.isModLoaded("rctmod"))
                check(!cx.getBoolean("rct") && !cx.getBoolean("hard"), "rctmod absent -> no rct / hard", fails);
            Calls.hardModeOn(); // must not throw whatever the gyms part looks like
            Calls.forget(id);
            CallState.get(world.getServer()).purge(id);
            dev.tcgshop.story.StoryState.get(world.getServer()).purge(id);
            checks += 12;
        } catch (Exception ex) {
            fails.add("live: " + ex);
            Calls.forget(id);
        }

        return fails.isEmpty() ? "OK (" + checks + " checks)" : "FAIL " + fails.size() + ": " + String.join("; ", fails.subList(0, Math.min(12, fails.size())));
    }

    private static JsonObject lang(String code) throws Exception {
        return CallDialog.readJar("/assets/tcgshop/lang/" + code + ".json");
    }

    private static void checkPng(String name, int w, int h, List<String> fails) {
        String path = "/assets/tcgshop/textures/gui/calls/" + name + ".png";
        try (InputStream in = CallsSelfTest.class.getResourceAsStream(path)) {
            if (in == null) { fails.add("missing " + path); return; }
            byte[] head = in.readNBytes(24);
            if (head.length < 24 || head[1] != 'P' || head[2] != 'N' || head[3] != 'G') { fails.add("not a PNG " + name); return; }
            int pw = ((head[16] & 0xFF) << 24) | ((head[17] & 0xFF) << 16) | ((head[18] & 0xFF) << 8) | (head[19] & 0xFF);
            int ph = ((head[20] & 0xFF) << 24) | ((head[21] & 0xFF) << 16) | ((head[22] & 0xFF) << 8) | (head[23] & 0xFF);
            if (pw != w || ph != h) fails.add(name + " is " + pw + "x" + ph + ", expected " + w + "x" + h);
        } catch (Exception e) {
            fails.add("png " + name + ": " + e);
        }
    }
}
