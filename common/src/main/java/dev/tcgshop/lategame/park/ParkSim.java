package dev.tcgshop.lategame.park;

import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.difficulty.Difficulty;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) the park simulation: every {@link #STEP} ticks (10 s = 0.2 in-game hours) for every licensed park with a
 * zone, online owners or not (offline at ParkConfig.offlineShare; 0 = nothing happens while offline):
 * <ol>
 *   <li>a new phone day moves today's stats to yesterday (daily summary notice);</li>
 *   <li>costs: daily upkeep of every structure + wages (operators of placed rides, mechanics, mascots; not while the park
 *       is closed) x the step's share of a day, out of the till;</li>
 *   <li>mechanics repair broken rides (one each, repairHours, parts out of the till when they start);</li>
 *   <li>the rating (ParkData.computeRating); with no gate, the park closed, or the till below tillFloor nobody comes;</li>
 *   <li>visitors = visitorsPerStarHour x rating x entry factor x night factor x difficulty income x hours x share (the
 *       fraction carries over). Each pays the entry ticket, wants ridesPerVisitor rides spread over the running rides by
 *       popularity, x each ride's ticket factor (ParkData.ticketFactor: a dearer ticket = fewer riders; each serves at
 *       most its riders per hour; the rest is the lost queue) and buys at the stands
 *       (buy share at the price, up to the stands' customers per hour). Ride cycles wear the ride and may break it.</li>
 * </ol>
 * C7 part 2 on top of that: the visitors are also x ParkData.visitorMult (the park's draw from its structures, the
 * marketing and monorail upgrades, the running festival and random event); ride and stand income x the festival's
 * spending, ride income x the fast pass, all income x the mega-park status; popularity and buy shares x the themed zone
 * factor (ParkData.themeMult); hotels take guests (x the resort wing). The running festival, its cooldown and the random
 * event count down every step; a new random event may start while the park is open ({@link #events}).
 * Then the booths of loaded structures get their animation state and ParkCrowd shows the visitors as tourists.
 */
public final class ParkSim {
    private ParkSim() {}

    public static final int STEP = 200;
    private static final RandomSource RNG = RandomSource.create();

    static void clearRuntime() {}

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % STEP != 53 || !ParkConfig.INSTANCE.enabled) return;
        long today = EmpireKit.today(server);
        List<UUID> owners = new ArrayList<>();
        Empire.forEachUnlocked(server, ThemePark.ID, (uuid, d) -> owners.add(uuid));
        for (UUID u : owners) {
            try {
                step(server, u, ThemePark.park(server, u), today);
            } catch (Exception e) {
                dev.tcgshop.TcgShop.LOGGER.error("[park] simulation step failed for {}", u, e);
            }
        }
    }

    @Nullable
    static ServerLevel level(MinecraftServer server, String dim) {
        ResourceLocation rl = ResourceLocation.tryParse(dim);
        return rl == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    private static ParkConfig c() {
        return ParkConfig.INSTANCE;
    }

    static void step(MinecraftServer server, UUID owner, ParkData p, long today) {
        if (!p.hasZone()) return;
        ServerPlayer online = server.getPlayerList().getPlayer(owner);
        if (online != null) p.t.putString("owner", online.getGameProfile().getName());
        rollDay(server, owner, p, today, online);
        ServerLevel w = level(server, p.zone().getString("dim"));
        if (w == null) return;
        Empire.dirty(server);
        timers(server, owner, p, online);
        double share = online != null ? 1 : c().offlineShare;
        boolean night = ThemePark.night(w);
        double hours = STEP / 1000.0;
        if (share <= 0) {
            p.t.putBoolean("asleep", true);
            visuals(w, p, false);
            ParkCrowd.step(w, owner, p, 0);
            return;
        }
        p.t.putBoolean("asleep", false);
        long daily = EmpireKit.sat(p.dailyUpkeep(), p.closed() ? 0 : p.dailyWages());
        long cost = EmpireKit.mul(daily, hours / 24 * share);
        p.addTill(-cost);
        p.addStat("C", cost);
        repairs(server, owner, p, online);
        boolean bankrupt = p.till() < c().tillFloor;
        if (bankrupt && !p.t.getBoolean("bankrupt") && online != null)
            PhoneApps.notice(online, "error", "tcgshop.park.title", "tcgshop.park.notice.bankrupt");
        p.t.putBoolean("bankrupt", bankrupt);
        List<ParkData.Struct> all = p.structures(); // 1.4.0 (O, B6): built once, before the rating (nothing edits the list in between)
        double rating = p.computeRating(night, all, ParkData.landmarks(all));
        p.t.putDouble("rating", rating);
        if (!p.closed() && !bankrupt && rating > 0) events(server, owner, p, online, hours * share);
        if (p.closed() || bankrupt || rating <= 0) {
            for (ParkData.Struct s : all) { s.e.putFloat("occ", 0); s.e.putDouble("q", 0); }
            visuals(w, p, false);
            ParkCrowd.step(w, owner, p, 0);
            return;
        }
        double expected = c().visitorsPerStarHour * rating * p.entryFactor(rating) * (night ? p.nightFactor() : 1) * Difficulty.active().income * hours * share
                * p.visitorMult() + p.t.getDouble("frac");
        int visitors = (int) Math.floor(expected);
        p.t.putDouble("frac", Math.max(0, Math.min(1, expected - visitors)));
        double allMult = p.incomeMult(), spend = p.spendMult();
        long income = EmpireKit.mul(EmpireKit.mul(p.entryPrice(), visitors), allMult);
        // rides
        boolean[] lm = ParkData.landmarks(p.structures()); // 1.4.0 (O, B6): landmark flags once per step (events and breakdowns never add/remove structures)
        double sumW = 0;
        for (ParkData.Struct s : all) sumW += p.pop(s, night, lm);
        double demand = visitors * c().ridesPerVisitor;
        double rideMult = p.rideIncomeMult() * spend * allMult;
        for (ParkData.Struct s : all) {
            ParkKind k = s.kind();
            if (k == null || !k.ride()) continue;
            double pop = p.pop(s, night, lm);
            if (pop <= 0 || sumW <= 0) { s.e.putFloat("occ", 0); s.e.putDouble("q", 0); continue; }
            // its share of the visitors' rides (by popularity), and a ticket above the default also makes fewer of
            // them want to pay for it at all (x ticket factor, 0.5-2): raising every ticket never keeps the riders
            double dem = demand * pop / sumW * ParkData.ticketFactor(s), thr = ParkData.perHour(s) * hours;
            double served = Math.min(dem, thr);
            long riders = (long) Math.floor(served) + (RNG.nextDouble() < served - Math.floor(served) ? 1 : 0);
            long inc = EmpireKit.mul(EmpireKit.mul(s.ticket(), riders), rideMult);
            income = EmpireKit.sat(income, inc);
            s.e.putLong("riders", EmpireKit.sat(s.e.getLong("riders"), riders));
            s.e.putLong("inc", EmpireKit.sat(s.e.getLong("inc"), inc));
            s.e.putFloat("occ", (float) (thr > 0 ? served / thr : 0));
            s.e.putDouble("q", Math.max(0, dem - served) / hours); // lost riders per hour
            double cycles = ParkData.perCycle(s) > 0 ? served / ParkData.perCycle(s) : 0;
            if (cycles <= 0) continue;
            s.setCond(s.cond() - cycles * ParkData.wear(s));
            double pb = 1 - Math.pow(1 - ParkData.breakChance(s), cycles);
            if (RNG.nextDouble() < pb) breakDown(server, owner, s, online, w);
        }
        // stands (food stand, souvenir shop, food court, gift emporium, hotel)
        ParkKind[] standKinds = ParkKind.stands();
        for (int st = 0; st < standKinds.length && st < c().standPrice.length; st++) {
            ParkKind k = standKinds[st];
            int n = p.count(k);
            if (n <= 0) continue;
            double cap = n * c().standPerHour[st] * hours * (st == ParkKind.STAND_HOTEL ? p.hotelCapMult() : 1);
            long buyers = (long) Math.floor(Math.min(cap, visitors * p.buyShare(st)));
            long inc = EmpireKit.mul(EmpireKit.mul(p.standPrice(st), buyers), spend * allMult);
            income = EmpireKit.sat(income, inc);
            String nk = st == 0 ? "foodN" : st == 1 ? "souvN" : "s" + st + "N";
            p.t.putLong(nk, EmpireKit.sat(p.t.getLong(nk), buyers));
            for (ParkData.Struct s : all) if (s.kind() == k) s.e.putLong("inc", EmpireKit.sat(s.e.getLong("inc"), inc / n));
        }
        p.addTill(income);
        p.addStat("I", income);
        p.addStat("V", visitors);
        visuals(w, p, true);
        ParkCrowd.step(w, owner, p, visitors);
    }

    /** Festival, festival cooldown and random event count down (they end with a notice to the owner if online). */
    private static void timers(MinecraftServer server, UUID owner, ParkData p, @Nullable ServerPlayer online) {
        if (p.t.contains("festCd")) {
            long cd = p.t.getLong("festCd") - STEP;
            if (cd > 0) p.t.putLong("festCd", cd);
            else p.t.remove("festCd");
        }
        int f = p.festival();
        if (f >= 0) {
            long left = p.festivalLeft() - STEP;
            if (left > 0) p.t.getCompound("fest").putLong("left", left);
            else {
                p.t.remove("fest");
                p.t.putLong("festCd", c().festivalCooldownHours * 1000L);
                if (online != null) PhoneApps.notice(online, "info", "tcgshop.park.title", "tcgshop.park.notice.fest_end", PhoneApps.KEY_ARG + "tcgshop.park.fest." + f);
            }
        } else if (p.t.contains("fest")) p.t.remove("fest");
        if (p.t.contains("ev")) {
            long left = p.eventLeft() - STEP;
            if (left > 0 && p.event() >= 0) p.t.getCompound("ev").putLong("left", left);
            else p.t.remove("ev");
        }
    }

    /**
     * Random park events (ParkConfig.randomEvents): with no event running, chance eventChancePerDay x the step's share of
     * a day of a new one, picked at random: rain, heatwave, viral post (they last eventHours) or a safety inspection
     * (rides' average condition below inspectionMinCondition: a fine of invested x inspectionFineShare out of the till;
     * otherwise the safety certificate lasts eventHours[3]).
     */
    static void events(MinecraftServer server, UUID owner, ParkData p, @Nullable ServerPlayer online, double hours) {
        if (!c().randomEvents || p.event() >= 0 || hours <= 0) return;
        if (RNG.nextDouble() >= c().eventChancePerDay * hours / 24) return;
        int ev = RNG.nextInt(4);
        if (ev == ParkConfig.EVENT_INSPECTION) {
            double sum = 0;
            int n = 0;
            for (ParkData.Struct s : p.structures()) {
                ParkKind k = s.kind();
                if (k != null && k.ride()) { sum += s.cond(); n++; }
            }
            if (n == 0) return; // nothing to inspect
            if (sum / n < c().inspectionMinCondition) {
                long fine = EmpireKit.mul(p.invested(), c().inspectionFineShare);
                p.addTill(-fine);
                p.addStat("C", fine);
                p.t.putInt("lastEv", 4);
                if (online != null) PhoneApps.notice(online, "error", "tcgshop.park.title", "tcgshop.park.notice.inspection_fail", Math.round(sum / n), PriceService.format(fine));
                else EmpireKit.message(server, owner, Component.translatable("tcgshop.park.notice.inspection_fail", Math.round(sum / n), PriceService.format(fine)));
                return;
            }
        }
        p.t.putInt("lastEv", ev);
        CompoundTag e = new CompoundTag();
        e.putInt("i", ev);
        e.putLong("left", c().eventHours[ev] * 1000L);
        p.t.put("ev", e);
        if (online != null) PhoneApps.notice(online, ev == ParkConfig.EVENT_RAIN ? "error" : "success", "tcgshop.park.title", "tcgshop.park.notice.event." + ev, c().eventHours[ev]);
    }

    private static void breakDown(MinecraftServer server, UUID owner, ParkData.Struct s, @Nullable ServerPlayer online, ServerLevel w) {
        s.e.putBoolean("broken", true);
        s.e.remove("rep");
        s.e.putFloat("occ", 0);
        ParkKind k = s.kind();
        String name = k == null ? "" : k.nameKey();
        if (online != null) {
            PhoneApps.notice(online, "error", "tcgshop.park.title", "tcgshop.park.notice.broken", PhoneApps.KEY_ARG + name);
        } else EmpireKit.message(server, owner, Component.translatable("tcgshop.park.notice.broken", Component.translatable(name)));
        BlockPos pos = s.pos();
        if (w.isLoaded(pos)) w.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 2, pos.getZ() + 0.5, 30, 1.2, 1.0, 1.2, 0.02);
    }

    /** Mechanics work on broken rides (one ride each; parts are paid when a repair starts). */
    private static void repairs(MinecraftServer server, UUID owner, ParkData p, @Nullable ServerPlayer online) {
        int free = p.mechanics();
        for (ParkData.Struct s : p.structures()) {
            if (!s.broken()) continue;
            if (free <= 0) { s.e.remove("rep"); continue; }
            free--;
            if (!s.e.contains("rep")) {
                long parts = ParkData.partsCost(s);
                p.addTill(-parts);
                p.addStat("C", parts);
                s.e.putLong("rep", Math.round(c().repairHours * 1000));
            }
            long left = s.e.getLong("rep") - STEP;
            if (left > 0) { s.e.putLong("rep", left); continue; }
            s.e.remove("rep");
            s.e.putBoolean("broken", false);
            s.setCond(Math.max(s.cond(), 50));
            ParkKind k = s.kind();
            if (online != null && k != null) PhoneApps.notice(online, "success", "tcgshop.park.title", "tcgshop.park.notice.repaired", PhoneApps.KEY_ARG + k.nameKey());
        }
    }

    private static void rollDay(MinecraftServer server, UUID owner, ParkData p, long today, @Nullable ServerPlayer online) {
        if (p.t.contains("day") && p.t.getLong("day") == today) return;
        boolean had = p.t.contains("day");
        long v = p.t.getLong("dV"), in = p.t.getLong("dI"), co = p.t.getLong("dC");
        p.t.putLong("yV", v);
        p.t.putLong("yI", in);
        p.t.putLong("yC", co);
        p.t.putLong("dV", 0);
        p.t.putLong("dI", 0);
        p.t.putLong("dC", 0);
        p.t.putLong("day", today);
        if (had && c().dailyNotices && online != null && (v > 0 || in > 0 || co > 0))
            PhoneApps.notice(online, in >= co ? "info" : "error", "tcgshop.park.title", "tcgshop.park.notice.daily", v, PriceService.format(in), PriceService.format(co));
    }

    /** Animation state of every loaded booth of the park (and smoke over broken rides). */
    static void visuals(ServerLevel w, ParkData p, boolean open) {
        String dim = ParkIndex.dimId(w);
        String owner = p.t.getString("owner");
        for (ParkData.Struct s : p.structures()) {
            if (!s.dim().equals(dim)) continue;
            BlockPos pos = s.pos();
            if (!w.isLoaded(pos)) continue;
            if (w.getBlockEntity(pos) instanceof ParkCoreBlockEntity be) {
                ParkKind k = s.kind();
                boolean run = open && s.running();
                be.update(run, s.broken(), run && k != null && k.ride() ? s.e.getFloat("occ") : run ? 1 : 0, s.level(ParkData.LIGHTS), owner);
            }
            if (s.broken()) w.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.getX() + 0.5, pos.getY() + 1.8, pos.getZ() + 0.5, 3, 0.4, 0.2, 0.4, 0.01);
        }
    }

    /** Right after a structure was placed or changed in the app: its booth's state at once. */
    static void refreshStructure(Level world, ParkData p, ParkData.Struct s, String ownerName) {
        if (!(world instanceof ServerLevel w)) return;
        if (!p.t.contains("owner")) p.t.putString("owner", ownerName);
        if (w.getBlockEntity(s.pos()) instanceof ParkCoreBlockEntity be) {
            boolean open = !p.closed() && !p.t.getBoolean("bankrupt") && !p.t.getBoolean("asleep");
            boolean run = open && s.running();
            ParkKind k = s.kind();
            be.update(run, s.broken(), run && k != null && k.ride() ? Math.max(0.3f, s.e.getFloat("occ")) : run ? 1 : 0, s.level(ParkData.LIGHTS), p.t.getString("owner"));
        }
    }
}
