package dev.tcgshop;

import dev.masterball.api.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.CardSales;
import dev.tcgshop.shop.ChestLoot;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopServer;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * config/tcgshop-economy.json — all economy numbers that are not card/pack prices
 * (those come from the market data and from cobbleDollarsPerUsd in tcgshop.json).
 * Can be edited with the game running and applied with /tcgshop reload (clients receive the new values).
 */
public class EconomyConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-economy.json");

    public static EconomyConfig INSTANCE = new EconomyConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Fixed price of furniture, tools, shop cores and Mystery Box (item id -> CobbleDollars). */
    public Map<String, Long> itemPrices = new LinkedHashMap<>();
    public long defaultItemPrice = 5_000;
    public long pokedollPrice = 40_000, giganticPokedollPrice = 150_000;

    /** Wholesaler and phone Market: factor over the market price of packs, boxes and cards. */
    public double wholesalerBuyFactor = 0.6, phoneBuyFactor = 0.8;
    /** Quick-sell of cards: % of the value paid by the phone and the Wholesaler. */
    public double phoneSellRate = 0.5, wholesalerSellRate = 0.4;
    // ---- 1.0 (traders): Cobblemon items the traders buy (see shop.TraderGoods); 0 = not bought
    /** Wholesaler: CobbleDollars per Cobblemon Poké Ball (any kind). Any trader: per Mega Stone. */
    public long pokeBallSellPrice = 50, megaStoneSellPrice = 50_000;
    /** 1.0 migration marker for the traders' fixed prices (cash register = 2,000). Absent in old files = 0. */
    public int traderPricesVersion = 0;
    /** 1.0 migration marker for the Manager Goggles price (2,000). Absent in old files = 0. */
    public int gogglesPriceVersion = 0;
    // ---- 1.0 shop tiers (shop/ShopTier, ShopCoreBlock)
    /** One shop per player until one of their shops is Amethyst or higher (players who already own several keep them). */
    public boolean oneShopPerPlayer = true;
    /** Most shops a player may own in total, even from Amethyst on (players already above it keep theirs but can't add more). 0 = no cap. */
    public int maxShopsPerPlayer = 5;
    /** Small tiers with a display limit (the Paper stall): most slots its selling display may have (RGB displays are never allowed there). */
    public int stallMaxDisplaySlots = 4;
    /** 1.0 migration marker for the shop core prices (the Wood shop is now 10×10 and costs 10,000). Absent in old files = 0. */
    public int shopTiersVersion = 0;
    // ---- 0.3: furniture (CobbleFurnies / plushies) and reputation
    public double furniturePriceMultiplier = 1.0, furnitureSellerFactor = 0.9, furnitureWholesalerFactor = 1.0, furniturePhoneFactor = 1.15;
    public double furnitureSellerBuyback = 0.5, furnitureOtherBuyback = 0.35;
    public double furnitureSellerChance = 0.35;
    /** Reputation: above repSoftCap there are diminishing returns (higher repTopExponent = harder to reach 100). */
    public int repSoftCap = 60;
    public double repTopExponent = 1.7;
    /** Speed of reputation toward its target on each recalculation (1 min): fraction of the difference when rising (capped) and when falling. */
    public double repRiseRate = 0.06, repMaxRisePerUpdate = 1.0, repFallRate = 0.3;
    /** Sales needed to be able to reach reputation 100 (ceiling = repSoftCap + rest*sqrt(sales/this)). 0 = no ceiling. */
    public int repSalesForMax = 400;
    /** Markup accepted by reputation: 0 up to repPremiumStart, then up to repPremiumMax (+30%) at 100 with the repPremiumCurve curve. */
    public int repPremiumStart = 40;
    public double repPremiumMax = 0.30, repPremiumCurve = 1.5;
    /** Markup multiplier for packs, boxes and Mystery Box. */
    public double repPremiumSealedBonus = 1.5;
    /** Below this reputation customers want below-market prices (up to -repPenaltyMax at reputation 0). */
    public int repPenaltyBelow = 25;
    public double repPenaltyMax = 0.10;
    /** Mood a customer needs to leave 5 stars (starts at 3). */
    public int fiveStarMood = 6;
    /** Minimum market price. */
    public long minPackPrice = 100, minBoxPrice = 1_000, minCardPrice = 10;

    /** Employees: hiring fee + daily wage. */
    public long cashierHire = 30_000, cashierWage = 16_000, guardHire = 45_000, guardWage = 24_000;
    /** Multiplier for customers arriving at your shop (1 = normal, 2 = double). */
    public double customerDemand = 1.0;

    /**
     * House duels by level (easy, normal, hard, champion, 1.8.0: challenger): reward on win, penalty on loss in league.
     * 1.3: rewards 100k / 200k / 400k / 800k; 1.8.0: a 5th value (1,000,000 / 2,000) added to configs that had 4.
     */
    public long[] houseDuelRewards = {100_000, 200_000, 400_000, 800_000, 1_000_000};
    public long[] houseDuelPenalties = {200, 400, 800, 1_500, 2_000};
    /** 1.3 migration marker: houseDuelRewards moved from the old default {800, 1500, 3000, 6000}. Absent in old files = 0. */
    public int duelRewardsVersion = 0;
    /** Penalty for losing a league match against another player. */
    public long pvpPenalty = 600;
    /** 1.3: the house pays the winner of a League match between two players this much, for the first pvpHouseBonusDailyWins wins of each real day (UTC). 0 = off. */
    public long pvpHouseBonus = 100_000;
    public int pvpHouseBonusDailyWins = 5;
    /** 1.3 anti-farming: bonus wins per day against the same opponent, and the minimum turns and real minutes a match needs to pay it. */
    public int pvpHouseBonusPerOpponent = 1, pvpHouseBonusMinTurns = 6, pvpHouseBonusMinMinutes = 5;
    /** 1.3: wins against the house (friendly or League vs the AI) that pay the prize per player and real day (UTC). 0 = no limit. */
    public int houseDuelDailyWins = 10;

    /** Grading: fixed cost per card + % of the value (economy, standard, express). */
    public long[] gradingBaseFees = {2_500, 6_000, 15_000};
    public double[] gradingValuePct = {0.03, 0.06, 0.10};
    // --- 1.2 Grade-Breaking Pliers + Card Restorer (grading/Grading, GradingService, item/GradePliersItem; new keys: older files get these defaults) ---
    /** Card Restorer fee per card: fixed + % of the undamaged card's value, and how long it takes (in-game hours, 1,000 ticks each). */
    public long restoreBaseFee = 12_000;
    public double restoreValuePct = 0.35;
    public int restoreHours = 48;
    /** 1.3: Card Restorer speeds (economy, standard, express): standard uses restoreHours; fee multipliers per speed. */
    public int restoreEconomyHours = 72, restoreExpressHours = 12;
    public double[] restoreSpeedFeeMult = {0.7, 1.0, 2.0};
    /** Legacy 1.2 key, no longer used: since X4 a restoration is a normal grading roll that never ends below the cracked grade. Kept so older files load. */
    public double restoreHighChance = 0.5;
    /** Legacy 1.2 key for old prints (2016 or earlier), no longer used either. */
    public double restoreHighChanceOld = 0.15;
    /** Value of a partially damaged card as a fraction of the same card undamaged (always below the x0.40 of a Grade 1 slab). */
    public double damagedValueFactor = 0.35;

    /** Chance that a structure chest contains a pack (needs /reload to apply). */
    public double chestPackChance = 0.01;
    /** Chance per opened pack of a loot coin dropping. */
    public double lootCoinChancePerPack = 1 / 140.0;
    /** Locks the N sets with the most expensive pack: not sold nor found in chests, kits, Mystery Box or NPCs (0 = none). */
    public int lockTopPackSets = 5;
    /** Minimum shop tier to be able to BUY those sets on the phone and from the Wholesaler (wood, stone, iron, gold, diamond, emerald, netherite). */
    public String lockedPacksMinShopTier = "diamond";
    /** Chance, in any chest, of finding a pack from the locked sets (0.00001 = 0.001 %). */
    public double lockedPackChestChance = 0.00001;

    // --- Customers and merchants ---
    /** Maximum seconds a customer who wants a deal waits before leaving. */
    public int customerWaitSeconds = 60;
    /** When rejecting a deal: chance of a negative review (otherwise neutral). Polite / rude. */
    public double rejectNegativeChancePolite = 0.18, rejectNegativeChanceRude = 0.75;
    /** At most this many negative reviews from rejections per day and per shop (the rest stay neutral). */
    public int maxRejectPenaltiesPerDay = 2;
    /** Merchants' patience when haggling (multiplier; 1 = normal). */
    public double merchantPatience = 1.0;
    /** 1.0: lowest price (fraction of market) a customer who SELLS you something ever accepts, after charisma, missions luck and arguments. */
    public double customerSellFloor = 0.45;

    // --- Reputation ---
    /** Weight of each score in the total reputation (normalized). */
    public double repWeightAesthetics = 0.35, repWeightValue = 0.40, repWeightSafety = 0.25;
    /** Reputation lost for killing a shop NPC (customers, Wholesaler, merchant, employees) and how much is recovered per day. */
    public int infamyPerKill = 12, infamyDecayPerDay = 3;
    /**
     * 1.0 beta 3, stealing from the Wandering Collector (entity/CollectorTheft; clamped where read): reputation points and
     * infamy every shop of the thief loses when they escape (and, with collectorKillPenaltyChance, when they kill him),
     * the smaller loss when he kills the thief, and his health / hit damage (sword included) while he hunts.
     */
    public int collectorTheftRepLoss = 20, collectorTheftInfamy = 35, collectorDeathRepLoss = 8, collectorDeathInfamy = 10;
    public double collectorKillPenaltyChance = 0.5, collectorRobbedHealth = 200, collectorRobbedDamage = 12;
    /** 1.1 migration marker: the robbed collector got tougher (health 80 -> 200, damage 8 -> 12). Absent in old files = 0. */
    public int collectorHuntVersion = 0;

    // --- Special encounters ---
    /** Chance (every half day) of the card beggar / the black-market dealer appearing. */
    public double beggarChance = 0.25, blackMarketChance = 0.02;
    /** Chance that the black-market dealer offers a pack from the locked sets. */
    public double blackMarketLockedChance = 0.12;

    // --- 1.0 onboarding (onboarding/*) ---
    /** Money given once, when a new player (one who got the 1.0 starter kit) opens their first pack. 0 = off. */
    public long startingMoney = 5_000;
    /** One-time unique collector: on/off, play time (ticks of the PLAY_TIME stat) before he visits, and his offer for the card he likes. */
    public boolean uniqueCollectorEnabled = true;
    public int uniqueCollectorPlayTicks = 60_000;
    public long uniqueCollectorOffer = 5_000;
    /** One-time taunting rival: on/off, play time without owning a shop before he shows up (96,000 = 4 Minecraft days), value of the card he throws. */
    public boolean taunterEnabled = true;
    public int taunterNoShopPlayTicks = 96_000;
    public long taunterCardValue = 15_000;
    /** Extra Wholesaler visits for players without a shop: chance of each of the two extra rolls every half day. 0 = off. */
    public double wholesalerNoShopChance = 0.35;
    /** 1.0 migration marker: starterPackCount in tcgshop.json moved from the old default 3 to 5. Absent in old files = 0. */
    public int starterPacksVersion = 0;

    // --- Notifications ---
    /** Announce all of the mod's advancements in chat (not just challenges). */
    public boolean announceAllAdvancements = true;

    // --- 1.0 play table (ptcg/PlayTables; values are clamped where they are read) ---
    /** Chairs (CobbleFurnies or any modded seat) the play table needs nearby before anyone can play at it. 0 = no requirement. */
    public int tableChairsRequired = 2;
    /** How far (blocks, horizontally; one block up or down) a chair may be from the table. */
    public int tableChairRadius = 2;
    /** Without CobbleFurnies or Cozyhome installed, bottom-half stairs count as chairs (so the table stays usable). */
    public boolean tableStairsWithoutFurnitureMods = true;
    /** Chance, every 5 s while you stand near a ready table in a shop, that a customer challenges you to a match. */
    public double tableChallengeChance = 0.02;
    /** Minimum seconds between two customer challenges to the same player. */
    public int tableChallengeCooldownSeconds = 600;
    /** Chance, every 5 s per free ready table in a visited shop, that two customers sit down to play a match. */
    public double tableExhibitionChance = 0.025;
    /** How long (seconds) two customers play at the table: random between min and max. */
    public int tableExhibitionMinSeconds = 60, tableExhibitionMaxSeconds = 150;

    // --- 1.0 Wandering Duelist (world/duelist; values are clamped where they are read) ---
    /** Chance, every 30 s of daytime per eligible player (Overworld surface, outside shops), that the Wandering Duelist sets up nearby. 0 = off. */
    public double duelistChance = 0.008;
    /** Prize for beating him, and the most cash he takes when you lose (with no cash on you he takes one random inventory stack). */
    public long duelistPrize = 10_000, duelistMaxTake = 50_000;
    /** 1.0 beta 3: the stake is held when you accept; who carries cash must stake at least this much (no cash at all = the item rule). */
    public long duelistMinStake = 1_000;
    /** Minimum seconds between two Wandering Duelist encounters for the same player. */
    public int duelistCooldownSeconds = 3_600;

    // --- 1.0 store discount event (shop/Discounts; values are clamped where they are read) ---
    /** Chance, once per Minecraft day (24,000 ticks), that one store item goes on sale. 0 = off. */
    public double discountDailyChance = 0.04;
    /** Relative odds of a 10 %, 30 % and 50 % discount (packs, boxes and the Mystery Box only roll 10 or 30 %). */
    public int[] discountWeights = {80, 17, 3};
    /** How expensive items are avoided: weight = (cheapest price / price) ^ exponent. Higher = cheap items even more likely. */
    public double discountPriceExponent = 1.5;
    /** Duration in Minecraft days: random between min and max. */
    public int discountMinDays = 1, discountMaxDays = 3;

    // --- 1.0 shop missions luck and charisma (shop/ShopMissions, shop/Charisma; values are clamped where they are read) ---
    /** Extra deal acceptance with ALL missions completed (0.15 = +15 %), smoothly less with fewer. */
    public double missionMaxAcceptBonus = 0.15;
    /** Extra checkout tip chance with ALL missions completed (0.08 = +8 points). */
    public double missionMaxTipBonus = 0.08;
    /** Haggling bonus at charisma level 20 (0.25 = customers concede up to 25 % more). */
    public double charismaMaxHaggleBonus = 0.25;
    /** Charisma XP for a closed deal, extra XP when you haggled a better price than the opening one, and per tip received. */
    public int charismaXpDeal = 4, charismaXpHaggle = 6, charismaXpTip = 3;

    // --- 1.0 beta 3 unique customers, thief tiers and guard upgrades (entity/FixedCustomers, entity/ThiefTiers, shop/GuardUpgrades; clamped where read) ---
    /** Chance that a naturally arriving customer is one of the 10 unique customers (the excellent one and the known thief are rarer). 0 = off. */
    public double uniqueCustomerChance = 0.02;
    /** Armed robbers and heist crews at popular shops: on/off and a multiplier for their (already very low) chance. */
    public boolean armedThieves = true;
    public double armedThiefChanceMult = 1.0;
    /** Minimum Minecraft days between two armed robberies / two heists at the same shop. */
    public int robberyCooldownDays = 3, heistCooldownDays = 12;
    /** Price multiplier of the guard upgrades (armor, weapon, training, detection). */
    public double guardUpgradeCostMult = 1.0;

    // --- 1.1 progression (shop/CoreResale, shop/TierDifficulty, entity/TcgEntities shop visits; new keys: older files get these defaults) ---
    /** Old shop cores (shop_core_*) sell on the phone and to the Wholesaler for this fraction of their price (0.5 = 50 %). 0 = not bought. */
    public double coreResaleRate = 0.5;
    /** First shop tier rank that gets harder (Paper 0, Wood 1, Brick 2, Stone 3 ... Netherite 11). Lower tiers are unchanged. */
    public int tierDifficultyStartRank = 3;
    /** Customers perceive prices this much higher per tier step from the start tier (0.03 = +3 %), at most tierPriceToleranceMax. */
    public double tierPriceToleranceStep = 0.03, tierPriceToleranceMax = 0.25;
    /** Hagglers' most-they-would-pay ceiling drops this much per tier step (0.012 = -1.2 %), at most tierHaggleCeilingMax. */
    public double tierHaggleCeilingStep = 0.012, tierHaggleCeilingMax = 0.10;
    /** Extra thief spawn weight at Netherite (scaled linearly from the start tier; 0.04 = +4 points). */
    public double tierThiefWeightMax = 0.04;
    /** How strongly the thief tier roll leans toward pros, robbers and heists at Netherite (1.0 = default, 0 = off). */
    public double tierThiefTierShift = 1.0;
    /** Chance per half Minecraft day, while the owner is within 96 blocks of an open shop with displays, that a Wandering Collector visits it. 0 = off. */
    public double shopCollectorVisitChance = 0.35;

    // --- 1.1 staff update (shop/CashierUpgrades, shop/ShopServer, shop/ShopLife, shop/TipLedger; new keys: older files get these defaults) ---
    /** Price multiplier of the cashier upgrades (speed, range, accuracy, handles hagglers). */
    public double cashierUpgradeCostMult = 1.0;
    /** Shop tier needed for the "handles hagglers" cashier upgrade (ShopTier key). */
    public String cashierHaggleMinTier = "iron";
    /** Most guards a shop can hire (1-5; 1.2: 5, the shop tier may allow fewer, see ShopServer.guardCap). */
    public int maxGuards = 5;
    // --- 1.2 staff and shop access (shop/ShopServer, entity/JanitorEntity, shop/JanitorUpgrades; new keys: older files get these defaults) ---
    /** 1.2 migration marker: maxGuards moved from the old default 3 to 5. Absent in old files = 0. */
    public int staffCapsVersion = 0;
    /** Most cashiers a shop can hire (1-5; the shop tier may allow fewer). */
    public int maxCashiers = 5;
    /** Most janitors a shop can hire (0-5; the shop tier may allow fewer). 0 = janitors off. */
    public int maxJanitors = 3;
    /** Janitor hiring price and daily wage. */
    public long janitorHire = 25_000, janitorWage = 12_000;
    /** Price multiplier of the janitor upgrades (speed, range). */
    public double janitorUpgradeCostMult = 1.0;
    /** Guards attack hostile mobs (vanilla monsters and other mods' hostile mobs) in and around the shop. */
    public boolean guardsFightMobs = true;
    /** Most partners (other players with the owner's permissions) one shop can have (0 = partners off). */
    public int maxPartners = 8;
    // --- 1.2 shop core and NPC safety (shop/CoreUpgrade, entity/NpcProtection; new keys: older files get these defaults) ---
    /** Direct upgrade: pay the difference to upgrade a placed shop core to the next tier in place (core block, phone, status window). */
    public boolean directCoreUpgrade = true;
    /** Credit for the current core in a direct upgrade, as a fraction of its price (price = next core - credit, never negative). */
    public double coreUpgradeCreditRate = 0.5;
    /** Hostile mobs (vanilla and other mods') can never target or hurt the mod's NPCs. */
    public boolean npcsIgnoredByMobs = true;
    // --- 1.2 staff raise requests (shop/StaffRaises; new keys: older files get these defaults) ---
    /** Employees (cashiers, guards, janitors) ask the owner for a raise through the phone. false = never. */
    public boolean staffRaises = true;
    /** Base days between two requests of the same employee (skilled and senior staff ask a little more often), and the minimum. */
    public int raiseIntervalDays = 7, raiseMinIntervalDays = 3;
    /** Smallest and largest raise one request asks for, in % of the base wage. */
    public int raiseBasePct = 3, raiseMaxPct = 12;
    /** Cap of all accepted raises together, in % of the base wage (60 = a wage never goes above 1.6x the base). */
    public int raiseMaxTotalPct = 60;
    /** Morale lost when a request is declined (or ignored until it expires), and morale recovered every paid day. */
    public int raiseDeclineMorale = 25, raiseMoraleRecoveryPerDay = 4;
    /** Below this morale the employee works slower, down to raiseMinWorkFactor of its normal speed at morale 0. */
    public int raiseSlowMorale = 60;
    public double raiseMinWorkFactor = 0.6;
    /** Chance to quit when a request is declined, from the raiseQuitAfterDeclines-th decline in a row on (grows with every further decline). */
    public double raiseQuitChance = 0.15;
    public int raiseQuitAfterDeclines = 2;
    /** Counter-offer (half the raise): base success chance and the extra chance at charisma level 20. */
    public double raiseCounterBaseChance = 0.35, raiseCounterCharismaBonus = 0.45;
    /** Days the owner / partners have to answer before the request counts as ignored (a decline). */
    public int raiseAnswerDays = 2;
    /** Hard cap of what one customer can tip, after every multiplier (at most 50,000). */
    public long maxTipPerCustomer = 50_000;
    /** How much the reputation moves the thief chance: at 0 reputation thieves are (1 + this) times as likely, at 100 (1 - this) times. 0 = off. */
    public double theftRepInfluence = 0.6;

    // --- 1.1 customers update (entity/CustomerEntity haggling and charm, shop/MarkupTolerance, shop/DecorScore, luxury statues,
    // ScalperEntity shop visits; new keys: older files get these defaults) ---
    /** Above-market falloff width (fraction of market) at reputation 0 / 100: lower = customers refuse markups faster. */
    public double markupFalloffLowRep = 0.05, markupFalloffHighRep = 0.18;
    /** Share of a haggler's above-market ceiling kept at reputation 0 (full at 100). */
    public double haggleMarkupRepMin = 0.35;
    /** Base success chance of each charm option (joke, compliment, story) with a generous customer, before charisma and personality. */
    public double charmChanceJoke = 0.35, charmChanceCompliment = 0.55, charmChanceStory = 0.45;
    /** Base success chance of small talk (the safest charm option, smallest gain). */
    public double charmChanceSmallTalk = 0.65;
    /** Extra charm success chance at charisma level 20 (scaled from level 1). */
    public double charmCharismaBonus = 0.40;
    /** Charm attempts per deal (one more from charisma level 10). */
    public int charmMaxPerDeal = 2;
    /** Multiplier on the decor needed for the shop's decoration liking (higher = harder to raise). */
    public double decorDifficulty = 1.0;
    /** Per luxury statue tier (best statue in the shop): customer arrivals and buy chance bonus. */
    public double statueSpawnBonusPerTier = 0.04, statueBuyBonusPerTier = 0.03;
    /** Chance (plus 0.03 per statue tier) that a customer who bought something in a shop with a statue looks for one more item. */
    public double statueExtraBuyChance = 0.10;
    /** Chance that a customer entering a shop without a statue remarks that it is missing one. */
    public double statueMissingRemarkChance = 0.015;
    /** Chance per half Minecraft day, while the owner is in an open shop of scalperShopMinTier or better, that a Scalper walks in to sell an overpriced pack. 0 = off. */
    public double scalperShopVisitChance = 0.3;
    /** First shop tier (ShopTier key) where Scalpers come into the shop. */
    public String scalperShopMinTier = "stone";
    /** 1.1: reward for completing a set in your General Binder (once per set): CobbleDollars and Cobblemon Master Balls. */
    public long setCompleteMoney = 500_000;
    public int setCompleteMasterBalls = 1;
    /** 1.3.5 (F4): most sales-history lines kept per shop (shop/SalesHistory); the oldest are dropped. */
    public int salesHistoryMax = 2000;
    // --- 1.3.5 (F6) fixed sealed prices (pricing/PriceService; new keys: older files get these defaults) ---
    /** The owner's F6 box price: Skyridge, Aquapolis and Base Set booster boxes all cost exactly this. */
    public static final long F6_BOX_PRICE = 12_671_937L;
    /**
     * 1.3.5 (F6): fixed market price (CobbleDollars, no daily trend) of a set's sealed booster box, by set id
     * (sridge = Skyridge, aquapolis = Aquapolis, baseset = Base Set). Sets not listed (or 0) keep their data price.
     */
    public Map<String, Long> sealedBoxPrices = defaultBoxPrices();
    /**
     * 1.3.5 (F6): set id -> set id whose single pack price (and daily trend) it uses, so those packs always cost the
     * same. Default: Skyridge and Base Set packs priced as Aquapolis packs.
     */
    public Map<String, String> sealedPackPriceAs = defaultPackLinks();
    /**
     * 1.3.5 (owner, 2026-11-29): a set with a fixed box price (sealedBoxPrices) sells its single packs at exactly box / 36
     * (no trend, no contents floor), so a box can never be opened and resold as packs for a profit. Overrides
     * sealedPackPriceAs for those sets.
     */
    public boolean sealedPackFromBox = true;
    /** 1.3.5 migration marker for the F6 sealed prices. Absent in old files = 0. */
    public int sealedPricesVersion = 0;
    // --- 1.9.0 (Phase 5): prefab shop kits (world/prefab; new keys: older files get these defaults) ---
    /** 1.9.0: price of each Shop Kit (building + fixtures + the tier's core, about components x 0.9 + a build fee). Scaled by the difficulty. */
    public long prefabShopStonePrice = 145_000, prefabShopIronPrice = 380_000, prefabShopGoldPrice = 690_000;

    private static Map<String, Long> defaultBoxPrices() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("sridge", F6_BOX_PRICE);
        m.put("aquapolis", F6_BOX_PRICE);
        m.put("baseset", F6_BOX_PRICE);
        return m;
    }

    private static Map<String, String> defaultPackLinks() {
        Map<String, String> m = new LinkedHashMap<>();
        return m; // 1.3.5: empty by default (packs of fixed-price boxes cost box / 36, see sealedPackFromBox)
    }

    private void fillHelp() {
        _help.clear();
        _help.put("aplicar", "Edit this file and run /tcgshop reload (operator) or restart. Card/pack prices are tuned with cobbleDollarsPerUsd in tcgshop.json or with a datapack.");
        _help.put("itemPrices", "Fixed price of each furniture piece/tool/shop core (shop_core_*) in CobbleDollars.");
        _help.put("oneShopPerPlayer", "1.0: a player can own only one shop until one of their shops is Amethyst or higher. Players who already own several keep them. false = no limit.");
        _help.put("maxShopsPerPlayer", "1.0: most shops a player may own in total, even from Amethyst on. Players who already own more keep them but cannot open another. 0 = no cap.");
        _help.put("stallMaxDisplaySlots", "1.0: the Paper stall only accepts one small selling display: at most this many slots, and never an RGB display.");
        _help.put("wholesalerBuyFactor/phoneBuyFactor", "What packs, boxes and cards cost when bought from the Wholesaler / on the phone, relative to market price (0.6 = 60%).");
        _help.put("phoneSellRate/wholesalerSellRate", "What they pay for your cards in quick-sell (0.5 = 50% of the value).");
        _help.put("pokeBallSellPrice/megaStoneSellPrice", "What the Wholesaler pays per Cobblemon Poke Ball, and what any trader (Wholesaler, Wandering Collector, Furniture Vendor) pays per Mega Stone. 0 = not bought. Vanilla items are priced in tcgshop-vanilla-prices.json.");
        _help.put("customerDemand", "Multiplier for customers arriving at your shop.");
        _help.put("houseDuelRewards/houseDuelPenalties", "Reward and penalty of duels against the house per level: easy, normal, hard, champion, challenger (1.8.0: the 5th value; configs with 4 values get it added from the champion value, x1.25 reward / x4/3 penalty). 1.3 defaults: rewards 100,000 / 200,000 / 400,000 / 800,000 (files that still had the old 800 / 1,500 / 3,000 / 6,000 are moved to them; customized values are kept). The reward is paid for a win against the house (friendly or League; the Wandering Duelist and tournaments pay their own prizes instead) for the first houseDuelDailyWins such wins per player per real day (UTC, friendly and League together; 0 = no limit); later wins pay nothing. The penalty only applies when losing a League match vs the AI. The difficulty in tcgshop.json can raise the rewards (Easy: income multiplier) but never lowers them.");
        _help.put("pvpHouseBonus/pvpHouseBonusDailyWins", "1.3: when a League match between two players ends with a winner (phone queue or play table; not friendly challenges nor tournament matches), the house pays the winner pvpHouseBonus, for at most pvpHouseBonusDailyWins such wins per player per real day (UTC; counted in the League save). Anti-farming: at most pvpHouseBonusPerOpponent of those paid wins per day against the same opponent, and only if the match reached pvpHouseBonusMinTurns turns and lasted pvpHouseBonusMinMinutes real minutes (an early concede pays nothing). The difficulty in tcgshop.json can raise it (Easy: income multiplier) but never lowers it. pvpHouseBonus or pvpHouseBonusDailyWins 0 = off.");
        _help.put("lockTopPackSets", "The N sets with the most expensive sealed pack (e.g. Base Set) cannot be obtained: not from shops, chests, the starter kit, the Mystery Box or NPCs. 0 = off. Ones you already own are not touched.");
        _help.put("lockedPacksMinShopTier", "Shop tier you need to buy the locked sets on the phone and from the Wholesaler.");
        _help.put("lockedPackChestChance", "Chance per chest to find a pack from the locked sets (0.00001 = 0.001%).");
        _help.put("customerWaitSeconds", "Maximum time a customer who wants a deal waits (shown as a bar above their head).");
        _help.put("rejectNegativeChancePolite/Rude", "Chance of a negative review when you reject a deal politely / rudely. Otherwise the review is neutral.");
        _help.put("customerSellFloor", "1.0: the lowest price, as a fraction of market (0.45 = 45%), a customer who sells you a card/pack/box ever asks or accepts, whatever your charisma, mission luck or haggling arguments. Keep it close to phoneSellRate so buying from customers and quick-selling is not free money.");
        _help.put("repWeightAesthetics/Value/Safety", "Weight of Aesthetics, Value and Safety in the total reputation.");
        _help.put("infamyPerKill/infamyDecayPerDay", "Reputation you lose for killing a shop NPC and how much you recover each day.");
        _help.put("collector*", "1.0: stealing a card from the Wandering Collector. collectorTheftRepLoss/Infamy: reputation points and infamy all your shops lose if you escape (and, with collectorKillPenaltyChance, if you kill him). collectorDeathRepLoss/Infamy: the loss if he kills you (the stolen card vanishes too). collectorRobbedHealth/Damage: his health and hit damage while he hunts you.");
        _help.put("beggarChance/blackMarketChance", "Chance every half Minecraft day that the card beggar / the black marketeer (very rare) appears.");
        _help.put("startingMoney", "1.0: money a new player receives once, when they open their first pack (only players who got the 1.0 starter kit). 0 = off.");
        _help.put("uniqueCollector*", "1.0: one-time unique collector. After uniqueCollectorPlayTicks of play time (60,000 = 2.5 Minecraft days) he visits once and offers uniqueCollectorOffer for one card you own.");
        _help.put("taunter*", "1.0: one-time taunting rival. After taunterNoShopPlayTicks of play time without a shop (96,000 = 4 Minecraft days) he throws you a card worth about taunterCardValue and teases you into opening a shop.");
        _help.put("wholesalerNoShopChance", "1.0: players without a shop get two extra Wholesaler rolls every half Minecraft day with this chance each. 0 = off.");
        _help.put("gradingBaseFees/gradingValuePct", "Grading cost per card: fixed + % of the value (economy, standard, express).");
        _help.put("restore*/damagedValueFactor", "1.2: Grade-Breaking Pliers crack a slab below Grade 5.0 into a partially damaged card worth damagedValueFactor of the undamaged card (at most 0.39). The Card Restorer (phone, CobbleGrade app, Restore tab) charges restoreBaseFee + restoreValuePct of the undamaged value per card and takes restoreHours in-game hours. It returns the card graded with a new certificate: the grade is rolled like normal grading (the owner whole-grade table of its print era, 2016 or earlier = old, with a random decimal) and if that roll is below the grade the slab had, the card keeps the cracked grade instead (never worse). restoreHighChance and restoreHighChanceOld are legacy keys and no longer change anything. 1.3 speeds (picked in the Restore tab): Economy takes restoreEconomyHours, Standard restoreHours, Express restoreExpressHours, and the fee is multiplied by restoreSpeedFeeMult (economy, standard, express; default x0.7 / x1 / x2). The difficulty in tcgshop.json multiplies the fees (costs).");
        _help.put("repSoftCap/repTopExponent", "Above repSoftCap reputation has diminishing returns (higher exponent = harder to reach 100).");
        _help.put("repRiseRate/repMaxRisePerUpdate/repFallRate", "How fast reputation moves toward its target each minute: fraction of the gap when rising (with a points cap) and when falling.");
        _help.put("repSalesForMax", "Sales needed to be able to reach reputation 100 (before that there is a lower ceiling). 0 = no sales ceiling.");
        _help.put("repPremiumStart/repPremiumMax/repPremiumCurve", "Markup customers accept based on reputation: none up to repPremiumStart, then up to repPremiumMax (0.3 = +30%) at reputation 100, following that curve.");
        _help.put("repPremiumSealedBonus", "Multiplier on the accepted markup for packs, boxes and the Mystery Box.");
        _help.put("repPenaltyBelow/repPenaltyMax", "Below that reputation customers want below-market prices (down to -repPenaltyMax at reputation 0).");
        _help.put("fiveStarMood", "Mood a customer needs to leave 5 stars (starts at 3; a good purchase adds 2-3).");
        _help.put("table*", "1.0: the play table needs tableChairsRequired chairs (CobbleFurnies or any modded seat) within tableChairRadius blocks. With chairs, customers may challenge you (tableChallengeChance every 5 s, tableChallengeCooldownSeconds between challenges) or two of them sit and play a match for a while (tableExhibitionChance every 5 s).");
        _help.put("duelist*", "1.0: Wandering Duelist. During the day, every 30 s, each player on the Overworld surface outside a shop has duelistChance of a pro player setting up a play table and two chairs on flat natural ground nearby (duelistCooldownSeconds between encounters; needs CobbleDollars). He challenges you to one Hard real-TCG match. On accept he holds your stake: all the cash you carry up to duelistMaxTake (at least duelistMinStake, or no cash at all). Win = the stake back + duelistPrize; lose = he keeps the stake, or one random inventory stack if you carried no cash; a draw or a match that never starts = the stake back. Then he packs up and vanishes.");
        _help.put("uniqueCustomerChance", "1.0: chance that an arriving customer is one of the 10 unique customers (rainbow names, own lines). The excellent customer (Don Aurelio) and the known thief (Vinnie Vex) are rarer; none comes twice the same day.");
        _help.put("armedThieves", "1.0: popular shops (reputation, tier, sales) attract better thieves. Armed robbers (Copper tier+) and heist crews (Gold tier+, empty every display) are very rare; armedThiefChanceMult scales their chance, robberyCooldownDays / heistCooldownDays space them out. Kill them before they escape to get the stock back.");
        _help.put("guardUpgradeCostMult", "1.0: price multiplier of the guard upgrades (armor, weapon, training, detection; sneak + right-click your guard).");
        _help.put("missionMax*", "1.0: luck from shop missions. With every mission done, customers accept deals up to missionMaxAcceptBonus more often and tip up to missionMaxTipBonus more often (scaled smoothly by missions completed).");
        _help.put("charisma*", "1.0: per-player charisma level (1-20). XP: charismaXpDeal per closed deal, +charismaXpHaggle if you haggled a better price, charismaXpTip per tip. At level 20 haggling is charismaMaxHaggleBonus more effective.");
        _help.put("coreResaleRate", "1.1: old shop cores (for example the one you get back after upgrading a shop) can be sold on the phone and to the Wholesaler for this fraction of their price (0.5 = 50%). A core linked to a dormant shop is never bought, nor a tier that can be crafted (Paper). At most 0.5 (1 minus the biggest store sale, so buying on sale and reselling never pays). 0 = not bought.");
        _help.put("tier*", "1.1: mid-game difficulty by shop tier. From tierDifficultyStartRank (3 = Stone; Paper 0 ... Netherite 11) every tier step makes customers see prices tierPriceToleranceStep higher (up to tierPriceToleranceMax; picky and wealthy customers tighten the same way) and lowers hagglers' ceiling by tierHaggleCeilingStep (up to tierHaggleCeilingMax). Thieves get up to tierThiefWeightMax extra spawn weight and lean toward stronger tiers by tierThiefTierShift at Netherite. 0 turns each one off.");
        _help.put("shopCollectorVisitChance", "1.1: chance every half Minecraft day that a Wandering Collector walks to your shop while you are within 96 blocks of it (only open shops with displays, one collector around at a time). Exploration visits are unchanged. 0 = off.");
        _help.put("cashierUpgradeCostMult/cashierHaggleMinTier", "1.1: price multiplier of the cashier upgrades (phone, Shop app, Upgrades tab) and the shop tier needed for the top one, \"handles hagglers\" (it also needs Speed, Range and Accuracy at level 3).");
        _help.put("maxGuards", "1.2: most guards one shop can hire (1-5). Each extra guard is paid its own wage. Lower shop tiers allow fewer: 3 below Gold, 4 at Gold and Lapis, 5 from Diamond.");
        _help.put("maxCashiers", "1.2: most cashiers one shop can hire (1-5). Lower shop tiers allow fewer: 2 below Iron, 3 at Iron and Gold, 4 at Lapis, 5 from Diamond. Cashiers beyond the number of cash registers help at the nearest one.");
        _help.put("maxJanitors/janitorHire/janitorWage/janitorUpgradeCostMult", "1.2: janitors walk the shop and clean droppings, graffiti, grime and the bad smell. Most per shop (0-5, 0 = off; lower tiers allow fewer: 1 below Stone, 2 from Stone to Iron, 3 at Gold, 4 at Lapis, 5 from Diamond), hiring price, daily wage and the price multiplier of their upgrades (speed, range).");
        _help.put("guardsFightMobs", "1.2: guards attack hostile mobs (zombies, skeletons, spiders... and other mods' hostile mobs) inside the shop or within their leash range. Never pets, Pokemon, villagers, players or the mod's NPCs.");
        _help.put("staffRaises/raise*", "1.2: employees ask for a raise through the phone (Messages app: Accept / Decline / Counter-offer; the owner and every partner can answer). The size grows with seniority, the shop tier, its daily revenue and the staff upgrades (from raiseBasePct up to raiseMaxPct per request; all raises together at most raiseMaxTotalPct of the base wage); requests come every raiseIntervalDays days (skilled or senior staff a little more often, never under raiseMinIntervalDays). Accepting raises that employee's wage for good. Declining (or not answering within raiseAnswerDays days) costs raiseDeclineMorale morale: below raiseSlowMorale they work slower (down to raiseMinWorkFactor at 0), and from the raiseQuitAfterDeclines-th decline in a row they may quit (raiseQuitChance, growing with each further decline). A counter-offer proposes half the raise and succeeds with raiseCounterBaseChance + up to raiseCounterCharismaBonus from your charisma; a refused counter-offer counts as a decline with half the morale loss. Morale recovers raiseMoraleRecoveryPerDay every paid day.");
        _help.put("maxPartners", "1.2: most partners one shop can have. Partners have the owner's permissions in that shop (open/close, register, staff, upgrades, prices, building, displays); only the owner adds or removes partners, abandons the shop or uses its core item. 0 = off: partners already added keep their place in the save but lose every right until this is raised again. Lowering it only blocks adding new ones.");
        _help.put("directCoreUpgrade/coreUpgradeCreditRate", "1.2: owners and partners can upgrade a placed shop to the next tier without a core item (right-click the shop block, phone Shop app or the status window): it costs the next core's price minus coreUpgradeCreditRate of the current core's price (never negative; crafted tiers like Paper give no credit). Same rules as upgrading with a core item: keeps everything, the area grows and must not overlap another shop. false = only with a core item.");
        _help.put("npcsIgnoredByMobs", "1.2: hostile mobs (zombies, skeletons, raiders... and other mods' mobs) never target or hurt the mod's NPCs (customers, staff, collectors, traders, scalpers...). Players' tamed pets are not affected. false = vanilla behaviour.");
        _help.put("maxTipPerCustomer", "1.1: hard cap of what a single customer can tip in total (checkout tip, tip inside a deal and the event tip), after every multiplier. Never above 50,000.");
        _help.put("salesHistoryMax", "1.3.5: most lines the sales history of each shop keeps (sales and buys, phone Shop app > History); the oldest are dropped. 50-20,000.");
        _help.put("sealedBoxPrices", "1.3.5: fixed market price in CobbleDollars of a set's sealed booster box, by set id (sridge = Skyridge, aquapolis = Aquapolis, baseset = Base Set; default 12,671,937 each). It ignores the daily market trend and the data price; customers pay it at market, the Wholesaler / phone sell it times wholesalerBuyFactor / phoneBuyFactor, and sealed cases are priced from it. Remove a set (or set 0) to price its box from the data again.");
        _help.put("sealedPackPriceAs", "1.3.5: set id -> set id whose single booster pack price (and daily trend) it copies, so those packs always cost the same (default: none). One hop only. Ignored for sets with a fixed box price while sealedPackFromBox is true.");
        _help.put("sealedPackFromBox", "1.3.5: true (default) = a set listed in sealedBoxPrices sells its single packs at exactly box price / 36 (Skyridge, Aquapolis and Base Set: 351,998 each), with no daily trend, so opening a box and selling its 36 packs never makes a profit. false = those packs are priced from the data (or sealedPackPriceAs) again.");
        _help.put("theftRepInfluence", "1.1: the lower the reputation, the more thieves: at reputation 0 thieves are (1 + this) times as likely, at 50 unchanged, at 100 (1 - this) times. Guards, detectors and detection upgrades still lower it. 0 = off.");
        _help.put("markupFalloff*/haggleMarkupRepMin", "1.1: customers refuse prices above market (after the reputation premium) fast: the buy chance is multiplied by exp(-over / width), width from markupFalloffLowRep (reputation 0) to markupFalloffHighRep (100). Hagglers keep haggleMarkupRepMin of their above-market ceiling at reputation 0 (all of it at 100).");
        _help.put("charm*", "1.1: when a customer's first offer is already good for you, haggling makes them leave; instead you can tell a joke, give a compliment, tell a story or make small talk (charmChance* base success, + up to charmCharismaBonus at charisma 20, plus or minus by personality). Success raises the tip (or lowers a seller's price); charmMaxPerDeal attempts per deal (+1 from charisma 10), each option once.");
        _help.put("prefabShop*", "1.9.0: price of the stone / iron / gold Shop Kits (a ready-built shop with its fixtures and core; phone Store and Wholesaler). Default about the fixtures and core x 0.9 plus a build fee of 15,000 / 50,000 / 85,000. Scaled by the difficulty in tcgshop.json.");
        _help.put("decorDifficulty", "1.1: how much decor the shop's decoration liking needs (Manager Goggles bar, decor tooltips). 1 = default, 2 = twice as much.");
        _help.put("statue*", "1.1: luxury statues (Furniture Vendor exclusives) in the shop: +statueSpawnBonusPerTier customer arrivals and +statueBuyBonusPerTier buy chance per tier of the best statue; statueExtraBuyChance (+0.03 per tier) that a buyer looks for one more item; statueMissingRemarkChance that a customer mentions the shop has no statue.");
        _help.put("setComplete*", "1.1: reward the first time each set is complete in your binders (1.3.5: every card of the set across all your General Binders and carried Personal Binders; each set pays once per player, every new set you complete pays again): setCompleteMoney CobbleDollars and setCompleteMasterBalls Master Balls (Cobblemon). Only cards the player got from the game (pack pulls, NPC gifts) count, so a set traded between accounts pays once. Unpaid money (no CobbleDollars) is kept and paid later. 0 = none.");
        _help.put("scalperShop*", "1.1: from scalperShopMinTier (default stone) a Scalper may walk into your open shop while you are there (scalperShopVisitChance per half day) and offer an overpriced pack. Saying no makes him leave grumbling; he still attacks if he sees you opening packs. 0 = off.");
        _help.put("discount*","1.0: very rare sale. Once per Minecraft day, with discountDailyChance, one phone store / Wholesaler item gets 10, 30 or 50% off (discountWeights; packs, boxes and the Mystery Box never get 50%) for discountMinDays-discountMaxDays days. Cheap items are much more likely (discountPriceExponent).");
    }

    // ------------------------------------------------------------------ loading

    /** Call after registering the items (ShopServer.init) so the default prices are known. */
    public static void load() {
        EconomyConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, EconomyConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new EconomyConfig();
        c.sanitize();
        // 1.0 price migrations: only replace the OLD default, so a price an admin customized is kept (same rule as PhoneConfig)
        if (c.traderPricesVersion < 1) { // the cash register costs 2,000 (phone store and Wholesaler); old default 12,000
            if (c.itemPrices.getOrDefault("tcgshop:cash_register", 12_000L) == 12_000L) c.itemPrices.put("tcgshop:cash_register", 2_000L);
            c.traderPricesVersion = 1;
        }
        if (c.traderPricesVersion < 2) { // 1.0 release: Poke Balls pay 50 at the Wholesaler; old default 200
            if (c.pokeBallSellPrice == 200L) c.pokeBallSellPrice = 50L;
            c.traderPricesVersion = 2;
        }
        if (c.gogglesPriceVersion < 1) { // the Manager Goggles cost 2,000 wherever they are sold; old default 15,000
            if (c.itemPrices.getOrDefault("tcgshop:manager_goggles", 15_000L) == 15_000L) c.itemPrices.put("tcgshop:manager_goggles", 2_000L);
            c.gogglesPriceVersion = 1;
        }
        if (c.collectorHuntVersion < 1) { // 1.1: robbed collectors hunt harder (entity/CollectorHunt); only the OLD defaults move
            if (c.collectorRobbedHealth == 80) c.collectorRobbedHealth = 200;
            if (c.collectorRobbedDamage == 8) c.collectorRobbedDamage = 12;
            c.collectorHuntVersion = 1;
        }
        if (c.staffCapsVersion < 1) { // 1.2: up to 5 guards per shop; only the OLD default moves (an admin's 1 or 2 is kept)
            if (c.maxGuards == 3) c.maxGuards = 5;
            c.staffCapsVersion = 1;
        }
        if (c.duelRewardsVersion < 1) { // 1.3 (C1): house duel prizes 100k / 200k / 400k / 800k; only the OLD default moves
            // 1.8.0: sanitize() already added the challenger value, so compare the first four only
            if (c.houseDuelRewards.length >= 4 && java.util.Arrays.equals(java.util.Arrays.copyOf(c.houseDuelRewards, 4), new long[]{800, 1_500, 3_000, 6_000}))
                c.houseDuelRewards = new long[]{100_000, 200_000, 400_000, 800_000, 1_000_000};
            c.duelRewardsVersion = 1;
        }
        if (c.shopTiersVersion < 1) { // the Wood shop is now 10×10 and costs 10,000; old default 15,000

            if (c.itemPrices.getOrDefault("tcgshop:shop_core_wood", 15_000L) == 15_000L) c.itemPrices.put("tcgshop:shop_core_wood", 10_000L);
            c.shopTiersVersion = 1;
        }
        if (c.sealedPricesVersion < 1) { // 1.3.5 (F6): Skyridge / Aquapolis / Base Set boxes 12,671,937 and Aquapolis-priced packs
            // the keys are new, so any value there before this marker is the pre-1.3.5 (data-driven) price: move to the owner's
            for (String s : new String[]{"sridge", "aquapolis", "baseset"}) c.sealedBoxPrices.put(s, F6_BOX_PRICE);
            c.sealedPackPriceAs.putIfAbsent("sridge", "aquapolis");
            c.sealedPackPriceAs.putIfAbsent("baseset", "aquapolis");
            c.sealedPackPriceAs.remove("aquapolis"); // Aquapolis is the reference set
            c.sealedPricesVersion = 1;
        }
        if (c.sealedPricesVersion < 2) { // owner: packs = box / 36 (sealedPackFromBox); drop the old default Aquapolis links
            if ("aquapolis".equals(c.sealedPackPriceAs.get("sridge"))) c.sealedPackPriceAs.remove("sridge");
            if ("aquapolis".equals(c.sealedPackPriceAs.get("baseset"))) c.sealedPackPriceAs.remove("baseset");
            c.sealedPackFromBox = true;
            c.sealedPricesVersion = 2;
        }
        INSTANCE = c;
        c.fillHelp();
        save();
        apply(c);
    }

    private void sanitize() {
        if (itemPrices == null) itemPrices = new LinkedHashMap<>();
        // add any missing items with their default price (new items in updates)
        Map<String, Long> merged = new LinkedHashMap<>(ShopServer.defaultFixedPrices());
        for (Map.Entry<String, Long> e : itemPrices.entrySet()) if (e.getValue() != null) merged.put(e.getKey(), Math.max(0, e.getValue()));
        itemPrices = merged;
        // 1.8.0: pre-1.8 configs have 4 values (no challenger): keep them and add a 5th from the champion's one
        houseDuelRewards = len(addLevel(houseDuelRewards, 1.25), new long[]{100_000, 200_000, 400_000, 800_000, 1_000_000});
        houseDuelPenalties = len(addLevel(houseDuelPenalties, 4.0 / 3.0), new long[]{200, 400, 800, 1_500, 2_000});
        gradingBaseFees = len(gradingBaseFees, new long[]{2_500, 6_000, 15_000});
        if (gradingValuePct == null || gradingValuePct.length != 3) gradingValuePct = new double[]{0.03, 0.06, 0.10};
        restoreBaseFee = Math.max(0, Math.min(100_000_000L, restoreBaseFee));
        restoreValuePct = clamp(restoreValuePct, 0, 10);
        restoreHours = Math.max(1, Math.min(24 * 30, restoreHours));
        restoreEconomyHours = Math.max(1, Math.min(24 * 30, restoreEconomyHours));
        restoreExpressHours = Math.max(1, Math.min(24 * 30, restoreExpressHours));
        if (restoreSpeedFeeMult == null || restoreSpeedFeeMult.length != 3) restoreSpeedFeeMult = new double[]{0.7, 1.0, 2.0};
        for (int i = 0; i < 3; i++) restoreSpeedFeeMult[i] = clamp(restoreSpeedFeeMult[i], 0, 100);
        pvpHouseBonus = Math.max(0, Math.min(1_000_000_000_000L, pvpHouseBonus));
        pvpHouseBonusDailyWins = Math.max(0, Math.min(1_000, pvpHouseBonusDailyWins));
        pvpHouseBonusPerOpponent = Math.max(1, Math.min(1_000, pvpHouseBonusPerOpponent));
        pvpHouseBonusMinTurns = Math.max(0, Math.min(1_000, pvpHouseBonusMinTurns));
        pvpHouseBonusMinMinutes = Math.max(0, Math.min(600, pvpHouseBonusMinMinutes));
        houseDuelDailyWins = Math.max(0, Math.min(100_000, houseDuelDailyWins));
        restoreHighChance = clamp(restoreHighChance, 0, 1);
        restoreHighChanceOld = clamp(restoreHighChanceOld, 0, 1);
        damagedValueFactor = clamp(damagedValueFactor, 0.01, 0.39);
        wholesalerBuyFactor = clamp(wholesalerBuyFactor, 0.01, 100);
        setCompleteMoney = Math.max(0, Math.min(1_000_000_000L, setCompleteMoney));
        setCompleteMasterBalls = Math.max(0, Math.min(64, setCompleteMasterBalls));
        phoneBuyFactor = clamp(phoneBuyFactor, 0.01, 100);
        phoneSellRate = clamp(phoneSellRate, 0, 10);
        wholesalerSellRate = clamp(wholesalerSellRate, 0, 10);
        pokeBallSellPrice = Math.max(0, pokeBallSellPrice);
        megaStoneSellPrice = Math.max(0, megaStoneSellPrice);
        customerDemand = clamp(customerDemand, 0, 20);
        chestPackChance = clamp(chestPackChance, 0, 1);
        lootCoinChancePerPack = clamp(lootCoinChancePerPack, 0, 1);
        lockTopPackSets = Math.max(0, Math.min(50, lockTopPackSets));
        if (lockedPacksMinShopTier == null) lockedPacksMinShopTier = "diamond";
        lockedPackChestChance = clamp(lockedPackChestChance, 0, 1);
        customerWaitSeconds = Math.max(10, Math.min(600, customerWaitSeconds));
        rejectNegativeChancePolite = clamp(rejectNegativeChancePolite, 0, 1);
        rejectNegativeChanceRude = clamp(rejectNegativeChanceRude, 0, 1);
        maxRejectPenaltiesPerDay = Math.max(0, maxRejectPenaltiesPerDay);
        merchantPatience = clamp(merchantPatience, 0.2, 5);
        customerSellFloor = clamp(customerSellFloor, 0, 2);
        repWeightAesthetics = clamp(repWeightAesthetics, 0, 10);
        repWeightValue = clamp(repWeightValue, 0, 10);
        repWeightSafety = clamp(repWeightSafety, 0, 10);
        if (repWeightAesthetics + repWeightValue + repWeightSafety <= 0) { repWeightAesthetics = 0.35; repWeightValue = 0.4; repWeightSafety = 0.25; }
        infamyPerKill = Math.max(0, Math.min(100, infamyPerKill));
        infamyDecayPerDay = Math.max(0, Math.min(100, infamyDecayPerDay));
        beggarChance = clamp(beggarChance, 0, 1);
        blackMarketChance = clamp(blackMarketChance, 0, 1);
        blackMarketLockedChance = clamp(blackMarketLockedChance, 0, 1);
        startingMoney = Math.max(0, startingMoney);
        uniqueCollectorPlayTicks = Math.max(0, uniqueCollectorPlayTicks);
        uniqueCollectorOffer = Math.max(0, uniqueCollectorOffer);
        taunterNoShopPlayTicks = Math.max(0, taunterNoShopPlayTicks);
        taunterCardValue = Math.max(0, taunterCardValue);
        wholesalerNoShopChance = clamp(wholesalerNoShopChance, 0, 1);
        repSoftCap = Math.max(0, Math.min(100, repSoftCap));
        repTopExponent = clamp(repTopExponent, 1, 5);
        repRiseRate = clamp(repRiseRate, 0.001, 1);
        repMaxRisePerUpdate = clamp(repMaxRisePerUpdate, 0.05, 100);
        repFallRate = clamp(repFallRate, 0.01, 1);
        repSalesForMax = Math.max(0, repSalesForMax);
        repPremiumStart = Math.max(0, Math.min(99, repPremiumStart));
        repPremiumMax = clamp(repPremiumMax, 0, 5);
        repPremiumCurve = clamp(repPremiumCurve, 0.1, 5);
        repPremiumSealedBonus = clamp(repPremiumSealedBonus, 0, 5);
        repPenaltyBelow = Math.max(0, Math.min(100, repPenaltyBelow));
        repPenaltyMax = clamp(repPenaltyMax, 0, 0.9);
        fiveStarMood = Math.max(5, Math.min(12, fiveStarMood));
        maxShopsPerPlayer = Math.max(0, Math.min(1000, maxShopsPerPlayer));
        stallMaxDisplaySlots = Math.max(1, Math.min(64, stallMaxDisplaySlots));
        coreResaleRate = clamp(coreResaleRate, 0, dev.tcgshop.shop.CoreResale.maxRate()); // never above 1 - the biggest store sale (no resale loop)
        tierDifficultyStartRank = Math.max(1, Math.min(11, tierDifficultyStartRank));
        tierPriceToleranceStep = clamp(tierPriceToleranceStep, 0, 0.5);
        tierPriceToleranceMax = clamp(tierPriceToleranceMax, 0, 1);
        tierHaggleCeilingStep = clamp(tierHaggleCeilingStep, 0, 0.2);
        tierHaggleCeilingMax = clamp(tierHaggleCeilingMax, 0, 0.5);
        tierThiefWeightMax = clamp(tierThiefWeightMax, 0, 0.2);
        tierThiefTierShift = clamp(tierThiefTierShift, 0, 3);
        shopCollectorVisitChance = clamp(shopCollectorVisitChance, 0, 1);
        cashierUpgradeCostMult = clamp(cashierUpgradeCostMult, 0, 100);
        if (cashierHaggleMinTier == null || dev.tcgshop.shop.ShopTier.byKey(cashierHaggleMinTier) == null) cashierHaggleMinTier = "iron";
        maxGuards = Math.max(1, Math.min(5, maxGuards));
        maxCashiers = Math.max(1, Math.min(5, maxCashiers));
        maxJanitors = Math.max(0, Math.min(5, maxJanitors));
        janitorHire = Math.max(0, janitorHire);
        janitorWage = Math.max(0, janitorWage);
        janitorUpgradeCostMult = clamp(janitorUpgradeCostMult, 0, 100);
        maxPartners = Math.max(0, Math.min(32, maxPartners));
        coreUpgradeCreditRate = clamp(coreUpgradeCreditRate, 0, 1);
        raiseIntervalDays = Math.max(1, Math.min(365, raiseIntervalDays));
        raiseMinIntervalDays = Math.max(1, Math.min(raiseIntervalDays, raiseMinIntervalDays));
        raiseMaxPct = Math.max(1, Math.min(100, raiseMaxPct));
        raiseBasePct = Math.max(1, Math.min(raiseMaxPct, raiseBasePct));
        raiseMaxTotalPct = Math.max(0, Math.min(500, raiseMaxTotalPct));
        raiseDeclineMorale = Math.max(0, Math.min(100, raiseDeclineMorale));
        raiseMoraleRecoveryPerDay = Math.max(0, Math.min(100, raiseMoraleRecoveryPerDay));
        raiseSlowMorale = Math.max(0, Math.min(100, raiseSlowMorale));
        raiseMinWorkFactor = clamp(raiseMinWorkFactor, 0.2, 1);
        raiseQuitChance = clamp(raiseQuitChance, 0, 1);
        raiseQuitAfterDeclines = Math.max(1, Math.min(20, raiseQuitAfterDeclines));
        raiseCounterBaseChance = clamp(raiseCounterBaseChance, 0, 1);
        raiseCounterCharismaBonus = clamp(raiseCounterCharismaBonus, 0, 1);
        raiseAnswerDays = Math.max(1, Math.min(30, raiseAnswerDays));
        maxTipPerCustomer = Math.max(0, Math.min(50_000, maxTipPerCustomer));
        salesHistoryMax = Math.max(50, Math.min(20_000, salesHistoryMax));
        Map<String, Long> boxes = new LinkedHashMap<>();
        if (sealedBoxPrices != null) for (Map.Entry<String, Long> e : sealedBoxPrices.entrySet())
            if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null)
                boxes.put(e.getKey().trim().toLowerCase(java.util.Locale.ROOT), Math.max(0, Math.min(1_000_000_000_000L, e.getValue())));
        sealedBoxPrices = boxes;
        Map<String, String> links = new LinkedHashMap<>();
        if (sealedPackPriceAs != null) for (Map.Entry<String, String> e : sealedPackPriceAs.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getKey().isBlank() || e.getValue().isBlank()) continue;
            String from = e.getKey().trim().toLowerCase(java.util.Locale.ROOT), to = e.getValue().trim().toLowerCase(java.util.Locale.ROOT);
            if (!from.equals(to)) links.put(from, to);
        }
        sealedPackPriceAs = links;
        theftRepInfluence = clamp(theftRepInfluence, 0, 0.9);
        markupFalloffLowRep = clamp(markupFalloffLowRep, 0.005, 2);
        markupFalloffHighRep = clamp(markupFalloffHighRep, markupFalloffLowRep, 5);
        haggleMarkupRepMin = clamp(haggleMarkupRepMin, 0, 1);
        charmChanceJoke = clamp(charmChanceJoke, 0, 1);
        charmChanceCompliment = clamp(charmChanceCompliment, 0, 1);
        charmChanceStory = clamp(charmChanceStory, 0, 1);
        charmChanceSmallTalk = clamp(charmChanceSmallTalk, 0, 1);
        charmCharismaBonus = clamp(charmCharismaBonus, 0, 1);
        charmMaxPerDeal = Math.max(0, Math.min(3, charmMaxPerDeal));
        decorDifficulty = clamp(decorDifficulty, 0.1, 10);
        statueSpawnBonusPerTier = clamp(statueSpawnBonusPerTier, 0, 0.5);
        statueBuyBonusPerTier = clamp(statueBuyBonusPerTier, 0, 0.5);
        statueExtraBuyChance = clamp(statueExtraBuyChance, 0, 1);
        statueMissingRemarkChance = clamp(statueMissingRemarkChance, 0, 1);
        scalperShopVisitChance = clamp(scalperShopVisitChance, 0, 1);
        if (scalperShopMinTier == null || dev.tcgshop.shop.ShopTier.byKey(scalperShopMinTier) == null) scalperShopMinTier = "stone";
        prefabShopStonePrice = Math.max(0, prefabShopStonePrice); // 1.9.0
        prefabShopIronPrice = Math.max(0, prefabShopIronPrice);
        prefabShopGoldPrice = Math.max(0, prefabShopGoldPrice);
        if (_help == null) _help = new LinkedHashMap<>();
    }

    /** 1.8.0: a 4-value per-level table (easy..champion) gets the challenger value = champion × factor; anything else is returned as is. */
    private static long[] addLevel(long[] a, double factor) {
        if (a == null || a.length != 4) return a;
        long[] out = java.util.Arrays.copyOf(a, 5);
        out[4] = Math.max(0, Math.round(Math.max(0, a[3]) * factor));
        return out;
    }

    private static long[] len(long[] a, long[] def) {
        if (a == null || a.length != def.length) return def;
        for (int i = 0; i < a.length; i++) a[i] = Math.max(0, a[i]);
        return a;
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(INSTANCE, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }

    /** Copies the values into each system's constants (server and, on receiving the sync, client). */
    private static void apply(EconomyConfig c) {
        // 1.3 (C1): the difficulty of tcgshop.json scales the values in use (never the file); NORMAL = all x1
        dev.tcgshop.lategame.difficulty.Difficulty df = dev.tcgshop.lategame.difficulty.Difficulty.active();
        ShopServer.applyEconomy(c);
        CardSales.PHONE_RATE = c.phoneSellRate;
        CardSales.WHOLESALER_RATE = c.wholesalerSellRate;
        dev.tcgshop.shop.FurnitureShop.PRICE_MULT = Math.max(0.01, c.furniturePriceMultiplier) * df.costs;
        dev.tcgshop.shop.FurnitureShop.SELLER_FACTOR = Math.max(0.01, c.furnitureSellerFactor);
        dev.tcgshop.shop.FurnitureShop.WHOLESALER_FACTOR = Math.max(0.01, c.furnitureWholesalerFactor);
        dev.tcgshop.shop.FurnitureShop.PHONE_FACTOR = Math.max(0.01, c.furniturePhoneFactor);
        dev.tcgshop.shop.FurnitureShop.SELLER_BUYBACK = Math.max(0, c.furnitureSellerBuyback);
        dev.tcgshop.shop.FurnitureShop.OTHER_BUYBACK = Math.max(0, c.furnitureOtherBuyback);
        dev.tcgshop.shop.FurnitureShop.SELLER_CHANCE = Math.max(0, Math.min(1, c.furnitureSellerChance));
        PtcgDuels.LEVEL_REWARD = c.houseDuelRewards.clone();
        for (int i = 0; i < PtcgDuels.LEVEL_REWARD.length; i++) PtcgDuels.LEVEL_REWARD[i] = dev.tcgshop.lategame.difficulty.Difficulty.prize(PtcgDuels.LEVEL_REWARD[i]);
        PtcgDuels.PVP_HOUSE_BONUS = dev.tcgshop.lategame.difficulty.Difficulty.prize(c.pvpHouseBonus);
        PtcgDuels.PVP_HOUSE_BONUS_DAILY = c.pvpHouseBonusDailyWins;
        PtcgDuels.PVP_HOUSE_BONUS_PER_OPPONENT = c.pvpHouseBonusPerOpponent;
        PtcgDuels.PVP_HOUSE_BONUS_MIN_TURNS = c.pvpHouseBonusMinTurns;
        PtcgDuels.PVP_HOUSE_BONUS_MIN_MINUTES = c.pvpHouseBonusMinMinutes;
        PtcgDuels.HOUSE_PRIZE_DAILY = c.houseDuelDailyWins;
        PtcgDuels.LEVEL_PENALTY = c.houseDuelPenalties.clone();
        PtcgDuels.PVP_PENALTY = c.pvpPenalty;
        Grading.Service[] sv = Grading.Service.values();
        for (int i = 0; i < sv.length && i < 3; i++) {
            sv[i].baseFee = dev.tcgshop.lategame.difficulty.Difficulty.cost(c.gradingBaseFees[i]);
            sv[i].pct = c.gradingValuePct[i] * df.costs;
        }
        Grading.RESTORE_BASE_FEE = dev.tcgshop.lategame.difficulty.Difficulty.cost(c.restoreBaseFee);
        Grading.RESTORE_PCT = c.restoreValuePct * df.costs;
        Grading.RESTORE_TICKS = c.restoreHours * 1_000L;
        Grading.RESTORE_SPEED_TICKS = new long[]{c.restoreEconomyHours * 1_000L, c.restoreHours * 1_000L, c.restoreExpressHours * 1_000L};
        Grading.RESTORE_SPEED_FEE = c.restoreSpeedFeeMult.clone();
        Grading.RESTORE_HIGH_CHANCE = c.restoreHighChance;
        Grading.RESTORE_HIGH_CHANCE_OLD = c.restoreHighChanceOld;
        Grading.DAMAGED_VALUE = c.damagedValueFactor;
        ChestLoot.CHANCE = (float) c.chestPackChance;
        Cosmetics.LOOT_CHANCE = c.lootCoinChancePerPack;
        ShopLife.DEMAND = c.customerDemand * df.income;
        dev.tcgshop.entity.NpcProtection.enabled = c.npcsIgnoredByMobs;
        dev.tcgshop.pricing.PriceService.sealedConfigChanged(); // 1.3.5 (F6): fixed box prices / pack links
    }

    /** For sending to the client. */
    public static String toJson() {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.add("economy", GSON.toJsonTree(INSTANCE));
        o.addProperty("difficulty", dev.tcgshop.lategame.difficulty.Difficulty.active().key); // 1.3: the server's mode
        o.add("vanilla", GSON.toJsonTree(dev.tcgshop.shop.VanillaPrices.table()));
        return GSON.toJson(o);
    }

    /** Client: true while values synced from a remote server are in use instead of the local files. */
    private static volatile boolean remoteSynced;

    /**
     * 1.3 client: after leaving a remote server, puts back the local difficulty (config/tcgshop.json), vanilla prices
     * and economy, so a singleplayer world opened next does not run with the remote server's values.
     */
    public static void restoreLocal() {
        if (!remoteSynced) return;
        remoteSynced = false;
        dev.tcgshop.lategame.difficulty.Difficulty.set(dev.tcgshop.lategame.difficulty.Difficulty.parse(TcgShopConfig.INSTANCE.difficulty));
        dev.tcgshop.shop.VanillaPrices.load();
        load();
    }

    /** Client: applies the server's values (without touching the local file). */
    public static void applyJson(String json) {
        if (json == null || json.isEmpty()) return;
        remoteSynced = true;
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (o.has("vanilla")) dev.tcgshop.shop.VanillaPrices.applySync(o.getAsJsonObject("vanilla"));
            // 1.3: the server's difficulty (an older server sends none = normal)
            dev.tcgshop.lategame.difficulty.Difficulty.set(dev.tcgshop.lategame.difficulty.Difficulty.parse(o.has("difficulty") ? o.get("difficulty").getAsString() : null));
            EconomyConfig c = GSON.fromJson(o.has("economy") ? o.get("economy") : o, EconomyConfig.class);
            if (c == null) return;
            c.sanitize();
            INSTANCE = c;
            apply(c);
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Invalid server economy configuration", e);
        }
    }
}
