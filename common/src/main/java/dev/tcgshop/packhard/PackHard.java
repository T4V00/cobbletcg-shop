package dev.tcgshop.packhard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.rct.HardGyms;
import dev.tcgshop.compat.rct.HardGymsConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.3.0: Pack Hard Mode. One switch that undoes the COBBLEVERSE pack's "easy" setup and turns the hard options on:
 * <ul>
 *   <li>moves the "No Hunger" / "No Ender Dragon" datapacks (zip or folder) out of datapacks/ and datapacks/extra/
 *       into datapacks/_disabled_by_masterball/ (Global Packs loads datapacks/ at startup);</li>
 *   <li>empties the MobsBeGone blacklist (a backup is kept) so vanilla mobs spawn again;</li>
 *   <li>Lenient Death item preservation off, Forgiving Void off (the void kills again);</li>
 *   <li>Fight or Flight aggression on, Cobblemon playerDamagePokemon on;</li>
 *   <li>tcgshop Hard Gyms (2v2) on (live) and the world's difficulty Hard.</li>
 * </ul>
 * Every previous value is recorded in config/tcgshop-packhard.json, so turning it off restores exactly what was there.
 * Each step is fail-soft and a missing file is reported as "not found, skipped" (nothing is created). The other mods
 * read their configs at startup: a restart is needed, and the host / ops are reminded on join until it happens.
 * Used by the Mod Options screen (singleplayer / LAN host) and /tcgshop packhard on|off|status (operators).
 */
public final class PackHard {
    private PackHard() {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public static final String DISABLED_DIR = "_disabled_by_masterball";
    /** Changes every game start: a pending restart is over once the stored id differs. */
    private static final String JVM_ID = UUID.randomUUID().toString();

    public enum Status {
        /** Changed now (or, in a preview: will change). */
        DONE,
        /** Already in the wanted state. */
        UNCHANGED,
        /** The file / mod is not there: nothing touched. */
        NOT_FOUND,
        /** Could not be done here (no world open, ...): nothing touched. */
        SKIPPED,
        FAILED
    }

    /** One step of the result list. detail is plain text (file names, "yes -> no"). */
    public record Step(String id, Status status, String detail) {}

    /** One key edit of another mod's config file. */
    record KeyEdit(String step, String file, String path, String hardValue) {}

    /** Config keys switched by Pack Hard Mode (file relative to the config folder). */
    static final List<KeyEdit> KEYS = List.of(
            new KeyEdit("lenientdeath", "lenientdeath.json5", "preserveItemsOnDeath.enabled", "\"no\""),
            new KeyEdit("forgivingvoid", "forgivingvoid-common.toml", "preventDeath", "false"),
            new KeyEdit("forgivingvoid", "forgivingvoid-common.toml", "triggerInOverworld", "false"),
            new KeyEdit("forgivingvoid", "forgivingvoid-common.toml", "triggerInNether", "false"),
            new KeyEdit("forgivingvoid", "forgivingvoid-common.toml", "triggerInEnd", "false"),
            new KeyEdit("fightorflight", "fightorflight.json5", "do_pokemon_attack", "true"),
            new KeyEdit("fightorflight", "fightorflight.json5", "do_pokemon_attack_unprovoked", "true"),
            new KeyEdit("fightorflight", "fightorflight.json5", "light_dependent_unprovoked_attack", "false"),
            new KeyEdit("cobblemon", "cobblemon/main.json", "playerDamagePokemon", "true"));

    /** The order of the result list. */
    public static final List<String> STEPS = List.of("datapacks", "mobsbegone", "lenientdeath", "forgivingvoid",
            "fightorflight", "cobblemon", "hardgyms", "difficulty");

    // ------------------------------------------------------------------ saved state

    /** config/tcgshop-packhard.json */
    public static final class State {
        public String _help = "Written by MasterBall Traders (Pack Hard Mode). Turn it off from Mod Options or /tcgshop packhard off to restore these values. Do not edit.";
        public boolean active;
        public boolean restartPending;
        public String gameRun = "";
        public long changedAt;
        /** Datapacks moved away: paths relative to the game folder. */
        public List<Moved> moved = new ArrayList<>();
        /** "file|path" -> raw previous value text. */
        public Map<String, String> previous = new LinkedHashMap<>();
        /** MobsBeGone blacklist backup (relative to the game folder), when the list was emptied. */
        public @Nullable String mobsBackup;
        public @Nullable Boolean prevHardGyms;
        public @Nullable String prevDifficulty;
        /** Turned on with no world open: the next world started gets Hard (and its previous difficulty recorded). */
        public boolean difficultyPending;
    }

    public record Moved(String from, String to) {}

    private static @Nullable State cached;

    static Path gameDir() {
        return Platform.INSTANCE.gameDir();
    }

    static Path configDir() {
        return Platform.INSTANCE.configDir();
    }

    private static Path stateFile() {
        return configDir().resolve("tcgshop-packhard.json");
    }

    public static synchronized State state() {
        if (cached != null) return cached;
        State s = null;
        Path f = stateFile();
        try {
            if (Files.exists(f)) try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) { s = GSON.fromJson(r, State.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not read {}", f, e);
        }
        if (s == null) s = new State();
        if (s.moved == null) s.moved = new ArrayList<>();
        if (s.previous == null) s.previous = new LinkedHashMap<>();
        cached = s;
        return s;
    }

    private static synchronized void save(State s) {
        cached = s;
        Path f = stateFile();
        try {
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) { GSON.toJson(s, w); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not save {}", f, e);
        }
    }

    public static boolean active() {
        return state().active;
    }

    /** Changed in this game run and the game has not been restarted since. */
    public static boolean restartPending() {
        State s = state();
        return s.restartPending && JVM_ID.equals(s.gameRun);
    }

    // ------------------------------------------------------------------ registration

    public static void register() {
        State s = state();
        if (s.restartPending && !JVM_ID.equals(s.gameRun)) { // a new game run: the restart happened
            s.restartPending = false;
            save(s);
        }
        ServerEvents.STARTED.register(PackHard::onServerStarted);
        PlayerEvents.JOIN.register(PackHard::onJoin);
        ServerEvents.COMMANDS.register((d, ctx, sel) -> d.register(Commands.literal("tcgshop")
                .then(Commands.literal("packhard")
                        .executes(c -> status(c.getSource()))
                        .then(Commands.literal("status").executes(c -> status(c.getSource())))
                        .then(Commands.literal("on").requires(PackHard::allowed).executes(c -> toggle(c.getSource(), true)))
                        .then(Commands.literal("off").requires(PackHard::allowed).executes(c -> toggle(c.getSource(), false))))));
    }

    private static boolean allowed(CommandSourceStack src) {
        if (src.hasPermission(2)) return true;
        ServerPlayer p = src.getPlayer();
        return p != null && src.getServer().isSingleplayerOwner(p.getGameProfile());
    }

    private static void onServerStarted(MinecraftServer server) {
        State s = state();
        if (!s.active || !s.difficultyPending) return;
        try {
            s.prevDifficulty = server.getWorldData().getDifficulty().getKey();
            server.setDifficulty(Difficulty.HARD, true);
            s.difficultyPending = false;
            save(s);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("Pack Hard Mode: could not set the difficulty", e);
        }
    }

    private static void onJoin(ServerPlayer p) {
        if (!restartPending()) return;
        if (!p.hasPermissions(2) && !p.server.isSingleplayerOwner(p.getGameProfile())) return;
        p.server.execute(() -> p.displayClientMessage(Component.translatable(state().active
                ? "tcgshop.packhard.reminder.on" : "tcgshop.packhard.reminder.off").withStyle(ChatFormatting.GOLD), false));
    }

    // ------------------------------------------------------------------ command

    private static int status(CommandSourceStack src) {
        State s = state();
        src.sendSuccess(() -> Component.translatable("tcgshop.packhard.title").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        src.sendSuccess(() -> Component.translatable(s.active ? "tcgshop.packhard.state.on" : "tcgshop.packhard.state.off")
                .withStyle(s.active ? ChatFormatting.RED : ChatFormatting.GREEN), false);
        for (Step st : apply(src.getServer(), !s.active, true)) src.sendSuccess(() -> line(st, true), false);
        if (restartPending()) src.sendSuccess(() -> Component.translatable("tcgshop.packhard.restart").withStyle(ChatFormatting.GOLD), false);
        if (allowed(src)) src.sendSuccess(() -> Component.translatable(s.active ? "tcgshop.packhard.cmd.hint_off" : "tcgshop.packhard.cmd.hint_on")
                .withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    private static int toggle(CommandSourceStack src, boolean on) {
        List<Step> steps = apply(src.getServer(), on, false);
        src.sendSuccess(() -> Component.translatable(on ? "tcgshop.packhard.cmd.turned_on" : "tcgshop.packhard.cmd.turned_off")
                .withStyle(on ? ChatFormatting.RED : ChatFormatting.GREEN, ChatFormatting.BOLD), true);
        for (Step st : steps) src.sendSuccess(() -> line(st, false), false);
        src.sendSuccess(() -> Component.translatable("tcgshop.packhard.restart").withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    /** "Datapacks: changed (No Hunger.zip)". preview = statuses worded as "will change". */
    public static MutableComponent line(Step st, boolean preview) {
        String status = st.status().name().toLowerCase(java.util.Locale.ROOT);
        if (preview && (st.status() == Status.DONE || st.status() == Status.UNCHANGED)) status = "preview_" + status;
        ChatFormatting color = switch (st.status()) {
            case DONE -> ChatFormatting.GREEN;
            case UNCHANGED -> ChatFormatting.GRAY;
            case NOT_FOUND, SKIPPED -> ChatFormatting.DARK_GRAY;
            case FAILED -> ChatFormatting.RED;
        };
        MutableComponent c = Component.literal(" - ").append(Component.translatable("tcgshop.packhard.step." + st.id()).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(": ")).append(Component.translatable("tcgshop.packhard.status." + status).withStyle(color));
        if (!st.detail().isEmpty()) c.append(Component.literal(" (" + st.detail() + ")").withStyle(ChatFormatting.DARK_GRAY));
        return c;
    }

    // ------------------------------------------------------------------ apply / restore

    /**
     * Turns Pack Hard Mode on or off (dryRun: only reports what would happen). server = the running server (integrated
     * or dedicated), null when no world is open (the difficulty is then applied when the next world starts). Call on
     * the server thread when a server runs.
     */
    public static synchronized List<Step> apply(@Nullable MinecraftServer server, boolean on, boolean dryRun) {
        State s = state();
        List<Step> out = new ArrayList<>();
        out.add(safe("datapacks", () -> on ? disablePacks(s, dryRun) : enablePacks(s, dryRun)));
        out.add(safe("mobsbegone", () -> on ? emptyMobs(s, dryRun) : restoreMobs(s, dryRun)));
        for (String step : List.of("lenientdeath", "forgivingvoid", "fightorflight", "cobblemon"))
            out.add(safe(step, () -> keys(s, step, on, dryRun)));
        out.add(safe("hardgyms", () -> hardGyms(s, on, dryRun)));
        out.add(safe("difficulty", () -> difficulty(s, server, on, dryRun)));
        if (!dryRun) {
            s.active = on;
            boolean restart = out.stream().anyMatch(st -> st.status() == Status.DONE
                    && !st.id().equals("hardgyms") && !st.id().equals("difficulty")); // those two apply at once
            s.restartPending = restart || restartPending();
            if (restart) s.gameRun = JVM_ID;
            s.changedAt = System.currentTimeMillis();
            if (!on) {
                s.moved.clear();
                s.previous.clear();
                s.mobsBackup = null;
                s.prevHardGyms = null;
                s.prevDifficulty = null;
                s.difficultyPending = false;
            }
            save(s);
            TcgShop.LOGGER.info("Pack Hard Mode turned {}: {}", on ? "ON" : "OFF", out);
        }
        return out;
    }

    private interface StepBody { Step run() throws Exception; }

    private static Step safe(String id, StepBody body) {
        try {
            return body.run();
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Pack Hard Mode step {} failed", id, e);
            return new Step(id, Status.FAILED, String.valueOf(e.getMessage()));
        }
    }

    // ---- datapacks

    private static Step disablePacks(State s, boolean dryRun) throws IOException {
        Path game = gameDir();
        Path target = game.resolve("datapacks").resolve(DISABLED_DIR);
        List<String> names = new ArrayList<>();
        for (Path dir : List.of(game.resolve("datapacks"), game.resolve("datapacks").resolve("extra"))) {
            if (!Files.isDirectory(dir)) continue;
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
                for (Path p : ds) {
                    String name = p.getFileName().toString();
                    if (name.equals(DISABLED_DIR) || !PackHardText.softenerPack(name)) continue;
                    names.add(name);
                    if (dryRun) continue;
                    Files.createDirectories(target);
                    Path to = target.resolve(name);
                    int n = 2;
                    while (Files.exists(to)) to = target.resolve(n++ + "_" + name);
                    Files.move(p, to);
                    s.moved.add(new Moved(rel(game, p), rel(game, to)));
                }
            }
        }
        if (!names.isEmpty()) return new Step("datapacks", Status.DONE, String.join(", ", names));
        if (!s.moved.isEmpty() || hasDisabled(target)) return new Step("datapacks", Status.UNCHANGED, "");
        return new Step("datapacks", Status.NOT_FOUND, "");
    }

    private static boolean hasDisabled(Path target) throws IOException {
        if (!Files.isDirectory(target)) return false;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(target)) {
            for (Path p : ds) if (PackHardText.softenerPack(p.getFileName().toString())) return true;
        }
        return false;
    }

    private static Step enablePacks(State s, boolean dryRun) throws IOException {
        Path game = gameDir();
        Path target = game.resolve("datapacks").resolve(DISABLED_DIR);
        List<String> names = new ArrayList<>();
        java.util.Set<String> blocked = new java.util.LinkedHashSet<>();
        for (Moved m : List.copyOf(s.moved)) {
            Path from = game.resolve(m.from()), to = game.resolve(m.to());
            if (!Files.exists(to)) continue;
            if (Files.exists(from)) { blocked.add(from.getFileName().toString()); continue; }
            names.add(from.getFileName().toString());
            if (dryRun) continue;
            Files.createDirectories(from.getParent());
            Files.move(to, from);
            s.moved.remove(m);
        }
        // packs found in the folder without a record (state file lost): back to datapacks/
        if (Files.isDirectory(target)) {
            List<Path> left = new ArrayList<>();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(target)) {
                for (Path p : ds) if (PackHardText.softenerPack(p.getFileName().toString())) left.add(p);
            }
            for (Path p : left) {
                boolean recorded = s.moved.stream().anyMatch(m -> game.resolve(m.to()).equals(p));
                if (recorded && dryRun) continue; // counted above
                Path back = game.resolve("datapacks").resolve(p.getFileName().toString());
                if (Files.exists(back)) { blocked.add(p.getFileName().toString()); continue; }
                names.add(p.getFileName().toString());
                if (!dryRun) Files.move(p, back);
            }
            if (!dryRun) try (DirectoryStream<Path> ds = Files.newDirectoryStream(target)) {
                if (!ds.iterator().hasNext()) Files.delete(target);
            }
        }
        if (!names.isEmpty()) return new Step("datapacks", Status.DONE, String.join(", ", names));
        if (!blocked.isEmpty()) return new Step("datapacks", Status.FAILED, "already there: " + String.join(", ", blocked));
        return new Step("datapacks", Status.NOT_FOUND, "");
    }

    private static String rel(Path base, Path p) {
        return base.relativize(p).toString().replace('\\', '/');
    }

    // ---- MobsBeGone

    private static Path mobsFile() {
        return configDir().resolve("mobsbegone-blacklist.json");
    }

    private static String mobsNote() {
        return Platform.INSTANCE.isModLoaded("mobsbegone") ? "mobsbegone-blacklist.json" : "mobsbegone-blacklist.json, mod not installed";
    }

    private static Step emptyMobs(State s, boolean dryRun) throws IOException {
        Path f = mobsFile();
        if (!Files.isRegularFile(f)) return new Step("mobsbegone", Status.NOT_FOUND, "");
        String text = Files.readString(f, StandardCharsets.UTF_8);
        if (text.replaceAll("\\s", "").equals("[]")) return new Step("mobsbegone", Status.UNCHANGED, mobsNote());
        if (!dryRun) {
            Path game = gameDir();
            Path backup = configDir().resolve("tcgshop-packhard-backup").resolve("mobsbegone-blacklist.json");
            Files.createDirectories(backup.getParent());
            Files.writeString(backup, text, StandardCharsets.UTF_8);
            s.mobsBackup = rel(game, backup);
            writeAtomic(f, "[]" + (text.contains("\r\n") ? "\r\n" : "\n"));
        }
        return new Step("mobsbegone", Status.DONE, mobsNote());
    }

    private static Step restoreMobs(State s, boolean dryRun) throws IOException {
        if (s.mobsBackup == null) return new Step("mobsbegone", Status.NOT_FOUND, "");
        Path backup = gameDir().resolve(s.mobsBackup);
        if (!Files.isRegularFile(backup)) return new Step("mobsbegone", Status.FAILED, "backup missing: " + s.mobsBackup);
        if (!dryRun) {
            writeAtomic(mobsFile(), Files.readString(backup, StandardCharsets.UTF_8));
            Files.delete(backup);
            s.mobsBackup = null;
        }
        return new Step("mobsbegone", Status.DONE, "mobsbegone-blacklist.json");
    }

    // ---- other mods' config keys

    private static Step keys(State s, String step, boolean on, boolean dryRun) throws IOException {
        List<KeyEdit> edits = KEYS.stream().filter(k -> k.step().equals(step)).toList();
        String fileName = edits.get(0).file();
        Path f = configDir().resolve(fileName);
        if (!Files.isRegularFile(f)) return new Step(step, Status.NOT_FOUND, fileName);
        String text = Files.readString(f, StandardCharsets.UTF_8);
        PackHardText.Syntax syn = PackHardText.syntaxOf(fileName);
        String edited = text;
        List<String> changed = new ArrayList<>();
        int missing = 0;
        for (KeyEdit k : edits) {
            String rec = k.file() + "|" + k.path();
            String cur = PackHardText.get(edited, k.path(), syn);
            if (cur == null) { missing++; continue; }
            String want;
            if (on) {
                want = k.hardValue();
                if (!s.previous.containsKey(rec) && !dryRun) s.previous.put(rec, cur);
            } else {
                want = s.previous.get(rec);
                if (want == null) continue;
            }
            if (cur.equals(want)) continue;
            String next = PackHardText.set(edited, k.path(), want, syn);
            if (next == null) { missing++; continue; }
            edited = next;
            changed.add(k.path() + " " + cur + " -> " + want);
        }
        if (!dryRun && !edited.equals(text)) writeAtomic(f, edited);
        if (!changed.isEmpty()) return new Step(step, Status.DONE, String.join(", ", changed));
        if (missing == edits.size()) return new Step(step, Status.NOT_FOUND, fileName + ": keys not found");
        return new Step(step, Status.UNCHANGED, "");
    }

    /** Writes through a temp file in the same folder, then replaces (no half-written config if the game dies). */
    static void writeAtomic(Path f, String text) throws IOException {
        Path tmp = f.resolveSibling(f.getFileName() + ".tcgshop-tmp");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ---- tcgshop Hard Gyms (live, no restart)

    private static Step hardGyms(State s, boolean on, boolean dryRun) {
        HardGymsConfig cfg = HardGymsConfig.INSTANCE;
        boolean want = on ? true : s.prevHardGyms != null ? s.prevHardGyms : cfg.enabled;
        if (on && s.prevHardGyms == null && !dryRun) s.prevHardGyms = cfg.enabled;
        if (cfg.enabled == want) return new Step("hardgyms", Status.UNCHANGED, "");
        if (!dryRun) {
            cfg.enabled = want;
            HardGymsConfig.save();
            HardGyms.requestApply();
        }
        return new Step("hardgyms", Status.DONE, (!want) + " -> " + want);
    }

    // ---- world difficulty

    private static Step difficulty(State s, @Nullable MinecraftServer server, boolean on, boolean dryRun) {
        if (server == null) {
            if (on) {
                if (!dryRun) s.difficultyPending = true;
                return new Step("difficulty", Status.SKIPPED, ""); // set when the next world starts
            }
            if (!dryRun) s.difficultyPending = false;
            return new Step("difficulty", Status.SKIPPED, s.prevDifficulty == null ? "" : s.prevDifficulty);
        }
        Difficulty cur = server.getWorldData().getDifficulty();
        Difficulty want;
        if (on) {
            want = Difficulty.HARD;
            if (s.prevDifficulty == null && !dryRun) s.prevDifficulty = cur.getKey();
        } else {
            want = s.prevDifficulty == null ? null : Difficulty.byName(s.prevDifficulty);
            if (want == null) return new Step("difficulty", Status.UNCHANGED, "");
        }
        if (!dryRun) s.difficultyPending = false;
        if (cur == want) return new Step("difficulty", Status.UNCHANGED, cur.getKey());
        if (!dryRun) server.setDifficulty(want, true);
        return new Step("difficulty", Status.DONE, cur.getKey() + " -> " + want.getKey());
    }
}
