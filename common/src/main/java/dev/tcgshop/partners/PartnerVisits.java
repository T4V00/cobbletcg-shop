package dev.tcgshop.partners;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.events.VisitorSpec;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.3.0 (partners phase 4): the bond 85 event: the partner visits the player's shop in person as a customer NPC with
 * their name (a VisitorSpec with {@code partner} set): they say hello, comment on the shelves and buy, all in their own
 * words (PartnerLines visit_*, generic lines for partners without their own). The server cannot ask I18n which keys
 * exist, so the jar's en_us.json key set is read once ({@link #has}); the English names also give the NPC a readable
 * fallback name on servers without the mod's lang.
 */
public final class PartnerVisits {
    private PartnerVisits() {}

    private static volatile Map<String, String> EN;

    /** en_us.json of the jar (read once; empty if missing). */
    static Map<String, String> en() {
        Map<String, String> m = EN;
        if (m != null) return m;
        Map<String, String> out = new HashMap<>();
        try (InputStream in = PartnerVisits.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/en_us.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : o.entrySet())
                    if (e.getKey().startsWith(PartnerLines.PREFIX) || e.getKey().startsWith("tcgshop.partner.")) out.put(e.getKey(), e.getValue().getAsString());
            }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("[partners] could not read en_us.json: {}", e.toString());
        }
        EN = m = out;
        return m;
    }

    /** Whether a partner line / name key exists in the jar's English lang. */
    public static boolean has(String key) {
        return en().containsKey(key);
    }

    /** The partner's English name (the duel opponent name, the NPC's fallback name). */
    public static String englishName(String partner) {
        String v = en().get(Partners.nameKey(partner));
        return v == null || v.isEmpty() ? partner : v;
    }

    /** A partner line of a phase 4 topic for the server (their own, else the generic one). */
    public static Component line(String partner, String topic) {
        return Component.translatable(PartnerLines.bondOrGeneric(partner, topic, PartnerVisits::has));
    }

    /** 2.3.0 (story phase 3): a visit line as a variant the shop's owner has not heard yet (owner null = variant 1). */
    public static Component line(MinecraftServer s, @org.jetbrains.annotations.Nullable java.util.UUID owner, String partner, String topic) {
        if (s == null || owner == null) return line(partner, topic);
        return Dialogue.text(s, owner, s.getPlayerList().getPlayer(owner), Partners.find(partner), List.of(topic), PartnerLines.GENERIC_PREFIX + topic,
                java.util.Set.of(), PartnerLines.bondOrGeneric(partner, topic, PartnerVisits::has));
    }

    /** 2.3.0 (story phase 3): the same, as a variant the player has not heard yet (their own, else the generic family). */
    public static Component line(ServerPlayer p, String partner, String topic) {
        if (p == null) return line(partner, topic);
        Partners.Partner pt = Partners.find(partner);
        return Dialogue.text(p.server, p.getUUID(), p, pt, List.of(topic), PartnerLines.GENERIC_PREFIX + topic, java.util.Set.of(),
                PartnerLines.bondOrGeneric(partner, topic, PartnerVisits::has));
    }

    /**
     * Spawns the visiting partner in the player's open shop they stand in (owner or partner of it, with displays). false =
     * not now (not in a shop, closed, full): the scan tries again later.
     */
    public static boolean trySpawn(ServerPlayer p, Partners.Partner pt) {
        ServerLevel w = p.serverLevel();
        ShopZones.Zone zone = null;
        for (ShopZones.Zone z : ShopZones.get(w).all()) {
            if (z.closed || z.displays <= 0 || !z.canManage(p.getUUID()) || !z.contains(p.blockPosition())) continue;
            zone = z;
            break;
        }
        if (zone == null) return false;
        VisitorSpec spec = new VisitorSpec();
        spec.type = CustomerEntity.Type.REGULAR;
        spec.partner = pt.id();
        spec.moodStart = 3;
        spec.patienceMult = 2;
        spec.buyMult = 2;
        spec.priceCap = 1.6;
        spec.browses = 4;
        spec.purchases = 2;
        spec.titleKey = "tcgshop.role.partner";
        CustomerEntity c;
        try {
            c = ShopLife.forceSpawnVisitor(w, zone, spec);
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[partners] shop visit failed: {}", t.toString());
            return false;
        }
        if (c == null) return false;
        c.setCustomName(Component.translatableWithFallback(pt.nameKey(), englishName(pt.id())));
        return true;
    }
}
