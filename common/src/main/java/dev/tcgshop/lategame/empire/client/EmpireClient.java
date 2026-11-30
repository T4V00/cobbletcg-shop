package dev.tcgshop.lategame.empire.client;

import dev.tcgshop.client.phone.PhoneClient;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 client state of the Empire app: the last hub sync (PhonePayloads.Apps k = "empire", see Empire.send) and the
 * screens of the late-game systems. A system's screen is registered here by id ({@link #registerPanel}, from
 * {@link #registerPanels()}); the hub creates one instance per opening.
 */
public final class EmpireClient {
    private EmpireClient() {}

    /** Last hub sync, or null until it arrives. */
    @Nullable public static CompoundTag data;
    private static final Map<String, Supplier<EmpirePanel>> PANELS = new HashMap<>();
    private static boolean panelsRegistered;

    /**
     * Client screens of the late-game systems. Each later block adds its line here, e.g.
     * {@code registerPanel("franchises", dev.tcgshop.lategame.franchise.client.FranchisePanel::new);}
     */
    private static void registerPanels() {
        // 1.3 (C2)
        registerPanel("franchises", dev.tcgshop.lategame.franchise.client.FranchisePanel::new);
        registerPanel("buyout", dev.tcgshop.lategame.buyout.client.BuyoutPanel::new);
        registerPanel("vending", dev.tcgshop.lategame.vending.client.VendingPanel::new);
        registerPanel("contracts", dev.tcgshop.lategame.contracts.client.ContractsPanel::new);
        registerPanel("prestige", dev.tcgshop.lategame.prestige.client.PrestigePanel::new);
        registerPanel("nobles", dev.tcgshop.lategame.nobility.client.NoblePanel::new);
        registerPanel("milestones", dev.tcgshop.lategame.milestones.client.MilestonesPanel::new);
        // 1.3 (C3 items 6-9)
        registerPanel("auctions", dev.tcgshop.lategame.auction.client.AuctionPanel::new);
        registerPanel("gradinglab", dev.tcgshop.lategame.labs.client.GradingLabPanel::new);
        registerPanel("restorelab", dev.tcgshop.lategame.labs.client.RestorationLabPanel::new);
        registerPanel("museum", dev.tcgshop.lategame.museum.client.MuseumPanel::new);
        // 1.3 (C3b items 10, 11, 12, 43, 44, 52, 63, 72)
        registerPanel("cases", dev.tcgshop.lategame.cases.client.CasesPanel::new);
        registerPanel("mastersets", dev.tcgshop.lategame.mastersets.client.MasterSetsPanel::new);
        registerPanel("popbounty", dev.tcgshop.lategame.bounty.client.PopBountyPanel::new);
        registerPanel("finishes", dev.tcgshop.lategame.finish.client.FinishesPanel::new);
        registerPanel("walloffame", dev.tcgshop.lategame.walloffame.client.WallOfFamePanel::new);
        registerPanel("errorpacks", dev.tcgshop.lategame.misprint.client.ErrorPacksPanel::new);
        registerPanel("bounties", dev.tcgshop.lategame.bounty.client.BountyPanel::new);
        registerPanel("ultimate", dev.tcgshop.lategame.ultimate.client.UltimatePanel::new);
        // 1.3 (C4a items 13-18, 40, 45)
        registerPanel("elite", dev.tcgshop.lategame.elite.client.ElitePanel::new);
        registerPanel("marketing", dev.tcgshop.lategame.marketing.client.MarketingPanel::new);
        registerPanel("prosecurity", dev.tcgshop.lategame.prosecurity.client.ProSecurityPanel::new);
        registerPanel("luxury", dev.tcgshop.lategame.luxury.client.LuxuryPanel::new);
        registerPanel("viplounge", dev.tcgshop.lategame.vip.client.VipPanel::new);
        registerPanel("halloffame", dev.tcgshop.lategame.halloffame.client.HallOfFamePanel::new);
        registerPanel("giantcards", dev.tcgshop.lategame.giantcards.client.GiantCardsPanel::new);
        registerPanel("celebrations", dev.tcgshop.lategame.celebrate.client.CelebrationsPanel::new);
        // 1.3 (C4b items 46-50, 54)
        registerPanel("academy", dev.tcgshop.lategame.staff.client.AcademyPanel::new);
        registerPanel("happiness", dev.tcgshop.lategame.staff.client.HappinessPanel::new);
        registerPanel("gmanager", dev.tcgshop.lategame.staff.client.ManagerPanel::new);
        registerPanel("nightshift", dev.tcgshop.lategame.staff.client.NightShiftPanel::new);
        registerPanel("drones", dev.tcgshop.lategame.staff.client.DronesPanel::new);
        registerPanel("cardexpert", dev.tcgshop.lategame.staff.client.ExpertPanel::new);
        // 1.3 (C5 items 19-22, 58, 60, 61, 64)
        registerPanel("conventions", dev.tcgshop.lategame.convention.client.ConventionsPanel::new);
        registerPanel("leagues", dev.tcgshop.lategame.league.client.LeaguesPanel::new);
        registerPanel("sponsorpvp", dev.tcgshop.lategame.sponsor.client.SponsorPanel::new);
        registerPanel("arena", dev.tcgshop.lategame.arena.client.ArenaPanel::new);
        registerPanel("worlds", dev.tcgshop.lategame.worlds.client.WorldsPanel::new);
        registerPanel("celebrities", dev.tcgshop.lategame.celebrity.client.CelebritiesPanel::new);
        registerPanel("rivalry", dev.tcgshop.lategame.rivalry.client.RivalryPanel::new);
        registerPanel("gangwar", dev.tcgshop.lategame.gangwar.client.GangPanel::new);
        // 1.3 (C6 items 23-28, 65, 66, 68)
        registerPanel("ranch", dev.tcgshop.lategame.ranch.client.RanchPanel::new);
        registerPanel("travel", dev.tcgshop.lategame.travel.client.TravelPanel::new);
        registerPanel("membership", dev.tcgshop.lategame.membership.client.MembershipPanel::new);
        registerPanel("invest", dev.tcgshop.lategame.invest.client.InvestPanel::new);
        registerPanel("charity", dev.tcgshop.lategame.charity.client.CharityPanel::new);
        registerPanel("highroller", dev.tcgshop.lategame.highroller.client.HighRollerPanel::new);
        registerPanel("mascots", dev.tcgshop.lategame.mascot.client.MascotPanel::new);
        registerPanel("delivery", dev.tcgshop.lategame.delivery.client.DeliveryPanel::new);
        registerPanel("island", dev.tcgshop.lategame.island.client.IslandPanel::new);
        // 1.3 (C7) theme park licence (the park itself is managed in its own phone app)
        registerPanel("themepark", dev.tcgshop.lategame.park.client.ParkEmpirePanel::new);
    }

    public static void registerPanel(String id, Supplier<EmpirePanel> factory) {
        PANELS.put(id, factory);
    }

    @Nullable
    public static EmpirePanel newPanel(String id) {
        if (!panelsRegistered) {
            panelsRegistered = true;
            registerPanels();
        }
        Supplier<EmpirePanel> f = PANELS.get(id);
        return f == null ? null : f.get();
    }

    public static void accept(CompoundTag d) {
        data = d;
        vendingOwned(d);
    }

    /** Header keys an "emp_sys" answer carries (the same ones the hub sync writes). */
    private static final String[] HEADER = {"reached", "reachedDay", "day", "capital", "threshold", "wallet"};

    /**
     * 1.4.0 (O, B6): answer to {@link #requestSystem}: the hub fields plus one system's entry, merged into the last hub
     * sync by replacing exactly that entry (removed when the answer has none). Without a hub sync yet, or for a system
     * the last sync didn't list, a full sync is asked for instead (the order of the list stays the server's).
     */
    public static void acceptSystem(CompoundTag d) {
        CompoundTag cur = data;
        if (cur == null) { request(); return; }
        String id = d.getString("sys");
        net.minecraft.nbt.ListTag sys = cur.getList("systems", net.minecraft.nbt.Tag.TAG_COMPOUND);
        int at = -1;
        for (int i = 0; i < sys.size(); i++) if (sys.getCompound(i).getString("id").equals(id)) { at = i; break; }
        boolean has = d.contains("entry", net.minecraft.nbt.Tag.TAG_COMPOUND);
        if (at < 0) {
            if (has) request();
            return;
        }
        for (String k : HEADER) {
            if (d.contains(k)) cur.put(k, d.get(k).copy());
            else cur.remove(k);
        }
        if (has) sys.set(at, d.getCompound("entry"));
        else sys.remove(at);
        if ("vending".equals(id)) vendingOwned(cur);
    }

    private static void vendingOwned(CompoundTag d) {
        java.util.Set<String> own = null; // placed vending machines of this player, for VendingMachineBlock's break progress
        net.minecraft.nbt.ListTag sys = d.getList("systems", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < sys.size(); i++) {
            CompoundTag s = sys.getCompound(i);
            if (!"vending".equals(s.getString("id")) || !s.contains("data", net.minecraft.nbt.Tag.TAG_COMPOUND)) continue;
            own = new java.util.HashSet<>();
            net.minecraft.nbt.ListTag l = s.getCompound("data").getList("list", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int k = 0; k < l.size(); k++) {
                CompoundTag m = l.getCompound(k);
                if (m.getBoolean("placed"))
                    own.add(m.getString("dim") + "|" + new net.minecraft.core.BlockPos(m.getInt("x"), m.getInt("y"), m.getInt("z")).asLong());
            }
        }
        dev.tcgshop.lategame.vending.VendingMachineBlock.setClientOwned(own);
    }

    public static void reset() {
        data = null;
        dev.tcgshop.lategame.vending.VendingMachineBlock.setClientOwned(null);
    }

    /** Has the late game started for this player (as last synced)? */
    public static boolean reached() {
        return data != null && data.getBoolean("reached");
    }

    private static void send(String a, @Nullable Consumer<CompoundTag> fill) {
        CompoundTag d = new CompoundTag();
        d.putString("a", a);
        if (fill != null) fill.accept(d);
        PhoneClient.send(d);
    }

    public static void request() {
        send("empire", null);
    }

    /** 1.4.0 (O, B6): refresh only that system's entry (and the hub fields); the answer goes to {@link #acceptSystem}. */
    public static void requestSystem(String id) {
        send("emp_sys", d -> d.putString("sys", id));
    }

    /** Pays the unlock price the player saw (the server refuses it if the price changed). */
    public static void unlock(String id, long price) {
        send("emp_unlock", d -> {
            d.putString("sys", id);
            d.putLong("price", price);
        });
    }

    /** A system panel's action: fields are the system's own (EmpireSystem.handle receives them with "sys"). */
    public static void act(String id, CompoundTag fields) {
        send("emp_act", d -> {
            for (String k : fields.getAllKeys()) d.put(k, fields.get(k).copy());
            d.putString("a", "emp_act");
            d.putString("sys", id);
        });
    }
}
