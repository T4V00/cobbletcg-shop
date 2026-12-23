package dev.tcgshop.world.npcshop;

import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.9.0: /tcgshop debug selftest "npc_shops". Pure checks (restock day math, despawn rule, the 40 cosmetics, protection
 * item rules), then a fake shop: hand-placed COUNTER / SHOWCASE / BOX_SHELF fixtures stocked inside the value and price
 * windows, a design-based hydration (at most 6 NPC-owned fixtures) when the designs are present, the keeper catalog,
 * and the NPC_SHOP protected box vetoing inside and not outside. Everything placed is removed again (no drops).
 */
public final class NpcShopSelfTest {
    private NpcShopSelfTest() {}

    private static final String ID = "selftest_npcshop";

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        int checks = 0;
        NpcShopConfig c = NpcShopConfig.INSTANCE;

        // ---- restock day math
        long D = NpcShopStock.DAY;
        long[][] cases = {{0, 5, 5 * D}, {D - 1, 5, 5 * D}, {D, 5, 6 * D}, {7 * D + 123, 1, 8 * D}, {-1, 1, 0}, {3 * D, 0, 4 * D}};
        for (long[] k : cases) {
            checks++;
            long got = NpcShopStock.nextRestock(k[0], (int) k[1]);
            if (got != k[2]) bad.add("nextRestock(" + k[0] + "," + k[1] + ")=" + got + " expected " + k[2]);
        }

        // ---- despawn rule
        long ds = c.despawnSeconds * 20L;
        checks += 3;
        if (!NpcShops.shouldDespawn(100, 100 + ds, false)) bad.add("despawn: not after despawnSeconds");
        if (NpcShops.shouldDespawn(100, 100 + ds - 1, false)) bad.add("despawn: too early");
        if (NpcShops.shouldDespawn(0, 1_000_000, true)) bad.add("despawn: during an alarm");

        // ---- 40 cosmetics, kinds by archetype
        List<Cosmetics.Extra> cos = ShopExclusives.cosmetics();
        checks++;
        if (cos.size() != 40) bad.add("cosmetics: " + cos.size() + " != 40");
        Set<String> keys = new HashSet<>();
        for (String id : ShopExclusives.designIds()) {
            checks++;
            String key = ShopExclusives.cosmeticKey(id);
            if (!keys.add(key)) bad.add("cosmetic key twice: " + key);
            if (!Cosmetics.exists(key)) bad.add("cosmetic not in Cosmetics.EXTRAS: " + key);
        }
        checks += 4;
        if (ShopExclusives.cosmeticKind("kiosk") != Cosmetics.Kind.SLEEVE || ShopExclusives.cosmeticKind("lighthouse") != Cosmetics.Kind.PLAYMAT
                || ShopExclusives.cosmeticKind("greenhouse") != Cosmetics.Kind.BINDER_COVER || ShopExclusives.cosmeticKind("traincar") != Cosmetics.Kind.PHONE_FRAME)
            bad.add("cosmetic kind by archetype");

        // ---- protection item rules
        checks += 4;
        if (!NpcShopProtection.editsTarget(Items.WATER_BUCKET)) bad.add("protection: bucket not vetoed");
        if (!NpcShopProtection.editsTarget(Items.IRON_AXE)) bad.add("protection: axe not vetoed");
        if (NpcShopProtection.editsTarget(Items.STICK)) bad.add("protection: stick vetoed");
        if (!NpcShopProtection.interactive(Blocks.OAK_DOOR)) bad.add("protection: doors not usable");

        // ---- fake shop
        NpcShopState st = NpcShopState.get(world);
        st.remove(ID);
        List<String> designs = StructureDesign.ids(NpcShopHydrator.FOLDER);
        String designId = designs.isEmpty() ? "market_oak" : designs.get(0);
        BlockPos anchor = base.offset(48, 0, 48);
        NpcShopState.Shop s = NpcShopHydrator.create(ID, designId, anchor, Direction.SOUTH, 1234567L);
        st.add(s);
        List<BlockPos> placed = new ArrayList<>();
        try {
            // hand-placed fixtures: value and price windows
            BlockPos row = anchor.offset(0, 0, 32); // well outside the design's box (at most 15 wide)
            DisplayKind[] kinds = {DisplayKind.COUNTER, DisplayKind.SHOWCASE, DisplayKind.BOX_SHELF};
            for (int i = 0; i < kinds.length; i++) {
                ShopDisplayBlock b = NpcShopHydrator.blockFor(kinds[i]);
                BlockPos m = row.offset(i * 5, 0, 0);
                clear(world, m, b);
                checks++;
                if (!NpcShopHydrator.place(world, b, m, Direction.NORTH) || !(world.getBlockEntity(m) instanceof ShopDisplayBlockEntity be)) {
                    bad.add("place " + kinds[i] + " failed");
                    continue;
                }
                placed.add(m);
                NpcShopHydrator.stock(be, s, NpcShopStock.random(s, 100 + i));
                checks++;
                if (!NpcShopState.NPC_SHOP_UUID.equals(be.owner)) bad.add(kinds[i] + ": owner is not the NPC sentinel");
                int stocked = 0, outOfWindow = 0;
                for (int sl = 0; sl < be.getContainerSize(); sl++) {
                    ItemStack it = be.getItem(sl);
                    if (it.isEmpty()) continue;
                    stocked++;
                    long value = NpcShopStock.marketValue(it), price = be.price(sl);
                    checks++;
                    if (price < Math.floor(value * c.priceMin) - 1 || price > Math.ceil(value * c.priceMax) + 1)
                        bad.add(kinds[i] + " slot " + sl + ": price " + price + " outside market " + value + " x [" + c.priceMin + ", " + c.priceMax + "]");
                    if (kinds[i] == DisplayKind.COUNTER && (value < c.counterMin || value > c.counterMax)) outOfWindow++;
                    if (kinds[i] == DisplayKind.SHOWCASE && sl == 0 && (value < c.chaseMin || value > c.chaseMax)) outOfWindow++;
                }
                checks++;
                if (stocked == 0) bad.add(kinds[i] + ": nothing stocked");
                if (outOfWindow > (kinds[i] == DisplayKind.COUNTER ? 1 : 0)) bad.add(kinds[i] + ": " + outOfWindow + " card(s) outside the value window");
            }

            // 2.1.1: every shop shows at least MIN_SINGLES loose cards, put on the card fixtures first
            {
                ItemStack sealedProbe = ItemStack.EMPTY;
                for (ItemStack cs : dev.tcgshop.shop.sealed.SealedProducts.creativeStacks())
                    if (dev.tcgshop.shop.sealed.SealedProducts.is(cs)) { sealedProbe = cs; break; }
                List<DisplayKind> sk = List.of(DisplayKind.BOX_SHELF, DisplayKind.COUNTER, DisplayKind.GONDOLA);
                List<List<NpcShopStock.Slot>> ss = new ArrayList<>();
                for (int f = 0; f < sk.size(); f++) {
                    List<NpcShopStock.Slot> l = new ArrayList<>();
                    for (int i = 0; i < 3; i++) l.add(new NpcShopStock.Slot(sealedProbe.copy(), 100));
                    ss.add(l);
                }
                int added = NpcShopStock.ensureSingles(sk, ss, NpcShopStock.random(s, 77), NpcShopStock.MIN_SINGLES);
                int cards = 0, onCounter = 0;
                for (int f = 0; f < ss.size(); f++)
                    for (NpcShopStock.Slot sl : ss.get(f))
                        if (dev.masterball.api.card.CardInfo.isCard(sl.stack())) { cards++; if (sk.get(f) == DisplayKind.COUNTER) onCounter++; }
                checks += 3;
                if (added != NpcShopStock.MIN_SINGLES || cards != NpcShopStock.MIN_SINGLES) bad.add("ensureSingles: added " + added + ", cards " + cards);
                if (onCounter != cards) bad.add("ensureSingles: singles not on the counter first (" + onCounter + "/" + cards + ")");
                if (NpcShopStock.ensureSingles(sk, ss, NpcShopStock.random(s, 78), NpcShopStock.MIN_SINGLES) != 0) bad.add("ensureSingles: added to a shop that had enough");
            }

            // keeper catalog
            List<NpcShopState.Offer> offers = NpcShopStock.rollOffers(s, NpcShopStock.random(s, 0));
            checks++;
            boolean lep = false;
            int unresolved = 0;
            for (NpcShopState.Offer o : offers) {
                if (o.spec.equals("lep")) { lep = true; continue; }
                checks++;
                if (o.factorPermille < Math.round(c.priceMin * 1000) || o.factorPermille > Math.round(c.priceMax * 1000))
                    bad.add("offer " + o.spec + ": factor " + o.factorPermille + " outside the window");
                if (NpcShopStock.stackOf(s, o).isEmpty()) unresolved++;
            }
            if (!lep) bad.add("catalog: no Local Exclusive Pack");
            if (unresolved > 0) bad.add("catalog: " + unresolved + " offer(s) do not resolve to an item");
            checks++;
            if (ShopExclusives.packContents(designId, NpcShopStock.random(s, 7)).size() < 4) bad.add("Local Exclusive Pack: fewer than 4 cards");

            // design hydration (<= 6 fixtures, all NPC-owned)
            if (StructureDesign.get(NpcShopHydrator.FOLDER, designId) != null) {
                fill(world, s, Blocks.AIR.defaultBlockState());
                checks++;
                if (!NpcShopHydrator.hydrate(world, st, s)) bad.add("hydrate(" + designId + ") postponed");
                int masters = 0;
                for (BlockPos p : BlockPos.betweenClosed(Mth.floor(s.box.minX), Mth.floor(s.box.minY), Mth.floor(s.box.minZ),
                        Mth.floor(s.box.maxX) - 1, Mth.floor(s.box.maxY) - 1, Mth.floor(s.box.maxZ) - 1)) {
                    BlockState bs = world.getBlockState(p);
                    if (bs.getBlock() instanceof ShopDisplayBlock && bs.getValue(ShopDisplayBlock.PART) == 0) {
                        masters++;
                        if (!(world.getBlockEntity(p) instanceof ShopDisplayBlockEntity be) || !NpcShopState.NPC_SHOP_UUID.equals(be.owner))
                            bad.add("hydrated fixture at " + p.toShortString() + " not NPC-owned");
                    }
                }
                checks += 2;
                if (masters > NpcShopHydrator.MAX_FIXTURES) bad.add("hydration placed " + masters + " fixtures (> " + NpcShopHydrator.MAX_FIXTURES + ")");
                if (masters == 0) bad.add("hydration placed no fixture");
                if (s.displays.size() != masters) bad.add("state lists " + s.displays.size() + " fixtures, world has " + masters);
                placed.addAll(s.displays);
                int singles = 0; // 2.1.1: the hydrated shop shows loose cards (the stealable singles)
                for (BlockPos dp : s.displays)
                    if (world.getBlockEntity(dp) instanceof ShopDisplayBlockEntity dbe)
                        for (int sl = 0; sl < dbe.getContainerSize(); sl++) if (dev.masterball.api.card.CardInfo.isCard(dbe.getItem(sl))) singles++;
                checks++;
                if (!s.displays.isEmpty() && singles < NpcShopStock.MIN_SINGLES) bad.add("hydrated shop shows " + singles + " loose card(s) (< " + NpcShopStock.MIN_SINGLES + ")");
                checks++;
                if (s.nextRestock <= world.getGameTime()) bad.add("nextRestock not in the future");
            } else bad.add("design " + designId + " missing (tcgshop_village_shop), hydration not tested");

            // protection: the NPC_SHOP box vetoes inside, not outside
            BlockPos inside = BlockPos.containing(s.box.getCenter()), outside = anchor.offset(0, 0, -40);
            checks += 4;
            if (!ProtectedBoxes.protects(world, inside)) bad.add("ProtectedBoxes does not protect the shop");
            if (NpcShopProtection.kindAt(world, inside) != ProtectedBoxes.Kind.NPC_SHOP) bad.add("protection kind at the shop is not NPC_SHOP");
            if (NpcShopProtection.isProtected(world, outside)) bad.add("protection outside the shop");
            if (st.shopAt(inside) != s) bad.add("shopAt(inside) misses the shop");
        } catch (RuntimeException e) {
            bad.add("exception: " + e);
            TcgShop.LOGGER.error("[selftest] npc_shops", e);
        } finally {
            for (BlockPos m : placed) remove(world, m);
            st.remove(ID);
        }
        for (String b : bad) TcgShop.LOGGER.error("[selftest] npc_shops FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + checks + " checks)" : bad.size() + " FAIL / " + checks + " checks";
    }

    /** Air where the fixture goes. */
    private static void clear(ServerLevel w, BlockPos master, ShopDisplayBlock b) {
        for (int p = 0; p < b.kind.parts(); p++) w.setBlock(b.kind.partPos(master, Direction.NORTH, p), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static void fill(ServerLevel w, NpcShopState.Shop s, BlockState bs) {
        for (BlockPos p : BlockPos.betweenClosed(Mth.floor(s.box.minX), Mth.floor(s.box.minY), Mth.floor(s.box.minZ),
                Mth.floor(s.box.maxX) - 1, Mth.floor(s.box.maxY) - 1, Mth.floor(s.box.maxZ) - 1))
            w.setBlock(p, bs, Block.UPDATE_CLIENTS);
    }

    /** Removes a fixture without drops: empty it, then remove the master (its parts follow without drops). */
    private static void remove(ServerLevel w, BlockPos master) {
        if (w.getBlockEntity(master) instanceof ShopDisplayBlockEntity be) be.clearContent();
        if (w.getBlockState(master).getBlock() instanceof ShopDisplayBlock) w.setBlock(master, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }
}
