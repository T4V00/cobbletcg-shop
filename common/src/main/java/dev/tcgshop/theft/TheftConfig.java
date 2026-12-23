package dev.tcgshop.theft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.difficulty.Difficulty;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1.9.0 (Phase 5): config/tcgshop-theft.json, stealing from village card shops (LCS): their guards, Wanted, fines and the
 * crime scene. Read every time a value is used, so /tcgshop reload applies it to new guards and new cases. Guard health and
 * damage are multiplied by the difficulty mode's factor ({@link #guardScale()}: easy / normal / hard).
 */
public class TheftConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-theft.json");

    public static TheftConfig INSTANCE = new TheftConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    // ---- stealing
    public boolean shopTheftEnabled = true;
    /** Seconds the "sneak-click again to steal" confirmation stays valid. */
    public int confirmSeconds = 5;

    // ---- guards (values at "normal"; health and damage x guardDifficulty<Mode>)
    public double guardHealth = 220, guardDamage = 14, guardArmor = 16, guardToughness = 4, guardKnockbackResistance = 0.8;
    public double guardSpeed = 0.30, guardChaseSpeed = 1.05, guardFollowRange = 96;
    public double guardDifficultyEasy = 0.85, guardDifficultyNormal = 1.0, guardDifficultyHard = 1.25;
    /** The crossbow guard: arrow damage (x the difficulty factor) and ticks between shots. */
    public double guardArrowDamage = 5;
    public int guardShotCooldownTicks = 30;
    /** Thief out of every guard's reach for this long = escape (ticks). Longest hunt (ticks). */
    public int guardGiveUpTicks = 600, guardHuntTicks = 9_000;
    /** Blocks each guard may break/place per hunt (put back when the case closes; mobGriefing and NpcConfig collector rules apply). */
    public int guardMaxBlockEdits = 48;
    public boolean guardElytra = true;
    /** Times per case a guard reappears near a thief who teleported (same dimension only). */
    public int guardTeleportFollows = 2;
    /** Reinforcements: after this many seconds of alarm, this many more guards at the shop's door, up to maxGuards in all. */
    public int reinforceAfterSeconds = 60, reinforceCount = 2, maxGuards = 6;

    // ---- outcomes
    /** Escape: Wanted for this many days (banned from that shop, prices x wantedPriceFactor at every LCS, guards attack). */
    public int wantedDays = 7;
    public double wantedPriceFactor = 1.20;
    /** Guards attack Wanted players within this many blocks of their post. */
    public int wantedAggroRange = 16;
    /** Escape: reputation and infamy every shop of the thief loses (the collector's values x1.5). */
    public int escapeRepLoss = 30, escapeInfamy = 50;
    /** Caught (killed by a guard): the card is voided and the thief pays this many times its value (wallet, then registers). */
    public double fineMultiplier = 2.0;
    /** Every guard killed: the shop closes as a crime scene for this many days, plus this share of the escape penalty. */
    public int crimeSceneDays = 3;
    public double guardsDefeatedPenaltyFactor = 0.75;

    // ---- Cobblemon stand-down
    public boolean standDownEnabled = true;
    /** The guard's team: standDownTeamSize Pokémon at your best party level + standDownLevelBonus, AI skill standDownAiSkill. */
    public int standDownTeamSize = 3, standDownLevelBonus = 5, standDownAiSkill = 5;
    /** Seconds before you can challenge the same guard again after losing. */
    public int standDownRetrySeconds = 60;

    /** Format version of this file. */
    public int configVersion = 1;

    /** Health/damage factor of the active difficulty mode. */
    public double guardScale() {
        return switch (Difficulty.active()) {
            case EASY -> guardDifficultyEasy;
            case HARD -> guardDifficultyHard;
            default -> guardDifficultyNormal;
        };
    }

    private void sanitize() {
        confirmSeconds = Math.max(1, Math.min(30, confirmSeconds));
        guardHealth = clamp(guardHealth, 20, 2048);
        guardDamage = clamp(guardDamage, 1, 200);
        guardArmor = clamp(guardArmor, 0, 30);
        guardToughness = clamp(guardToughness, 0, 20);
        guardKnockbackResistance = clamp(guardKnockbackResistance, 0, 1);
        guardSpeed = clamp(guardSpeed, 0.1, 0.6);
        guardChaseSpeed = clamp(guardChaseSpeed, 0.5, 2);
        guardFollowRange = clamp(guardFollowRange, 16, 128);
        guardDifficultyEasy = clamp(guardDifficultyEasy, 0.1, 5);
        guardDifficultyNormal = clamp(guardDifficultyNormal, 0.1, 5);
        guardDifficultyHard = clamp(guardDifficultyHard, 0.1, 5);
        guardArrowDamage = clamp(guardArrowDamage, 0, 50);
        guardShotCooldownTicks = Math.max(10, Math.min(200, guardShotCooldownTicks));
        guardGiveUpTicks = Math.max(100, Math.min(12_000, guardGiveUpTicks));
        guardHuntTicks = Math.max(1_200, Math.min(72_000, guardHuntTicks));
        guardMaxBlockEdits = Math.max(0, Math.min(512, guardMaxBlockEdits));
        guardTeleportFollows = Math.max(0, Math.min(20, guardTeleportFollows));
        reinforceAfterSeconds = Math.max(5, Math.min(3_600, reinforceAfterSeconds));
        reinforceCount = Math.max(0, Math.min(6, reinforceCount));
        maxGuards = Math.max(1, Math.min(12, maxGuards));
        wantedDays = Math.max(0, Math.min(365, wantedDays));
        wantedPriceFactor = clamp(wantedPriceFactor, 1, 5);
        wantedAggroRange = Math.max(0, Math.min(48, wantedAggroRange));
        escapeRepLoss = Math.max(0, Math.min(100, escapeRepLoss));
        escapeInfamy = Math.max(0, Math.min(100, escapeInfamy));
        fineMultiplier = clamp(fineMultiplier, 0, 20);
        crimeSceneDays = Math.max(0, Math.min(365, crimeSceneDays));
        guardsDefeatedPenaltyFactor = clamp(guardsDefeatedPenaltyFactor, 0, 5);
        standDownTeamSize = Math.max(1, Math.min(6, standDownTeamSize));
        standDownLevelBonus = Math.max(-50, Math.min(50, standDownLevelBonus));
        standDownAiSkill = Math.max(0, Math.min(5, standDownAiSkill));
        standDownRetrySeconds = Math.max(0, Math.min(3_600, standDownRetrySeconds));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and use /tcgshop reload (operator) or restart. New guards and new thefts use the new values.");
        _help.put("shopTheftEnabled/confirmSeconds", "Sneak + right-click a counter or showcase card in a village card shop with an empty hand, then again within confirmSeconds, to steal it. The alarm always goes off.");
        _help.put("guard*", "Village card shop guards: health, damage (sword guards; the crossbow guard shoots guardArrowDamage every guardShotCooldownTicks), armor, toughness, knockback resistance, speed, chase speed multiplier, follow range. Health and damage are multiplied by guardDifficultyEasy/Normal/Hard according to the difficulty mode (config/tcgshop.json).");
        _help.put("guardGiveUpTicks/guardHuntTicks", "The thief escapes when no guard has been within reach for guardGiveUpTicks, or when the hunt has lasted guardHuntTicks (20 ticks = 1 s).");
        _help.put("guardMaxBlockEdits/guardElytra/guardTeleportFollows", "Like the robbed collector: guards dig, bridge and pillar (mobGriefing + the collector block rules of tcgshop-npcs.json; everything is put back afterwards), fly with an elytra, and reappear near a thief who teleports (same dimension).");
        _help.put("reinforce*/maxGuards", "After reinforceAfterSeconds of alarm (or when every guard is down), reinforceCount more guards come out of the shop's door, up to maxGuards in all.");
        _help.put("wanted*", "Escaping makes you Wanted for wantedDays Minecraft days: banned from that shop, prices x wantedPriceFactor at every village card shop, and any shop guard within wantedAggroRange blocks attacks you.");
        _help.put("escapeRepLoss/escapeInfamy", "Escape: reputation points and infamy every shop you own loses.");
        _help.put("fineMultiplier", "Killed by a guard: the stolen card is voided and you pay fineMultiplier x its value (wallet first, then your shop registers).");
        _help.put("crimeSceneDays/guardsDefeatedPenaltyFactor", "Every guard down: the shop closes as a crime scene for crimeSceneDays days and you get guardsDefeatedPenaltyFactor x the escape penalty (reputation, infamy, Wanted days).");
        _help.put("standDown*", "With Cobblemon: right-click a guard who is chasing you to battle them (standDownTeamSize Pokémon at your best level + standDownLevelBonus, AI skill 0-5). A win makes that guard stand down; when every guard stood down you keep the card but are Wanted. Losing: wait standDownRetrySeconds.");
        _help.put("configVersion", "Internal: format version of this file. Do not edit.");
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    public static void load() {
        TheftConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, TheftConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new TheftConfig();
        c.configVersion = 1;
        c.sanitize();
        INSTANCE = c;
        if (!broken) save();
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) { GSON.toJson(INSTANCE, w); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
    }
}
