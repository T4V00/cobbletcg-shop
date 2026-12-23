package dev.tcgshop.compat;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.npc.NpcConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 1.1: a REAL Cobblemon trainer battle against the Mayor (npc/TaxOffice), all via reflection (no compile-time dependency).
 *
 * 1.9.0: the battle itself now lives in {@link TrainerBattle} (shared with the village card shop guards, the TCG Tower...);
 * this class keeps its public API and only picks the Mayor's team: one of three competitive teams of six at the
 * player's best party level + mayorTeamLevelBonus (clamped), StrongBattleAI(mayorAiSkill), walk-away mayorWalkAwayBlocks.
 * His Pokémon are PokemonProperties sets ("garchomp level=60 nature=jolly ability=roughskin held_item=cobblemon:life_orb
 * moves=... min_perfect_ivs=6") plus 252/252/4 EVs; a set Cobblemon cannot parse falls back to the plain species at that
 * level, so one unknown move or item never stops the battle.
 *
 * Outcome (TrainerBattle, every 10 ticks): the battle ended with the player among the winners = WIN. Anything else is a
 * LOSS: the player lost or forfeited, fled, disconnected (Cobblemon ends the battle), walked more than mayorWalkAwayBlocks
 * from the Mayor (the battle is stopped), changed dimension, or the battle ran for over 30 minutes. A server restart
 * mid-battle loses the in-memory session; TaxOffice then resolves the saved "dueling" state as a loss.
 */
public final class MayorBattle {
    private MayorBattle() {}

    public enum Result { WIN, LOSS }

    /** Called once per battle when it is over (reason = lang key suffix: lost, walked, timeout, gone). */
    public interface End {
        void onEnd(MinecraftServer server, UUID player, Result r, String reason);
    }

    /** 1.9.0: players whose TrainerBattle session is a Mayor battle. */
    private static final Set<UUID> MAYOR = new HashSet<>();

    public static final String ERR_NO_POKEMON = TrainerBattle.ERR_NO_POKEMON, ERR_BUSY = TrainerBattle.ERR_BUSY, ERR_FAILED = TrainerBattle.ERR_FAILED;

    public static void register() {
        TrainerBattle.register(); // 1.9.0: the shared battle runner (idempotent)
        ServerEvents.STOPPING.register(s -> MAYOR.clear());
    }

    /** A Mayor battle is running for that player. */
    public static boolean active(UUID player) {
        if (!TrainerBattle.active(player)) {
            MAYOR.remove(player);
            return false;
        }
        return MAYOR.contains(player);
    }

    // ------------------------------------------------------------------ the Mayor's teams

    /** Three competitive teams of six (Showdown ids). One is picked at random for each battle. */
    static final String[][] TEAMS = {
            {"garchomp nature=jolly ability=roughskin held_item=cobblemon:life_orb moves=swordsdance,earthquake,dragonclaw,stoneedge|atk,spe",
                    "metagross nature=adamant ability=clearbody held_item=cobblemon:assault_vest moves=meteormash,zenheadbutt,earthquake,bulletpunch|atk,hp",
                    "gyarados nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=dragondance,waterfall,earthquake,icefang|atk,spe",
                    "volcarona nature=timid ability=flamebody held_item=cobblemon:leftovers moves=quiverdance,flamethrower,bugbuzz,gigadrain|spa,spe",
                    "toxapex nature=bold ability=regenerator held_item=cobblemon:black_sludge moves=scald,toxic,recover,haze|hp,def",
                    "clefable nature=calm ability=magicguard held_item=cobblemon:leftovers moves=moonblast,flamethrower,softboiled,calmmind|hp,spd"},
            {"tyranitar nature=adamant ability=sandstream held_item=cobblemon:choice_band moves=stoneedge,crunch,earthquake,icepunch|atk,hp",
                    "excadrill nature=jolly ability=sandrush held_item=cobblemon:focus_sash moves=earthquake,ironhead,rockslide,swordsdance|atk,spe",
                    "corviknight nature=impish ability=mirrorarmor held_item=cobblemon:leftovers moves=bravebird,bodypress,roost,bulkup|hp,def",
                    "dragonite nature=adamant ability=multiscale held_item=cobblemon:choice_band moves=extremespeed,dragonclaw,earthquake,firepunch|atk,spe",
                    "gengar nature=timid ability=cursedbody held_item=cobblemon:choice_specs moves=shadowball,sludgebomb,focusblast,thunderbolt|spa,spe",
                    "azumarill nature=adamant ability=hugepower held_item=cobblemon:choice_band moves=aquajet,playrough,waterfall,superpower|atk,hp"},
            {"scizor nature=adamant ability=technician held_item=cobblemon:choice_band moves=bulletpunch,uturn,knockoff,superpower|atk,hp",
                    "hydreigon nature=timid ability=levitate held_item=cobblemon:choice_specs moves=dracometeor,darkpulse,flamethrower,earthpower|spa,spe",
                    "lucario nature=timid ability=justified held_item=cobblemon:life_orb moves=aurasphere,flashcannon,nastyplot,vacuumwave|spa,spe",
                    "togekiss nature=timid ability=serenegrace held_item=cobblemon:leftovers moves=airslash,dazzlinggleam,roost,nastyplot|spa,spe",
                    "ferrothorn nature=relaxed ability=ironbarbs held_item=cobblemon:leftovers moves=gyroball,powerwhip,leechseed,stealthrock|hp,def",
                    "salamence nature=naive ability=intimidate held_item=cobblemon:life_orb moves=dragondance,outrage,earthquake,fireblast|atk,spe"}};

    /** Species of every team (the fallback chain of wild battles uses them too). */
    public static String[] allSpecies() {
        List<String> out = new ArrayList<>();
        for (String[] t : TEAMS) for (String s : t) out.add(s.substring(0, s.indexOf(' ')));
        return out.toArray(new String[0]);
    }

    /** Level of the Mayor's team for this player: best party level + mayorTeamLevelBonus, clamped (config). */
    public static int teamLevel(int bestPartyLevel) {
        NpcConfig c = NpcConfig.INSTANCE;
        return Math.max(c.mayorTeamMinLevel, Math.min(c.mayorTeamMaxLevel, bestPartyLevel + c.mayorTeamLevelBonus));
    }

    /** Best level in the player's party (0 if it cannot be read). */
    public static int bestPartyLevel(ServerPlayer p) {
        return TrainerBattle.bestPartyLevel(p); // 1.9.0
    }

    /** The PokemonProperties strings of one team at that level (pure; the selftest checks them). */
    public static List<String> teamSpecs(int team, int level) {
        List<String> out = new ArrayList<>();
        for (String s : TEAMS[Math.floorMod(team, TEAMS.length)]) {
            String props = s.substring(0, s.indexOf('|'));
            int sp = props.indexOf(' ');
            out.add(props.substring(0, sp) + " level=" + level + " min_perfect_ivs=6 uncatchable=yes" + props.substring(sp));
        }
        return out;
    }

    /** 1.9.0: teamSpecs plus each set's "|atk,spe" EV suffix (what TrainerBattle builds the team from). */
    static List<String> battleSpecs(int team, int level) {
        List<String> specs = teamSpecs(team, level), out = new ArrayList<>();
        String[] raw = TEAMS[Math.floorMod(team, TEAMS.length)];
        for (int i = 0; i < specs.size(); i++) out.add(specs.get(i) + raw[i].substring(raw[i].indexOf('|')));
        return out;
    }

    // ------------------------------------------------------------------ start

    /**
     * Starts the battle. Returns null when it started, otherwise ERR_NO_POKEMON (no Pokémon able to fight), ERR_BUSY
     * (already in a battle) or ERR_FAILED (Cobblemon refused it or its API changed).
     */
    @Nullable
    public static String start(ServerPlayer p, Entity mayor, String trainerName, End end) {
        if (!CobblemonBattles.available()) return ERR_FAILED;
        if (TrainerBattle.active(p.getUUID())) return ERR_BUSY;
        NpcConfig c = NpcConfig.INSTANCE;
        int level = teamLevel(bestPartyLevel(p));
        List<String> specs = battleSpecs(p.getRandom().nextInt(TEAMS.length), level);
        String err = TrainerBattle.start(p, mayor, trainerName, specs, c.mayorAiSkill, c.mayorWalkAwayBlocks, (server, player, r, reason) -> {
            MAYOR.remove(player);
            end.onEnd(server, player, r == TrainerBattle.Result.WIN ? Result.WIN : Result.LOSS, reason);
        });
        if (err == null) MAYOR.add(p.getUUID());
        return err;
    }
}
