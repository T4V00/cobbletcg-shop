package dev.tcgshop.lategame.difficulty;

import java.util.Locale;

/**
 * 1.3 (C1) difficulty modes: {@code "difficulty": "easy" | "normal" | "hard"} in config/tcgshop.json.
 * <p>
 * Every mode is a fixed set of multipliers applied ON TOP of the other config files (tcgshop-economy.json values stay
 * as written on disk; only the values the game uses are scaled). NORMAL is all 1.0, so it is exactly the owner's
 * current settings. Where each multiplier is applied:
 * <ul>
 *   <li>{@link #income}: customer arrivals (EconomyConfig.customerDemand, ShopLife.DEMAND). House duel prizes
 *       (houseDuelRewards) and the PvP house bonus (pvpHouseBonus) use {@link #prize}: raised by an income above 1
 *       (Easy) but never lowered (Hard), so they never drop below the configured values.</li>
 *   <li>{@link #costs}: fixed prices of the mod's own items (itemPrices, defaultItemPrice: furniture, tools, shop
 *       blocks, casino machines...), Pokedoll prices (pokedollPrice, giganticPokedollPrice), estimated third-party
 *       furniture prices (furniturePriceMultiplier), staff hiring fees and daily wages, grading and Card Restorer
 *       fees (fixed part and % part).</li>
 *   <li>{@link #gradeLuck}: chance that a graded or restored card is rolled a second time; Easy keeps the better of the
 *       two grades, Hard the worse (a restoration still never ends below the cracked grade). 0 = one roll.</li>
 *   <li>{@link #patience}: customers' haggling patience (merchantPatience) when they buy from or sell to you.</li>
 *   <li>{@link #tolerance}: how far above market customers still buy (markupFalloffLowRep / HighRep width).</li>
 *   <li>{@link #thieves}: thief spawn weight among arriving customers (ShopLife.thiefWeight).</li>
 * </ul>
 * Card, pack and box market prices are not scaled (they come from the market data), nor their minimum prices
 * (minPackPrice, minBoxPrice, minCardPrice), so buy/sell rates keep their anti-arbitrage gaps. The server's mode reaches clients with the economy sync (EconomyConfig.toJson).
 */
public enum Difficulty {
    //        income costs  gradeLuck patience tolerance thieves
    EASY("easy", 1.25, 0.80, 0.25, 1.25, 1.25, 0.75),
    NORMAL("normal", 1.00, 1.00, 0.00, 1.00, 1.00, 1.00),
    HARD("hard", 0.85, 1.25, -0.25, 0.80, 0.80, 1.30);

    public final String key;
    public final double income, costs, gradeLuck, patience, tolerance, thieves;

    Difficulty(String key, double income, double costs, double gradeLuck, double patience, double tolerance, double thieves) {
        this.key = key;
        this.income = income;
        this.costs = costs;
        this.gradeLuck = gradeLuck;
        this.patience = patience;
        this.tolerance = tolerance;
        this.thieves = thieves;
    }

    private static volatile Difficulty active = NORMAL;

    /** The mode in force (server: from tcgshop.json; client: the server's, from the economy sync). */
    public static Difficulty active() { return active; }

    public static void set(Difficulty d) { active = d == null ? NORMAL : d; }

    /** Parses a config value; anything unknown (or null) is NORMAL. */
    public static Difficulty parse(String s) {
        if (s == null) return NORMAL;
        String k = s.trim().toLowerCase(Locale.ROOT);
        for (Difficulty d : values()) if (d.key.equals(k)) return d;
        return NORMAL;
    }

    /** Scales a money amount by the cost multiplier (rounded; never negative). */
    public static long cost(long v) { return Math.max(0, Math.round(v * active.costs)); }

    /** Scales a money amount by the income multiplier (rounded; never negative). */
    public static long income(long v) { return Math.max(0, Math.round(v * active.income)); }

    /** House duel prizes and the PvP house bonus: scaled by the income multiplier only when it raises them. */
    public static long prize(long v) { return Math.max(Math.max(0, v), income(v)); }

    /** Text for config/tcgshop.json's _help (kept in sync with the constants above). */
    public static String help() {
        StringBuilder b = new StringBuilder("1.3: \"easy\", \"normal\" or \"hard\" (anything else = normal). Normal changes nothing. "
                + "The other modes multiply values from the other config files (the files are not rewritten): ");
        for (Difficulty d : new Difficulty[]{EASY, HARD})
            b.append(String.format(Locale.ROOT, "%s = income x%.2f (customer arrivals%s), costs x%.2f (the mod's fixed item and "
                            + "furniture prices, Pokedoll prices, staff hiring and wages, grading and Card Restorer fees), %s, haggling patience x%.2f, customers' tolerance "
                            + "of prices above market x%.2f, thieves x%.2f. ",
                    d.key.toUpperCase(Locale.ROOT), d.income, d.income > 1 ? ", house duel prizes, PvP house bonus" : "", d.costs,
                    d.gradeLuck == 0 ? "one grading roll" : String.format(Locale.ROOT, "%.0f%% chance that a graded/restored card is rolled twice keeping the %s grade",
                            Math.abs(d.gradeLuck) * 100, d.gradeLuck > 0 ? "better" : "worse"),
                    d.patience, d.tolerance, d.thieves));
        b.append("House duel prizes and the PvP house bonus are only ever raised, never lowered below tcgshop-economy.json. "
                + "Card, pack and box market prices (and their minimum prices) are not changed. Applied on server start and /tcgshop reload.");
        return b.toString();
    }
}
