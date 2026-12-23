package dev.tcgshop.packhard;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0 selftest "pack_hard" (pure, touches no file): the JSON5 / TOML key edits of Pack Hard Mode on copies of the
 * real COBBLEVERSE configs (fightorflight.json5, lenientdeath.json5 with its nested "enabled" keys and block comments,
 * forgivingvoid-common.toml, cobblemon main.json with CRLF), keys inside comments ignored, missing keys refused,
 * set + restore gives back the exact original text, and the No Hunger / No Ender Dragon datapack name match.
 */
public final class PackHardSelfTest {
    private PackHardSelfTest() {}

    private static int checks;

    private static void check(boolean ok, String what, List<String> fails) {
        checks++;
        if (!ok) fails.add(what);
    }

    static final String FOF = "{\n"
            + "\t// Do more aggressive Pokemon fight back when provoked?\n"
            + "\t\"do_pokemon_attack\": false,\n"
            + "\t// Do especially aggressive Pokemon attack unprovoked? \"do_pokemon_attack_unprovoked\": true\n"
            + "\t\"do_pokemon_attack_unprovoked\": false,\n"
            + "\t// do_pokemon_attack_unprovoked needs to be set to true\n"
            + "\t\"light_dependent_unprovoked_attack\": true,\n"
            + "\t\"aggressive_nature\": [\n\t\t\"sassy\",\n\t\t\"hardy\"\n\t],\n"
            + "\t\"minimum_attack_level\": 15\n"
            + "}";

    static final String LENIENT = "{\n"
            + "\t/* The default enabled state for players.\n\t   enabled: true\n\t*/\n"
            + "\tdefaultEnabledForPlayer: true,\n"
            + "\textendedDeathItemLifetime: {\n\t\t/* Should this feature be enabled? */\n\t\tenabled: true,\n\t},\n"
            + "\tpreserveItemsOnDeath: {\n"
            + "\t\t/* Should this feature be enabled?\n\t\t   Options: yes, per_player, no\n\t\t   Default: yes\n\t\t*/\n"
            + "\t\tenabled: \"yes\",\n"
            + "\t\tnbt: {\n\t\t\tenabled: false,\n\t\t\tnbtKey: 'it\\'s \"enabled\": x',\n\t\t},\n"
            + "\t},\n"
            + "}\n";

    static final String VOID = "\n# Prevent death on void fall (limits damage to leave at least 0.5 hearts)\n"
            + "preventDeath = true\n"
            + "# preventDeath = true in a comment\n"
            + "entityAllowList = [ \"minecraft:player\" ]\n"
            + "triggerInEnd = true # trailing comment\n"
            + "\n[client]\n"
            + "\tpreventDeath = true\n";

    static final String COBBLEMON = "{\r\n  \"maxPokemonLevel\": 100,\r\n  \"playerDamagePokemon\": false,\r\n  \"name\": \"playerDamagePokemon\"\r\n}\r\n";

    public static String run() {
        checks = 0;
        List<String> fails = new ArrayList<>();
        PackHardText.Syntax J = PackHardText.Syntax.JSON5, T = PackHardText.Syntax.TOML;

        // ---------------------------------------------------------------- fightorflight.json5
        check("false".equals(PackHardText.get(FOF, "do_pokemon_attack", J)), "fof get do_pokemon_attack", fails);
        check("false".equals(PackHardText.get(FOF, "do_pokemon_attack_unprovoked", J)), "fof key in comment ignored", fails);
        check("true".equals(PackHardText.get(FOF, "light_dependent_unprovoked_attack", J)), "fof light", fails);
        check("15".equals(PackHardText.get(FOF, "minimum_attack_level", J)), "fof last key (no comma)", fails);
        check("[\n\t\t\"sassy\",\n\t\t\"hardy\"\n\t]".equals(PackHardText.get(FOF, "aggressive_nature", J)), "fof array value", fails);
        check(PackHardText.get(FOF, "sassy", J) == null, "array string is not a key", fails);
        String f1 = PackHardText.set(FOF, "do_pokemon_attack", "true", J);
        check(f1 != null && f1.equals(FOF.replace("\"do_pokemon_attack\": false", "\"do_pokemon_attack\": true")), "fof set changes only the value", fails);
        check(f1 != null && "false".equals(PackHardText.get(f1, "do_pokemon_attack_unprovoked", J)), "fof neighbour untouched", fails);
        check(f1 != null && FOF.equals(PackHardText.set(f1, "do_pokemon_attack", "false", J)), "fof restore = original", fails);
        check(PackHardText.set(FOF, "not_a_key", "true", J) == null, "missing key refused", fails);

        // ---------------------------------------------------------------- lenientdeath.json5 (nested, bare keys)
        check("\"yes\"".equals(PackHardText.get(LENIENT, "preserveItemsOnDeath.enabled", J)), "lenient nested enabled", fails);
        check("true".equals(PackHardText.get(LENIENT, "extendedDeathItemLifetime.enabled", J)), "lenient other object", fails);
        check("false".equals(PackHardText.get(LENIENT, "preserveItemsOnDeath.nbt.enabled", J)), "lenient depth 3", fails);
        check(PackHardText.get(LENIENT, "enabled", J) == null, "no top-level enabled (comments, nested)", fails);
        check("true".equals(PackHardText.get(LENIENT, "defaultEnabledForPlayer", J)), "lenient bare key after block comment", fails);
        String l1 = PackHardText.set(LENIENT, "preserveItemsOnDeath.enabled", "\"no\"", J);
        check(l1 != null && l1.equals(LENIENT.replace("enabled: \"yes\"", "enabled: \"no\"")), "lenient set", fails);
        check(l1 != null && "true".equals(PackHardText.get(l1, "extendedDeathItemLifetime.enabled", J)), "lenient sibling untouched", fails);
        check(l1 != null && LENIENT.equals(PackHardText.set(l1, "preserveItemsOnDeath.enabled", "\"yes\"", J)), "lenient restore = original", fails);

        // ---------------------------------------------------------------- forgivingvoid-common.toml
        check("true".equals(PackHardText.get(VOID, "preventDeath", T)), "toml get", fails);
        check("true".equals(PackHardText.get(VOID, "triggerInEnd", T)), "toml value before trailing comment", fails);
        check("[ \"minecraft:player\" ]".equals(PackHardText.get(VOID, "entityAllowList", T)), "toml array", fails);
        check("true".equals(PackHardText.get(VOID, "client.preventDeath", T)), "toml table key", fails);
        check(PackHardText.get(VOID, "nope", T) == null, "toml missing", fails);
        String v1 = PackHardText.set(VOID, "preventDeath", "false", T);
        check(v1 != null && v1.contains("\npreventDeath = false\n") && v1.contains("# preventDeath = true in a comment")
                && v1.contains("\tpreventDeath = true\n"), "toml set only the top-level key", fails);
        String v2 = v1 == null ? null : PackHardText.set(v1, "triggerInEnd", "false", T);
        check(v2 != null && v2.contains("triggerInEnd = false # trailing comment"), "toml keeps trailing comment", fails);
        String v3 = v2 == null ? null : PackHardText.set(PackHardText.set(v2, "triggerInEnd", "true", T), "preventDeath", "true", T);
        check(VOID.equals(v3), "toml restore = original", fails);

        // ---------------------------------------------------------------- cobblemon main.json (CRLF)
        check("false".equals(PackHardText.get(COBBLEMON, "playerDamagePokemon", J)), "json get (CRLF)", fails);
        String c1 = PackHardText.set(COBBLEMON, "playerDamagePokemon", "true", J);
        check(c1 != null && c1.contains("\"playerDamagePokemon\": true,\r\n") && c1.contains("\"name\": \"playerDamagePokemon\"")
                && c1.chars().filter(ch -> ch == '\r').count() == COBBLEMON.chars().filter(ch -> ch == '\r').count(), "json set keeps CRLF + string value", fails);
        check(c1 != null && COBBLEMON.equals(PackHardText.set(c1, "playerDamagePokemon", "false", J)), "json restore = original", fails);

        // ---------------------------------------------------------------- the pack's real key list + datapack names
        for (PackHard.KeyEdit k : PackHard.KEYS)
            check(k.hardValue() != null && !k.hardValue().isEmpty() && PackHard.STEPS.contains(k.step()), "key table " + k.path(), fails);
        check(PackHardText.syntaxOf("forgivingvoid-common.toml") == T && PackHardText.syntaxOf("lenientdeath.json5") == J, "syntax by name", fails);
        check(PackHardText.softenerPack("COBBLEVERSE - No Hunger.zip"), "No Hunger zip", fails);
        check(PackHardText.softenerPack("COBBLEVERSE - No Ender Dragon.zip"), "No Ender Dragon zip", fails);
        check(PackHardText.softenerPack("cobbleverse_no_hunger_v2"), "No Hunger folder", fails);
        check(!PackHardText.softenerPack("COBBLEVERSE-DP-v23-CF.zip"), "main DP kept", fails);
        check(!PackHardText.softenerPack("COBBLEVERSE-Johto-DP.zip") && !PackHardText.softenerPack("Terralith-DP.zip"), "region DPs kept", fails);
        check(!PackHardText.softenerPack(PackHard.DISABLED_DIR), "disabled folder is not a pack", fails);

        return fails.isEmpty() ? "OK (" + checks + " checks)" : "FAIL " + fails.size() + ": " + String.join("; ", fails.subList(0, Math.min(12, fails.size())));
    }
}
