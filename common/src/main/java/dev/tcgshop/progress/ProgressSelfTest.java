package dev.tcgshop.progress;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.client.progress.HudLayout;
import dev.tcgshop.progress.Objectives.Data;
import dev.tcgshop.progress.Objectives.Objective;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * 2.2.0 selftest "progress": objectives.json parses with unique ids and resolvable metrics; every lang key exists in
 * en_us and es_es and the texts fit the HUD (title <= 22, subtitle <= 34, description <= 110 chars); next-objective
 * ordering, requirements, pins and optional objectives (never blocking); flags and the save
 * round-trip; the end goal fires exactly once; without rctmod the Cobbleverse gym objectives are skipped and the end goal
 * stays reachable; the HUD layout fits 170 px at GUI scales 1-4 (pure); the legend advancement exists.
 */
public final class ProgressSelfTest {
    private ProgressSelfTest() {}

    /** Lang keys used by code (besides the per-objective / per-chapter ones). */
    static final String[] UI_KEYS = {
            "key.tcgshop.progress_details", "tcgshop.progress.assign_key", "tcgshop.progress.optional", "tcgshop.progress.optional_tag",
            "tcgshop.progress.skipped.rct", "tcgshop.progress.skipped.mod", "tcgshop.progress.skipped.feature",
            "tcgshop.progress.end.title", "tcgshop.progress.end.sub", "tcgshop.progress.end.sub_all", "tcgshop.progress.end.desc",
            "tcgshop.progress.end.details", "tcgshop.progress.adv.legend.title", "tcgshop.progress.adv.legend.desc",
            "tcgshop.progress.msg.done", "tcgshop.progress.msg.imported", "tcgshop.progress.msg.owed_paid", "tcgshop.progress.msg.chapter",
            "tcgshop.progress.msg.chapter_next", "tcgshop.progress.msg.end", "tcgshop.progress.msg.end_free", "tcgshop.progress.msg.end_broadcast",
            "tcgshop.progress.cmd.pin", "tcgshop.progress.cmd.pin_hover", "tcgshop.progress.cmd.pinned", "tcgshop.progress.cmd.unpinned",
            "tcgshop.progress.cmd.pin_fail", "tcgshop.progress.cmd.reset", "tcgshop.progress.cmd.completed", "tcgshop.progress.cmd.complete_fail",
            "tcgshop.progress.cmd.flagged", "tcgshop.progress.cmd.off", "tcgshop.progress.cmd.header", "tcgshop.progress.cmd.chapter",
            "tcgshop.progress.cmd.stats2", "tcgshop.progress.cmd.next", "tcgshop.progress.cmd.owed",
            "tcgshop.progress.hud.chapter", "tcgshop.progress.hud.free", "tcgshop.progress.hud.pinned", "tcgshop.progress.hud.locked",
            "tcgshop.progress.hud.locked_hint", "tcgshop.progress.hud.todo", "tcgshop.progress.hud.almost", "tcgshop.progress.hud.no_shop",
            "tcgshop.progress.hud.optional_count", "tcgshop.progress.hud.all_done", "tcgshop.progress.hud.steps", "tcgshop.progress.hud.legend_steps",
            "tcgshop.progress.hud.optional_list", "tcgshop.progress.hud.skipped", "tcgshop.progress.hud.overall",
            "tcgshop.progress.hud.rewards", "tcgshop.progress.hud.rew_next", "tcgshop.progress.hud.rew_chapter",
            "tcgshop.progress.hud.rew_legend", "tcgshop.progress.hud.rew_owed", "tcgshop.progress.hud.legend_done",
            "tcgshop.progress.toast.objective", "tcgshop.progress.toast.chapter", "tcgshop.progress.toast.end", "tcgshop.progress.toast.chapter_title"};

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        Data data = Objectives.get();
        // 1. table
        if (data.objectives().isEmpty()) bad.add("objectives.json empty or broken");
        if (data.chapterCount() != 6) bad.add("chapters " + data.chapterCount() + " != 6");
        if (data.objectives().size() < 30) bad.add("only " + data.objectives().size() + " objectives");
        if (data.endGoal().reward() <= 0 || data.endGoal().requiresChapters().size() != data.chapterCount()) bad.add("end goal");
        for (Objective o : data.objectives()) {
            if (!ProgressMetrics.resolves(o.metric())) bad.add(o.id() + ": metric " + o.metric() + " does not resolve");
            if (o.reward() <= 0) bad.add(o.id() + ": no reward");
        }
        for (String m : ProgressMetrics.names()) if (!ProgressMetrics.resolves(m)) bad.add("registry metric " + m);
        // 2.5.0: out-earning Don Cobbledome is optional (the story ends at the table); still completes only once he is passed
        Objective don = data.find("beat_don");
        if (don == null || !don.optional() || don.chapter() != data.chapterCount() || !"don_race".equals(don.metric())
                || don.target() != dev.tcgshop.phone.Ranking.DON_CAPITAL) bad.add("beat_don objective");
        long D = dev.tcgshop.phone.Ranking.DON_CAPITAL;
        if (dev.tcgshop.phone.Ranking.donRace(false, false, D) >= D) bad.add("don_race: a tie must not beat Don");
        if (dev.tcgshop.phone.Ranking.donRace(false, false, D + 1) != D) bad.add("don_race: capital above Don");
        if (dev.tcgshop.phone.Ranking.donRace(true, false, 5) != D || dev.tcgshop.phone.Ranking.donRace(false, true, 5) != D) bad.add("don_race: beaten/crown");
        if (dev.tcgshop.phone.Ranking.donRace(false, false, 1234) != 1234) bad.add("don_race: progress value");
        // 2.2.2: a save that finished the last chapter before beat_don existed is reopened once, the old reward remembered
        Data mt = Objectives.parse("{\"chapters\":[{\"id\":1}],\"objectives\":[{\"id\":\"a\",\"chapter\":1,\"metric\":\"x\",\"reward\":1},"
                + "{\"id\":\"beat_don\",\"chapter\":1,\"metric\":\"don_race\",\"target\":5,\"reward\":1}],\"end_goal\":{\"id\":\"legend\",\"reward\":9}}");
        ProgressState.P old = new ProgressState.P();
        old.done.add("a"); old.done.add("legend"); old.chapters.add(1);
        if (!ProgressLogic.migrateBeatDon(mt, old, o -> false) || old.chapters.contains(1) || old.done.contains("legend")
                || !old.flags.contains(ProgressLogic.LEGEND_PAID)) bad.add("beat_don migration did not reopen an old save");
        if (ProgressLogic.migrateBeatDon(mt, old, o -> false)) bad.add("beat_don migration ran twice");
        if (ProgressLogic.evaluate(mt, old, o -> false, o -> o.id().equals("beat_don") ? 4 : 1).endGoal()) bad.add("end goal reached before beating Don");
        if (!ProgressLogic.evaluate(mt, old, o -> false, o -> 5).endGoal()) bad.add("end goal not reached after beating Don");
        ProgressState.P fresh = new ProgressState.P();
        if (!ProgressLogic.migrateBeatDon(mt, fresh, o -> false) || fresh.flags.contains(ProgressLogic.LEGEND_PAID)) bad.add("beat_don migration on a new save");
        try { // duplicate ids and bad requirements are rejected
            Objectives.parse("{\"chapters\":[{\"id\":1}],\"objectives\":[{\"id\":\"a\",\"chapter\":1,\"metric\":\"x\"},{\"id\":\"a\",\"chapter\":1,\"metric\":\"x\"}]}");
            bad.add("duplicate id accepted");
        } catch (IllegalArgumentException expected) { /* ok */ }
        try {
            Objectives.parse("{\"chapters\":[{\"id\":1}],\"objectives\":[{\"id\":\"a\",\"chapter\":1,\"metric\":\"x\",\"requires\":[\"b\"]},{\"id\":\"b\",\"chapter\":1,\"metric\":\"x\",\"requires\":[\"a\"]}]}");
            bad.add("requirement cycle accepted");
        } catch (IllegalArgumentException expected) { /* ok */ }
        // 2. lang keys + text fits
        int keys = 0;
        for (String code : new String[]{"en_us", "es_es"}) keys += lang(code, data, bad);
        // 3. ordering / requirements / optional / pins on a small table
        logic(bad);
        // 4. (2.3.0: the pace grade fixed points are gone with the grade)
        // 5. flags and save round trip
        flags(world.getServer(), bad);
        // 6. rctmod absent -> skipped, end goal reachable
        rct(data, bad);
        // 7. HUD layout (pure)
        hud(bad);
        // 8. advancement + API fail-soft
        if (world.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "progress/legend")) == null)
            bad.add("advancement tcgshop:progress/legend missing");
        if (Progress.snapshot(null) != Progress.Snapshot.EMPTY) bad.add("snapshot(null) not EMPTY");
        Progress.hardModeActive(); // reflection on an optional part: never throws
        Progress.villageEventsActive();
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] progress FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + data.objectives().size() + " objectives in " + data.chapterCount() + " chapters, " + keys
                + " lang keys checked, rctmod " + (Progress.rctPresent() ? "present" : "absent: gym objectives skipped") + ")"
                : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    // ------------------------------------------------------------------ lang

    private static int lang(String code, Data data, List<String> bad) {
        JsonObject o;
        try (InputStream in = ProgressSelfTest.class.getResourceAsStream("/assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) { bad.add(code + " not found"); return 0; }
            o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            bad.add(code + ": " + e);
            return 0;
        }
        int n = 0;
        for (Objective ob : data.objectives()) {
            String p = "tcgshop.progress.obj." + ob.id();
            n += fit(o, code, p + ".title", 22, bad) + fit(o, code, p + ".sub", 34, bad) + fit(o, code, p + ".desc", 110, bad);
            if (o.has(p + ".desc") && !HudLayout.descFits(o.get(p + ".desc").getAsString().length())) bad.add(code + " " + p + ".desc does not fit the HUD");
            if (!o.has(p + ".details.1")) bad.add(code + " " + p + ".details.1 missing");
            for (int i = 1; i <= 4; i++) if (o.has(p + ".details." + i)) n++;
        }
        for (int c = 1; c <= data.chapterCount(); c++) n += fit(o, code, "tcgshop.progress.ch." + c, 26, bad) + fit(o, code, "tcgshop.progress.ch." + c + ".desc", 80, bad);
        for (String k : UI_KEYS) {
            if (!o.has(k)) bad.add(code + " " + k + " missing");
            else n++;
        }
        n += fit(o, code, "tcgshop.progress.assign_key", 40, bad);
        return n;
    }

    private static int fit(JsonObject o, String code, String key, int max, List<String> bad) {
        if (!o.has(key)) { bad.add(code + " " + key + " missing"); return 0; }
        String v = o.get(key).getAsString();
        if (v.isBlank()) bad.add(code + " " + key + " empty");
        if (v.length() > max) bad.add(code + " " + key + " " + v.length() + " > " + max + " chars");
        return 1;
    }

    // ------------------------------------------------------------------ logic

    private static final String SMALL = "{\"version\":1,\"chapters\":[{\"id\":1,\"key\":\"a\"},{\"id\":2,\"key\":\"b\"}],\"objectives\":["
            + "{\"id\":\"a1\",\"chapter\":1,\"metric\":\"m1\",\"target\":1,\"reward\":10},"
            + "{\"id\":\"a2\",\"chapter\":1,\"metric\":\"m2\",\"target\":5,\"reward\":20,\"requires\":[\"a1\"]},"
            + "{\"id\":\"aopt\",\"chapter\":1,\"metric\":\"m3\",\"target\":1,\"reward\":5,\"optional\":true},"
            + "{\"id\":\"askip\",\"chapter\":1,\"metric\":\"m4\",\"target\":1,\"reward\":5,\"needs\":\"mod:nope\"},"
            + "{\"id\":\"b1\",\"chapter\":2,\"metric\":\"m5\",\"target\":1,\"reward\":30}],"
            + "\"end_goal\":{\"id\":\"legend\",\"requires_chapters\":[1,2],\"reward\":100}}";

    private static void logic(List<String> bad) {
        Data t = Objectives.parse(SMALL);
        ProgressState.P d = new ProgressState.P();
        Predicate<Objective> skipped = o -> !o.needs().isEmpty();
        long[] m = new long[6]; // metric values m1..m5
        java.util.function.ToLongFunction<Objective> metric = o -> m[o.metric().charAt(1) - '0'];
        if (!"a1".equals(ProgressLogic.next(t, d, skipped))) bad.add("next != a1 at start");
        if (ProgressLogic.currentChapter(t, d, skipped) != 1) bad.add("chapter != 1 at start");
        m[2] = 5; // a2's metric is met but a1 is not done: a2 must wait
        ProgressLogic.Pass p = ProgressLogic.evaluate(t, d, skipped, metric);
        if (!p.completed().isEmpty()) bad.add("a2 completed before its requirement");
        m[5] = 1; // chapter 2 metric met while chapter 2 is locked
        p = ProgressLogic.evaluate(t, d, skipped, metric);
        if (d.done.contains("b1")) bad.add("objective of a locked chapter completed");
        // pin an open optional objective
        d.pinned = "aopt";
        if (!"aopt".equals(ProgressLogic.next(t, d, skipped))) bad.add("pin ignored");
        d.pinned = "b1"; // locked: falls back
        if (!"a1".equals(ProgressLogic.next(t, d, skipped))) bad.add("locked pin not ignored");
        d.pinned = "";
        m[1] = 1; // a1 then a2 in the same pass, chapter 1 complete (optional open, skipped counts), chapter 2 unlocked -> b1
        p = ProgressLogic.evaluate(t, d, skipped, metric);
        if (!d.done.containsAll(List.of("a1", "a2", "b1"))) bad.add("cascade failed: " + d.done);
        if (d.done.contains("aopt")) bad.add("optional completed without its metric");
        if (!p.chapters().containsAll(List.of(1, 2))) bad.add("chapters not completed: " + p.chapters());
        if (!p.endGoal()) bad.add("end goal not reached (optional blocked it?)");
        if (d.done.contains("askip")) bad.add("skipped objective stored as done");
        p = ProgressLogic.evaluate(t, d, skipped, metric);
        if (p.endGoal() || p.changed()) bad.add("second pass changed something (end goal twice?)");
        if (ProgressLogic.currentChapter(t, d, skipped) != 3) bad.add("chapter after the end != N+1");
        if (!"aopt".equals(ProgressLogic.next(t, d, skipped))) bad.add("free play next != the open optional");
        m[3] = 1;
        p = ProgressLogic.evaluate(t, d, skipped, metric);
        if (!d.done.contains("aopt") || p.endGoal()) bad.add("optional in free play");
        if (!ProgressLogic.next(t, d, skipped).isEmpty()) bad.add("next not empty when all done");
    }

    private static void flags(MinecraftServer server, List<String> bad) {
        ProgressState.P d = new ProgressState.P();
        d.flags.add("rctgym:kanto:kanto_brock");
        d.flags.add("vevent:win:pocket");
        d.done.add("open_starter");
        d.chapters.add(1);
        d.pinned = "get_phone";
        d.owed = 1234;
        d.lastRegion = "kanto";
        d.seeded = true;
        d.joinedDay = 3;
        d.lastDoneDay = 7;
        d.chapterNotified = 1;
        ProgressState.P r = ProgressState.read(ProgressState.write(d));
        if (!r.flags.equals(d.flags) || !r.done.equals(d.done) || !r.chapters.equals(d.chapters) || !r.pinned.equals(d.pinned)
                || r.owed != d.owed || !r.lastRegion.equals(d.lastRegion) || r.seeded != d.seeded || r.joinedDay != 3 || r.lastDoneDay != 7
                || r.chapterNotified != 1) bad.add("state NBT round trip");
        // live API on a fake (offline) player, then cleaned up
        UUID fake = UUID.nameUUIDFromBytes("tcgshop-progress-selftest".getBytes(StandardCharsets.UTF_8));
        ProgressState st = ProgressState.get(server);
        try {
            Progress.markOffline(server, fake, "rctgym:johto:johto_valerio");
            Progress.markOffline(server, fake, "rctgym:johto:johto_raffaello");
            Progress.markOffline(server, fake, "rctgym:johto:johto_raffaello"); // idempotent
            Progress.markOffline(server, fake, "rcthard:johto_valerio");
            if (!Progress.has(server, fake, "rcthard:johto_valerio")) bad.add("has() after markOffline");
            if (Progress.count(server, fake, "rctgym:johto:") != 2) bad.add("count rctgym:johto = " + Progress.count(server, fake, "rctgym:johto:"));
            if (Progress.count(server, fake, "rctgym:") != 2 || Progress.count(server, fake, "rcthard:") != 1) bad.add("count prefixes");
            if (!"johto".equals(st.player(fake).lastRegion)) bad.add("lastRegion not tracked");
            if (Progress.has(server, fake, "vevent:join")) bad.add("has() of an unset flag");
        } finally {
            st.reset(fake);
        }
        if (Progress.count(server, fake, "") != 0) bad.add("reset left flags");
    }

    private static void rct(Data data, List<String> bad) {
        boolean present = Progress.rctPresent();
        Predicate<Objective> skipped = o -> !ProgressMetrics.condition(o.needs(), null);
        int rctObjs = 0;
        for (Objective o : data.objectives()) {
            if (!o.metric().startsWith("rct_")) continue;
            rctObjs++;
            if (!o.metric().equals("rct_hard") && !"mod:rctmod".equals(o.needs())) bad.add(o.id() + " is a gym objective without needs mod:rctmod");
            if (o.metric().equals("rct_hard") && !o.optional()) bad.add(o.id() + " hard mode objective must be optional");
            if (!present && skipped.test(o) == false && !o.optional()) bad.add(o.id() + " not skipped without rctmod");
            if (present && "mod:rctmod".equals(o.needs()) && skipped.test(o)) bad.add(o.id() + " skipped although rctmod is present");
        }
        if (rctObjs < 6) bad.add("only " + rctObjs + " Cobbleverse gym objectives");
        // a player who did everything that is not skipped reaches the end goal
        ProgressState.P d = new ProgressState.P();
        Predicate<Objective> all = o -> !o.needs().isEmpty() && !ProgressMetrics.condition(o.needs(), null);
        ProgressLogic.Pass p = ProgressLogic.evaluate(data, d, all, o -> Long.MAX_VALUE);
        if (!p.endGoal()) bad.add("end goal unreachable with every metric maxed");
        if (!present) {
            ProgressState.P d2 = new ProgressState.P();
            ProgressLogic.evaluate(data, d2, all, o -> o.metric().startsWith("rct_") ? 0 : Long.MAX_VALUE);
            if (!ProgressLogic.endReached(data, d2)) bad.add("end goal blocked by gym objectives without rctmod");
        }
    }

    private static void hud(List<String> bad) {
        int[][] windows = {{854, 480}, {1280, 720}, {1366, 768}, {1920, 1080}, {2560, 1440}, {640, 480}};
        int worst = HudLayout.bodyHeight(1, 2, HudLayout.DESC_LINES_SMALL, true, true, true);
        for (int[] win : windows) {
            for (int gui = 1; gui <= 4; gui++) {
                int gw = win[0] / gui, gh = win[1] / gui;
                if (gw < 320 || gh < 240) continue; // Minecraft never picks a GUI scale this large for that window
                for (double hs : new double[]{0.5, 1.0, 1.5}) {
                    int sw = HudLayout.units(gw, hs), sh = HudLayout.units(gh, hs);
                    if (sw < HudLayout.W) continue; // a 1.5 HUD scale on a tiny GUI is the user's choice; clamped at x = 0
                    int x = HudLayout.x(sw, HudLayout.TOP_LEFT, HudLayout.MARGIN), y = HudLayout.y(sh, HudLayout.TOP_LEFT, HudLayout.MARGIN, worst);
                    if (x < 0 || x + HudLayout.W > sw) bad.add("HUD x out of screen at " + win[0] + "x" + win[1] + " gui " + gui + " hud " + hs);
                    if (x != HudLayout.MARGIN || y != HudLayout.MARGIN) bad.add("default position != top-left 4,4");
                    for (int an = 0; an < 4; an++) { // 2.2.1: every corner, round trip through toAnchor, stays on screen
                        int ax = HudLayout.x(sw, an, 10), ay = HudLayout.y(sh, an, 10, worst);
                        if (ax < 0 || ax + HudLayout.W > sw || ay < 0 || (ay + worst > sh && worst <= sh)) bad.add("anchor " + an + " off screen");
                        int[] r = HudLayout.toAnchor(ax, ay, worst, sw, sh);
                        if (HudLayout.x(sw, r[0], r[1]) != ax || HudLayout.y(sh, r[0], r[2], worst) != ay) bad.add("anchor round trip " + an);
                    }
                    if (hs <= 1.0 && y + worst > sh) bad.add("HUD body taller than the screen at " + win[0] + "x" + win[1] + " gui " + gui);
                    int room = HudLayout.detailsRoom(sh, y, worst);
                    if (room < 0) bad.add("negative details room");
                }
            }
        }
        if (HudLayout.x(200, HudLayout.TOP_LEFT, 500) != 30) bad.add("configured x not clamped");
        if (HudLayout.snap(7, 170, 400) != HudLayout.MARGIN || HudLayout.snap(222, 170, 400) != 226 || HudLayout.snap(100, 170, 400) != 100) bad.add("HUD snap");
        if (HudLayout.bgAlpha(45) != 115 || HudLayout.bgAlpha(0) != 0 || HudLayout.bgAlpha(100) != 255) bad.add("HUD opacity alpha");
        if (HudLayout.CONTENT + HudLayout.PAD_L + HudLayout.PAD_R != HudLayout.W) bad.add("HUD paddings");
        if (HudLayout.fill(5, 10, 100) != 50 || HudLayout.fill(20, 10, 100) != 100 || HudLayout.fill(-3, 10, 100) != 0) bad.add("bar fill");
        if (!HudLayout.descFits(110) || HudLayout.descFits(400)) bad.add("descFits bounds");
    }
}
