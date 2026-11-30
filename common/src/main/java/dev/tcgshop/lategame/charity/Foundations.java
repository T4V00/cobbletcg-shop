package dev.tcgshop.lategame.charity;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.nobility.NobleTitles;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3f;

/**
 * 1.3 (C6 item 27) charity foundations (Empire system "charity"): donate to five fictional foundations (the Children's
 * Card Library, the Pokémon Rescue Centre, Hospital Play Rooms, the Young Collectors Scholarship and the Town Restoration
 * Fund). The total donated reaches permanent philanthropy ranks (charityRanks): each rank is a title you can show on
 * your badge line above your name (NobleTitles), unlocks an aura cosmetic (particles around you, one picked at a time)
 * and gives charityRankRep reputation in every shop of yours; giving charityPatronGoal to one foundation makes you its
 * patron (+charityPatronRep reputation in every shop for each). Donations count as shop costs (Ranking profit). Ranks
 * are announced to the server (charityAnnounce).
 * <p>
 * Save: Empire.data(player, "charity") = {v, total, f: long[5], aura (-1 none), show (title on the badge line)}.
 */
public final class Foundations implements EmpireSystem {
    public static final String ID = "charity";
    public static final int FOUNDATIONS = 5, RANKS = 5;
    static final String TITLE = "tcgshop.empire.sys.charity.name";

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 84; }
    @Override public long defaultUnlockPrice() { return 200_000_000L; }
    @Override public String icon() { return "minecraft:golden_apple"; }
    @Override public boolean enabled() { return c().charityEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 10 == 3) auras(s); });
    }

    static int rank(long total) {
        int r = 0;
        for (int i = 0; i < RANKS; i++) if (total >= c().charityRanks[i]) r = i + 1;
        return r;
    }

    static long[] per(CompoundTag d) {
        long[] a = d.getLongArray("f");
        return a.length == FOUNDATIONS ? a : java.util.Arrays.copyOf(a, FOUNDATIONS);
    }

    static int patrons(CompoundTag d) {
        int n = 0;
        for (long v : per(d)) if (v >= c().charityPatronGoal) n++;
        return n;
    }

    /** Reputation of the owner's philanthropy in every shop (factor "foundations" of LifeHub.repFactors); kept even when the system is turned off. */
    public static int repBonus(MinecraftServer s, UUID owner) {
        CompoundTag d = Empire.peekData(s, owner, ID);
        if (d == null) return 0;
        int r = rank(d.getLong("total"));
        return (r > 0 ? c().charityRankRep[r - 1] : 0) + patrons(d) * c().charityPatronRep;
    }

    /** Title shown on the player's badge line (-1 = none). */
    public static int shownTitle(MinecraftServer s, UUID player) {
        CompoundTag d = Empire.peekData(s, player, ID);
        if (d == null || !d.getBoolean("show")) return -1;
        return rank(d.getLong("total")) - 1;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.server, p.getUUID(), ID);
        out.putLong("total", d.getLong("total"));
        out.putLongArray("f", per(d));
        out.putInt("rank", rank(d.getLong("total")));
        out.putInt("aura", d.contains("aura") ? d.getInt("aura") : -1);
        out.putBoolean("show", d.getBoolean("show"));
        out.putLongArray("ranks", c().charityRanks.clone());
        out.putIntArray("rankRep", c().charityRankRep.clone());
        out.putLong("goal", c().charityPatronGoal);
        out.putInt("patronRep", c().charityPatronRep);
        out.putInt("rep", repBonus(p.server, p.getUUID()));
        out.putLongArray("amounts", c().charityAmounts.clone());
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.server;
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        switch (a.getString("op")) {
            case "give" -> {
                if (!c().charityEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                int f = a.getInt("f");
                long amount = a.getLong("amount");
                boolean ok = false;
                for (long v : c().charityAmounts) ok |= v == amount;
                if (f < 0 || f >= FOUNDATIONS || !ok) return;
                if (!EmpireKit.charge(p, amount, TITLE)) return;
                long[] per = per(d);
                boolean wasPatron = per[f] >= c().charityPatronGoal;
                int before = rank(d.getLong("total"));
                per[f] = EmpireKit.sat(per[f], amount);
                d.putLongArray("f", per);
                d.putLong("total", EmpireKit.sat(d.getLong("total"), amount));
                int after = rank(d.getLong("total"));
                PhoneApps.notice(p, "success", TITLE, "tcgshop.charity.donated", PriceService.format(amount), PhoneApps.KEY_ARG + "tcgshop.charity.f." + f);
                p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.2f);
                if (!wasPatron && per[f] >= c().charityPatronGoal)
                    PhoneApps.notice(p, "success", TITLE, "tcgshop.charity.patron", PhoneApps.KEY_ARG + "tcgshop.charity.f." + f, c().charityPatronRep);
                if (after > before) {
                    d.putBoolean("show", true);
                    d.putInt("aura", after - 1);
                    PhoneApps.notice(p, "success", TITLE, "tcgshop.charity.rank_up", PhoneApps.KEY_ARG + "tcgshop.charity.rank." + (after - 1));
                    p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
                    if (c().charityAnnounce)
                        EmpireKit.broadcast(s, Component.translatable("tcgshop.charity.announce", p.getDisplayName(),
                                Component.translatable("tcgshop.charity.rank." + (after - 1))).withStyle(ChatFormatting.LIGHT_PURPLE));
                    NobleTitles.broadcast(p);
                }
                TcgShop.LOGGER.info("[charity] {} donated {} to foundation {}", p.getGameProfile().getName(), amount, f);
            }
            case "aura" -> {
                int v = a.getInt("v");
                if (v < -1 || v >= rank(d.getLong("total"))) return;
                d.putInt("aura", v);
            }
            case "show" -> {
                d.putBoolean("show", a.getBoolean("on"));
                NobleTitles.broadcast(p);
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }

    private static final ParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f, 0.84f, 0.3f), 0.9f);
    private static final ParticleOptions HALO = new DustParticleOptions(new Vector3f(1f, 0.97f, 0.7f), 0.7f);

    /** Every half second: the chosen aura of every online donor (needs that rank). */
    private static void auras(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.isSpectator() || p.isInvisible()) continue;
            CompoundTag d = Empire.peekData(s, p.getUUID(), ID);
            if (d == null || !d.contains("aura")) continue;
            int a = d.getInt("aura");
            if (a < 0 || a >= rank(d.getLong("total"))) continue;
            ServerLevel w = p.serverLevel();
            double x = p.getX(), y = p.getY(), z = p.getZ();
            switch (a) {
                case 0 -> { if (p.getRandom().nextInt(3) == 0) w.sendParticles(ParticleTypes.HEART, x, y + 2.1, z, 1, 0.3, 0.1, 0.3, 0); }
                case 1 -> w.sendParticles(GOLD, x, y + 1, z, 3, 0.4, 0.6, 0.4, 0);
                case 2 -> w.sendParticles(ParticleTypes.NOTE, x, y + 2.2, z, 1, 0.4, 0.1, 0.4, 1);
                case 3 -> w.sendParticles(ParticleTypes.END_ROD, x, y + 1, z, 2, 0.4, 0.7, 0.4, 0.01);
                default -> {
                    double t = s.getTickCount() / 8.0;
                    for (int k = 0; k < 8; k++) {
                        double ang = t + k * Math.PI / 4;
                        w.sendParticles(HALO, x + Math.cos(ang) * 0.4, y + 2.25, z + Math.sin(ang) * 0.4, 1, 0, 0, 0, 0);
                    }
                    if (p.getRandom().nextInt(4) == 0) w.sendParticles(ParticleTypes.END_ROD, x, y + 1, z, 1, 0.4, 0.6, 0.4, 0.005);
                }
            }
        }
    }
}
