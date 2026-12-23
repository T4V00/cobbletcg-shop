package dev.tcgshop.lategame.celebrate;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.PeakState;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;

/**
 * 1.3 (C4a item 45) Celebrations (Empire system "celebrations"): charges of three firework shows (Sparkle show, Grand
 * show, Legendary gala; PeakConfig.showPrice each, at most maxCharges of each) used when you press Launch, or
 * automatically when you open a god pack (PackOpener) or reach a trillionaire milestone (Milestones), with the show you
 * chose for each (none = keep the charges). A show fires showRockets rockets around you over showSeconds seconds; from
 * showAnnounceFrom up it is announced to the whole server. A show inside one of your own shops gives that shop
 * showBuzz more customer arrivals for showBuzzHours in-game hours (ShopPeak.arrivalMult; the stronger buzz wins).
 * One show per player at a time: a trigger during a running show uses no charge.
 * <p>
 * Save: Empire.data(player, "celebrations") = {ch: [charges x3], ag: god pack show (-1 none), am: milestone show, n: shows launched}.
 */
public final class Celebrations implements EmpireSystem {
    public static final String ID = "celebrations";
    public static final int SHOWS = 3;
    private static final int[][] PALETTES = {
            {0xFFD34D, 0xFFF2A8, 0xFF8A3D},
            {0x4EE2EC, 0xFFFFFF, 0xB36BFF, 0xFFD34D},
            {0xFF3D7F, 0xFFD34D, 0x4EE2EC, 0xB36BFF, 0x6BFF8A, 0xFFFFFF}};

    private static final class Show {
        final UUID player;
        final ServerLevel world;
        final Vec3 center;
        final int type;
        int left, nextTick;
        final int every;

        Show(UUID player, ServerLevel world, Vec3 center, int type) {
            this.player = player;
            this.world = world;
            this.center = center;
            this.type = type;
            this.left = c().showRockets[type];
            this.every = Math.max(1, c().showSeconds[type] * 20 / Math.max(1, left));
        }
    }

    private static final List<Show> RUNNING = new ArrayList<>();

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 64; }
    @Override public long defaultUnlockPrice() { return 250_000_000L; }
    @Override public String icon() { return "minecraft:firework_rocket"; }
    @Override public boolean enabled() { return c().celebrateEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(Celebrations::tick);
        ServerEvents.STOPPED.register(s -> RUNNING.clear());
    }

    static int[] charges(CompoundTag d) {
        int[] ch = d.getIntArray("ch");
        return ch.length == SHOWS ? ch : java.util.Arrays.copyOf(ch, SHOWS);
    }

    static boolean running(UUID player) {
        for (Show s : RUNNING) if (s.player.equals(player)) return true;
        return false;
    }

    // ---------------------------------------------------------------- triggers

    /** A god pack was opened (PackOpener). */
    public static void onGodPack(ServerPlayer p) {
        auto(p, "ag", "tcgshop.celebrate.why.god");
    }

    /** A trillionaire milestone was reached (Milestones). */
    public static void onMilestone(ServerPlayer p) {
        auto(p, "am", "tcgshop.celebrate.why.milestone");
    }

    private static void auto(ServerPlayer p, String key, String why) {
        try {
            MinecraftServer server = p.getServer();
            if (server == null || !c().celebrateEnabled || !Empire.unlocked(server, p.getUUID(), ID)) return;
            CompoundTag d = Empire.data(server, p.getUUID(), ID);
            int show = d.contains(key) ? d.getInt(key) : -1;
            if (show < 0 || show >= SHOWS || running(p.getUUID())) return;
            int[] ch = charges(d);
            if (ch[show] <= 0) return;
            launch(p, d, ch, show, why);
        } catch (Exception e) {
            TcgShop.LOGGER.error("[celebrations] automatic show failed", e);
        }
    }

    /** Uses one charge and starts the show at the player. */
    private static void launch(ServerPlayer p, CompoundTag d, int[] ch, int show, String why) {
        MinecraftServer server = p.getServer();
        ch[show]--;
        d.putIntArray("ch", ch);
        d.putInt("n", d.getInt("n") + 1);
        Empire.dirty(server);
        ServerLevel w = p.serverLevel();
        RUNNING.add(new Show(p.getUUID(), w, p.position(), show));
        w.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.5f, 0.8f);
        ShopZones.Zone z = ShopZones.get(w).at(p.blockPosition());
        boolean buzz = z != null && z.owner.equals(p.getUUID()) && c().showBuzz[show] > 0 && c().showBuzzHours[show] > 0;
        if (buzz) {
            PeakState st = PeakState.get(server);
            PeakState.ZonePeak zp = st.zone(z.id);
            long now = ShopPeak.now(server);
            if (zp.buzzUntil <= now || c().showBuzz[show] >= zp.buzz) {
                zp.buzz = c().showBuzz[show];
                zp.buzzUntil = now + c().showBuzzHours[show] * ShopPeak.HOUR;
                st.setDirty();
            }
        }
        Component name = Component.translatable("tcgshop.celebrate.show." + show);
        p.displayClientMessage(Component.translatable(buzz ? "tcgshop.celebrate.started_buzz" : "tcgshop.celebrate.started", name, Component.translatable(why))
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        if (show >= c().showAnnounceFrom)
            EmpireKit.broadcast(server, Component.translatable("tcgshop.celebrate.announce", p.getDisplayName(), name, Component.translatable(why))
                    .withStyle(show == 2 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA, ChatFormatting.BOLD));
        TcgShop.LOGGER.info("[celebrations] {} launched show {} ({})", p.getGameProfile().getName(), show, why);
    }

    // ---------------------------------------------------------------- fireworks

    private static void tick(MinecraftServer server) {
        if (RUNNING.isEmpty()) return;
        Iterator<Show> it = RUNNING.iterator();
        while (it.hasNext()) {
            Show s = it.next();
            if (--s.nextTick > 0) continue;
            s.nextTick = s.every;
            rocket(s);
            if (--s.left <= 0) it.remove();
        }
    }

    private static void rocket(Show s) {
        var rnd = s.world.random;
        int[] pal = PALETTES[s.type];
        double a = rnd.nextDouble() * Math.PI * 2, r = 2 + rnd.nextDouble() * (3 + 2 * s.type);
        FireworkExplosion.Shape[] shapes = s.type == 0 ? new FireworkExplosion.Shape[]{FireworkExplosion.Shape.SMALL_BALL, FireworkExplosion.Shape.BURST}
                : s.type == 1 ? new FireworkExplosion.Shape[]{FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST}
                : new FireworkExplosion.Shape[]{FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST,
                FireworkExplosion.Shape.LARGE_BALL};
        int c1 = pal[rnd.nextInt(pal.length)], c2 = pal[rnd.nextInt(pal.length)];
        List<FireworkExplosion> ex = new ArrayList<>();
        ex.add(new FireworkExplosion(shapes[rnd.nextInt(shapes.length)], it.unimi.dsi.fastutil.ints.IntList.of(c1, c2),
                it.unimi.dsi.fastutil.ints.IntList.of(0xFFFFFF), s.type > 0, s.type > 0 || rnd.nextBoolean()));
        if (s.type == 2 && rnd.nextInt(3) == 0)
            ex.add(new FireworkExplosion(FireworkExplosion.Shape.STAR, it.unimi.dsi.fastutil.ints.IntList.of(0xFFD34D), it.unimi.dsi.fastutil.ints.IntList.of(), true, true));
        ItemStack st = new ItemStack(Items.FIREWORK_ROCKET);
        st.set(DataComponents.FIREWORKS, new Fireworks(1 + rnd.nextInt(s.type == 0 ? 1 : 2), ex));
        FireworkRocketEntity e = new FireworkRocketEntity(s.world, s.center.x + Math.cos(a) * r, s.center.y + 0.5, s.center.z + Math.sin(a) * r, st);
        s.world.addFreshEntity(e);
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        out.putIntArray("ch", charges(d));
        out.putInt("ag", d.contains("ag") ? d.getInt("ag") : -1);
        out.putInt("am", d.contains("am") ? d.getInt("am") : -1);
        out.putInt("n", d.getInt("n"));
        out.putBoolean("running", running(p.getUUID()));
        out.putLongArray("price", c().showPrice.clone());
        out.putIntArray("rockets", c().showRockets.clone());
        out.putIntArray("secs", c().showSeconds.clone());
        out.putIntArray("buzzHours", c().showBuzzHours.clone());
        int[] buzz = new int[SHOWS];
        for (int i = 0; i < SHOWS; i++) buzz[i] = (int) Math.round(c().showBuzz[i] * 100);
        out.putIntArray("buzz", buzz);
        out.putInt("announce", c().showAnnounceFrom);
        out.putInt("max", c().maxCharges);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.celebrations.name";
        if (!c().celebrateEnabled) {
            PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        int show = a.getInt("show");
        if (show < -1 || show >= SHOWS) return;
        int[] ch = charges(d);
        switch (a.getString("op")) {
            case "buy" -> {
                if (show < 0) return;
                if (ch[show] >= c().maxCharges) {
                    PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.celebrate.err.max", c().maxCharges);
                    return;
                }
                long price = c().showPrice[show];
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
                ch[show]++;
                d.putIntArray("ch", ch);
                Empire.dirty(p.getServer());
                PhoneApps.noticeCat(p, "events", "success", title, "tcgshop.celebrate.bought", PhoneApps.KEY_ARG + "tcgshop.celebrate.show." + show, PriceService.format(price));
            }
            case "auto_god", "auto_mile" -> {
                d.putInt(a.getString("op").equals("auto_god") ? "ag" : "am", show);
                Empire.dirty(p.getServer());
            }
            case "launch" -> {
                if (show < 0) return;
                if (running(p.getUUID())) {
                    PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.celebrate.err.running");
                    return;
                }
                if (ch[show] <= 0) {
                    PhoneApps.noticeCat(p, "events", "error", title, "tcgshop.celebrate.err.none");
                    return;
                }
                launch(p, d, ch, show, "tcgshop.celebrate.why.manual");
            }
            default -> { return; }
        }
        Empire.send(p);
    }
}
