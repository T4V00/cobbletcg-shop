package dev.tcgshop.scene;

import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.partners.PartnerBond;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.scene.Scenes.Choice;
import dev.tcgshop.scene.Scenes.Node;
import dev.tcgshop.scene.Scenes.Scene;
import dev.tcgshop.story.Story;
import dev.tcgshop.story.StoryLogic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.4.0: plays the branching conversations, server side. A call whose script is "scene" (args: owner, scene id) or a story
 * script runs one: the client gets the lines and the replies it may show ({a: "scene"}), sends the index of the reply
 * ({a: "scene_pick", n, i}) and never decides anything. What was said only counts when the conversation reaches its end:
 * after hanging up in the middle the scene can be had again from the start.
 */
public final class SceneRunner {
    private SceneRunner() {}

    public static final String SCRIPT = "scene", PROLOGUE = "story_prologue", PROLOGUE_LEGACY = "story_prologue_legacy";
    private static final int MAX_STEPS = 64;

    private static final class Run {
        final long call;
        final Scene scene;
        final SceneLogic.Draft draft = new SceneLogic.Draft();
        final List<String> answers = new ArrayList<>(), texts = new ArrayList<>();
        /** The replies on the player's screen now, and a counter that makes a late or double click harmless. */
        List<Choice> open = List.of();
        int step;
        /** 2.6.1: a story conversation whose last part is on the screen: it counts when the call ends, not before. */
        boolean ended;

        Run(long call, Scene scene) {
            this.call = call;
            this.scene = scene;
        }
    }

    private static final Map<UUID, Run> RUNS = new HashMap<>();

    /** The scene a call plays (null = an ordinary call). */
    public static @Nullable Scene sceneOf(@Nullable CallQueue.Call c) {
        if (c == null) return null;
        return sceneOf(c.script(), java.util.Arrays.asList(c.args()));
    }

    /** 2.7.1: the same from a stored script and its args (missed calls, phone messages). */
    public static @Nullable Scene sceneOf(@Nullable String script, java.util.List<String> args) {
        if (SCRIPT.equals(script)) return args.size() < 2 ? null : Scenes.find(args.get(0), args.get(1));
        return StoryLogic.storyScript(script) ? Scenes.find(Scenes.STORY, script.substring("story_".length())) : null;
    }

    /** 2.5.0: story scenes whose caller the id does not tell ("stranger" = Don Cobbledome before he has a name). */
    private static final Map<String, String> FACES = Map.ofEntries(Map.entry("prologue", "stranger"), Map.entry("prologue_legacy", "stranger"),
            Map.entry("ch_1", "emma"), Map.entry("ch_4", "emma"), Map.entry("ch_6", "emma"), Map.entry("epilogue", "emma"), Map.entry("ch_2", "jenny"), Map.entry("proton", "jenny"),
            Map.entry("case_10", "jenny"), Map.entry("credentials", "jenny"), Map.entry("case_5", "looker"), Map.entry("ch_5", "looker"), Map.entry("second_house", "looker"),
            Map.entry("giovanni", "giovanni")); // ch_3 is Petrel: the phone says Prof. Oak

    /** Who is on the picture: a partner id, "wholesaler", "don", "stranger", "emma", "jenny", "looker". */
    public static String faceOf(Scene s) {
        if (!s.owner().equals(Scenes.STORY)) return s.owner();
        String f = FACES.get(s.id());
        if (f != null) return f;
        return s.id().startsWith("don_") ? "don" : "oak";
    }

    /** Lang key of the caller's name. */
    public static String nameKey(String face) {
        return Partners.find(face) != null ? Partners.nameKey(face) : "tcgshop.contact." + face;
    }

    /** Mod init: the quiz and the favours of a partner wait for the first real conversation with them. */
    public static void register() {
        java.util.function.BiPredicate<ServerPlayer, String> talked = (p, partner) -> {
            SceneState.Entry e = SceneState.get(p.server).existing(p.getUUID());
            return e != null && e.seen.containsKey(partner + "/arc1");
        };
        dev.tcgshop.partners.games.PartnerGames.quizUnlocked = talked;
        dev.tcgshop.partners.games.PartnerGames.favoursUnlocked = talked;
    }

    public static void forget(UUID u) {
        RUNS.remove(u);
    }

    // ------------------------------------------------------------------ flow

    public static void onAnswered(ServerPlayer p, CallQueue.Call c) {
        Scene s = sceneOf(c);
        if (s == null) return;
        Run r = new Run(c.id(), s);
        RUNS.put(p.getUUID(), r);
        play(p, r, Scenes.START);
    }

    public static void pick(ServerPlayer p, long call, int step, int i) {
        Run r = RUNS.get(p.getUUID());
        if (r == null || r.call != call || r.step != step || i < 0 || i >= r.open.size()) return;
        Choice c = r.open.get(i);
        r.answers.add(c.key());
        SceneLogic.apply(c.effects(), r.scene.owner(), r.draft);
        play(p, r, c.to());
    }

    /** Sends everything from this node to the next question (or the end). */
    private static void play(ServerPlayer p, Run r, String at) {
        SceneState st = SceneState.get(p.server);
        SceneState.Entry e = st.entry(p.getUUID());
        String owner = r.scene.owner();
        SceneLogic.Facts facts = facts(p, owner);
        int[] axes = e.axes(owner);
        ListTag lines = new ListTag();
        List<Choice> open = new ArrayList<>();
        boolean end = false;
        for (int n = 0; n < MAX_STEPS; n++) {
            Node nd = at.equals(Scenes.END) ? null : r.scene.nodes().get(at);
            if (nd == null) {
                end = true;
                break;
            }
            for (Scenes.Line l : nd.lines()) {
                if (!SceneLogic.test(l.when(), owner, e.flags, axes, r.draft, facts)) continue;
                CompoundTag t = new CompoundTag();
                t.putString("k", l.key());
                if (!l.mood().isEmpty()) t.putString("m", l.mood());
                if (!l.show().isEmpty()) t.putString("s", l.show());
                lines.add(t);
            }
            r.texts.addAll(nd.texts());
            for (Choice c : nd.choices()) if (SceneLogic.test(c.when(), owner, e.flags, axes, r.draft, facts)) open.add(c);
            if (!open.isEmpty()) break;
            at = nd.next();
        }
        r.open = open;
        r.step++;
        CompoundTag t = CallPayloads.act("scene", r.call);
        t.putInt("n", r.step);
        t.put("lines", lines);
        ListTag ch = new ListTag();
        for (Choice c : open) ch.add(net.minecraft.nbt.StringTag.valueOf(c.key()));
        t.put("ch", ch);
        t.putBoolean("end", end || open.isEmpty());
        Net.INSTANCE.send(p, new CallPayloads.State(t));
        if (!end && !open.isEmpty()) return;
        if (waits(r.scene)) r.ended = true;
        else finish(p, r, st, e);
    }

    /** 2.6.1: calls that must be heard to the last line: the story, and who Don Cobbledome is. */
    private static boolean waits(Scene s) {
        return s.owner().equals(Scenes.STORY) || s.id().equals(Scenes.DON);
    }

    private static void finish(ServerPlayer p, Run r, SceneState st, SceneState.Entry e) {
        RUNS.remove(p.getUUID());
        String owner = r.scene.owner(), key = r.scene.key();
        long today = PartnerBond.day(p);
        SceneLogic.commit(r.draft, owner, e);
        boolean first = !e.seen.containsKey(key);
        e.seen.put(key, today);
        e.answers.put(key, List.copyOf(r.answers));
        boolean don = Partners.find(owner) != null && r.scene.id().equals(Scenes.DON); // 2.5.0: comes on top of the day's conversation
        if (!don) e.talked.put(owner, today);
        if (!don && !r.scene.moment()) e.arcDay.put(owner, today);
        st.setDirty();
        String face = faceOf(r.scene);
        for (String t : r.texts) text(p, face, t);
        if (Partners.find(owner) != null && first) { // the talk itself moves the bond, not which answer was given
            int mood = r.draft.axes[0] + r.draft.axes[1] + r.draft.axes[2];
            PartnerBond.add(p, owner, mood < 0 ? -1 : r.scene.moment() ? 1 : 4);
        }
        if (owner.equals(Scenes.STORY)) {
            dev.tcgshop.calls.CallState cs = dev.tcgshop.calls.CallState.get(p.server);
            if (cs.entry(p.getUUID()).storyPending.remove("story_" + r.scene.id()) != null) cs.setDirty(); // 2.6.1
            Story.onScene(p, r.scene.id());
        }
        dev.tcgshop.calls.Calls.syncPartner(p);
        if (first && r.scene.id().equals("arc1")) dev.tcgshop.partners.games.PartnerGames.sync(p); // quiz and favours open
    }

    private static void text(ServerPlayer p, String face, String key) {
        Component body = Component.translatable(key, p.getGameProfile().getName());
        if (face.equals("don") || face.equals("stranger")) { // 2.5.0: his first message puts a name to the voice
            CompoundTag extra = new CompoundTag();
            extra.putString("beat", key);
            PhoneMessages.sendFull(p.server, p.getUUID(), Story.DON_SENDER, "", null, "", body, false, Story.DON_KIND, extra);
        } else PhoneMessages.send(p.server, p.getUUID(), nameKey(face), body, false);
    }

    /** The call ended (either side). done = every line was heard; a story call that was cut short rings again. */
    public static void onHangup(ServerPlayer p, @Nullable CallQueue.Call c, boolean done) {
        Run r = RUNS.remove(p.getUUID());
        if (r == null) return;
        if (r.ended && done) {
            SceneState st = SceneState.get(p.server);
            finish(p, r, st, st.entry(p.getUUID()));
        } else if (r.scene.owner().equals(Scenes.STORY)) Story.onSceneAborted(p, r.scene.id(), faceOf(r.scene));
    }

    // ------------------------------------------------------------------ what a partner wants to talk about

    /** 2.5.0: this partner has not heard about Don Cobbledome's call yet (and has something to say about him). */
    public static boolean donPending(ServerPlayer p, @Nullable String partner) {
        Scene s = partner == null || partner.isEmpty() || Partners.find(partner) == null ? null : Scenes.find(partner, Scenes.DON);
        return s != null && !SceneState.get(p.server).entry(p.getUUID()).seen.containsKey(s.key()) && Story.onList(p);
    }

    /**
     * The active partner's next conversation as call args (null = nothing new today). 2.4.1: java.util.Random on purpose:
     * RandomGenerator.getDefault() needs the jdk.random module, which the Java that ships with Minecraft does not have.
     */
    public static String @Nullable [] nextFor(ServerPlayer p, String partner, int bond) {
        if (!Scenes.has(partner)) return null;
        SceneState st = SceneState.get(p.server);
        SceneState.Entry e = st.entry(p.getUUID());
        Scene s = SceneLogic.next(partner, e, bond, PartnerBond.day(p), facts(p, partner), new java.util.Random());
        st.setDirty();
        return s == null ? null : new String[]{s.owner(), s.id()};
    }

    /**
     * The Wholesaler's next call (null = nothing to say, or it is too soon). They call in the order of their file, need to
     * have met the player (a delivery) and keep {@link dev.tcgshop.calls.CallsConfig#wholesalerCallMinutes} real minutes apart.
     */
    public static String @Nullable [] nextWholesaler(ServerPlayer p) {
        long wait = dev.tcgshop.calls.CallsConfig.INSTANCE.wholesalerCallMinutes * 60_000L;
        SceneState.Entry e = SceneState.get(p.server).entry(p.getUUID());
        if (wait <= 0 || !e.flags.contains("wholesaler.met") || System.currentTimeMillis() - e.wholesalerMs < wait) return null;
        SceneLogic.Facts facts = facts(p, Scenes.WHOLESALER);
        for (Scene s : Scenes.of(Scenes.WHOLESALER).values()) {
            if (e.seen.containsKey(s.key()) || !SceneLogic.test(s.when(), s.owner(), e.flags, new int[3], new SceneLogic.Draft(), facts)) continue;
            return new String[]{s.owner(), s.id()};
        }
        return null;
    }

    /** The clock of the rare calls starts again (they rang, or they met the player just now). */
    public static void wholesalerCalled(ServerPlayer p) {
        SceneState st = SceneState.get(p.server);
        st.entry(p.getUUID()).wholesalerMs = System.currentTimeMillis();
        st.setDirty();
    }

    /** A delivery reached the player (n = how many Wholesalers were there at once). */
    public static void delivered(ServerPlayer p, int n) {
        SceneState st = SceneState.get(p.server);
        SceneState.Entry e = st.entry(p.getUUID());
        if (e.flags.add("wholesaler.met")) e.wholesalerMs = System.currentTimeMillis() - 1000L * 60 * Math.max(0, dev.tcgshop.calls.CallsConfig.INSTANCE.wholesalerCallMinutes - 40);
        if (n > 1) e.flags.add("wholesaler.two_vans");
        st.setDirty();
    }

    public static SceneLogic.Facts facts(ServerPlayer p, String owner) {
        MinecraftServer s = p.server;
        UUID u = p.getUUID();
        return new SceneLogic.Facts() {
            @Override
            public boolean has(String f) {
                long t = p.serverLevel().getDayTime() % 24000L;
                try {
                    return switch (f) {
                        case "night" -> t >= 13000 && t < 23000;
                        case "morning" -> t < 4000 || t >= 23000;
                        case "rain" -> p.serverLevel().isRaining();
                        case "thunder" -> p.serverLevel().isThundering();
                        case "on_list" -> Story.onList(p); // 2.5.0: Don Cobbledome's call was heard
                        case "known" -> SceneState.get(s).entry(u).seen.containsKey(owner + "/arc1");
                        case "told" -> SceneState.get(s).entry(u).seen.keySet().stream().anyMatch(k -> k.endsWith("/" + Scenes.DON));
                        case "told_oak" -> SceneState.get(s).entry(u).seen.containsKey("oak/" + Scenes.DON);
                        case "has_shop" -> dev.tcgshop.shop.ShopZones.highestOwned(s, u) != null;
                        case "league" -> Story.leagueChampions(p) > 0;
                        case "with_giovanni" -> dev.tcgshop.calls.Calls.partnerOf(p).equals("giovanni"); // 2.6.0
                        case "champion" -> Story.champion(s, u);
                        case "nether" -> Story.advancement(p, "minecraft:story/enter_the_nether");
                        case "the_end" -> Story.advancement(p, "minecraft:story/enter_the_end");
                        default -> false;
                    };
                } catch (RuntimeException e) {
                    TcgShop.LOGGER.debug("[scenes] fact {} failed: {}", f, e.toString());
                    return false;
                }
            }

            @Override
            public int num(String n) {
                return switch (n) {
                    case "chapter" -> Story.chapterOf(p); // 2.5.0
                    case "tcg_badges" -> Story.tcgBadgesOf(p);
                    case "away" -> {
                        Long d = SceneState.get(s).entry(u).talked.get(owner);
                        yield d == null ? 0 : (int) Math.min(9999, PartnerBond.day(p) - d);
                    }
                    case "wins" -> dev.tcgshop.partners.games.PartnerGames.wins(s, u, owner);
                    default -> 0;
                };
            }
        };
    }
}
