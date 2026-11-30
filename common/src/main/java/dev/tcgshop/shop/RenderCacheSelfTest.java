package dev.tcgshop.shop;

import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.park.ParkKind;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * 1.4.0 (O) selftest "render_caches" (/tcgshop debug selftest): the precomputed tables behind the render optimizations
 * give exactly what the original formulas give:
 * <ul>
 *   <li>{@link Grading#format} (table of "0.0" .. "9.9", "10") against String.format for every grade from -5 to 130;</li>
 *   <li>{@link DisplayKind#slotLightRel} (per kind and facing) against the per-frame Vec3 computation it replaced;</li>
 *   <li>{@link ParkKind#byId} (map) against the scan, for every kind, an unknown id and null.</li>
 * </ul>
 * The client-only caches (slab labels, box names, price tags, park quads) rebuild on a generation / model / value change
 * and cannot run on a dedicated server.
 */
public final class RenderCacheSelfTest {
    private RenderCacheSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("render_caches: " + what);
    }

    public static String run() {
        int grades = 0;
        for (int g = -5; g <= 130; g++, grades++)
            check(Grading.format(g).equals(Grading.formatUncached(g)), "grade " + g + ": " + Grading.format(g) + " vs " + Grading.formatUncached(g));
        int slots = 0;
        for (DisplayKind k : DisplayKind.values()) {
            for (Direction f : Direction.values()) {
                double[] rel = k.slotLightRel(f);
                check(rel.length == k.slots.length * 3, k + " " + f + ": table size");
                for (int i = 0; i < k.slots.length; i++, slots++) {
                    Vec3 v = DisplayKind.slotLightRelUncached(f, k.slots[i]);
                    check(rel[i * 3] == v.x && rel[i * 3 + 1] == v.y && rel[i * 3 + 2] == v.z, k + " " + f + " slot " + i + ": light offset");
                }
            }
        }
        for (ParkKind k : ParkKind.values()) check(ParkKind.byId(k.id) == ParkKind.byIdUncached(k.id), "park kind " + k.id);
        check(ParkKind.byId("no_such_ride") == null && ParkKind.byId(null) == null, "unknown park kind");
        return grades + " grades, " + slots + " slot offsets, " + ParkKind.values().length + " park kinds";
    }
}
