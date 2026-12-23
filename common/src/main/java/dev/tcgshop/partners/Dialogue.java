package dev.tcgshop.partners;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.CallScripts;
import dev.tcgshop.calls.CallState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 2.3.0 (story phase 3, living dialogue): the server side of the variant engine ({@link LineVariants}). Every partner
 * line, generic fallback and professor script line is chosen here, never on the client, so the "heard" record
 * (CallState.Entry#heard) stays on the server and is the same on every device:
 * <ul>
 *   <li>texts / toasts / gift reactions get the chosen first-line key ({@link #text}, {@link #key});</li>
 *   <li>calls get an "lv" compound in the ring context ({@link #forCall}): the resolved bases of the greeting, the body,
 *       the goodbye and the "anything else?" line plus the bond chat index; the client plays base.1, base.2... of each.</li>
 * </ul>
 * The server cannot ask I18n which keys exist, so the jar's en_us.json key set is read once (the selftest checks en/es
 * parity, so English decides for both).
 */
public final class Dialogue {
    private Dialogue() {}

    private static volatile Map<String, List<LineVariants.Variant>> INDEX;
    private static volatile Set<String> KEYS;


    // ------------------------------------------------------------------ lang index

    private static synchronized void load() {
        if (INDEX != null) return;
        Set<String> keys = new HashSet<>();
        try (InputStream in = Dialogue.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/en_us.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                keys.addAll(o.keySet());
            }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("[dialogue] could not read en_us.json: {}", e.toString());
        }
        KEYS = keys;
        INDEX = LineVariants.index(keys);
    }

    /** Every variant family of the jar's lang (base -> variants). */
    public static Map<String, List<LineVariants.Variant>> index() {
        if (INDEX == null) load();
        return INDEX;
    }

    /** Whether a lang key exists in the jar's English lang. */
    public static boolean exists(String key) {
        if (KEYS == null) load();
        return KEYS.contains(key);
    }

    public static List<LineVariants.Variant> variants(String base) {
        List<LineVariants.Variant> l = index().get(base);
        return l == null ? List.of() : l;
    }

    /** Base of a partner's own topic ("tcgshop.pline.iono.checkin"). */
    public static String own(String partner, String topic) {
        return PartnerLines.PREFIX + partner + "." + topic;
    }

    /** Base of a generic partner reaction ("tcgshop.preact.generic.react_badge"). */
    public static String generic(String topic) {
        return PartnerLines.REACT_GENERIC_PREFIX + topic;
    }

    /** Base of a professor script ("tcgshop.call.s.checkin"). */
    public static String script(String script) {
        return "tcgshop.call.s." + script;
    }

    // ------------------------------------------------------------------ context

    /** Money bands of the broke / rich / tycoon tags (CobbleDollars on hand). */
    public static final long BROKE_BELOW = 5_000L, RICH_FROM = 5_000_000L, TYCOON_FROM = 1_000_000_000L;

    /** Pure: the bond tag of a bond value (low below 25, mid 25-64, high 65-99, max 100). */
    public static String bondTag(int bond) {
        return bond >= Bond.MAX ? "bond_max" : bond >= 65 ? "bond_high" : bond >= 25 ? "bond_mid" : "bond_low";
    }

    /** Pure: the money tags of a balance (-1 = unknown: none). */
    public static List<String> moneyTags(long money) {
        if (money < 0) return List.of();
        if (money < BROKE_BELOW) return List.of("broke");
        if (money >= TYCOON_FROM) return List.of("rich", "tycoon");
        if (money >= RICH_FROM) return List.of("rich");
        return List.of();
    }

    /** Pure: night = 13000..22999 of the day clock. */
    public static boolean night(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= 13000 && t < 23000;
    }

    /**
     * The context tags for a player (see LineVariants#TAGS): time and weather where they stand, dimension, underground,
     * story on/off and act, bond with the partner, money band, Title Match champion, late game, Fair Market, hard gyms and
     * the region they are working on. p may be null (an offline player: only the saved facts).
     */
    public static Set<String> context(MinecraftServer s, UUID u, @Nullable ServerPlayer p, @Nullable String partner) {
        Set<String> t = new LinkedHashSet<>();
        try {
            ServerLevel w = p != null ? p.serverLevel() : s.overworld();
            t.add(night(w.getDayTime()) ? "night" : "day");
            if (p != null) {
                BlockPos at = p.blockPosition().above();
                if (w.isRainingAt(at)) t.add("rain");
                if (w.isThundering() && w.isRainingAt(at)) t.add("thunder");
                if (w.dimension() == Level.NETHER) t.add("nether");
                else if (w.dimension() == Level.END) t.add("end");
                else {
                    t.add("overworld");
                    if (at.getY() < 50 && !w.canSeeSky(at)) t.add("underground");
                }
            }
        } catch (Throwable ignored) {
            // no level: no time / place tags
        }
        try {
            boolean on = dev.tcgshop.story.Story.enabled() && dev.tcgshop.story.Story.mode(s, u) == dev.tcgshop.story.StoryLogic.ON;
            t.add(on ? "story_on" : "story_off");
            dev.tcgshop.story.StoryState.Entry se = dev.tcgshop.story.StoryState.get(s).existing(u);
            if (on && se != null && se.act >= 1 && se.act <= 6) t.add("act" + se.act);
            if (dev.tcgshop.story.Story.champion(s, u)) t.add("champion");
            if (dev.tcgshop.story.FairMarket.active()) t.add("fair_market");
        } catch (Throwable ignored) {
            // story unavailable
        }
        try {
            t.add(dev.tcgshop.shop.ShopZones.highestOwned(s, u) != null ? "shop" : "no_shop"); // 2.6.1
        } catch (Throwable ignored) {
            // shops unavailable: neither tag, so nobody talks about a shop
        }
        if (partner != null && !partner.isEmpty()) {
            CallState.Entry e = CallState.get(s).existing(u);
            t.add(bondTag(e == null ? 0 : e.bondOf(partner)));
        }
        if (p != null) {
            try {
                if (dev.tcgshop.economy.CobbleDollarsBridge.isAvailable())
                    t.addAll(moneyTags(dev.tcgshop.economy.CobbleDollarsBridge.getBalance(p)));
            } catch (Throwable ignored) {
                // no bank
            }
            try {
                String r = dev.tcgshop.progress.Progress.snapshot(p).region();
                if (r != null && CallScripts.REGIONS.contains(r)) t.add(r);
            } catch (Throwable ignored) {
                // progress unavailable
            }
        }
        try {
            if (dev.tcgshop.lategame.LateGame.reached(s, u)) t.add("lategame");
        } catch (Throwable ignored) {
            // late game unavailable
        }
        if (dev.tcgshop.calls.Calls.hardModeOn()) t.add("hard");
        return t;
    }

    // ------------------------------------------------------------------ picking

    /**
     * Picks a variant of one base for a player and records it as heard. Returns the variant's suffix ("" = variant 1), or
     * null when the base has no eligible variant (the caller falls back).
     */
    public static @Nullable String pick(MinecraftServer s, UUID u, String base, Set<String> ctx) {
        List<LineVariants.Variant> vs = variants(base);
        if (vs.isEmpty()) return null;
        CallState st = CallState.get(s);
        CallState.Entry e = st.entry(u);
        String rk = LineVariants.recordKey(base);
        long state = e.heard.getOrDefault(rk, 0L);
        long seed = u.getMostSignificantBits() * 31 + u.getLeastSignificantBits() ^ ((long) base.hashCode() << 17);
        LineVariants.Choice c = LineVariants.choose(vs, ctx, state, seed);
        if (c.variant() == null) return null;
        if (vs.size() > 1) { // a lone variant needs no record (keeps the save small)
            e.heard.put(rk, c.state());
            st.setDirty();
        }
        return c.variant().suffix();
    }

    /** The first base (in order) with an eligible variant, resolved to base + suffix; null = none. */
    public static @Nullable String resolve(MinecraftServer s, UUID u, List<String> bases, Set<String> ctx) {
        for (String b : bases) {
            if (b == null) continue;
            String suf = pick(s, u, b, ctx);
            if (suf != null) return b + suf;
        }
        return null;
    }

    /** The chosen first-line key of the first base that has one, else {@code fallback}. */
    public static String key(MinecraftServer s, UUID u, List<String> bases, Set<String> ctx, String fallback) {
        String r = resolve(s, u, bases, ctx);
        return r == null ? fallback : LineVariants.first(r, "");
    }

    /**
     * A single-line text of a partner topic: their own variants (any partner with lines), else the generic family
     * ({@code genericBase}, may be null), else the fallback key.
     */
    public static Component text(MinecraftServer s, UUID u, @Nullable ServerPlayer p, Partners.Partner pt, List<String> topics,
                                 @Nullable String genericBase, Set<String> extra, String fallback, Object... args) {
        Set<String> ctx = context(s, u, p, pt == null ? null : pt.id());
        if (extra != null) ctx.addAll(extra);
        List<String> bases = new ArrayList<>();
        if (pt != null) for (String t : topics) bases.add(own(pt.id(), t));
        if (genericBase != null) bases.add(genericBase);
        return Component.translatable(key(s, u, bases, ctx, fallback), args);
    }

    // ------------------------------------------------------------------ calls

    /**
     * The "lv" compound of a ringing call: greet / body / bye / ask = resolved bases (base + suffix, the client adds .1,
     * .2...), chat = the bond chat index (-1 none). Missing entries = the client's own 2.2.0 fallbacks.
     */
    public static CompoundTag forCall(ServerPlayer p, CallQueue.Call c, String partner) {
        CompoundTag lv = new CompoundTag();
        if (c == null) return lv;
        MinecraftServer s = p.server;
        UUID u = p.getUUID();
        try {
            boolean hasPartner = partner != null && !partner.isEmpty() && Partners.find(partner) != null;
            Set<String> ctx = context(s, u, p, hasPartner ? partner : null);
            String script = c.script();
            boolean voiced = hasPartner && PartnerLines.voiced(partner);
            if (hasPartner) {
                putIf(lv, "greet", resolve(s, u, List.of(own(partner, PartnerLines.GREET)), ctx));
                putIf(lv, "bye", resolve(s, u, List.of(own(partner, PartnerLines.BYE)), ctx));
                putIf(lv, "ask", resolve(s, u, List.of(own(partner, PartnerLines.ASK)), ctx));
            }
            List<String> body = new ArrayList<>();
            String arg0 = c.args().length > 0 ? c.args()[0] : "";
            if ("checkin".equals(script) && !c.direct() && PartnerBond.DAILY_ARG.equals(arg0)) {
                if (hasPartner) body.add(own(partner, PartnerLines.DAILY));
            } else if ("checkin".equals(script) && !c.direct() && PartnerRewards.BIRTHDAY_ARG.equals(arg0)) {
                if (hasPartner) body.add(own(partner, PartnerLines.BIRTHDAY));
                body.add(PartnerLines.GENERIC_PREFIX + PartnerLines.BIRTHDAY);
            } else if (PartnerLines.REACT_SCRIPT.equals(script)) { // args: topic, extra tags (comma separated), line args
                if (c.args().length > 1) for (String tg : c.args()[1].split(",")) if (!tg.isBlank()) ctx.add(tg.trim());
                if (hasPartner && !arg0.isEmpty()) body.add(own(partner, arg0));
                if (!arg0.isEmpty()) body.add(generic(arg0));
            } else {
                if (voiced && script.startsWith("region_complete_"))
                    body.add(own(partner, "react_region_" + script.substring("region_complete_".length())));
                if (voiced) body.add(own(partner, PartnerLines.topic(script)));
                body.add(script(script));
            }
            putIf(lv, "body", resolve(s, u, body, ctx));
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[dialogue] call lines for {} failed: {}", p.getGameProfile().getName(), t.toString());
        }
        return lv;
    }

    private static void putIf(CompoundTag t, String k, @Nullable String v) {
        if (v != null) t.putString(k, v);
    }

}
