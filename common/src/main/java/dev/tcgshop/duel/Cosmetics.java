package dev.tcgshop.duel;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.tcgshop.collection.CollectionService;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Duel mode cosmetics: 3D coins and board backgrounds. Unlocked by League rank (including the best
 * rank reached), by achievements (wins, matches, streaks, packs opened) or as rare loot when opening packs.
 * The server decides what you have; the client only draws what it is told.
 */
public final class Cosmetics {
    private Cosmetics() {}

    /**
     * How it is obtained. RANK uses the best rank reached; PEAK the best rating.
     * 1.8.0: CHALLENGE (a PvE challenge or the Challenger pays it) and PASS (the duel pass track) are only given by
     * {@link #grant}; they are never met by progress.
     */
    public enum Rule { FREE, RANK, PEAK, WINS, AI_WINS, PLAYED, STREAK, PACKS, LOOT, CHALLENGE, PASS,
        /** 2.2.1: a collector coin (tcgshop:tcg_coin): registered by right-clicking the coin item (coins.TcgCoins). */
        ITEM }

    /** 1.8.0: every cosmetic kind; the key of an unlocked one is "<prefix>:<id>" (coin:gold, sleeve:gym_fire...). */
    public enum Kind {
        COIN("coin"), BOARD("board"), SLEEVE("sleeve"), PLAYMAT("playmat"), BINDER_COVER("binder_cover"), PHONE_FRAME("phone_frame");
        public final String prefix;

        Kind(String prefix) { this.prefix = prefix; }

        @Nullable
        public static Kind byPrefix(String p) {
            for (Kind k : values()) if (k.prefix.equals(p)) return k;
            return null;
        }
    }

    /**
     * 1.8.0: sleeves (card backs), playmats, binder covers and phone frames. Two colours: main and trim. The client
     * draws them from these colours (no copyrighted art). Name: tcgshop.cos.<prefix>.<id>.
     */
    public record Extra(String id, Kind kind, Rule rule, int arg, int color, int trim) {
        public String key() { return kind.prefix + ":" + id; }
    }

    public static final List<Extra> EXTRAS = buildExtras();

    private static List<Extra> buildExtras() {
        List<Extra> l = new ArrayList<>();
        // free defaults
        l.add(new Extra("classic", Kind.SLEEVE, Rule.FREE, 0, 0xFF2D64B8, 0xFFF4F6FA));
        l.add(new Extra("classic", Kind.PLAYMAT, Rule.FREE, 0, 0xFF2F6B3A, 0xFFE8E2C8));
        l.add(new Extra("classic", Kind.BINDER_COVER, Rule.FREE, 0, 0xFF3A3F55, 0xFFC0C8D4));
        l.add(new Extra("classic", Kind.PHONE_FRAME, Rule.FREE, 0, 0xFF1A1A1E, 0xFF5B5F70));
        // 1.8.0 gyms: one sleeve per type badge
        String[][] gyms = {{"grass", "FF3FA34D", "FFE8FFD8"}, {"fire", "FFE0402A", "FFFFD34D"}, {"water", "FF2E86DE", "FFE6F6FF"},
                {"lightning", "FFF5C542", "FF2B2B33"}, {"psychic", "FFB04BC9", "FFFFE0FA"}, {"fighting", "FFB8622A", "FFFFE2C2"},
                {"darkness", "FF2A2A3A", "FFE33B3B"}, {"metal", "FF8E99A8", "FFF4F6FA"}};
        for (String[] g : gyms)
            l.add(new Extra("gym_" + g[0], Kind.SLEEVE, Rule.CHALLENGE, 0, (int) Long.parseLong(g[1], 16), (int) Long.parseLong(g[2], 16)));
        l.add(new Extra("elite_four", Kind.PLAYMAT, Rule.CHALLENGE, 0, 0xFF4B2A7A, 0xFFF2C14E));
        l.add(new Extra("champion", Kind.BINDER_COVER, Rule.CHALLENGE, 0, 0xFF8A1C1C, 0xFFF2C14E));
        l.add(new Extra("rocket", Kind.PHONE_FRAME, Rule.CHALLENGE, 0, 0xFF1A1A1E, 0xFFD62828));
        l.add(new Extra("rocket", Kind.SLEEVE, Rule.CHALLENGE, 0, 0xFF26262C, 0xFFD62828));
        l.add(new Extra("fossil", Kind.BINDER_COVER, Rule.CHALLENGE, 0, 0xFF8A6A3A, 0xFFE8D8B0));
        l.add(new Extra("fossil", Kind.PLAYMAT, Rule.CHALLENGE, 0, 0xFFA07840, 0xFF4A3A28));
        l.add(new Extra("mono_cup", Kind.SLEEVE, Rule.CHALLENGE, 0, 0xFFFFFFFF, 0xFF3A6FD8));
        l.add(new Extra("retro", Kind.PLAYMAT, Rule.CHALLENGE, 0, 0xFF6E8C94, 0xFFFFC928));
        l.add(new Extra("glc", Kind.PHONE_FRAME, Rule.CHALLENGE, 0, 0xFF0E4A4A, 0xFF3FB8A8));
        l.add(new Extra("expanded", Kind.SLEEVE, Rule.CHALLENGE, 0, 0xFF1F4E9C, 0xFFF2C14E));
        // 1.8.0 Challenger: the ribbon sleeve and one playmat per challenger of the ladder (challengers.json)
        l.add(new Extra("challenger", Kind.SLEEVE, Rule.CHALLENGE, 0, 0xFFD94BC9, 0xFFFFF4D0));
        l.add(new Extra("challenger_ladder", Kind.PHONE_FRAME, Rule.CHALLENGE, 0, 0xFFFFFFFF, 0xFFD94BC9));
        String[][] ch = {{"kael", "FF5B3596"}, {"rina", "FFC99A1E"}, {"orin", "FF3A8FC8"}, {"vesper", "FF2A1840"}, {"juno", "FFE06FD8"},
                {"brask", "FF7D8894"}, {"selka", "FF1F7A70"}, {"tamsin", "FFB83A18"}, {"corvin", "FF242B52"}, {"aurelia", "FFF2C14E"}};
        for (String[] c : ch)
            l.add(new Extra("ch_" + c[0], Kind.PLAYMAT, Rule.CHALLENGE, 0, (int) Long.parseLong(c[1], 16), 0xFFFFF4D0));
        // 1.8.0 duel pass track (granted by duel/quests through grant())
        l.add(new Extra("pass_bronze", Kind.SLEEVE, Rule.PASS, 0, 0xFFB0763A, 0xFFFFE2C2));
        l.add(new Extra("pass_silver", Kind.PLAYMAT, Rule.PASS, 0, 0xFFC0C8D4, 0xFF3A4478));
        l.add(new Extra("pass_gold", Kind.BINDER_COVER, Rule.PASS, 0, 0xFFFFC233, 0xFF8A6A1A));
        l.add(new Extra("pass_platinum", Kind.PHONE_FRAME, Rule.PASS, 0, 0xFF6FE3D9, 0xFF1A1F3D));
        l.add(new Extra("pass_master", Kind.SLEEVE, Rule.PASS, 0, 0xFF8F5BD8, 0xFFFFD34D));
        l.addAll(dev.tcgshop.world.tower.Towers.cosmetics()); // 1.9.0
        l.addAll(dev.tcgshop.world.npcshop.ShopExclusives.cosmetics()); // 1.9.0
        l.addAll(dev.tcgshop.world.gym.GymLeaders.cosmetics()); // 1.9.0: gym sleeves, Champion of Champions playmat + frame
        // 2.3.0 (partners phase 3): one sleeve per partner in the partner's accent colour, granted at bond 45
        for (dev.tcgshop.partners.Partners.Partner pt : dev.tcgshop.partners.Partners.get().partners())
            l.add(new Extra("partner_" + pt.id(), Kind.SLEEVE, Rule.CHALLENGE, 0, pt.accent(), 0xFFFFF4E8));
        return List.copyOf(l);
    }

    @Nullable
    public static Extra extra(Kind kind, String id) {
        for (Extra x : EXTRAS) if (x.kind == kind && x.id.equals(id)) return x;
        return null;
    }

    /** 1.8.0: does a cosmetic with that key ("coin:gold", "sleeve:gym_fire"...) exist? */
    public static boolean exists(String key) {
        int i = key.indexOf(':');
        if (i <= 0) return false;
        Kind k = Kind.byPrefix(key.substring(0, i));
        String id = key.substring(i + 1);
        if (k == null) return false;
        return switch (k) {
            case COIN -> coin(id) != null;
            case BOARD -> board(id) != null;
            default -> extra(k, id) != null;
        };
    }

    /** 1.8.0: translation key of a cosmetic's name. */
    public static String nameKey(String key) {
        int i = key.indexOf(':');
        String p = i < 0 ? key : key.substring(0, i), id = i < 0 ? "" : key.substring(i + 1);
        if (p.equals("coin")) return "tcgshop.coin." + id;
        if (p.equals("board")) return "tcgshop.board." + id;
        return "tcgshop.cos." + p + "." + id;
    }

    /** Coin face emblems (the reverse always has a star). */
    public static final int E_BALL = 0, E_STAR = 1, E_BOLT = 2, E_FLAME = 3, E_DROP = 4, E_LEAF = 5, E_MOON = 6, E_SUN = 7,
            E_CROWN = 8, E_GEM = 9, E_SNOW = 10, E_HEART = 11, E_SPIRAL = 12, E_SHIELD = 13;
    /** Effects: rainbow shine on the edge / sparkles. */
    public static final int FX_NONE = 0, FX_RAINBOW = 1, FX_SPARKLE = 2;
    /** Loot chance per pack (EconomyConfig). */
    public static double LOOT_CHANCE = 1 / 140.0;

    public record Coin(String id, Rule rule, int arg, int rim, int face, int faceDark, int emA, int emB, int emblem, int fx) {}

    public record Board(String id, Rule rule, int arg, int accent) {}

    /** 2.2.1: the League coins, then the collector coins of coins.CoinDesigns (appended: earlier indices never move). */
    public static final List<Coin> COINS = withCollectorCoins(List.of(
            new Coin("gold", Rule.FREE, 0, 0xFFB8860B, 0xFFF5C542, 0xFFC99A1E, 0xFFE0302A, 0xFFF7F3E8, E_BALL, FX_NONE),
            new Coin("copper", Rule.FREE, 0, 0xFF7A3E1D, 0xFFD9824A, 0xFF9C5228, 0xFFFFE2C2, 0xFF6B3415, E_STAR, FX_NONE),
            new Coin("silver", Rule.PLAYED, 3, 0xFF8E99A8, 0xFFE3E8EF, 0xFFA9B4C2, 0xFF3A6FD8, 0xFFF4F6FA, E_BALL, FX_NONE),
            new Coin("great", Rule.RANK, 1, 0xFF1F4E9C, 0xFF5B9BE8, 0xFF2D64B8, 0xFFE33B3B, 0xFFF4F6FA, E_BALL, FX_NONE),
            new Coin("ultra", Rule.RANK, 2, 0xFF1A1A1E, 0xFF3C3C44, 0xFF26262C, 0xFFFFC928, 0xFFF4F6FA, E_BALL, FX_NONE),
            new Coin("platinum", Rule.RANK, 3, 0xFF6E8C94, 0xFFD4ECEF, 0xFF8FB2BA, 0xFF2BB5A8, 0xFFFFFFFF, E_SHIELD, FX_NONE),
            new Coin("diamond", Rule.RANK, 4, 0xFF2A6FA8, 0xFFB9E4FF, 0xFF6FB6E6, 0xFF4FD2FF, 0xFFFFFFFF, E_GEM, FX_SPARKLE),
            new Coin("master", Rule.RANK, 5, 0xFF4B2A7A, 0xFF8F5BD8, 0xFF5B3596, 0xFFD94BC9, 0xFFEDE3FF, E_BALL, FX_SPARKLE),
            new Coin("champion", Rule.PEAK, 1850, 0xFF8A1C1C, 0xFFF2C14E, 0xFFB8862A, 0xFFD62828, 0xFFFFF4D0, E_CROWN, FX_SPARKLE),
            new Coin("legend", Rule.PEAK, 2000, 0xFFFFFFFF, 0xFFFFF1C9, 0xFFE8C77A, 0xFFFF9E2C, 0xFFFFFFFF, E_SUN, FX_RAINBOW),
            new Coin("volt", Rule.WINS, 5, 0xFF8A6A00, 0xFFFFE04A, 0xFFD9A800, 0xFF2B2B33, 0xFFFFFFFF, E_BOLT, FX_NONE),
            new Coin("ember", Rule.WINS, 10, 0xFF7A1A0A, 0xFFF26B3A, 0xFFB83A18, 0xFFFFD34D, 0xFFFFF0C0, E_FLAME, FX_NONE),
            new Coin("tide", Rule.WINS, 25, 0xFF0D3F73, 0xFF4FA3E8, 0xFF1F6CB8, 0xFFE6F6FF, 0xFFBDE3FF, E_DROP, FX_NONE),
            new Coin("shield", Rule.WINS, 50, 0xFF4A525C, 0xFFB7C1CC, 0xFF7D8894, 0xFF2F3A48, 0xFFE8EDF2, E_SHIELD, FX_NONE),
            new Coin("verdant", Rule.AI_WINS, 10, 0xFF1F5A2A, 0xFF6CC46F, 0xFF33884A, 0xFFE8FFD8, 0xFFB9F0A8, E_LEAF, FX_NONE),
            new Coin("frost", Rule.AI_WINS, 25, 0xFF4F7FA0, 0xFFDDF4FF, 0xFF9CCDE8, 0xFF3A8FC8, 0xFFFFFFFF, E_SNOW, FX_SPARKLE),
            new Coin("lunar", Rule.STREAK, 3, 0xFF1A1F3D, 0xFF3A4478, 0xFF242B52, 0xFFF2E6A8, 0xFFFFFFFF, E_MOON, FX_NONE),
            new Coin("solar", Rule.STREAK, 5, 0xFFA34A00, 0xFFFFB347, 0xFFE07B12, 0xFFFFF4C2, 0xFFFFFFFF, E_SUN, FX_NONE),
            new Coin("heart", Rule.PLAYED, 10, 0xFFA8326E, 0xFFFFB0D4, 0xFFE070A6, 0xFFE0245E, 0xFFFFFFFF, E_HEART, FX_NONE),
            new Coin("mind", Rule.PLAYED, 50, 0xFF5A1A6E, 0xFFE06FD8, 0xFFA03CA8, 0xFFFFE0FA, 0xFFFFFFFF, E_SPIRAL, FX_NONE),
            new Coin("premier", Rule.PACKS, 25, 0xFFB0B0B8, 0xFFFFFFFF, 0xFFDADADF, 0xFFE33B3B, 0xFFFFFFFF, E_BALL, FX_NONE),
            new Coin("luxury", Rule.PACKS, 100, 0xFF8A6A1A, 0xFF2A2A30, 0xFF16161A, 0xFFE8B730, 0xFFE33B3B, E_BALL, FX_NONE),
            new Coin("obsidian", Rule.PACKS, 500, 0xFF101014, 0xFF2E2440, 0xFF1A1426, 0xFFB06BFF, 0xFFE8D8FF, E_GEM, FX_SPARKLE),
            new Coin("clover", Rule.LOOT, 0, 0xFF2E6B1F, 0xFFE8D27A, 0xFFB89A3A, 0xFF3FA34D, 0xFFFFFFFF, E_LEAF, FX_SPARKLE),
            new Coin("shiny", Rule.LOOT, 0, 0xFFFFFFFF, 0xFFF0F4FF, 0xFFB8C4E8, 0xFFFFD34D, 0xFFFFFFFF, E_STAR, FX_RAINBOW),
            new Coin("phantom", Rule.LOOT, 0, 0xFF2A1840, 0xFF7E5BB0, 0xFF4A3270, 0xFFE0D0FF, 0xFFB090E0, E_MOON, FX_SPARKLE),
            new Coin("wyrm", Rule.LOOT, 0, 0xFF0E4A4A, 0xFF3FB8A8, 0xFF1F7A70, 0xFFFFD34D, 0xFFFFF0C0, E_FLAME, FX_SPARKLE)
    ));

    private static List<Coin> withCollectorCoins(List<Coin> league) {
        List<Coin> all = new ArrayList<>(league);
        all.addAll(dev.tcgshop.coins.CoinDesigns.cosmetics()); // 2.2.1
        return List.copyOf(all);
    }

    public static final List<Board> BOARDS = List.of(
            new Board("classic", Rule.FREE, 0, 0xFF7FB2E5),
            new Board("pokeball", Rule.FREE, 0, 0xFFE33B3B),
            new Board("meadow", Rule.PLAYED, 1, 0xFF56B85A),
            new Board("ocean", Rule.PLAYED, 5, 0xFF2E86DE),
            new Board("blaze", Rule.WINS, 3, 0xFFF26B3A),
            new Board("storm", Rule.WINS, 10, 0xFFFFD23F),
            new Board("glacier", Rule.AI_WINS, 5, 0xFF8FD8FF),
            new Board("psyche", Rule.AI_WINS, 20, 0xFFE06FD8),
            new Board("haunt", Rule.STREAK, 3, 0xFF7E5BB0),
            new Board("pixie", Rule.PLAYED, 25, 0xFFFF9EC8),
            new Board("forge", Rule.RANK, 1, 0xFF9AA6B4),
            new Board("canyon", Rule.RANK, 2, 0xFFC08A4E),
            new Board("dragon", Rule.RANK, 3, 0xFF3FB8A8),
            new Board("midnight", Rule.RANK, 4, 0xFF3A4478),
            new Board("master", Rule.RANK, 5, 0xFF8F5BD8),
            new Board("champion", Rule.PEAK, 1850, 0xFFF2C14E),
            new Board("cosmos", Rule.PEAK, 2000, 0xFF6B4FD8),
            new Board("toxic", Rule.PACKS, 50, 0xFFA55BD8),
            new Board("dojo", Rule.WINS, 25, 0xFFD84B3A),
            new Board("sakura", Rule.PACKS, 200, 0xFFFFB7C9),
            new Board("prism", Rule.STREAK, 7, 0xFFFFFFFF)
    );

    public static int coinIndex(String id) {
        for (int i = 0; i < COINS.size(); i++) if (COINS.get(i).id.equals(id)) return i;
        return 0;
    }

    public static int boardIndex(String id) {
        for (int i = 0; i < BOARDS.size(); i++) if (BOARDS.get(i).id.equals(id)) return i;
        return 0;
    }

    @Nullable
    public static Coin coin(String id) {
        for (Coin c : COINS) if (c.id.equals(id)) return c;
        return null;
    }

    @Nullable
    public static Board board(String id) {
        for (Board b : BOARDS) if (b.id.equals(id)) return b;
        return null;
    }

    // ------------------------------------------------------------------ server

    /** Progress of a rule for this player (for the achievements bar) and whether it is already met. */
    public static int progress(Rule r, League.Entry e, int packs) {
        return switch (r) {
            case RANK -> League.rank(e.peak);
            case PEAK -> e.peak;
            case WINS -> e.wins;
            case AI_WINS -> e.aiWins;
            case PLAYED -> e.played;
            case STREAK -> e.bestStreak;
            case PACKS -> packs;
            default -> 0;
        };
    }

    public static boolean met(Rule r, int arg, League.Entry e, int packs) {
        return switch (r) {
            case FREE -> true;
            case LOOT, CHALLENGE, PASS, ITEM -> false; // 1.8.0: only granted (2.2.1: ITEM = a registered collector coin)
            default -> progress(r, e, packs) >= arg;
        };
    }

    private static int packs(ServerPlayer p) {
        try { return CollectionService.playerData(p).packsOpened; } catch (Exception ex) { return 0; }
    }

    public static boolean owns(League.Entry e, String key) {
        if (key.startsWith("coin:")) {
            Coin c = coin(key.substring(5));
            return c != null && (c.rule == Rule.FREE || e.unlocked.contains(key));
        }
        if (key.startsWith("board:")) {
            Board b = board(key.substring(6));
            return b != null && (b.rule == Rule.FREE || e.unlocked.contains(key));
        }
        int i = key.indexOf(':'); // 1.8.0: sleeves, playmats, binder covers, phone frames
        Kind k = i > 0 ? Kind.byPrefix(key.substring(0, i)) : null;
        Extra x = k == null ? null : extra(k, key.substring(i + 1));
        return x != null && (x.rule == Rule.FREE || e.unlocked.contains(key));
    }

    /** 1.8.0: equipped markers of the new kinds live in Entry.unlocked as "@<prefix>:<id>" (no League field needed). */
    private static final String EQ = "@";

    /** 1.8.0: the equipped cosmetic of a new kind (its "classic" one when none or no longer owned). */
    public static String equipped(League.Entry e, Kind kind) {
        for (String s : e.unlocked)
            if (s.startsWith(EQ + kind.prefix + ":")) {
                String id = s.substring(EQ.length() + kind.prefix.length() + 1);
                if (owns(e, kind.prefix + ":" + id)) return id;
            }
        return "classic";
    }

    /** 1.8.0: the equipped sleeve / playmat / binder cover / phone frame of a player (for renderers via sync). */
    public static String equippedOf(@Nullable ServerPlayer p, Kind kind) {
        if (p == null) return "classic";
        return equipped(League.get(p.getServer()).entry(p.getUUID(), p.getName().getString()), kind);
    }

    /**
     * 1.8.0: gives a cosmetic by key ("sleeve:gym_fire", "playmat:ch_kael", "coin:shiny"...) and announces it. Used by
     * PvE challenges, the Challenger and the duel pass. false = unknown key or already owned.
     */
    public static boolean grant(ServerPlayer p, String key) {
        if (p == null || p.getServer() == null || !exists(key)) return false;
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        if (owns(e, key)) return false;
        e.unlocked.add(key);
        lg.setDirty();
        String prefix = key.substring(0, key.indexOf(':'));
        p.displayClientMessage(Component.literal("✦ ").withStyle(ChatFormatting.YELLOW).append(Component.translatable("tcgshop.cos.granted",
                Component.translatable("tcgshop.cos.kind." + prefix), Component.translatable(nameKey(key)).withStyle(ChatFormatting.GOLD))), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.3f);
        return true;
    }

    /** Checks everything unlockable and announces what is new. Call after a match, when opening packs and when opening the League. */
    public static void check(ServerPlayer p) {
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        e.peak = Math.max(e.peak, e.rating);
        int packs = packs(p);
        List<Component> got = new ArrayList<>();
        for (Coin c : COINS) {
            if (c.rule == Rule.FREE || c.rule == Rule.LOOT) continue;
            String key = "coin:" + c.id;
            if (!e.unlocked.contains(key) && met(c.rule, c.arg, e, packs)) {
                e.unlocked.add(key);
                got.add(Component.translatable("tcgshop.cos.unlocked_coin", Component.translatable("tcgshop.coin." + c.id).withStyle(ChatFormatting.GOLD)));
            }
        }
        for (Board b : BOARDS) {
            if (b.rule == Rule.FREE || b.rule == Rule.LOOT) continue;
            String key = "board:" + b.id;
            if (!e.unlocked.contains(key) && met(b.rule, b.arg, e, packs)) {
                e.unlocked.add(key);
                got.add(Component.translatable("tcgshop.cos.unlocked_board", Component.translatable("tcgshop.board." + b.id).withStyle(ChatFormatting.AQUA)));
            }
        }
        if (!got.isEmpty()) {
            lg.setDirty();
            for (Component t : got) p.displayClientMessage(Component.literal("✦ ").withStyle(ChatFormatting.YELLOW).append(t), false);
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.3f);
        }
    }

    /** Loot: each opened pack has a small chance of containing a loot coin you don't have yet. */
    public static void rollLoot(ServerPlayer p, int packsOpened) {
        if (packsOpened <= 0) return;
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        List<Coin> left = new ArrayList<>();
        for (Coin c : COINS) if (c.rule == Rule.LOOT && !e.unlocked.contains("coin:" + c.id)) left.add(c);
        if (left.isEmpty()) return;
        double chance = 1 - Math.pow(1 - LOOT_CHANCE, packsOpened);
        if (p.getRandom().nextDouble() >= chance) return;
        Coin c = left.get(p.getRandom().nextInt(left.size()));
        e.unlocked.add("coin:" + c.id);
        lg.setDirty();
        p.displayClientMessage(Component.literal("✦ ").withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.translatable("tcgshop.cos.loot_coin", Component.translatable("tcgshop.coin." + c.id).withStyle(ChatFormatting.GOLD))), false);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    /** Equip a coin or a background (only if it is yours). */
    public static boolean equip(ServerPlayer p, String kind, String id) {
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        if (kind.equals("coin") && owns(e, "coin:" + id)) e.coin = id;
        else if (kind.equals("board") && owns(e, "board:" + id)) e.board = id;
        else {
            Kind k = Kind.byPrefix(kind); // 1.8.0: the new kinds
            if (k == null || k == Kind.COIN || k == Kind.BOARD || !owns(e, kind + ":" + id)) return false;
            e.unlocked.removeIf(s -> s.startsWith(EQ + kind + ":"));
            e.unlocked.add(EQ + kind + ":" + id);
        }
        lg.setDirty();
        return true;
    }

    public static String coinOf(@Nullable ServerPlayer p) {
        if (p == null) return "gold";
        League.Entry e = League.get(p.getServer()).entry(p.getUUID(), p.getName().getString());
        return owns(e, "coin:" + e.coin) ? e.coin : "gold";
    }

    public static String boardOf(@Nullable ServerPlayer p) {
        if (p == null) return "classic";
        League.Entry e = League.get(p.getServer()).entry(p.getUUID(), p.getName().getString());
        return owns(e, "board:" + e.board) ? e.board : "classic";
    }

    /** What is sent to the phone: equipped, unlocked and the progress of each rule. */
    public static JsonObject json(ServerPlayer p) {
        League.Entry e = League.get(p.getServer()).entry(p.getUUID(), p.getName().getString());
        int packs = packs(p);
        JsonObject o = new JsonObject();
        o.addProperty("coin", owns(e, "coin:" + e.coin) ? e.coin : "gold");
        o.addProperty("board", owns(e, "board:" + e.board) ? e.board : "classic");
        JsonArray un = new JsonArray();
        for (Coin c : COINS) if (owns(e, "coin:" + c.id)) un.add("coin:" + c.id);
        for (Board b : BOARDS) if (owns(e, "board:" + b.id)) un.add("board:" + b.id);
        for (Extra x : EXTRAS) if (owns(e, x.key())) un.add(x.key()); // 1.8.0
        o.add("unlocked", un);
        JsonObject eq = new JsonObject(); // 1.8.0: equipped sleeve / playmat / binder cover / phone frame
        for (Kind k : Kind.values()) if (k != Kind.COIN && k != Kind.BOARD) eq.addProperty(k.prefix, equipped(e, k));
        o.add("equipped", eq);
        // 1.8.0: PvE challenges + Challenger for the League "Challenges" tab (ptcg/challenge)
        try {
            o.add("challenges", dev.tcgshop.ptcg.challenge.Challenges.json(p));
        } catch (RuntimeException ex) {
            dev.tcgshop.TcgShop.LOGGER.warn("Challenges sync failed: {}", ex.toString());
        }
        JsonObject pr = new JsonObject();
        for (Rule r : Rule.values()) pr.addProperty(r.name(), progress(r, e, packs));
        o.add("progress", pr);
        o.addProperty("peak", e.peak);
        o.addProperty("streak", e.streak);
        return o;
    }
}
