package dev.tcgshop.events.effect;

import com.google.gson.JsonObject;
import dev.tcgshop.events.EventContext;
import dev.tcgshop.events.EventDef;
import dev.tcgshop.events.EventEffect;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.visitors.Officers;
import dev.tcgshop.visitors.Visitors;

import java.util.List;
import java.util.Locale;

/**
 * 2.0.0 (Phase 6) "npc" effect (registered by visitors.Visitors.register): one of the visiting NPCs comes to the shop
 * during the event.
 * <pre>
 * {"type":"npc","npc":"retired_pro|card_artist|binder_kid|officer","count":1,"delay":[100,600],"stay":6000}
 * </pre>
 * Visitors (Retired Pro, Card Artist, Kid) are event visits in visitors.Visitors (respawned while the event runs, gone
 * when it ends); officers patrol the shop for "stay" ticks. Nothing to fix (providesFix false).
 * Per-instance data: due (world time), done.
 */
public final class NpcEffect implements EventEffect {
    public static final List<String> NPCS = List.of(Visitors.RETIRED_PRO, Visitors.CARD_ARTIST, Visitors.BINDER_KID, Visitors.OFFICER);

    final String npc;
    final int countMin, countMax, stay;
    final long delayMin, delayMax;

    public NpcEffect(JsonObject o, String defId) {
        npc = EventDef.str(o, "npc", "").toLowerCase(Locale.ROOT);
        if (!NPCS.contains(npc)) throw new IllegalArgumentException("invalid npc.npc '" + npc + "' (retired_pro|card_artist|binder_kid|officer)");
        long[] c = EventDef.range(o.get("count"), 1);
        countMin = (int) Math.max(1, Math.min(4, c[0]));
        countMax = (int) Math.max(countMin, Math.min(4, c[1]));
        long[] d = EventDef.range(o.get("delay"), 200);
        delayMin = Math.max(0, Math.min(24000, d[0]));
        delayMax = Math.max(delayMin, Math.min(24000, d[1]));
        stay = (int) Math.max(600, Math.min(24000, EventDef.integer(o, "stay", 6000)));
    }

    @Override
    public void start(EventContext ctx) {
        long delay = delayMin + (delayMax > delayMin ? (long) (ctx.rng.nextDouble() * (delayMax - delayMin)) : 0);
        ctx.data().putLong("due", ctx.now() + delay);
        ctx.data().putInt("n", countMin + (countMax > countMin ? ctx.rng.nextInt(countMax - countMin + 1) : 0));
    }

    @Override
    public void tick(EventContext ctx) {
        var d = ctx.data();
        if (d.getBoolean("done") || ctx.now() < d.getLong("due")) return;
        if (!ShopLife.zoneLoaded(ctx.world, ctx.zone)) return;
        d.putBoolean("done", true);
        int n = Math.max(1, d.getInt("n"));
        if (npc.equals(Visitors.OFFICER)) Officers.spawnPatrol(ctx.world, ctx.zone, stay, n);
        else for (int i = 0; i < n; i++) Visitors.startForEvent(ctx.world, ctx.zone, npc, stay, ctx.instance.uid);
        ctx.markDirty();
    }

    @Override
    public void end(EventContext ctx) {
        // patrol officers leave on their own timer; event visits end with the event
        Visitors.endEventVisits(ctx.world.getServer(), ctx.instance.uid);
    }

    @Override
    public boolean keepsAfterResolve() { return false; }
}
