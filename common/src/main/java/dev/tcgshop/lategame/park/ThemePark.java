package dev.tcgshop.lategame.park;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * 1.3 (C7, FEATURES_1_3.md item 67) the THEME PARK. The building licence is this Empire system ("themepark", unlock
 * price 100,000,000 by default in config/tcgshop-lategame.json empireUnlockPrices): like every Empire system it is
 * bought once per player during the late game, so partners of your shops never inherit it. Without it a player has NO
 * park content: the Park app only offers the licence, park items are not sold and cannot be placed, no tourists, no
 * park costs.
 * <p>
 * With it: create your park zone from the Park app (ParkNet), buy the entrance gate, the attractions, stands, paths and
 * lamps there and place them (ParkRules / ParkDesign build the structures); hire operators, mechanics and mascots,
 * set prices and buy upgrades. ParkSim runs the visitors, income, upkeep, wear, breakdowns and rating every 10 seconds;
 * ParkCrowd shows tourists and staff while a player is near. Money values: config/tcgshop-park.json (ParkConfig).
 * The park counts in the Ranking capital (ParkData.assetValue).
 */
public final class ThemePark implements EmpireSystem {
    public static final String ID = "themepark";
    public static final long DEFAULT_LICENCE = 100_000_000L;

    @Override public String id() { return ID; }
    @Override public int order() { return 5; }
    @Override public long defaultUnlockPrice() { return DEFAULT_LICENCE; }
    @Override public String icon() { return "tcgshop:park_wheel"; }
    @Override public boolean enabled() { return ParkConfig.INSTANCE.enabled; }

    @Override
    public void onUnlock(ServerPlayer player) {
        ParkData p = park(player.getServer(), player.getUUID());
        p.t.putInt("v", ParkData.VERSION);
        Empire.dirty(player.getServer());
        ParkIndex.invalidate();
        PhoneApps.notice(player, "success", "tcgshop.park.title", "tcgshop.park.licence_done");
        ParkNet.send(player);
    }

    @Override
    public void writeSync(ServerPlayer player, CompoundTag out) {
        ParkData p = park(player.getServer(), player.getUUID());
        out.putBoolean("zone", p.hasZone());
        out.putDouble("rating", p.rating());
        out.putLong("till", p.till());
        out.putLong("dV", p.t.getLong("dV"));
        out.putLong("dI", p.t.getLong("dI"));
        out.putInt("structs", p.list().size());
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : new ParkData(d).assetValue();
    }

    // ---------------------------------------------------------------- helpers

    public static void register() {
        ServerEvents.STARTED.register(s -> ParkIndex.invalidate());
        ServerEvents.STOPPED.register(s -> {
            ParkIndex.invalidate();
            ParkSim.clearRuntime();
            ParkNet.clearRuntime();
        });
        ServerEvents.TICK_END.register(ParkSim::tick);
        ServerEvents.TICK_END.register(ParkNet::tickBorders);
        PlayerEvents.BREAK_BLOCK.register((level, player, pos, state, be) -> ParkRules.mayBreak(level, player, pos, state));
        PlayerEvents.LEAVE.register(p -> ParkNet.forget(p.getUUID()));
    }

    /** Licence bought (and the park enabled)? */
    public static boolean licensed(MinecraftServer server, UUID player) {
        return ParkConfig.INSTANCE.enabled && Empire.unlocked(server, player, ID);
    }

    public static long licencePrice() {
        dev.tcgshop.lategame.empire.EmpireSystem s = Empire.byId(ID);
        return s == null ? DEFAULT_LICENCE : Empire.unlockPrice(s);
    }

    /** The player's park data (the compound is created empty when missing). */
    public static ParkData park(MinecraftServer server, UUID player) {
        return new ParkData(Empire.data(server, player, ID));
    }

    /** Night in that level: in-game 19:00-05:00. */
    public static boolean night(Level w) {
        long t = w.getDayTime() % 24000;
        return t >= 13000 && t < 23000;
    }
}
