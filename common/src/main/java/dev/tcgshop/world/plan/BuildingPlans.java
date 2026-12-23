package dev.tcgshop.world.plan;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.difficulty.Difficulty;
import dev.tcgshop.npc.EngineerGoods;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.design.StructureDesign;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

/**
 * 2.7.0: buildings you buy as a plan and put down in one go ({@code tcgshop:plan_<id>}): houses, small shops, a clinic, a
 * supply store, a small stadium, wool statues, and working Create structures. Designs: data/tcgshop/tcgshop_plan/&lt;id&gt;.json
 * (tools/gen_builds.py). The flow is {@link PlanService}. Unlike the Shop Kits they bring no shop core: they are only blocks.
 * Create plans are sold only with Create installed. Also registers the {@link MotionSensorBlock}.
 */
public final class BuildingPlans {
    private BuildingPlans() {}

    public static final String FOLDER = "tcgshop_plan";
    public static final String HOME = "home", SHOP = "shop", TRAINER = "trainer", STATUE = "statue", CREATE = "create";

    /** resident: skin role of who moves in when it is finished (TownsfolkEntity), or null. */
    public record Plan(String id, String group, long price, @Nullable String resident) {
        public boolean available() { return !group.equals(CREATE) || EngineerGoods.createInstalled(); }

        @Nullable
        public StructureDesign design() { return StructureDesign.get(FOLDER, id); }
    }

    public static final List<Plan> ALL = List.of(
            new Plan("cabin", HOME, 45_000, null), new Plan("family_house", HOME, 90_000, null),
            new Plan("modern_villa", HOME, 180_000, null), new Plan("blossom_house", HOME, 130_000, null),
            new Plan("cafe", SHOP, 60_000, "cook"), new Plan("flower_shop", SHOP, 50_000, "florist"),
            new Plan("ramen_stand", SHOP, 35_000, "cook"), new Plan("berry_stand", SHOP, 18_000, "farmer"),
            new Plan("trainer_clinic", TRAINER, 160_000, "medic"), new Plan("supply_store", TRAINER, 85_000, "storekeeper"),
            new Plan("mini_stadium", TRAINER, 450_000, null), new Plan("battle_court", TRAINER, 45_000, null),
            new Plan("day_care", TRAINER, 95_000, "rancher"), new Plan("star_fountain", TRAINER, 70_000, null),
            new Plan("statue_owl", STATUE, 45_000, null), new Plan("statue_cat", STATUE, 40_000, null),
            new Plan("statue_whale", STATUE, 60_000, null), new Plan("statue_dragon", STATUE, 75_000, null),
            new Plan("statue_robot", STATUE, 35_000, null), new Plan("statue_toadstool", STATUE, 45_000, null),
            new Plan("statue_trophy", STATUE, 40_000, null), new Plan("statue_booster", STATUE, 35_000, null),
            new Plan("auto_glass_doors", CREATE, 120_000, null), new Plan("auto_brass_gate", CREATE, 180_000, null),
            new Plan("lifting_gate", CREATE, 380_000, null), new Plan("power_house", CREATE, 280_000, null),
            new Plan("windmill", CREATE, 420_000, "farmer"), new Plan("clock_tower", CREATE, 320_000, null),
            new Plan("workshop", CREATE, 340_000, "blacksmith"));

    public static final Map<String, PlanItem> ITEMS = new LinkedHashMap<>();
    public static final MotionSensorBlock SENSOR = Registry.register(BuiltInRegistries.BLOCK, rl("motion_sensor"), new MotionSensorBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(0.8f).sound(SoundType.COPPER).noOcclusion().noCollission()
                    .lightLevel(s -> s.getValue(MotionSensorBlock.POWERED) ? 4 : 0)));
    public static final Item SENSOR_ITEM = Registry.register(BuiltInRegistries.ITEM, rl("motion_sensor"), new BlockItem(SENSOR, new Item.Properties()));

    static {
        for (Plan p : ALL)
            ITEMS.put(p.id(), Registry.register(BuiltInRegistries.ITEM, rl("plan_" + p.id()), new PlanItem(p, new Item.Properties().stacksTo(16)
                    .rarity(p.price() >= 250_000 ? Rarity.EPIC : p.price() >= 80_000 ? Rarity.RARE : Rarity.UNCOMMON))));
    }

    private static ResourceLocation rl(String path) { return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path); }

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        PlanConfig.load();
        TickBuilder.register();
        ServerEvents.TICK_END.register(PlanService::tick);
        ServerEvents.STARTED.register(PlanService::resumeAll);
        ServerEvents.STOPPING.register(s -> PlanService.clear());
    }

    @Nullable
    public static Plan byId(String id) {
        for (Plan p : ALL) if (p.id().equals(id)) return p;
        return null;
    }

    /** Creative tab: every plan that can be built here, and the sensor. */
    public static List<Item> items() {
        List<Item> out = new ArrayList<>();
        for (Plan p : ALL) if (p.available()) out.add(ITEMS.get(p.id()));
        out.add(SENSOR_ITEM);
        return out;
    }

    /** What the Wholesaler and the phone sell (config price above 0). */
    public static List<Item> goods() {
        List<Item> out = new ArrayList<>();
        if (!PlanConfig.INSTANCE.enabled) return out;
        for (Plan p : ALL) if (p.available() && PlanConfig.INSTANCE.price(p.id()) > 0) out.add(ITEMS.get(p.id()));
        return out;
    }

    /** ShopServer.applyEconomy: prices (config, scaled by the difficulty) into the fixed prices. */
    public static void applyPrices(Map<Item, Long> fixed) {
        for (Plan p : ALL) fixed.put(ITEMS.get(p.id()), Math.max(1, Difficulty.cost(PlanConfig.INSTANCE.price(p.id()))));
        fixed.put(SENSOR_ITEM, Difficulty.cost(12_000L));
    }
}
