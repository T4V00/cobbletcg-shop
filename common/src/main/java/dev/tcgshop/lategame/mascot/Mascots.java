package dev.tcgshop.lategame.mascot;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.life.LifeMons;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6 item 65) shop mascots (Empire system "mascots"): adopt one of eight Pokémon mascots for a shop [Meowth,
 * Pikachu, Alakazam, Growlithe, Kecleon, Psyduck, Sableye, Gholdengo]. While its care is paid the mascot changes the
 * arrival weights of the customer types it attracts (mascotWeights) and the shop's arrival chance (mascotArrivals);
 * with Cobblemon installed it also lives near the shop's core as a real (uncatchable) Pokémon (LifeMons; tagged, so the
 * shop's environment scan does not count it among the Pokémon of the "animals" reputation factor). The adoption
 * includes the first mascotCareDays of care; more care is paid in blocks (up to mascotMaxDays ahead). One mascot per
 * shop: adopting another replaces it.
 * <p>
 * Save: Empire.data(player, "mascots") = {v, shops: {zone id: {m, until (game time)}}}.
 */
public final class Mascots implements EmpireSystem {
    public static final String ID = "mascots";
    public static final int COUNT = 8;
    static final String TITLE = "tcgshop.empire.sys.mascots.name";
    public static final String[] SPECIES = {"meowth", "pikachu", "alakazam", "growlithe", "kecleon", "psyduck", "sableye", "gholdengo"};
    /** CustomerEntity.Type order of mascotWeights. */
    static final CustomerEntity.Type[] TYPES = {CustomerEntity.Type.REGULAR, CustomerEntity.Type.PICKY, CustomerEntity.Type.WHALE, CustomerEntity.Type.THIEF,
            CustomerEntity.Type.HAGGLER, CustomerEntity.Type.SELLER, CustomerEntity.Type.TRADER};

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 86; }
    @Override public long defaultUnlockPrice() { return 400_000_000L; }
    @Override public String icon() { return "minecraft:gold_nugget"; }
    @Override public boolean enabled() { return c().mascotEnabled; }

    /** The working mascot of that shop (-1 = none, care not paid or the system turned off). */
    public static int mascot(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (s == null || z == null || !c().mascotEnabled) return -1;
        CompoundTag d = Empire.peekData(s, z.owner, ID);
        if (d == null) return -1;
        CompoundTag e = d.getCompound("shops").getCompound(z.id.toString());
        if (!e.contains("m") || e.getLong("until") <= ShopPeak.now(s)) return -1;
        int m = e.getInt("m");
        return m >= 0 && m < COUNT ? m : -1;
    }

    /** Arrival weight multiplier of that customer type at the shop. */
    public static double typeWeight(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z, CustomerEntity.Type type) {
        int m = mascot(s, z);
        if (m < 0) return 1;
        for (int i = 0; i < TYPES.length; i++) if (TYPES[i] == type) return c().mascotWeights[m][i];
        return 1;
    }

    public static double arrivalMult(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        int m = mascot(s, z);
        return m < 0 ? 1 : c().mascotArrivals[m];
    }

    static long carePrice(int m) {
        return EmpireKit.mul(c().mascotPrice[m], c().mascotCarePerDay * c().mascotCareDays);
    }

    /** LifeHub, every 10 s: the mascot Pokémon of every shop with a working mascot. */
    public static void syncMons(MinecraftServer s) {
        Map<String, LifeMons.Want> want = new HashMap<>();
        if (c().mascotEnabled && c().mascotSpawnPokemon) {
            long now = ShopPeak.now(s);
            Empire.forEachUnlocked(s, ID, (u, d) -> {
                CompoundTag shops = d.getCompound("shops");
                for (String k : shops.getAllKeys()) {
                    CompoundTag e = shops.getCompound(k);
                    if (e.getLong("until") <= now) continue;
                    UUID zid;
                    try {
                        zid = UUID.fromString(k);
                    } catch (IllegalArgumentException ex) {
                        continue;
                    }
                    ShopZones.Zone z = ShopPeak.find(s, zid);
                    ServerLevel w = z == null ? null : ShopPeak.levelOf(s, z);
                    if (w == null || !z.owner.equals(u)) continue;
                    int m = Math.max(0, Math.min(COUNT - 1, e.getInt("m")));
                    want.put("mascot:" + k, new LifeMons.Want(SPECIES[m], 30, w.dimension(), new Vec3(z.core.getX() + 0.5, z.core.getY(), z.core.getZ() + 0.5), 6));
                }
            });
        }
        LifeMons.sync(s, "mascot:", want);
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        CompoundTag shops = d.getCompound("shops");
        ShopPeak.writeShops(p, out, (z, t) -> {
            CompoundTag e = shops.getCompound(z.id.toString());
            t.putInt("m", e.contains("m") ? e.getInt("m") : -1);
            t.putLong("until", e.getLong("until"));
        });
        out.putLongArray("price", c().mascotPrice.clone());
        long[] care = new long[COUNT], arr = new long[COUNT];
        net.minecraft.nbt.ListTag w = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < COUNT; i++) {
            care[i] = carePrice(i);
            arr[i] = Math.round(c().mascotArrivals[i] * 100);
            long[] ww = new long[TYPES.length];
            for (int k = 0; k < TYPES.length; k++) ww[k] = Math.round(c().mascotWeights[i][k] * 100);
            w.add(new net.minecraft.nbt.LongArrayTag(ww));
        }
        out.putLongArray("care", care);
        out.putLongArray("arr", arr);
        out.put("weights", w);
        out.putInt("days", c().mascotCareDays);
        out.putInt("maxDays", c().mascotMaxDays);
        out.putBoolean("spawn", c().mascotSpawnPokemon && dev.tcgshop.compat.CobblemonActors.available());
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        CompoundTag shops = d.getCompound("shops");
        CompoundTag e = shops.getCompound(z.id.toString());
        long now = ShopPeak.now(s);
        switch (a.getString("op")) {
            case "adopt" -> {
                if (!c().mascotEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                int m = a.getInt("m");
                if (m < 0 || m >= COUNT) return;
                long price = c().mascotPrice[m];
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                e = new CompoundTag();
                e.putInt("m", m);
                e.putLong("until", now + (long) c().mascotCareDays * ShopPeak.DAY);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.mascot.adopted", PhoneApps.KEY_ARG + "tcgshop.mascot.name." + m, PriceService.format(price));
                p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.4f);
                TcgShop.LOGGER.info("[mascots] {} adopted mascot {} for shop {} ({})", p.getGameProfile().getName(), m, z.id, price);
            }
            case "care" -> {
                if (!e.contains("m")) return;
                int m = Math.max(0, Math.min(COUNT - 1, e.getInt("m")));
                long price = carePrice(m);
                long until = ShopPeak.extend(now, e.getLong("until"), c().mascotCareDays, c().mascotMaxDays);
                if (until < 0) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.mascot.err.max", c().mascotMaxDays);
                    break;
                }
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                e.putLong("until", until);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.mascot.cared", PhoneApps.KEY_ARG + "tcgshop.mascot.name." + m, ShopPeak.daysLeft(now, until));
            }
            case "release" -> {
                if (!e.contains("m")) return;
                PhoneApps.notice(p, "info", TITLE, "tcgshop.mascot.released", PhoneApps.KEY_ARG + "tcgshop.mascot.name." + e.getInt("m"));
                e = new CompoundTag();
            }
            default -> { return; }
        }
        if (e.isEmpty()) shops.remove(z.id.toString());
        else shops.put(z.id.toString(), e);
        d.put("shops", shops);
        Empire.dirty(s);
        syncMons(s);
        Empire.send(p);
    }
}
