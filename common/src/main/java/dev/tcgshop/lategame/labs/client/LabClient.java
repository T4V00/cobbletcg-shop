package dev.tcgshop.lategame.labs.client;

import dev.tcgshop.lategame.empire.client.EmpireClient;
import dev.tcgshop.lategame.labs.RestorationLab;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3 item 8) client side of the Restoration lab for the CobbleGrade «Restore» tab (PhoneScreen): the fee / time
 * multipliers and second-roll chance of this player's lab, as last synced in the Empire hub data (sent on join and
 * whenever the Empire app refreshes). Without the lab everything is x1 / 0 %.
 */
public final class LabClient {
    private LabClient() {}

    @Nullable
    private static double[] mults() {
        CompoundTag d = EmpireClient.data;
        if (d == null) return null;
        ListTag l = d.getList("systems", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            if (RestorationLab.ID.equals(e.getString("id")) && e.getBoolean("unlocked")) return RestorationLab.clientMults(e.getCompound("data"));
        }
        return null;
    }

    /** Restorer fee as this player will be charged (the server applies the same multiplier). */
    public static long restoreFee(long fee) {
        double[] m = mults();
        return m == null ? fee : Math.max(0, Math.round(fee * m[0]));
    }

    /** Restorer time for this player. */
    public static long restoreTicks(long ticks) {
        double[] m = mults();
        return m == null ? ticks : Math.max(1, Math.round(ticks * m[1]));
    }

    /** The «Restore» tab's line about the lab, or null without it: {fee %, time %, second roll %}. */
    @Nullable
    public static int[] note() {
        double[] m = mults();
        if (m == null) return null;
        return new int[]{(int) Math.round((1 - m[0]) * 100), (int) Math.round((1 - m[1]) * 100), (int) Math.round(m[2] * 100)};
    }
}
