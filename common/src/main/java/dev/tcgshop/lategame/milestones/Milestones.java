package dev.tcgshop.lategame.milestones;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.nobility.NobleTitles;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;

/**
 * 1.3 (C2 item 71) Trillionaire milestones: Ranking capital of 1T, 10T and 100T (EmpireConfig.milestoneCapitals). The
 * first time a player's capital reaches one (Ranking.refresh -> Empire.onCapital -> {@link #onCapital}, whether or not
 * the system is unlocked) they get, once: a server announcement, fireworks around them, a trophy item
 * (MilestoneItems.TROPHIES; into the inventory, or dropped at their feet when it is full) and a badge next to their name
 * (the badge line of NobleTitles: ◆ gold, ◆◆ aqua, ◆◆◆ purple). Unlocking the system in the Empire app (free by
 * default) shows the progress and lets them hide the badge or get a lost trophy again (once per milestone, for its
 * replacement price, only while no copy of it is in their inventory or ender chest). Save: Empire.data(player, "milestones") = {got (0-3), days[], hide, re (replacements used, bits)}.
 */
public final class Milestones implements EmpireSystem {
    public static final String ID = "milestones";
    public static final int TIERS = 3;
    /** Replacement price of a lost trophy, as a share of the milestone's capital. */
    public static final double REPLACE_SHARE = 0.001;

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 70; }
    @Override public long defaultUnlockPrice() { return 0; }
    @Override public String icon() { return "tcgshop:trillion_trophy_1t"; }
    @Override public boolean enabled() { return c().milestonesEnabled; }

    /** Milestones reached (0-3). */
    public static int reached(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : Math.max(0, Math.min(TIERS, d.getInt("got")));
    }

    /** Badge shown next to the name (0 = none / hidden). */
    public static int badge(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null || d.getBoolean("hide") ? 0 : reached(server, player);
    }

    @Override
    public void onCapital(ServerPlayer p, long capital) {
        if (!c().milestonesEnabled) return;
        MinecraftServer server = p.server;
        int got = reached(server, p.getUUID());
        if (got >= TIERS || capital < c().milestoneCapitals[got]) return;
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        while (got < TIERS && capital >= c().milestoneCapitals[got]) {
            int tier = got;
            got++;
            d.putInt("got", got);
            long[] days = java.util.Arrays.copyOf(d.getLongArray("days"), got);
            days[tier] = EmpireKit.today(server);
            d.putLongArray("days", days);
            reward(p, tier);
        }
        Empire.dirty(server);
        NobleTitles.broadcast(p);
    }

    private static void reward(ServerPlayer p, int tier) {
        String cap = PriceService.format(c().milestoneCapitals[tier]);
        give(p, tier);
        PhoneApps.notice(p, "success", "tcgshop.milestone.title", "tcgshop.milestone.notice", cap);
        p.displayClientMessage(Component.translatable("tcgshop.milestone.reached." + tier, cap).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.6f + 0.2f * tier);
        if (c().announceMilestones)
            EmpireKit.broadcast(p.server, Component.translatable("tcgshop.milestone.announce." + tier, p.getDisplayName(), cap)
                    .withStyle(tier == 2 ? ChatFormatting.LIGHT_PURPLE : tier == 1 ? ChatFormatting.AQUA : ChatFormatting.GOLD, ChatFormatting.BOLD));
        if (c().milestoneFireworks) fireworks(p, tier);
        dev.tcgshop.lategame.celebrate.Celebrations.onMilestone(p); // 1.3 (C4a): automatic celebration show
        TcgShop.LOGGER.info("[empire] {} reached the {} milestone", p.getGameProfile().getName(), cap);
    }

    static void give(ServerPlayer p, int tier) {
        ItemStack st = new ItemStack(MilestoneItems.TROPHIES.get(tier));
        if (!p.getInventory().add(st)) p.drop(st, false);
    }

    /** 3 + 3 x tier rockets around the player, in the milestone's colours. */
    private static void fireworks(ServerPlayer p, int tier) {
        int[][] palette = {{0xFFD34D, 0xFFF2A8, 0xE8A21C}, {0x4EE2EC, 0xFFFFFF, 0x3A6FD8}, {0xB36BFF, 0xFF6BD5, 0x4EE2EC}};
        int n = 3 + 3 * tier;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            FireworkExplosion ex = new FireworkExplosion(i % 3 == 0 ? FireworkExplosion.Shape.STAR : i % 3 == 1 ? FireworkExplosion.Shape.LARGE_BALL : FireworkExplosion.Shape.BURST,
                    it.unimi.dsi.fastutil.ints.IntList.of(palette[tier]), it.unimi.dsi.fastutil.ints.IntList.of(DyeColor.WHITE.getFireworkColor()), tier > 0, true);
            rocket.set(DataComponents.FIREWORKS, new Fireworks(1 + (i % 2), List.of(ex)));
            FireworkRocketEntity e = new FireworkRocketEntity(p.level(), p.getX() + Math.cos(a) * 3, p.getY() + 0.5, p.getZ() + Math.sin(a) * 3, rocket);
            p.level().addFreshEntity(e);
        }
    }

    static long replacePrice(int tier) {
        return EmpireKit.mul(c().milestoneCapitals[tier], REPLACE_SHARE);
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.server, p.getUUID(), ID);
        out.putInt("got", reached(p.server, p.getUUID()));
        out.putLongArray("caps", c().milestoneCapitals.clone());
        out.putLongArray("days", d.getLongArray("days"));
        out.putBoolean("hide", d.getBoolean("hide"));
        out.putInt("re", d.getInt("re"));
        long[] rp = new long[TIERS];
        for (int i = 0; i < TIERS; i++) rp[i] = replacePrice(i);
        out.putLongArray("replace", rp);
        out.putLong("capital", dev.tcgshop.phone.Ranking.lastCapital(p.server, p.getUUID()));
    }

    /** Does the player still have that trophy (inventory, including armor / offhand, or ender chest)? */
    static boolean hasTrophy(ServerPlayer p, int tier) {
        net.minecraft.world.item.Item it = MilestoneItems.TROPHIES.get(tier);
        if (p.getInventory().contains(s -> s.is(it))) return true;
        var ec = p.getEnderChestInventory();
        for (int i = 0; i < ec.getContainerSize(); i++) if (ec.getItem(i).is(it)) return true;
        return false;
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        CompoundTag d = Empire.data(p.server, p.getUUID(), ID);
        switch (a.getString("op")) {
            case "badge" -> {
                d.putBoolean("hide", !d.getBoolean("hide"));
                NobleTitles.broadcast(p);
            }
            case "replace" -> {
                int t = a.getInt("t");
                if (t < 0 || t >= reached(p.server, p.getUUID()) || (d.getInt("re") & (1 << t)) != 0) break;
                if (hasTrophy(p, t)) { // only a lost trophy is replaced: not while one is in the inventory or ender chest
                    PhoneApps.notice(p, "error", "tcgshop.milestone.title", "tcgshop.milestone.err.still_have");
                    break;
                }
                long price = replacePrice(t);
                if (a.getLong("seen") != price) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
                    break;
                }
                if (!EmpireKit.charge(p, price, "tcgshop.milestone.title")) break;
                d.putInt("re", d.getInt("re") | (1 << t));
                give(p, t);
                PhoneApps.notice(p, "success", "tcgshop.milestone.title", "tcgshop.milestone.replaced");
            }
            default -> { return; }
        }
        Empire.dirty(p.server);
        Empire.send(p);
    }
}
