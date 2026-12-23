package dev.tcgshop.compat.rct;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 2.2.0 selftest "rct_hard_gyms". Passes without rctmod, Cobblemon or mega_showdown:
 * the 32-row leader table (ids, regions, order 1..8, rising caps, badges), every data/tcgshop/rct_hard team file
 * (6 Pokémon at the cap, EVs, moves, doubles, mega/Z/tera ids, exact gimmick budget, Z not on the mega), the leader card
 * item (registered, 32 model overrides, components, custom_model_data), the lang keys, HardRewards NBT round trip,
 * once-per-leader pay and owed money (pure), and "rctmod absent -> inactive, apply is a no-op". With rctmod present it
 * also applies Hard Mode ON (doubles, level caps unchanged) and OFF (originals restored) and puts the config back.
 */
public final class RctHardSelfTest {
    private RctHardSelfTest() {}

    private static final Map<String, Integer> CAPS = Map.ofEntries(
            Map.entry("kanto_brock", 20), Map.entry("kanto_misty", 25), Map.entry("kanto_ltsurge", 35), Map.entry("kanto_erika", 40),
            Map.entry("kanto_koga", 50), Map.entry("kanto_sabrina", 55), Map.entry("kanto_blaine", 60), Map.entry("kanto_giovanni", 70),
            Map.entry("johto_valerio", 20), Map.entry("johto_raffaello", 30), Map.entry("johto_chiara", 35), Map.entry("johto_angelo", 45),
            Map.entry("johto_furio", 50), Map.entry("johto_jasmine", 60), Map.entry("johto_alfredo", 65), Map.entry("johto_sandra", 70),
            Map.entry("hoenn_petra", 21), Map.entry("hoenn_rudi", 30), Map.entry("hoenn_walter", 36), Map.entry("hoenn_fiammetta", 42),
            Map.entry("hoenn_norman", 50), Map.entry("hoenn_alice", 56), Map.entry("hoenn_tell", 62), Map.entry("hoenn_adriano", 70),
            Map.entry("sinnoh_pedro", 30), Map.entry("sinnoh_gardenia", 36), Map.entry("sinnoh_marzia", 43), Map.entry("sinnoh_omar", 49),
            Map.entry("sinnoh_fannie", 55), Map.entry("sinnoh_ferruccio", 60), Map.entry("sinnoh_bianca", 67), Map.entry("sinnoh_corrado", 75));

    public static String run(ServerLevel world, BlockPos base) {
        MinecraftServer server = world.getServer();
        List<String> bad = new ArrayList<>();
        int mons = 0, megas = 0, zs = 0, teras = 0;

        // 1. the table
        List<RctGyms.Leader> ls = RctGyms.leaders();
        if (ls.size() != 32) bad.add("table has " + ls.size() + " leaders");
        Set<String> ids = new HashSet<>();
        Map<String, Integer> lastOrder = new HashMap<>(), lastCap = new HashMap<>();
        for (int i = 0; i < ls.size(); i++) {
            RctGyms.Leader l = ls.get(i);
            if (!ids.add(l.trainerId())) bad.add("duplicate id " + l.trainerId());
            if (!l.trainerId().startsWith(l.region() + "_")) bad.add(l.trainerId() + " region " + l.region());
            int prev = lastOrder.getOrDefault(l.region(), 0);
            if (l.order() != prev + 1) bad.add(l.trainerId() + " order " + l.order() + " after " + prev);
            lastOrder.put(l.region(), l.order());
            if (l.levelCap() <= lastCap.getOrDefault(l.region(), 0)) bad.add(l.trainerId() + " cap not rising");
            lastCap.put(l.region(), l.levelCap());
            if (!Integer.valueOf(l.levelCap()).equals(CAPS.get(l.trainerId()))) bad.add(l.trainerId() + " cap " + l.levelCap());
            if (!l.badgeItem().startsWith("cobbleversebadges:" + l.region() + "_") || !l.badgeItem().endsWith("_badge"))
                bad.add(l.trainerId() + " badge " + l.badgeItem());
            if (l.index() != i + 1 || RctGyms.byIndex(i + 1) != l || RctGyms.byId(l.trainerId()) != l) bad.add(l.trainerId() + " index");
        }
        for (String r : List.of("kanto", "johto", "hoenn", "sinnoh")) if (lastOrder.getOrDefault(r, 0) != 8) bad.add(r + " has " + lastOrder.get(r) + " gyms");

        // 2. the team files (from the server resources = what HardTeams reads)
        for (RctGyms.Leader l : ls) {
            JsonObject t = HardTeams.read(server, l.trainerId());
            if (t == null) {
                bad.add("missing data/tcgshop/rct_hard/" + l.trainerId() + ".json");
                continue;
            }
            for (String p : HardTeams.validate(t, l)) bad.add(l.trainerId() + ": " + p);
            HardTeams.Gimmicks g = HardTeams.gimmicks(t);
            megas += g.megas();
            zs += g.zs();
            teras += g.teras();
            int cap = l.levelCap();
            boolean exact = cap <= 25 ? g.megas() + g.zs() + g.teras() == 0
                    : cap <= 45 ? g.megas() + g.zs() + g.teras() == 1
                    : cap <= 60 ? g.megas() == 1 && g.teras() == 1 && g.zs() == 0
                    : g.megas() == 1 && g.teras() == 1 && g.zs() == 1;
            if (!exact) bad.add(l.trainerId() + " gimmicks " + g + " for cap " + cap);
            for (JsonObject mon : HardTeams.mons(t)) {
                mons++;
                String sp = HardTeams.str(mon, "species");
                int ev = 0;
                for (Map.Entry<String, JsonElement> e : mon.getAsJsonObject("evs").entrySet()) ev += e.getValue().getAsInt();
                if (ev < 500) bad.add(l.trainerId() + " " + sp + " EVs not invested (" + ev + ")");
                List<String> items = HardTeams.items(mon);
                for (String it : items) {
                    if (it.startsWith("mega_showdown:") && !HardTeams.isMegaStone(it) && !HardTeams.isZCrystal(it))
                        bad.add(l.trainerId() + " unknown mega_showdown item " + it);
                    if (HardTeams.isMegaStone(it) && HardTeams.isZCrystal(it)) bad.add("item both mega and Z " + it);
                }
                if (items.stream().anyMatch(HardTeams::isMegaStone) && items.stream().anyMatch(HardTeams::isZCrystal))
                    bad.add(l.trainerId() + " " + sp + " holds a mega stone and a Z-crystal");
                JsonArray moves = mon.getAsJsonArray("moveset");
                if (HardTeams.tera(mon) == null)
                    for (JsonElement m : moves) if ("terablast".equals(m.getAsString())) bad.add(l.trainerId() + " " + sp + " Tera Blast without tera");
            }
            if (!t.has("ai") || !t.getAsJsonObject("ai").has("data")) bad.add(l.trainerId() + " no AI block");
        }
        // pure budget rule
        if (HardTeams.budgetOk(20, new HardTeams.Gimmicks(1, 0, 0))) bad.add("budget allows a mega at cap 20");
        if (HardTeams.budgetOk(40, new HardTeams.Gimmicks(1, 0, 1))) bad.add("budget allows 2 gimmicks at cap 40");
        if (HardTeams.budgetOk(55, new HardTeams.Gimmicks(1, 1, 1))) bad.add("budget allows a Z at cap 55");
        if (!HardTeams.budgetOk(70, new HardTeams.Gimmicks(1, 1, 1))) bad.add("budget refuses mega+tera+Z at cap 70");
        // mega_showdown fallback keeps the item clause
        JsonObject probe = HardTeams.read(server, "kanto_giovanni");
        if (probe != null) {
            HardTeams.stripMegaShowdown(probe);
            if (HardTeams.gimmicks(probe).megas() + HardTeams.gimmicks(probe).zs() != 0) bad.add("mega_showdown strip left gimmick items");
            if (!HardTeams.validate(probe, RctGyms.byId("kanto_giovanni")).isEmpty()) bad.add("stripped team invalid: " + HardTeams.validate(probe, RctGyms.byId("kanto_giovanni")));
        }

        // 3. the card item
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(RctItems.GYM_LEADER_CARD);
        if (!ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "gym_leader_card").equals(key)) bad.add("card item id " + key);
        for (RctGyms.Leader l : ls) {
            ItemStack st = RctItems.card(l, "Tester", 12, true);
            CustomModelData cmd = st.get(DataComponents.CUSTOM_MODEL_DATA);
            if (cmd == null || cmd.value() != l.index()) bad.add(l.trainerId() + " custom_model_data");
            if (RctItems.leaderOf(st) != l) bad.add(l.trainerId() + " leaderOf");
            CompoundTag meta = st.get(RctItems.GYM_LEADER_META);
            if (meta == null || !"Tester".equals(meta.getString("player")) || meta.getLong("day") != 12 || !meta.getBoolean("hard"))
                bad.add(l.trainerId() + " card meta");
            if (st.getMaxStackSize() != 1) bad.add("card stacks");
        }
        if (RctItems.creativeStacks().size() != 32) bad.add("creative stacks " + RctItems.creativeStacks().size());
        int overrides = overrides(bad);

        // 4. lang (en_us + es_es): every leader name/title/dialog + the message keys
        int langKeys = lang("en_us", bad) + lang("es_es", bad);

        // 5. HardRewards: once per leader, owed money, NBT round trip (pure)
        HardRewards r = new HardRewards();
        UUID a = UUID.fromString("00000000-0000-0000-0000-0000000000a1"), b = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
        if (!r.claim(a, "kanto_brock")) bad.add("first claim refused");
        if (r.claim(a, "kanto_brock")) bad.add("second claim paid again");
        if (!r.claim(b, "kanto_brock")) bad.add("another player refused");
        r.claim(a, "sinnoh_corrado");
        r.claim(a, "not_a_leader");
        if (r.count(a) != 2) bad.add("count " + r.count(a));
        r.addOwed(a, 50_000);
        r.addOwed(a, 50_000);
        r.addOwed(b, -5);
        HardRewards back = HardRewards.read(r.write(new CompoundTag()));
        if (!back.claimed(a, "kanto_brock") || !back.claimed(a, "sinnoh_corrado") || !back.claimed(b, "kanto_brock") || back.claimed(b, "sinnoh_corrado"))
            bad.add("NBT round trip (paid)");
        if (back.peekOwed(a) != 100_000 || back.peekOwed(b) != 0) bad.add("NBT round trip (owed " + back.peekOwed(a) + ")");
        if (back.takeOwed(a) != 100_000 || back.takeOwed(a) != 0) bad.add("owed not paid exactly once");

        // 6. without rctmod: inactive, apply is a no-op; with rctmod: ON = doubles at the same caps, OFF = originals
        String rct;
        if (!Platform.INSTANCE.isModLoaded("rctmod")) {
            if (RctGyms.available() || RctGyms.hardModeOn()) bad.add("available without rctmod");
            try {
                if (!HardGyms.tryApply(server)) bad.add("apply without rctmod not a no-op");
            } catch (Throwable t) {
                bad.add("apply without rctmod threw " + t);
            }
            if (HardGyms.patchedCount() != 0) bad.add("patched without rctmod");
            if (!RctGyms.defeated(null).isEmpty()) bad.add("defeated() without rctmod");
            rct = "rctmod absent: inactive";
        } else if (!RctGyms.available()) {
            rct = "rctmod present but API changed: inactive (" + RctReflect.failure() + ")";
        } else {
            rct = liveApply(server, bad);
        }

        for (String s : bad) TcgShop.LOGGER.warn("[selftest] rct_hard_gyms FAIL: {}", s);
        String summary = ls.size() + " leaders, " + mons + " Pokemon, " + megas + " megas / " + teras + " teras / " + zs + " Z, "
                + overrides + " card overrides, " + langKeys + " lang keys; " + rct;
        return bad.isEmpty() ? "OK (" + summary + ")" : "FAIL (" + bad.size() + "): " + String.join("; ", bad.subList(0, Math.min(12, bad.size())));
    }

    private static String liveApply(MinecraftServer server, List<String> bad) {
        Object mgr = RctReflect.trainerManager();
        if (mgr == null || RctReflect.isLoading(mgr) || RctReflect.mobData(mgr, "kanto_brock") == null)
            return "rctmod present, trainers not loaded yet: live check skipped";
        boolean was = HardGymsConfig.INSTANCE.enabled;
        try {
            HardGyms.apply(server, mgr, true);
            int ok = 0;
            for (RctGyms.Leader l : RctGyms.leaders()) {
                if (HardGymsConfig.INSTANCE.excluded(l.trainerId()) || HardGyms.failed().containsKey(l.trainerId())) continue;
                Object data = RctReflect.mobData(mgr, l.trainerId());
                if (data == null) continue;
                Object team = RctReflect.team(data);
                if (!HardTeams.FORMAT.equals(RctReflect.battleFormat(team))) bad.add(l.trainerId() + " not doubles when ON");
                else if (RctReflect.maxLevel(team) != l.levelCap()) bad.add(l.trainerId() + " level cap moved when ON");
                else ok++;
                if (HardGymsConfig.INSTANCE.allowRematchAfterNormalWin && RctReflect.maxDefeats(data) < 2) bad.add(l.trainerId() + " no rematch");
            }
            HardGyms.apply(server, mgr, false);
            int restored = 0;
            for (RctGyms.Leader l : RctGyms.leaders()) {
                Object data = RctReflect.mobData(mgr, l.trainerId());
                if (data == null) continue;
                Object team = RctReflect.team(data);
                if (RctReflect.maxLevel(team) != l.levelCap()) bad.add(l.trainerId() + " original level changed after OFF");
                if (HardGyms.patched().contains(l.trainerId())) bad.add(l.trainerId() + " still patched after OFF");
                else restored++;
            }
            return "rctmod live: " + ok + " leaders ON in doubles, " + restored + " restored OFF"
                    + (HardGyms.failed().isEmpty() ? "" : ", skipped " + HardGyms.failed().keySet());
        } catch (Throwable t) {
            bad.add("live apply threw " + t);
            return "rctmod live check failed";
        } finally {
            HardGymsConfig.INSTANCE.enabled = was;
            HardGyms.apply(server, mgr, was);
        }
    }

    private static int overrides(List<String> bad) {
        try (InputStream in = RctHardSelfTest.class.getResourceAsStream("/assets/tcgshop/models/item/gym_leader_card.json")) {
            if (in == null) {
                bad.add("gym_leader_card model missing");
                return 0;
            }
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray ov = o.getAsJsonArray("overrides");
            int n = 0;
            for (JsonElement e : ov) {
                JsonObject x = e.getAsJsonObject();
                int cmd = x.getAsJsonObject("predicate").get("custom_model_data").getAsInt();
                RctGyms.Leader l = RctGyms.byIndex(cmd);
                String model = x.get("model").getAsString();
                if (l == null || !model.equals("tcgshop:item/leader_cards/" + l.trainerId())) bad.add("override " + cmd + " -> " + model);
                else n++;
            }
            if (n != 32) bad.add(n + " card overrides");
            for (RctGyms.Leader l : RctGyms.leaders())
                if (RctHardSelfTest.class.getResource("/assets/tcgshop/textures/item/leader_cards/" + l.trainerId() + ".png") == null)
                    bad.add("texture missing " + l.trainerId());
            return n;
        } catch (Exception e) {
            bad.add("card model unreadable: " + e);
            return 0;
        }
    }

    private static final String[] MESSAGES = {"started", "already_claimed", "need_two", "reward", "reward_owed", "owed_paid", "won_again",
            "progress", "title", "subtitle", "announce", "all_done", "config_hint", "card.unknown", "card.region", "card.badge",
            "card.type", "card.hard", "card.won", "cmd.header", "cmd.on", "cmd.off", "cmd.no_rct", "cmd.teams", "cmd.line",
            "cmd.legend", "cmd.turned_on", "cmd.turned_off", "cmd.unknown", "adv.first.title", "adv.first.desc", "adv.all.title",
            "adv.all.desc", "region.kanto", "region.johto", "region.hoenn", "region.sinnoh"};

    private static int lang(String code, List<String> bad) {
        try (InputStream in = RctHardSelfTest.class.getResourceAsStream("/assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) {
                bad.add(code + " missing");
                return 0;
            }
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> keys = new ArrayList<>();
            keys.add("item.tcgshop.gym_leader_card");
            keys.add("item.tcgshop.gym_leader_card.named");
            for (String m : MESSAGES) keys.add("tcgshop.rcthard." + m);
            for (RctGyms.Leader l : RctGyms.leaders()) {
                keys.add(l.nameKey());
                keys.add(l.titleKey());
                keys.add("tcgshop.rcthard.dialog." + l.trainerId());
                keys.add("tcgshop.rcthard.type." + l.type());
            }
            int n = 0;
            for (String k : keys) {
                if (!o.has(k)) bad.add(code + " lacks " + k);
                else n++;
            }
            return n;
        } catch (Exception e) {
            bad.add(code + " unreadable: " + e);
            return 0;
        }
    }
}
