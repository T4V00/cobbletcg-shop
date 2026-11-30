package dev.tcgshop.lategame.ranch;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.life.LifeMons;
import dev.tcgshop.luxury.house.MansionState;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6 item 23) the Pokémon ranch at your MasterBall Mansion (Empire system "ranch"). Six habitats [Meadow, Forest,
 * Lake, Cave, Volcano, Sky garden] are built on the estate (a finished mansion is needed) and upgraded to level 3; each
 * level has more resident slots. Every day a habitat with a free slot gets a new resident with ranchMoveInChance (or one
 * is invited at once for a fee): a common, uncommon or rare species of that habitat (rarer ones more likely at higher
 * levels). Residents bring visitors (ranchVisitors by rarity, each paying the habitat's ticket into the ranch till, up
 * to ranchTillDays of income) and, with ranchItemChance, one small item a day into the ranch basket; the ranch also makes
 * you famous: customer arrivals at every shop of yours +ranchArrivalPerResident per resident (max ranchArrivalMax). With
 * Cobblemon each resident also lives on the mansion lawn near its habitat as a real, uncatchable Pokémon (LifeMons).
 * <p>
 * Save: Empire.data(player, "ranch") = {v, day, next, till, earned, vis (visitors of the last day), hab: {"0".."5":
 * {lvl, res: [{id, sp, r}]}}, basket: {item id: count}}.
 */
public final class PokemonRanch implements EmpireSystem {
    public static final String ID = "ranch";
    public static final int HABITATS = 6, MAX_LEVEL = 3;
    static final String TITLE = "tcgshop.empire.sys.ranch.name";
    /** Species pools (Cobblemon ids) of each habitat: common, uncommon, rare. */
    static final String[][][] POOLS = {
            {{"oddish", "pidgey", "mareep", "skiddo"}, {"ponyta", "eevee", "miltank"}, {"chansey", "tauros"}},
            {{"caterpie", "pineco", "sewaddle", "budew"}, {"teddiursa", "deerling", "pikachu"}, {"scyther", "heracross"}},
            {{"psyduck", "poliwag", "marill", "wooper"}, {"slowpoke", "totodile", "lotad"}, {"lapras", "dratini"}},
            {{"geodude", "zubat", "roggenrola", "diglett"}, {"onix", "cubone", "aron"}, {"larvitar", "gible"}},
            {{"slugma", "numel", "torkoal", "vulpix"}, {"growlithe", "magby", "houndour"}, {"larvesta", "heatmor"}},
            {{"swablu", "hoppip", "natu", "togepi"}, {"togetic", "noctowl", "altaria"}, {"togekiss", "dragonite"}}};
    /** Local spot (mansion coordinates) of each habitat on the lawn. */
    static final double[][] SPOTS = {{35.5, 0, 17.5}, {86.5, 0, 56.5}, {38.5, 0, 90.5}, {13.5, 0, 56.5}, {66.5, 0, 17.5}, {66.5, 0, 90.5}};

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 80; }
    @Override public long defaultUnlockPrice() { return 500_000_000L; }
    @Override public String icon() { return "minecraft:hay_block"; }
    @Override public boolean enabled() { return c().ranchEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 171) daily(s); });
    }

    // ---------------------------------------------------------------- helpers

    @Nullable
    static MansionState.Record mansion(MinecraftServer s, UUID owner, @Nullable ServerLevel[] where) {
        for (ServerLevel w : s.getAllLevels())
            for (MansionState.Record r : MansionState.get(w).all())
                if (r.owner.equals(owner) && r.done) {
                    if (where != null) where[0] = w;
                    return r;
                }
        return null;
    }

    static CompoundTag hab(CompoundTag d, int h) {
        CompoundTag all = d.getCompound("hab");
        return all.getCompound(String.valueOf(h));
    }

    static void putHab(CompoundTag d, int h, CompoundTag t) {
        CompoundTag all = d.getCompound("hab");
        all.put(String.valueOf(h), t);
        d.put("hab", all);
    }

    static int slots(int lvl) {
        return lvl <= 0 ? 0 : c().ranchSlots[Math.min(MAX_LEVEL, lvl) - 1];
    }

    static long upgradeCost(int h, int lvl) {
        return EmpireKit.mul(c().ranchHabitatPrice[h], c().ranchUpgradeMult * lvl);
    }

    static long inviteCost(int h) {
        return EmpireKit.mul(c().ranchHabitatPrice[h], c().ranchInviteCost);
    }

    /** Residents of all habitats. */
    public static int residents(MinecraftServer s, UUID owner) {
        CompoundTag d = Empire.peekData(s, owner, ID);
        if (d == null) return 0;
        int n = 0;
        for (int h = 0; h < HABITATS; h++) n += hab(d, h).getList("res", Tag.TAG_COMPOUND).size();
        return n;
    }

    /** Customer arrival multiplier of the owner's shops (the ranch makes you famous). */
    public static double arrivalMult(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (s == null || z == null || !c().ranchEnabled || !Empire.unlocked(s, z.owner, ID)) return 1;
        return 1 + Math.min(c().ranchArrivalMax, residents(s, z.owner) * c().ranchArrivalPerResident);
    }

    /** Expected ticket income of one day. */
    static long expected(CompoundTag d) {
        long v = 0;
        for (int h = 0; h < HABITATS; h++) {
            ListTag res = hab(d, h).getList("res", Tag.TAG_COMPOUND);
            for (int i = 0; i < res.size(); i++) {
                int r = Math.max(0, Math.min(2, res.getCompound(i).getInt("r")));
                v = EmpireKit.sat(v, (long) c().ranchVisitors[r] * c().ranchTicket[h]);
            }
        }
        return v;
    }

    /** A new resident for habitat h at level lvl (rarity rolled). */
    static CompoundTag roll(Random rnd, int h, int lvl, int id) {
        int li = Math.max(0, Math.min(MAX_LEVEL, lvl) - 1);
        double x = rnd.nextDouble();
        int r = x < c().ranchRareChance[li] ? 2 : x < c().ranchRareChance[li] + c().ranchUncommonChance[li] ? 1 : 0;
        String[] pool = POOLS[h][r];
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putString("sp", pool[rnd.nextInt(pool.length)]);
        t.putInt("r", r);
        return t;
    }

    private static boolean addResident(CompoundTag d, int h, Random rnd) {
        CompoundTag t = hab(d, h);
        int lvl = t.getInt("lvl");
        ListTag res = t.getList("res", Tag.TAG_COMPOUND);
        if (lvl <= 0 || res.size() >= slots(lvl)) return false;
        int id = d.getInt("next") + 1;
        d.putInt("next", id);
        res.add(roll(rnd, h, lvl, id));
        t.put("res", res);
        putHab(d, h, t);
        return true;
    }

    @Nullable
    private static Item pickItem(Random rnd, int h) {
        List<Item> ok = new ArrayList<>();
        for (String id : c().ranchItems[h]) {
            ResourceLocation rl = ResourceLocation.tryParse(id == null ? "" : id);
            if (rl != null && BuiltInRegistries.ITEM.containsKey(rl)) ok.add(BuiltInRegistries.ITEM.get(rl));
        }
        return ok.isEmpty() ? null : ok.get(rnd.nextInt(ok.size()));
    }

    // ---------------------------------------------------------------- daily processing

    private static void daily(MinecraftServer s) {
        if (!c().ranchEnabled) return;
        long today = EmpireKit.today(s);
        long seed = s.overworld().getSeed();
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(s);
            if (mansion(s, u, null) == null) return; // no estate: the habitats stand still
            int moved = 0, items = 0;
            long income = 0;
            CompoundTag basket = d.getCompound("basket");
            int inBasket = 0;
            for (String k : basket.getAllKeys()) inBasket += basket.getInt(k);
            for (int k = 0; k < days; k++) {
                Random rnd = new Random(seed ^ u.getLeastSignificantBits() * 31 ^ (today - k) * 0x9E3779B97F4A7C15L);
                for (int h = 0; h < HABITATS; h++) {
                    if (rnd.nextDouble() < c().ranchMoveInChance && addResident(d, h, rnd)) moved++;
                    ListTag res = hab(d, h).getList("res", Tag.TAG_COMPOUND);
                    for (int i = 0; i < res.size(); i++) {
                        int r = Math.max(0, Math.min(2, res.getCompound(i).getInt("r")));
                        income = EmpireKit.sat(income, EmpireKit.mul((long) c().ranchVisitors[r] * c().ranchTicket[h], 0.85 + 0.3 * rnd.nextDouble()));
                        if (rnd.nextDouble() < c().ranchItemChance[r] && inBasket < c().ranchBasketMax) {
                            Item it = pickItem(rnd, h);
                            if (it != null) {
                                String key = BuiltInRegistries.ITEM.getKey(it).toString();
                                basket.putInt(key, basket.getInt(key) + 1);
                                inBasket++;
                                items++;
                            }
                        }
                    }
                }
            }
            d.put("basket", basket);
            long cap = EmpireKit.mul(expected(d), c().ranchTillDays);
            long till = d.getLong("till");
            long add = Math.max(0, Math.min(income, cap - till));
            d.putLong("till", EmpireKit.sat(till, add));
            d.putLong("earned", EmpireKit.sat(d.getLong("earned"), add));
            int vis = 0;
            for (int h = 0; h < HABITATS; h++) {
                ListTag res = hab(d, h).getList("res", Tag.TAG_COMPOUND);
                for (int i = 0; i < res.size(); i++) vis += c().ranchVisitors[Math.max(0, Math.min(2, res.getCompound(i).getInt("r")))];
            }
            d.putInt("vis", vis);
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (p != null && (income > 0 || moved > 0))
                PhoneApps.notice(p, "info", TITLE, "tcgshop.ranch.daily", vis, PriceService.format(add), items, moved);
        });
    }

    /** LifeHub, every 10 s: the residents' Pokémon on every finished mansion lawn. */
    public static void syncMons(MinecraftServer s) {
        Map<String, LifeMons.Want> want = new HashMap<>();
        if (c().ranchEnabled && c().ranchSpawnPokemon) {
            Empire.forEachUnlocked(s, ID, (u, d) -> {
                ServerLevel[] where = new ServerLevel[1];
                MansionState.Record rec = mansion(s, u, where);
                if (rec == null) return;
                var plan = rec.plan();
                for (int h = 0; h < HABITATS; h++) {
                    ListTag res = hab(d, h).getList("res", Tag.TAG_COMPOUND);
                    for (int i = 0; i < res.size(); i++) {
                        CompoundTag r = res.getCompound(i);
                        double ang = i * (Math.PI * 2 / 6);
                        Vec3 home = plan.center(SPOTS[h][0] + Math.cos(ang) * 2.5, SPOTS[h][1], SPOTS[h][2] + Math.sin(ang) * 2.5);
                        want.put("ranch:" + u + ":" + h + ":" + r.getInt("id"), new LifeMons.Want(r.getString("sp"), 15 + 10 * r.getInt("r"), where[0].dimension(), home, 5));
                    }
                }
            });
        }
        LifeMons.sync(s, "ranch:", want);
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        out.putBoolean("mansion", mansion(s, p.getUUID(), null) != null);
        ListTag hl = new ListTag();
        for (int h = 0; h < HABITATS; h++) {
            CompoundTag t = hab(d, h).copy();
            int lvl = t.getInt("lvl");
            t.putInt("lvl", lvl);
            t.putInt("slots", slots(lvl));
            t.putLong("price", c().ranchHabitatPrice[h]);
            t.putLong("up", lvl <= 0 || lvl >= MAX_LEVEL ? -1 : upgradeCost(h, lvl));
            t.putLong("invite", inviteCost(h));
            t.putLong("ticket", c().ranchTicket[h]);
            if (!t.contains("res")) t.put("res", new ListTag());
            hl.add(t);
        }
        out.put("hab", hl);
        out.putLong("till", d.getLong("till"));
        out.putLong("earned", d.getLong("earned"));
        out.putLong("exp", expected(d));
        out.putInt("vis", d.getInt("vis"));
        out.putInt("res", residents(s, p.getUUID()));
        out.putLong("arr", Math.round(Math.min(c().ranchArrivalMax, residents(s, p.getUUID()) * c().ranchArrivalPerResident) * 1000));
        out.putLong("arrMax", Math.round(c().ranchArrivalMax * 1000));
        out.putLong("arrPer", Math.round(c().ranchArrivalPerResident * 1000));
        int items = 0;
        CompoundTag b = d.getCompound("basket");
        for (String k : b.getAllKeys()) items += b.getInt(k);
        out.putInt("basket", items);
        out.putIntArray("visitors", c().ranchVisitors.clone());
        out.putLong("move", Math.round(c().ranchMoveInChance * 100));
        out.putBoolean("mons", c().ranchSpawnPokemon && dev.tcgshop.compat.CobblemonActors.available());
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        if (!d.contains("day")) d.putLong("day", EmpireKit.today(s));
        int h = a.getInt("h");
        String op = a.getString("op");
        boolean needsHab = op.equals("build") || op.equals("upgrade") || op.equals("invite") || op.equals("release");
        if (needsHab && (h < 0 || h >= HABITATS)) return;
        if ((op.equals("build") || op.equals("upgrade") || op.equals("invite")) && !c().ranchEnabled) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled");
            return;
        }
        if ((op.equals("build") || op.equals("invite")) && mansion(s, p.getUUID(), null) == null) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.ranch.err.mansion");
            return;
        }
        Random rnd = new Random(p.getRandom().nextLong());
        switch (op) {
            case "build" -> {
                CompoundTag t = hab(d, h);
                if (t.getInt("lvl") > 0) return;
                long price = c().ranchHabitatPrice[h];
                if (!dev.tcgshop.lategame.peak.ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                t.putInt("lvl", 1);
                t.put("res", new ListTag());
                putHab(d, h, t);
                addResident(d, h, rnd); // the first resident moves in at once
                PhoneApps.notice(p, "success", TITLE, "tcgshop.ranch.built", PhoneApps.KEY_ARG + "tcgshop.ranch.hab." + h, PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
                TcgShop.LOGGER.info("[ranch] {} built habitat {} for {}", p.getGameProfile().getName(), h, price);
            }
            case "upgrade" -> {
                CompoundTag t = hab(d, h);
                int lvl = t.getInt("lvl");
                if (lvl <= 0 || lvl >= MAX_LEVEL) return;
                long price = upgradeCost(h, lvl);
                if (!dev.tcgshop.lategame.peak.ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                t.putInt("lvl", lvl + 1);
                putHab(d, h, t);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.ranch.upgraded", PhoneApps.KEY_ARG + "tcgshop.ranch.hab." + h, lvl + 1);
            }
            case "invite" -> {
                CompoundTag t = hab(d, h);
                if (t.getInt("lvl") <= 0 || t.getList("res", Tag.TAG_COMPOUND).size() >= slots(t.getInt("lvl"))) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.ranch.err.full");
                    break;
                }
                long price = inviteCost(h);
                if (!dev.tcgshop.lategame.peak.ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                addResident(d, h, rnd);
                ListTag res = hab(d, h).getList("res", Tag.TAG_COMPOUND);
                CompoundTag n = res.getCompound(res.size() - 1);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.ranch.invited", cap(n.getString("sp")), PhoneApps.KEY_ARG + "tcgshop.ranch.rarity." + n.getInt("r"));
            }
            case "release" -> {
                CompoundTag t = hab(d, h);
                ListTag res = t.getList("res", Tag.TAG_COMPOUND);
                int id = a.getInt("id");
                for (int i = 0; i < res.size(); i++)
                    if (res.getCompound(i).getInt("id") == id) {
                        PhoneApps.notice(p, "info", TITLE, "tcgshop.ranch.released", cap(res.getCompound(i).getString("sp")));
                        res.remove(i);
                        break;
                    }
                t.put("res", res);
                putHab(d, h, t);
            }
            case "collect" -> {
                long t = d.getLong("till");
                if (t <= 0 || !EmpireKit.pay(p, t)) return;
                d.putLong("till", 0);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.ranch.collected", PriceService.format(t));
            }
            case "basket" -> {
                CompoundTag b = d.getCompound("basket");
                int n = 0;
                for (String k : b.getAllKeys()) {
                    ResourceLocation rl = ResourceLocation.tryParse(k);
                    int cnt = b.getInt(k);
                    if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl) || cnt <= 0) continue;
                    Item it = BuiltInRegistries.ITEM.get(rl);
                    int max = Math.max(1, new ItemStack(it).getMaxStackSize());
                    for (int left = cnt; left > 0; left -= max) p.getInventory().placeItemBackInInventory(new ItemStack(it, Math.min(max, left)));
                    n += cnt;
                }
                d.put("basket", new CompoundTag());
                if (n > 0) PhoneApps.notice(p, "success", TITLE, "tcgshop.ranch.basket_taken", n);
            }
            default -> { return; }
        }
        Empire.dirty(s);
        syncMons(s);
        Empire.send(p);
    }

    /** "pikachu" -> "Pikachu" (species ids are proper names in every language). */
    public static String cap(String sp) {
        return sp.isEmpty() ? sp : Character.toUpperCase(sp.charAt(0)) + sp.substring(1);
    }
}
