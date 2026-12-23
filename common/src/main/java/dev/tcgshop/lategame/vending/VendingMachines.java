package dev.tcgshop.lategame.vending;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.TcgBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2 item 3) Card vending machines placed in villages. Bought from the Empire app (vendingMachinePrice, at most
 * vendingMaxMachines per player) as an item linked to its record in {@link VendingRegistry}; it can only be placed in a
 * village (inside a village structure, or next to vendingVillagersInstead villagers) when vendingRequireVillage is on.
 * <p>
 * The owner loads sealed packs and booster boxes by right-clicking the machine with them (up to its capacity), collects
 * its earnings with an empty hand (or remotely from the Empire app) and takes a stack back with sneak + empty hand.
 * Other players right-click to buy a random item of its stock at the machine's price (a second click within 5 s confirms).
 * <p>
 * Once a minute, while the owner is away (offline, another dimension or farther than vendingAwayDistance), each machine
 * makes about vendingSalesPerMinute x looks multiplier x demand(markup) sales (a box is vendingBoxRarity times less
 * likely to be picked than a pack); each sale earns market price x markup x the Empire vending bonus (Don Cobbledome's
 * warehouse, prestige). Once per in-game day a break-in may happen (vendingTheftChance by security level): it takes
 * vendingTheftStockLoss of the stock and vendingTheftCashLoss of the uncollected earnings, and the owner gets a phone
 * message (no roll while it has neither stock nor earnings; days spent unplaced roll none). Upgrades (capacity, security, looks; looks also change the block) are bought from the Empire app.
 * Machines count in the Ranking capital: half the money invested + earnings + market value of the stock.
 */
public final class VendingMachines implements EmpireSystem {
    public static final String ID = "vending";
    public static final int LEVELS = 5;
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private record Pending(UUID machine, String key, long price, int tick) {}

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 30; }
    @Override public long defaultUnlockPrice() { return 500_000_000L; }
    @Override public String icon() { return "tcgshop:vending_machine"; }
    @Override public boolean enabled() { return c().vendingEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 1200 == 113) tick(s); });
        PlayerEvents.LEAVE.register(p -> PENDING.remove(p.getUUID()));
        ServerEvents.STOPPED.register(s -> PENDING.clear());
    }

    // ---------------------------------------------------------------- stock keys

    /** Stock key of a stack that can be sold ("p:<pack id>", "b:<set>", 1.7.0: "s:<kind>:<set>"), or null. */
    @Nullable
    static String keyOf(ItemStack st) {
        if (st.isEmpty()) return null;
        if (st.is(TcgBlocks.BOOSTER_BOX_ITEM)) return BoosterBox.isRemovedBox(st) ? null : "b:" + st.getOrDefault(TcgBlocks.BOX_SET, "mew151");
        if (CardInfo.isPack(st) && st.getComponentsPatch().isEmpty()) return "p:" + BuiltInRegistries.ITEM.getKey(st.getItem());
        if (ShopServer.isSealedProduct(st)) { // 1.7.0: "s:<kind>:<set>"
            var kind = dev.tcgshop.shop.sealed.SealedProducts.kind(st);
            String set = dev.tcgshop.shop.sealed.SealedProducts.set(st);
            return kind == null || set == null ? null : "s:" + kind.key + ":" + set;
        }
        return null;
    }

    static ItemStack stackOf(String key) {
        if (key.startsWith("b:")) return BoosterBox.of(key.substring(2));
        if (key.startsWith("s:")) { // 1.7.0: sealed product; EMPTY if the kind is unknown or the set lost its packs
            int sep = key.indexOf(':', 2);
            if (sep < 0) return ItemStack.EMPTY;
            var kind = dev.tcgshop.shop.sealed.SealedKind.byKey(key.substring(2, sep));
            String set = key.substring(sep + 1);
            if (kind == null || set.isEmpty() || BoosterBox.isDeadSet(set)) return ItemStack.EMPTY;
            return dev.tcgshop.shop.sealed.SealedProducts.of(kind, set);
        }
        ResourceLocation rl = ResourceLocation.tryParse(key.substring(2));
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return ItemStack.EMPTY;
        Item it = BuiltInRegistries.ITEM.get(rl);
        return new ItemStack(it);
    }

    /** Market price of one unit (0 if the item no longer exists). */
    static long unitPrice(String key) {
        ItemStack st = stackOf(key);
        return st.isEmpty() ? 0 : Math.max(0, ShopServer.priceOf(st, 1.0));
    }

    static int capacity(VendingRegistry.Machine m) {
        return c().vendingCapacity[Math.max(0, Math.min(LEVELS - 1, m.cap))];
    }

    static double demand(double markup) {
        double lo = c().vendingMarkupMin, hi = c().vendingMarkupMax;
        if (hi <= lo) return 1;
        double t = Math.max(0, Math.min(1, (markup - lo) / (hi - lo)));
        return 1 + (c().vendingDemandAtMax - 1) * t;
    }

    static long upgradeCost(String kind, int level) {
        long[] costs = switch (kind) {
            case "cap" -> c().vendingCapacityCost;
            case "sec" -> c().vendingSecurityCost;
            default -> c().vendingLooksCost;
        };
        return level < 0 || level >= costs.length ? -1 : costs[level];
    }

    // ---------------------------------------------------------------- placement rules

    /** Is that spot in a village (structure area, or enough villagers around)? */
    public static boolean inVillage(ServerLevel w, BlockPos pos) {
        if (!c().vendingRequireVillage) return true;
        try {
            if (w.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE).isValid()) return true;
            var reg = w.registryAccess().registryOrThrow(Registries.STRUCTURE);
            for (Holder<Structure> h : reg.getTagOrEmpty(StructureTags.VILLAGE))
                if (w.structureManager().getStructureAt(pos, h.value()).isValid()) return true;
        } catch (Exception e) {
            TcgShop.LOGGER.warn("[vending] village check failed at {}", pos, e);
        }
        int need = c().vendingVillagersInstead;
        return need > 0 && w.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(32)).size() >= need;
    }

    static String dimOf(Level w) {
        return w.dimension().location().toString();
    }

    @Nullable
    static ServerLevel level(MinecraftServer server, String dim) {
        ResourceLocation rl = ResourceLocation.tryParse(dim);
        return rl == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    /** Puts the machine's looks level on its blocks when they are loaded. */
    static void syncLooks(MinecraftServer server, VendingRegistry.Machine m) {
        if (!m.placed) return;
        ServerLevel w = level(server, m.dim);
        if (w == null || !w.isLoaded(m.pos)) return;
        BlockState s = w.getBlockState(m.pos);
        if (!(s.getBlock() instanceof VendingMachineBlock) || s.getValue(VendingMachineBlock.LOOKS) == m.looks) return;
        w.setBlock(m.pos, s.setValue(VendingMachineBlock.LOOKS, m.looks), 2);
        BlockState up = w.getBlockState(m.pos.above());
        if (up.getBlock() instanceof VendingMachineBlock) w.setBlock(m.pos.above(), up.setValue(VendingMachineBlock.LOOKS, m.looks), 2);
    }

    // ---------------------------------------------------------------- simulation

    static boolean ownerAway(MinecraftServer server, VendingRegistry.Machine m) {
        ServerPlayer p = m.owner == null ? null : server.getPlayerList().getPlayer(m.owner);
        if (p == null || !dimOf(p.level()).equals(m.dim)) return true;
        double d = c().vendingAwayDistance;
        return p.blockPosition().distSqr(m.pos) > d * d;
    }

    private static void tick(MinecraftServer server) {
        VendingRegistry reg = VendingRegistry.get(server);
        RandomSource r = server.overworld().random;
        long today = EmpireKit.today(server);
        Map<String, Long> prices = new HashMap<>();
        boolean dirty = false;
        for (VendingRegistry.Machine m : reg.all()) {
            if (!m.placed || m.owner == null) continue;
            if (m.lastDay < 0) { m.lastDay = today; dirty = true; }
            if (today > m.lastDay) { // break-ins: one roll per in-game day
                int days = (int) Math.min(today - m.lastDay, c().maxCatchUpDays);
                m.lastDay = today;
                dirty = true;
                for (int i = 0; i < days && (!m.stock.isEmpty() || m.earnings > 0); i++) // nothing to steal: no roll
                    if (r.nextDouble() < c().vendingTheftChance[Math.max(0, Math.min(LEVELS - 1, m.sec))]) breakIn(server, m, r);
            }
            if (m.stock.isEmpty() || !ownerAway(server, m)) continue;
            double exp = c().vendingSalesPerMinute * c().vendingLooksSales[Math.max(0, Math.min(LEVELS - 1, m.looks))] * demand(m.markup);
            int n = (int) Math.floor(exp) + (r.nextDouble() < exp - Math.floor(exp) ? 1 : 0);
            if (n <= 0) continue;
            double mult = EmpireKit.incomeMult(server, m.owner, EmpireKit.Income.VENDING);
            for (int s = 0; s < n && !m.stock.isEmpty(); s++) {
                String key = pick(m, r);
                if (key == null) break;
                long unit = prices.computeIfAbsent(key, VendingMachines::unitPrice);
                take(m, key, 1);
                long earn = EmpireKit.mul(unit, m.markup * mult);
                m.earnings = EmpireKit.sat(m.earnings, earn);
                m.revenue = EmpireKit.sat(m.revenue, earn);
                m.sold++;
            }
            dirty = true;
            syncLooks(server, m);
        }
        if (dirty) reg.setDirty();
    }

    /** A random unit of the stock: packs weigh 1, boxes 1 / vendingBoxRarity. */
    @Nullable
    private static String pick(VendingRegistry.Machine m, RandomSource r) {
        double total = 0;
        for (Map.Entry<String, Integer> e : m.stock.entrySet()) total += e.getValue() * weight(e.getKey());
        if (total <= 0) return null;
        double x = r.nextDouble() * total;
        for (Map.Entry<String, Integer> e : m.stock.entrySet()) {
            x -= e.getValue() * weight(e.getKey());
            if (x <= 0) return e.getKey();
        }
        return m.stock.keySet().iterator().next();
    }

    private static double weight(String key) {
        if (key.startsWith("s:")) { // 1.7.0: a sealed product sells between a pack and a box, by its pack count
            int sep = key.indexOf(':', 2);
            var kind = sep < 0 ? null : dev.tcgshop.shop.sealed.SealedKind.byKey(key.substring(2, sep));
            double share = kind == null ? 0.25 : Math.min(1, Math.max(1, kind.packs) / (double) BoosterBox.PACKS);
            return 1 / (1 + (c().vendingBoxRarity - 1) * share);
        }
        return key.startsWith("b:") ? 1 / c().vendingBoxRarity : 1;
    }

    private static void take(VendingRegistry.Machine m, String key, int n) {
        int left = m.stock.getOrDefault(key, 0) - n;
        if (left > 0) m.stock.put(key, left);
        else m.stock.remove(key);
    }

    private static void breakIn(MinecraftServer server, VendingRegistry.Machine m, RandomSource r) {
        int units = m.units(), lose = (int) Math.round(units * c().vendingTheftStockLoss);
        for (int i = 0; i < lose && !m.stock.isEmpty(); i++) {
            List<String> keys = new ArrayList<>(m.stock.keySet());
            take(m, keys.get(r.nextInt(keys.size())), 1);
        }
        long cash = EmpireKit.mul(m.earnings, c().vendingTheftCashLoss);
        m.earnings -= cash;
        if (lose <= 0 && cash <= 0) return; // nothing was taken: no theft, no message
        m.thefts++;
        EmpireKit.message(server, m.owner, Component.translatable("tcgshop.vending.msg.theft", m.pos.getX(), m.pos.getY(), m.pos.getZ(), lose,
                PriceService.format(cash)));
        TcgShop.LOGGER.info("[vending] break-in at machine {} ({} units, {} cash)", m.id, lose, cash);
    }

    // ---------------------------------------------------------------- block interactions (VendingMachineBlock)

    /** Owner with a pack / box in hand: loads as much of the stack as fits. True = handled. */
    static boolean load(ServerPlayer p, VendingRegistry.Machine m, ItemStack hand) {
        String key = keyOf(hand);
        if (key == null) return false;
        // 2.1.1: stolen (hot) products can't be laundered into clean machine stock (the key drops the theft mark)
        if (dev.tcgshop.entity.CollectorTheft.refuseHot(p, hand)) return true;
        if (dev.tcgshop.partners.PartnerGiftPacks.refuse(p, hand)) return true; // 2.3.0: a partner's gift is never sold
        int room = capacity(m) - m.units();
        if (room <= 0) {
            p.displayClientMessage(Component.translatable("tcgshop.vending.full", capacity(m)).withStyle(ChatFormatting.RED), true);
            return true;
        }
        int n = Math.min(room, hand.getCount());
        m.stock.merge(key, n, Integer::sum);
        hand.shrink(n);
        VendingRegistry.get(p.server).setDirty();
        p.displayClientMessage(Component.translatable("tcgshop.vending.loaded", n, m.units(), capacity(m)).withStyle(ChatFormatting.GREEN), true);
        p.level().playSound(null, m.pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8f, 1.2f);
        return true;
    }

    /** Owner, empty hand: collects the earnings and shows the machine's status (sneak: takes a stack back). */
    static void ownerUse(ServerPlayer p, VendingRegistry.Machine m) {
        if (p.isShiftKeyDown()) {
            String best = null;
            for (Map.Entry<String, Integer> e : m.stock.entrySet()) if (best == null || e.getValue() > m.stock.get(best)) best = e.getKey();
            if (best == null) {
                p.displayClientMessage(Component.translatable("tcgshop.vending.empty").withStyle(ChatFormatting.GRAY), true);
                return;
            }
            ItemStack st = stackOf(best);
            if (st.isEmpty()) { m.stock.remove(best); return; }
            int n = Math.min(m.stock.get(best), st.getMaxStackSize());
            take(m, best, n);
            st.setCount(n);
            if (!p.getInventory().add(st)) p.drop(st, false);
            VendingRegistry.get(p.server).setDirty();
            p.displayClientMessage(Component.translatable("tcgshop.vending.took", n, st.getHoverName()).withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        if (m.earnings > 0 && CobbleDollarsBridge.isAvailable()) {
            long e = m.earnings;
            if (EmpireKit.pay(p, e)) {
                m.earnings = 0;
                VendingRegistry.get(p.server).setDirty();
                p.displayClientMessage(Component.translatable("tcgshop.vending.collected", PriceService.format(e)).withStyle(ChatFormatting.GOLD), false);
                p.level().playSound(null, m.pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.8f, 1.1f);
            }
        }
        p.displayClientMessage(Component.translatable("tcgshop.vending.status", m.units(), capacity(m), String.format(java.util.Locale.ROOT, "%.2f", m.markup),
                m.sold, m.sec, m.looks).withStyle(ChatFormatting.AQUA), false);
        syncLooks(p.server, m);
    }

    /** Another player: first click shows an offer, a second click within 5 s buys it. */
    static void customerUse(ServerPlayer p, VendingRegistry.Machine m) {
        if (m.stock.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.vending.sold_out", m.ownerName).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        int now = p.server.getTickCount();
        Pending pd = PENDING.get(p.getUUID());
        if (pd != null && pd.machine().equals(m.id) && now - pd.tick() <= 100 && m.stock.getOrDefault(pd.key(), 0) > 0) {
            PENDING.remove(p.getUUID());
            if (!CobbleDollarsBridge.isAvailable() || !CobbleDollarsBridge.tryCharge(p, pd.price())) {
                p.displayClientMessage(Component.translatable("tcgshop.empire.err.money", PriceService.format(pd.price())).withStyle(ChatFormatting.RED), true);
                return;
            }
            ItemStack st = stackOf(pd.key());
            take(m, pd.key(), 1);
            m.earnings = EmpireKit.sat(m.earnings, pd.price());
            m.revenue = EmpireKit.sat(m.revenue, pd.price());
            m.sold++;
            VendingRegistry.get(p.server).setDirty();
            if (!p.getInventory().add(st)) p.drop(st, false);
            p.displayClientMessage(Component.translatable("tcgshop.vending.bought", st.getHoverName(), PriceService.format(pd.price())).withStyle(ChatFormatting.GREEN), true);
            p.level().playSound(null, m.pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 1f, 0.8f);
            return;
        }
        String key = pick(m, p.getRandom());
        if (key == null) return;
        long price = EmpireKit.mul(unitPrice(key), m.markup);
        PENDING.put(p.getUUID(), new Pending(m.id, key, price, now));
        p.displayClientMessage(Component.translatable("tcgshop.vending.offer", stackOf(key).getHoverName(), PriceService.format(price), m.ownerName)
                .withStyle(ChatFormatting.YELLOW), true);
    }

    // ---------------------------------------------------------------- Empire app

    static int ownedCount(MinecraftServer server, UUID player) {
        return VendingRegistry.get(server).ownedBy(player).size();
    }

    static long stockValue(VendingRegistry.Machine m) {
        long v = 0;
        for (Map.Entry<String, Integer> e : m.stock.entrySet()) v = EmpireKit.sat(v, EmpireKit.mul(unitPrice(e.getKey()), e.getValue()));
        return v;
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        long v = 0;
        for (VendingRegistry.Machine m : VendingRegistry.get(server).ownedBy(player))
            v = EmpireKit.sat(v, EmpireKit.sat(EmpireKit.sat(m.invested / 2, m.earnings), stockValue(m)));
        return v;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        ListTag l = new ListTag();
        long earn = 0;
        for (VendingRegistry.Machine m : VendingRegistry.get(p.server).ownedBy(p.getUUID())) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", m.id);
            t.putBoolean("placed", m.placed);
            t.putString("dim", m.dim);
            t.putInt("x", m.pos.getX());
            t.putInt("y", m.pos.getY());
            t.putInt("z", m.pos.getZ());
            t.putInt("units", m.units());
            t.putInt("capN", capacity(m));
            t.putInt("cap", m.cap);
            t.putInt("sec", m.sec);
            t.putInt("looks", m.looks);
            t.putDouble("mk", m.markup);
            t.putLong("earn", m.earnings);
            t.putLong("sold", m.sold);
            t.putLong("rev", m.revenue);
            t.putInt("thefts", m.thefts);
            t.putLong("upCap", upgradeCost("cap", m.cap));
            t.putLong("upSec", upgradeCost("sec", m.sec));
            t.putLong("upLooks", upgradeCost("looks", m.looks));
            t.putBoolean("away", ownerAway(p.server, m));
            earn = EmpireKit.sat(earn, m.earnings);
            l.add(t);
        }
        out.put("list", l);
        out.putLong("earn", earn);
        out.putLong("price", c().vendingMachinePrice);
        out.putInt("max", c().vendingMaxMachines);
        out.putBoolean("village", c().vendingRequireVillage);
        out.putDouble("mkMin", c().vendingMarkupMin);
        out.putDouble("mkMax", c().vendingMarkupMax);
        out.putDouble("mult", EmpireKit.incomeMult(p.server, p.getUUID(), EmpireKit.Income.VENDING));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    private static boolean holds(ServerPlayer p, UUID machine) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (machine.equals(VendingMachineItem.machineId(p.getInventory().getItem(i)))) return true;
        return false;
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.server;
        VendingRegistry reg = VendingRegistry.get(server);
        VendingRegistry.Machine m = a.hasUUID("mid") ? reg.byId(a.getUUID("mid")) : null;
        if (m != null && !p.getUUID().equals(m.owner)) m = null;
        String title = "tcgshop.empire.sys.vending.name";
        switch (a.getString("op")) {
            case "buy" -> {
                if (!c().vendingEnabled) break;
                if (ownedCount(server, p.getUUID()) >= c().vendingMaxMachines) {
                    PhoneApps.notice(p, "error", title, "tcgshop.vending.err.max", c().vendingMaxMachines);
                    break;
                }
                long price = c().vendingMachinePrice;
                if (a.getLong("seen") != price) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
                    break;
                }
                if (!EmpireKit.charge(p, price, title)) break;
                VendingRegistry.Machine n = newMachine(p);
                n.invested = price;
                reg.add(n);
                ItemStack st = VendingMachineItem.linked(n.id);
                if (!p.getInventory().add(st)) p.drop(st, false);
                PhoneApps.notice(p, "success", title, "tcgshop.vending.bought_machine", PriceService.format(price));
                TcgShop.LOGGER.info("[vending] {} bought machine {} for {}", p.getGameProfile().getName(), n.id, price);
            }
            case "recall" -> {
                if (m == null || m.placed || holds(p, m.id)) break;
                ItemStack st = VendingMachineItem.linked(m.id);
                if (!p.getInventory().add(st)) p.drop(st, false);
                PhoneApps.notice(p, "info", title, "tcgshop.vending.recalled");
            }
            case "up" -> {
                if (m == null) break;
                String kind = a.getString("kind");
                int lvl = switch (kind) { case "cap" -> m.cap; case "sec" -> m.sec; case "looks" -> m.looks; default -> -1; };
                long cost = lvl < 0 ? -1 : upgradeCost(kind, lvl);
                if (cost < 0) break;
                if (a.getLong("seen") != cost) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(cost));
                    break;
                }
                if (!EmpireKit.charge(p, cost, title)) break;
                switch (kind) {
                    case "cap" -> m.cap++;
                    case "sec" -> m.sec++;
                    default -> m.looks++;
                }
                m.invested = EmpireKit.sat(m.invested, cost);
                reg.setDirty();
                syncLooks(server, m);
                PhoneApps.notice(p, "success", title, "tcgshop.vending.upgraded", PhoneApps.KEY_ARG + "tcgshop.vending.up." + kind, lvl + 1);
            }
            case "markup" -> {
                if (m == null) break;
                double v = Math.round(a.getDouble("v") * 20) / 20.0;
                m.markup = Math.max(c().vendingMarkupMin, Math.min(c().vendingMarkupMax, v));
                reg.setDirty();
            }
            case "collect" -> {
                long total = 0;
                for (VendingRegistry.Machine x : reg.ownedBy(p.getUUID())) total = EmpireKit.sat(total, x.earnings);
                if (total <= 0 || !EmpireKit.pay(p, total)) break;
                for (VendingRegistry.Machine x : reg.ownedBy(p.getUUID())) x.earnings = 0;
                reg.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.vending.collected_all", PriceService.format(total));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            default -> { return; }
        }
        Empire.send(p);
    }

    static VendingRegistry.Machine newMachine(ServerPlayer owner) {
        VendingRegistry.Machine n = new VendingRegistry.Machine();
        n.owner = owner.getUUID();
        n.ownerName = owner.getGameProfile().getName();
        n.markup = c().vendingMarkupDefault;
        n.born = EmpireKit.today(owner.server);
        return n;
    }
}
