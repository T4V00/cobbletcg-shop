package dev.tcgshop.client.phone.home;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * 2.0.0: selftest "phone_layout". Pure (PhoneLayout / IconSpec only, no client classes), so it runs on the server:
 * migration from missing / old / garbage JSON, unknown keys dropped, a removed app stays removed, dock and named folders
 * preserved, edit operations, JSON round trip. 2.4.0: default tree, subfolders, version 1 -> 2, fixed apps, locked page.
 */
public final class PhoneLayoutSelfTest {
    private PhoneLayoutSelfTest() {}

    /** Not TcgShop's: the test also runs in plain java, without starting the mod. */
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("tcgshop");
    private static int ok, fail;

    public static String run(ServerLevel world, BlockPos base) {
        ok = 0;
        fail = 0;
        List<String> reg = List.of("market", "prices", "shop", "collection", "messages", "stats", "loans", "ranking", "tourney", "empire",
                "park", "gyms", "titles", "grade", "league", "advancements", "sell", "displays", "friends", "calls", "info", "upgrades", "settings");
        try {
            // 1. missing file: the default tree
            PhoneLayout l = PhoneLayout.migrate(null, reg);
            check("missing: default dock", l.dock.equals(PhoneLayout.DEFAULT_DOCK));
            check("missing: page 0 has 12 slots", l.pages.get(0).size() == PhoneLayout.PAGE0_SLOTS);
            check("missing: one tidy page", l.pages.size() == 1 && l.pages.get(0).stream().filter(x -> !x.isEmpty()).count() <= 8);
            check("missing: every app placed once", placedOnce(l, reg));
            check("missing: fixed apps on page 0 or in the dock", fixedOk(l));
            check("missing: defaults", l.labels && l.haptics && !l.clock24 && !l.dataSaver && l.notify("social"));
            check("missing: subfolder", l.parentOf("growth") != null && l.parentOf("growth").equals("business") && l.folders.get("growth").apps.contains("empire"));
            check("missing: no unknown default folder", !l.folders.containsKey(PhoneLayout.MORE));

            // 2. garbage: never throws, never loses an app
            for (String g : new String[]{"{}", "{\"pages\":5}", "{\"pages\":[1,null,[5,{}]],\"dock\":\"x\",\"folders\":[],\"icons\":3}",
                    "{\"pages\":[[\"folder:nope\",\"folder:\",\"market\",\"market\"]],\"dock\":[\"market\",\"market\"]}",
                    "{\"pages\":[[]],\"folders\":{\"BAD ID\":{\"apps\":[\"stats\"]},\"f1\":\"x\"},\"notify\":{\"shop\":\"maybe\"}}",
                    "{\"v\":2,\"pages\":[1,null,[5,{}]],\"dock\":\"x\",\"folders\":[],\"locked\":{},\"lockedFrom\":[],\"lockedSort\":\"q\",\"removed\":7,\"fresh\":null}",
                    "{\"v\":\"two\",\"pages\":[]}", "{\"v\":2,\"pages\":[]}",
                    // folders that hold themselves, each other, or go too deep
                    "{\"v\":2,\"pages\":[[\"folder:a\"]],\"folders\":{\"a\":{\"apps\":[\"folder:a\",\"folder:b\",\"stats\"]},\"b\":{\"apps\":[\"folder:a\",\"folder:c\",\"loans\"]},\"c\":{\"apps\":[\"gyms\"]}}}",
                    // fixed apps where they may not be, and one app everywhere
                    "{\"v\":2,\"pages\":[[],[\"market\",\"calls\"]],\"dock\":[\"stats\"],\"removed\":[\"shop\",\"stats\"],\"locked\":[\"messages\",\"stats\"],\"folders\":{\"x\":{\"apps\":[\"collection\"]}}}"}) {
                PhoneLayout gl = PhoneLayout.migrate(JsonParser.parseString(g).getAsJsonObject(), reg);
                check("garbage " + g + ": valid", valid(gl, reg) && placedOnce(gl, reg) && fixedOk(gl));
            }

            // 3. version 1 -> 2: dock and named folders kept, unnamed ones and loose apps follow the default tree
            JsonObject old = JsonParser.parseString("{\"v\":1,\"pages\":[[\"stats\",\"zzz_removed_app\",\"market\",\"folder:f1\",\"folder:f2\"]],\"dock\":[\"shop\",\"ghost\",\"gyms\",\"prof_call\"],\"labels\":false,"
                    + "\"folders\":{\"f1\":{\"name\":\"Mine\",\"apps\":[\"loans\",\"prices\",\"furniture\",\"messages\"]},\"f2\":{\"name\":\"\",\"apps\":[\"titles\",\"grade\"]}},"
                    + "\"icons\":{\"furncall\":{\"icon\":\"glyph:star\",\"bg\":\"\",\"shape\":\"circle\"}}}").getAsJsonObject();
            PhoneLayout ol = PhoneLayout.migrate(old, reg);
            check("old: unknown key dropped", !ol.placed().contains("zzz_removed_app") && !ol.placed().contains("furniture"));
            check("old: dock kept, unknown emptied, old call app = Calls", ol.dock.equals(List.of("shop", "", "gyms", "calls")));
            check("old: every app placed", placedOnce(ol, reg) && fixedOk(ol));
            check("old: labels option kept", !ol.labels);
            check("old: named folder kept", ol.folders.values().stream().anyMatch(x -> x.name.equals("Mine") && x.apps.equals(List.of("loans", "prices"))));
            check("old: unnamed folder gone", ol.folders.values().stream().noneMatch(x -> x.apps.equals(List.of("titles", "grade"))));
            check("old: icon follows the merged app", ol.icons.containsKey("calls") && !ol.icons.containsKey("furncall"));
            check("old: only once", PhoneLayout.migrate(ol.toJson(), reg).toJson().equals(ol.toJson()));
            PhoneLayout od = PhoneLayout.migrate(JsonParser.parseString("{\"pages\":[[]],\"dock\":[\"market\",\"shop\",\"collection\",\"prices\"]}").getAsJsonObject(), reg);
            check("old: untouched dock becomes the new one", od.dock.equals(PhoneLayout.DEFAULT_DOCK));

            // 4. a new app goes to its default folder, an unknown one to "more"; a removed app stays removed
            List<String> reg2 = new ArrayList<>(reg);
            reg2.add("trade");
            reg2.add("addon_x");
            PhoneLayout nl = PhoneLayout.migrate(PhoneLayout.migrate(null, reg).toJson(), reg2);
            check("new app in its folder", nl.leaves("cards").contains("trade") && nl.parentOf("swaps") != null);
            check("unknown app in More", nl.leaves(PhoneLayout.MORE).contains("addon_x") && placedOnce(nl, reg2));
            check("remove", nl.remove(nl.find("stats")) && nl.removed.contains("stats"));
            check("fixed app cannot be removed", !nl.remove(nl.find("calls")) && !nl.remove(nl.find("market")));
            PhoneLayout rl = PhoneLayout.migrate(nl.toJson(), reg2);
            check("removed app stays removed", !rl.placed().contains("stats") && rl.removed.contains("stats"));
            rl.placeDefault("stats");
            check("added back to its folder", rl.leaves("business").contains("stats") && !rl.removed.contains("stats") && placedOnce(rl, reg2));

            // 5. many unknown apps: nothing is lost when folders and pages fill up
            List<String> many = new ArrayList<>(PhoneLayout.FIXED);
            for (int i = 0; i < 60; i++) many.add("app" + i);
            PhoneLayout ml = PhoneLayout.migrate(null, many);
            check("many apps", placedOnce(ml, many) && fixedOk(ml) && valid(ml, many) && ml.leaves(PhoneLayout.MORE).size() == PhoneLayout.FOLDER_MAX);
            StringBuilder over = new StringBuilder("{\"v\":2,\"pages\":[[");
            for (int i = 0; i < 14; i++) over.append(i > 0 ? "," : "").append("\"app").append(i).append('"');
            PhoneLayout ovl = PhoneLayout.migrate(JsonParser.parseString(over + "]]}").getAsJsonObject(), many);
            check("page 0 full of others: fixed apps still get in", placedOnce(ovl, many) && fixedOk(ovl));

            // 6. edits
            PhoneLayout e = PhoneLayout.migrate(null, reg);
            PhoneLayout.Loc dst = PhoneLayout.Loc.page(0, 10), dst2 = PhoneLayout.Loc.page(0, 11);
            check("out of a folder", e.move(e.find("stats"), dst) && e.get(dst).equals("stats") && !e.leaves("business").contains("stats"));
            check("out of a subfolder", e.move(e.find("park"), dst2) && e.get(dst2).equals("park"));
            check("merge two apps -> folder", e.merge(dst, dst2) && PhoneLayout.isFolder(e.get(dst2)) && e.get(dst).isEmpty());
            String fid = PhoneLayout.folderId(e.get(dst2));
            check("folder holds both", e.folders.get(fid).apps.equals(List.of("park", "stats")));
            check("folder cannot go into the dock", !e.move(dst2, PhoneLayout.Loc.dock(0)));
            check("folder into a folder = subfolder", e.merge(dst2, e.find("folder:people")) && "people".equals(e.parentOf(fid)) && e.leaves("people").contains("park"));
            check("only one level", !e.canEnter("folder:people", "business") && !e.merge(e.find("folder:people"), e.find("folder:cards")) && !e.canEnter("folder:growth", fid));
            check("a folder never enters itself", !e.canEnter("folder:" + fid, fid));
            check("app into a subfolder", e.move(e.find("titles"), PhoneLayout.Loc.folder(fid, 0)) && e.folders.get(fid).apps.get(0).equals("titles"));
            check("reorder in a folder", e.move(PhoneLayout.Loc.folder(fid, 0), PhoneLayout.Loc.folder(fid, 2)) && e.folders.get(fid).apps.equals(List.of("park", "stats", "titles")));
            check("subfolder back to a page", e.move(e.find("folder:" + fid), dst) && e.parentOf(fid) == null && e.get(dst).equals("folder:" + fid));
            e.move(PhoneLayout.Loc.folder(fid, 0), PhoneLayout.Loc.page(0, 9));
            e.move(PhoneLayout.Loc.folder(fid, 0), dst2);
            check("one-app folder collapses", !e.folders.containsKey(fid) && e.get(dst).equals("titles"));
            check("merge inside a folder = subfolder", e.merge(e.find("gyms"), e.find("league")) && e.parentOf(PhoneLayout.folderId(e.get(e.find(slotOf(e, "gyms"))))) != null);
            e.renameFolder("cards", "  My §cards that have a long name ");
            check("rename is clipped", e.folders.get("cards").name.length() <= PhoneLayout.NAME_MAX && !e.folders.get("cards").name.contains("§"));
            // fixed apps
            check("fixed: rearranged on page 0", e.move(e.find("calls"), PhoneLayout.Loc.page(0, 8)) && e.get(PhoneLayout.Loc.page(0, 8)).equals("calls"));
            check("fixed: dock swap", e.move(PhoneLayout.Loc.dock(0), PhoneLayout.Loc.page(0, 8)) && e.dock.get(0).equals("calls"));
            e.addPage();
            check("fixed: not to page 1", !e.move(e.find("calls"), PhoneLayout.Loc.page(1, 0)) && !e.move(e.find("market"), PhoneLayout.Loc.page(1, 0)));
            check("other apps go to page 1", e.move(e.find("titles"), PhoneLayout.Loc.page(1, 0)));
            check("fixed: no swap out of page 0", !e.move(PhoneLayout.Loc.page(1, 0), e.find("market")));
            check("fixed: not into folders", !e.merge(e.find("market"), e.find("folder:people")) && !e.canEnter("market", "people") && !e.canMerge(e.find("titles"), e.find("market")));
            check("after edits every app once", placedOnce(e, reg) && fixedOk(e) && valid(e, reg));
            PhoneLayout full = PhoneLayout.migrate(null, many);
            check("folder max 9", !full.move(full.find("app30"), PhoneLayout.Loc.folder(PhoneLayout.MORE, 9)) && full.leaves(PhoneLayout.MORE).size() == PhoneLayout.FOLDER_MAX);

            // 6b. locked page
            PhoneLayout k = PhoneLayout.migrate(null, reg);
            JsonObject clean = k.toJson();
            Set<String> locks = new java.util.LinkedHashSet<>(List.of("grade", "displays", "empire", "park"));
            check("locks applied", k.applyLocks(locks, false) && k.locked.equals(List.of("grade", "displays", "empire", "park")) && !k.placed().contains("grade"));
            check("locks: nothing twice", !k.applyLocks(locks, true));
            check("fixed apps never lock", !k.applyLocks(new java.util.LinkedHashSet<>(List.of("grade", "displays", "empire", "park", "market")), true) && fixedOk(k));
            PhoneLayout kb = PhoneLayout.migrate(k.toJson(), reg);
            check("locks: round trip", kb.toJson().equals(k.toJson()) && !kb.placed().contains("grade"));
            check("locks: placed or locked, once", placedOnce(kb, reg));
            kb.applyLocks(Set.of(), false);
            check("another world without locks: exactly as before, no news", kb.toJson().equals(clean));
            java.util.Map<String, Double> near = java.util.Map.of("grade", 0.2, "displays", 0.9, "empire", 0.1, "park", 0.9);
            check("sort: nearest first (stable)", k.lockedSort == PhoneLayout.SORT_NEAR && k.lockedView(near::get, x -> x).equals(List.of("displays", "park", "grade", "empire")));
            k.lockedSort = PhoneLayout.SORT_NAME;
            check("sort: name", k.lockedView(near::get, x -> x).equals(List.of("displays", "empire", "grade", "park")));
            check("move a row: own order", k.moveLocked(k.lockedView(near::get, x -> x), "grade", -1) && k.lockedSort == PhoneLayout.SORT_OWN
                    && k.lockedView(near::get, x -> x).equals(List.of("displays", "grade", "empire", "park")));
            check("move past the end", !k.moveLocked(k.lockedView(near::get, x -> x), "park", 1));
            locks.remove("grade");
            check("unlocked while playing: in its folder with a dot", k.applyLocks(locks, true) && k.leaves("cards").contains("grade") && k.isFresh("grade") && k.isFresh("folder:cards") && !k.isFresh("folder:people"));
            check("dot survives a restart", PhoneLayout.migrate(k.toJson(), reg).isFresh("grade"));
            k.applyLocks(Set.of(), true);
            check("all unlocked", k.locked.isEmpty() && placedOnce(k, reg) && "business".equals(k.parentOf("growth")));

            // 7. icons and round trip
            e.setIcon("market", new IconSpec("mon:pikachu:shiny", "grad:#112233:#445566", "circle"));
            e.setIcon("shop", new IconSpec("item:minecraft:name_tag", "#ABCDEF", "square"));
            e.setIcon("grade", new IconSpec("javascript:x", "#12", "blob"));
            e.renameFolder("nope", "x");
            e.notify.put("shop", false);
            e.clock24 = true;
            JsonObject j1 = e.toJson();
            PhoneLayout back = PhoneLayout.migrate(j1, reg);
            check("round trip equal", back.toJson().equals(j1));
            check("bad icon dropped", !back.icons.containsKey("grade"));
            check("icon kept", back.icon("market").monShiny() && back.icon("market").monSpecies().equals("pikachu") && back.icon("market").bgBottom(0) == 0xFF445566);
            check("icon spec validation", !IconSpec.validIcon("item:Bad Id") && IconSpec.validBg("grad:#000000:#FFFFFF") && !IconSpec.validBg("grad:#000000"));
            JsonObject withUnknownIcon = j1.deepCopy();
            withUnknownIcon.getAsJsonObject("icons").add("ghost", new IconSpec("glyph:star", "", "circle").toJson());
            check("icon of an unknown app dropped", !PhoneLayout.migrate(withUnknownIcon, reg).icons.containsKey("ghost"));
        } catch (RuntimeException ex) {
            fail++;
            LOG.error("[selftest] phone_layout FAIL: exception", ex);
        }
        return (fail == 0 ? "OK " : "FAIL ") + ok + "/" + (ok + fail);
    }

    private static void check(String what, boolean cond) {
        if (cond) ok++;
        else {
            fail++;
            LOG.error("[selftest] phone_layout FAIL: {}", what);
        }
    }

    /** The folder slot an app is in ("" = none). */
    private static String slotOf(PhoneLayout l, String key) {
        for (var f : l.folders.entrySet()) if (f.getValue().apps.contains(key)) return "folder:" + f.getKey();
        return "";
    }

    /** 2.4.0: every fixed app is on page 0 or in the dock. */
    private static boolean fixedOk(PhoneLayout l) {
        for (String k : PhoneLayout.FIXED) if (!l.dock.contains(k) && !l.pages.get(0).contains(k)) return false;
        return true;
    }

    /** Every registry key exactly once across dock, pages, folders, subfolders and the locked page. */
    private static boolean placedOnce(PhoneLayout l, List<String> reg) {
        List<String> all = new ArrayList<>(l.dock);
        for (List<String> p : l.pages) for (String s : p) {
            if (PhoneLayout.isFolder(s)) all.addAll(l.leaves(PhoneLayout.folderId(s)));
            else all.add(s);
        }
        all.addAll(l.locked);
        all.removeIf(String::isEmpty);
        Set<String> seen = new HashSet<>();
        for (String s : all) if (!seen.add(s) || !reg.contains(s)) return false;
        return seen.size() == reg.size();
    }

    private static boolean valid(PhoneLayout l, List<String> reg) {
        if (l.dock.size() != PhoneLayout.DOCK || l.pages.isEmpty()) return false;
        for (int p = 0; p < l.pages.size(); p++) {
            if (l.pages.get(p).size() != PhoneLayout.capacity(p)) return false;
            for (String s : l.pages.get(p)) if (!s.isEmpty() && !(PhoneLayout.isFolder(s) ? l.folders.containsKey(PhoneLayout.folderId(s)) : reg.contains(s))) return false;
        }
        for (var f : l.folders.entrySet()) { // subfolders: one level, no missing ones
            if (f.getValue().apps.isEmpty() || f.getValue().apps.size() > PhoneLayout.FOLDER_MAX) return false;
            for (String s : f.getValue().apps) if (PhoneLayout.isFolder(s) && (!l.folders.containsKey(PhoneLayout.folderId(s)) || l.parentOf(f.getKey()) != null)) return false;
        }
        return true;
    }
}
