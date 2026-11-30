package dev.tcgshop.lategame;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.hall.HallBlocks;
import dev.tcgshop.lategame.size.ShopSizes;
import dev.tcgshop.phone.PhonePayloads;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 late game, entry point (C1 core): shop size choice (lategame.size), the Customer's Hall (lategame.hall) and the
 * late-game stage with the Empire app hub (lategame.empire). {@link #init()} is called from TcgShop.init right after the
 * other blocks; {@link #reload()} from /tcgshop reload.
 * <p>
 * The server's values that tooltips and screens show (hall price / bonus / share, late-game threshold)
 * reach clients in a PhonePayloads.Apps k = "lategame" on join and after a reload; until then the local config is used.
 * The size range reaches them per shop (ShopSizes.putInfo, sz_* in the zone sync). On join the Empire hub sync
 * (Empire.send) is sent too, so the phone home screen knows whether the Empire app is unlocked without opening it.
 */
public final class LateGame {
    private LateGame() {}

    @Nullable private static MinecraftServer server;

    public static void init() {
        HallBlocks.init();
        dev.tcgshop.lategame.vending.VendingBlocks.init(); // 1.3 (C2): village vending machine
        dev.tcgshop.lategame.milestones.MilestoneItems.init(); // 1.3 (C2): trillionaire trophies
        EmpireConfig.load(); // 1.3 (C2): config/tcgshop-empire.json (money values of the Empire systems)
        CollectorsConfig.load(); // 1.3 (C3): config/tcgshop-collectors.json (auction house, labs, museum)
        dev.tcgshop.lategame.labs.LabBrand.init(); // 1.3 (C3): tcgshop:grade_brand component of your own lab's slabs
        dev.tcgshop.lategame.cards.CardExtras.init(); // 1.3 (C3b): tcgshop:slab_finish / tcgshop:misprint components
        dev.tcgshop.lategame.cards.CardItems.init(); // 1.3 (C3b): sealed cases, premium packs, crown, Wall of Fame, Bounty Board
        CollectingConfig.load(); // 1.3 (C3b): config/tcgshop-collecting.json
        dev.tcgshop.lategame.peak.PeakBlocks.init(); // 1.3 (C4a): luxury cosmetics, VIP sofa, Hall of Fame and giant card statues
        PeakConfig.load(); // 1.3 (C4a): config/tcgshop-peak.json
        dev.tcgshop.lategame.peak.PeakBlocks.registerDecor();
        dev.tcgshop.lategame.staff.Counterfeits.init(); // 1.3 (C4b): tcgshop:counterfeit component
        StaffConfig.load(); // 1.3 (C4b): config/tcgshop-staff.json
        dev.tcgshop.lategame.compete.CompeteItems.init(); // 1.3 (C5): world championship trophy, league medal
        CompeteConfig.load(); // 1.3 (C5): config/tcgshop-compete.json
        dev.tcgshop.lategame.life.LifeBlocks.init(); // 1.3 (C6): shuttle stop, high-roller table, membership card
        LifeConfig.load(); // 1.3 (C6): config/tcgshop-life.json
        dev.tcgshop.lategame.park.ParkBlocks.init(); // 1.3 (C7): theme park booths (structures), path, lamp
        dev.tcgshop.lategame.park.ParkConfig.load(); // 1.3 (C7): config/tcgshop-park.json
        registerSystems();
        LateGameConfig.load(); // after the systems: their default unlock prices are written into the file
        Empire.registerEvents();
        ServerEvents.STARTED.register(s -> server = s);
        ServerEvents.STOPPED.register(s -> server = null);
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> {
            syncInfo(p);
            Empire.send(p); // the home screen's Empire padlock reads the "reached" flag of this sync
        }));
    }

    /**
     * Late-game systems of the Empire app. Each later block adds its own line here, e.g.
     * {@code Empire.register(new dev.tcgshop.lategame.franchise.Franchises());} (see EmpireSystem).
     */
    private static void registerSystems() {
        // 1.3 (C2) Empire: franchises, buying out Don Cobbledome, village vending machines, distribution contracts,
        // prestige, noble titles, trillionaire milestones (money values: config/tcgshop-empire.json)
        Empire.register(new dev.tcgshop.lategame.franchise.Franchises());
        Empire.register(new dev.tcgshop.lategame.buyout.DonBuyout());
        Empire.register(new dev.tcgshop.lategame.vending.VendingMachines());
        Empire.register(new dev.tcgshop.lategame.contracts.Contracts());
        Empire.register(new dev.tcgshop.lategame.prestige.Prestige());
        Empire.register(new dev.tcgshop.lategame.nobility.NobleTitles());
        Empire.register(new dev.tcgshop.lategame.milestones.Milestones());
        dev.tcgshop.lategame.franchise.Franchises.register();
        dev.tcgshop.lategame.vending.VendingMachines.register();
        dev.tcgshop.lategame.contracts.Contracts.register();
        dev.tcgshop.lategame.nobility.NobleTitles.register();
        // 1.3 (C3 items 6-9) collecting: grail auction house, your own grading company, restoration lab, card museum
        // (money values: config/tcgshop-collectors.json)
        Empire.register(new dev.tcgshop.lategame.auction.GrailAuctions());
        Empire.register(new dev.tcgshop.lategame.labs.GradingLab());
        Empire.register(new dev.tcgshop.lategame.labs.RestorationLab());
        Empire.register(new dev.tcgshop.lategame.museum.CardMuseum());
        dev.tcgshop.lategame.auction.GrailAuctions.register();
        dev.tcgshop.lategame.labs.GradingLab.register();
        dev.tcgshop.lategame.labs.RestorationLab.register();
        dev.tcgshop.lategame.museum.CardMuseum.register();
        // 1.3 (C3b items 10, 11, 12, 43, 44, 52, 63, 72) card chase: sealed cases, master sets, pop bounties, premium slab
        // finishes, the Wall of Fame, premium packs with error cards, the bounty board, the ultimate collection challenge
        // (money values: config/tcgshop-collecting.json)
        Empire.register(new dev.tcgshop.lategame.cases.SealedCases());
        Empire.register(new dev.tcgshop.lategame.mastersets.MasterSets());
        Empire.register(new dev.tcgshop.lategame.bounty.PopBounties());
        Empire.register(new dev.tcgshop.lategame.finish.SlabFinishes());
        Empire.register(new dev.tcgshop.lategame.walloffame.WallOfFame());
        Empire.register(new dev.tcgshop.lategame.misprint.ErrorPacks());
        Empire.register(new dev.tcgshop.lategame.bounty.BountyBoard());
        Empire.register(new dev.tcgshop.lategame.ultimate.UltimateChallenge());
        dev.tcgshop.lategame.cases.SealedCases.register();
        dev.tcgshop.lategame.mastersets.MasterSets.register();
        dev.tcgshop.lategame.bounty.PopBounties.register();
        dev.tcgshop.lategame.bounty.BountyBoard.register();
        // 1.3 (C4a items 13-18, 40, 45) shop at its peak: elite staff, marketing campaigns, pro security, luxury themes,
        // VIP lounge, Hall of Fame statue, giant card statues, celebrations (money values: config/tcgshop-peak.json)
        Empire.register(new dev.tcgshop.lategame.elite.EliteStaff());
        Empire.register(new dev.tcgshop.lategame.marketing.Marketing());
        Empire.register(new dev.tcgshop.lategame.prosecurity.ProSecurity());
        Empire.register(new dev.tcgshop.lategame.luxury.LuxuryThemes());
        Empire.register(new dev.tcgshop.lategame.vip.VipLounge());
        Empire.register(new dev.tcgshop.lategame.halloffame.HallOfFame());
        Empire.register(new dev.tcgshop.lategame.giantcards.GiantCards());
        Empire.register(new dev.tcgshop.lategame.celebrate.Celebrations());
        dev.tcgshop.lategame.peak.ShopPeak.register();
        dev.tcgshop.lategame.celebrate.Celebrations.register();
        // 1.3 (C4b items 46-50, 54) staff: training academy, staff happiness, general manager, night shift, delivery drones,
        // card expert (counterfeit sellers) (money values: config/tcgshop-staff.json)
        Empire.register(new dev.tcgshop.lategame.staff.Academy());
        Empire.register(new dev.tcgshop.lategame.staff.Happiness());
        Empire.register(new dev.tcgshop.lategame.staff.GeneralManager());
        Empire.register(new dev.tcgshop.lategame.staff.NightShift());
        Empire.register(new dev.tcgshop.lategame.staff.Drones());
        Empire.register(new dev.tcgshop.lategame.staff.CardExpert());
        dev.tcgshop.lategame.staff.StaffHub.register();
        // 1.3 (C5 items 19-22, 58, 60, 61, 64) events and competition: TCG conventions, official leagues, sponsored PvP, the
        // Cobbledome arena, the world championship, celebrity visits, the rivalry with Don Cobbledome, gang wars against
        // the thieves (money values: config/tcgshop-compete.json)
        Empire.register(new dev.tcgshop.lategame.convention.Conventions());
        Empire.register(new dev.tcgshop.lategame.league.OfficialLeagues());
        Empire.register(new dev.tcgshop.lategame.sponsor.SponsoredPvp());
        Empire.register(new dev.tcgshop.lategame.arena.CobbledomeArena());
        Empire.register(new dev.tcgshop.lategame.worlds.WorldChampionship());
        Empire.register(new dev.tcgshop.lategame.celebrity.Celebrities());
        Empire.register(new dev.tcgshop.lategame.rivalry.DonRivalry());
        Empire.register(new dev.tcgshop.lategame.gangwar.GangWars());
        dev.tcgshop.lategame.compete.CompeteHub.register();
        // 1.3 (C6 items 23-28, 65, 66, 68) lifestyle and Cobblemon: the Pokémon ranch, fast travel, the VIP membership,
        // investments, charity foundations, the high-roller room and lottery, shop mascots, the Pokémon delivery service
        // and the private island (money values: config/tcgshop-life.json)
        Empire.register(new dev.tcgshop.lategame.ranch.PokemonRanch());
        Empire.register(new dev.tcgshop.lategame.travel.FastTravel());
        Empire.register(new dev.tcgshop.lategame.membership.Membership());
        Empire.register(new dev.tcgshop.lategame.invest.Investments());
        Empire.register(new dev.tcgshop.lategame.charity.Foundations());
        Empire.register(new dev.tcgshop.lategame.highroller.HighRoller());
        Empire.register(new dev.tcgshop.lategame.mascot.Mascots());
        Empire.register(new dev.tcgshop.lategame.delivery.PokeDelivery());
        Empire.register(new dev.tcgshop.lategame.island.PrivateIsland());
        dev.tcgshop.lategame.life.LifeHub.register();
        // 1.3 (C7 item 67) the theme park: the building licence is this Empire system; the park has its own phone app
        // (money values: config/tcgshop-park.json)
        Empire.register(new dev.tcgshop.lategame.park.ThemePark());
        dev.tcgshop.lategame.park.ThemePark.register();
    }

    /** /tcgshop reload: rereads config/tcgshop-lategame.json (and 1.3 C2 tcgshop-empire.json) and resends the server values to everyone. */
    public static void reload() {
        LateGameConfig.load();
        EmpireConfig.load();
        CollectorsConfig.load(); // 1.3 (C3)
        CollectingConfig.load(); // 1.3 (C3b)
        PeakConfig.load(); // 1.3 (C4a)
        dev.tcgshop.lategame.peak.PeakBlocks.registerDecor();
        StaffConfig.load(); // 1.3 (C4b)
        CompeteConfig.load(); // 1.3 (C5)
        LifeConfig.load(); // 1.3 (C6)
        dev.tcgshop.lategame.park.ParkConfig.load(); // 1.3 (C7)
        dev.tcgshop.lategame.park.ParkIndex.invalidate();
        MinecraftServer s = server;
        if (s != null) for (ServerPlayer p : s.getPlayerList().getPlayers()) syncInfo(p);
    }

    /** UI actions (UiPayloads.Act kinds this package owns); false = not ours. */
    public static boolean handleUi(ServerPlayer p, String kind, CompoundTag d) {
        if (kind.equals("shop_resize")) {
            if (d.hasUUID("zone")) ShopSizes.resize(p, d.getUUID("zone"), d.getInt("size"), d.getInt("seen"));
            return true;
        }
        if (kind.equals("bounty_board")) { // 1.3 (C3b): the Bounty Board window
            dev.tcgshop.lategame.bounty.BountyBoard.handleUi(p, d);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- server values for the client

    /** Server values as last synced (-1 = not received: the local config is used). Client side only. */
    public static long clientHallPrice = -1, clientLateCapital = -1;
    public static double clientHallBonus = -1, clientHallShare = -1;
    /** 1.4.0 (H): the server's hallMaxPerShop (-1 = not received). */
    public static int clientHallMax = -1;

    public static void syncInfo(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        LateGameConfig c = LateGameConfig.INSTANCE;
        CompoundTag d = new CompoundTag();
        d.putString("k", "lategame");
        d.putLong("hallPrice", c.hallEnabled ? c.hallPrice : 0);
        d.putDouble("hallBonus", c.hallArrivalBonus);
        d.putDouble("hallShare", c.hallSpawnShare);
        d.putInt("hallMax", c.hallMaxPerShop);
        d.putLong("lateCapital", c.lateGameCapital);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(d));
    }

    /** Client: stores the server values (PhoneAppsClient forwards k = "lategame"). */
    public static void acceptInfo(CompoundTag d) {
        clientHallPrice = d.getLong("hallPrice");
        clientHallBonus = d.getDouble("hallBonus");
        clientHallShare = d.getDouble("hallShare");
        clientHallMax = d.contains("hallMax") ? d.getInt("hallMax") : -1;
        clientLateCapital = d.getLong("lateCapital");
    }

    /** Client: forgets the server values (disconnect). */
    public static void resetClient() {
        clientHallPrice = clientLateCapital = -1;
        clientHallBonus = clientHallShare = -1;
        clientHallMax = -1;
    }

    /** 1.4.0 (H): halls a shop may hold (the server's value once synced). */
    public static int hallMax() {
        return clientHallMax > 0 ? clientHallMax : LateGameConfig.INSTANCE.hallMaxPerShop;
    }

    public static long hallPrice() {
        return clientHallPrice >= 0 ? clientHallPrice : LateGameConfig.INSTANCE.hallEnabled ? LateGameConfig.INSTANCE.hallPrice : 0;
    }

    public static double hallBonus() {
        return clientHallBonus >= 0 ? clientHallBonus : LateGameConfig.INSTANCE.hallArrivalBonus;
    }

    public static double hallShare() {
        return clientHallShare >= 0 ? clientHallShare : LateGameConfig.INSTANCE.hallSpawnShare;
    }

    public static long lateCapital() {
        return clientLateCapital > 0 ? clientLateCapital : LateGameConfig.INSTANCE.lateGameCapital;
    }

    /** Has this player reached the late game (server side)? */
    public static boolean reached(MinecraftServer server, UUID player) {
        return Empire.reached(server, player);
    }
}
