package dev.tcgshop.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.events.EventSchema;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * 2.1.0 selftest "compat_extras": tooltip plugin wiring (waila_plugins.json entrypoints and the Jade plugin exist as class
 * resources, checked WITHOUT loading them, so it passes with or without Jade/WTHIT; the Fabric "jade" entrypoint when
 * fabric.mod.json is on the classpath), the server tooltip data of a home display (no village shop, unknown owner =
 * nothing written, never throws), FTB Chunks fail-soft behaviour, and the tcgshop.compat.* lang keys in both languages.
 * Returns "ok ..." or "FAIL ..."; each failure is also a "[selftest] compat_extras FAIL" line.
 */
public final class CompatExtrasSelfTest {
    private CompatExtrasSelfTest() {}

    /** 2.1.0: every tooltip line key used by CompatExtrasClient. */
    public static final List<String> KEYS = List.of("tcgshop.compat.tip.display", "tcgshop.compat.tip.owner", "tcgshop.compat.tip.shop_of",
            "tcgshop.compat.tip.tier", "tcgshop.compat.tip.stars", "tcgshop.compat.tip.open", "tcgshop.compat.tip.closed",
            "tcgshop.compat.tip.role", "tcgshop.compat.tip.village", "tcgshop.compat.tip.village_closed", "tcgshop.compat.ftb.claimed");

    private static int fails, checks;

    private static void check(boolean ok, String what, Object detail) {
        checks++;
        if (!ok) {
            fails++;
            TcgShop.LOGGER.warn("[selftest] compat_extras FAIL: {} ({})", what, detail);
        }
    }

    public static String run(ServerLevel world, BlockPos base) {
        fails = 0;
        checks = 0;
        try {
            plugins();
            serverData(world, base);
            ftb(world, base);
            lang();
        } catch (Throwable t) {
            check(false, "exception", t);
        }
        String mods = (CompatExtras.jade() ? " jade" : "") + (CompatExtras.wthit() ? " wthit" : "") + (FtbChunksCompat.present() ? " ftbchunks" : "");
        return (fails == 0 ? "ok " : "FAIL " + fails + "/") + checks + " checks, mods:" + (mods.isEmpty() ? " none" : mods);
    }

    private static boolean classResource(String cls) {
        return CompatExtrasSelfTest.class.getClassLoader().getResource(cls.replace('.', '/') + ".class") != null
                || CompatExtrasSelfTest.class.getResource("/" + cls.replace('.', '/') + ".class") != null;
    }

    private static JsonObject json(String path) throws Exception {
        try (InputStream in = CompatExtrasSelfTest.class.getResourceAsStream(path)) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static JsonObject ownFabricModJson() throws Exception {
        var urls = CompatExtrasSelfTest.class.getClassLoader().getResources("fabric.mod.json");
        while (urls.hasMoreElements()) {
            try (InputStream in = urls.nextElement().openStream()) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("id") && "tcgshop".equals(o.get("id").getAsString())) return o;
            } catch (Exception ignored) {
            }
        }
        return json("/fabric.mod.json");
    }

    private static void plugins() throws Exception {
        JsonObject w = json("/waila_plugins.json");
        check(w != null, "waila_plugins.json on the classpath", "missing");
        if (w != null) {
            JsonObject p = w.has("tcgshop:extras") ? w.getAsJsonObject("tcgshop:extras") : null;
            check(p != null, "waila plugin tcgshop:extras", w.keySet());
            if (p != null) {
                JsonObject ep = p.getAsJsonObject("entrypoints");
                for (String side : new String[]{"common", "client"}) {
                    String cls = ep != null && ep.has(side) ? ep.get(side).getAsString() : "";
                    check(!cls.isEmpty() && classResource(cls), "wthit " + side + " entrypoint class", cls);
                }
            }
        }
        check(classResource("dev.tcgshop.compat.tooltip.JadePlugin"), "Jade plugin class", "dev.tcgshop.compat.tooltip.JadePlugin");
        check(classResource("dev.tcgshop.compat.tooltip.JadeClientProviders"), "Jade client providers class", "JadeClientProviders");
        if ("fabric".equals(Platform.INSTANCE.loader())) {
            JsonObject f = ownFabricModJson(); // 2.1.0: in dev the first /fabric.mod.json on the classpath can be another mod's
            boolean found = false;
            if (f != null && f.has("entrypoints") && f.getAsJsonObject("entrypoints").has("jade"))
                for (JsonElement e : f.getAsJsonObject("entrypoints").getAsJsonArray("jade"))
                    found |= "dev.tcgshop.compat.tooltip.JadePlugin".equals(e.getAsString());
            check(found, "fabric.mod.json jade entrypoint", f == null ? "no fabric.mod.json" : "absent");
        }
    }

    private static void serverData(ServerLevel world, BlockPos base) {
        BlockPos pos = base.above(3);
        BlockState old = world.getBlockState(pos);
        try {
            CompoundTag none = new CompoundTag();
            CompatExtras.blockData(none, world, pos, null);
            check(none.isEmpty() || none.contains(CompatExtras.KEY), "blockData with no block entity", none);
            world.setBlock(pos, TcgBlocks.HOME_SHOWCASE.defaultBlockState(), 3);
            if (world.getBlockEntity(pos) instanceof ShopDisplayBlockEntity d) {
                d.owner = UUID.nameUUIDFromBytes("tcgshop:selftest:nobody".getBytes(StandardCharsets.UTF_8));
                CompoundTag out = new CompoundTag();
                CompatExtras.blockData(out, world, pos, d);
                CompoundTag t = out.getCompound(CompatExtras.KEY);
                check(!t.contains(CompatExtras.OWNER), "unknown home display owner writes no name", out);
                check(d.getContainerSize() > 0, "display has slots for the filled-slot line", d.getContainerSize());
            } else check(false, "home showcase block entity", world.getBlockEntity(pos));
            CompoundTag e = new CompoundTag();
            var probe = net.minecraft.world.entity.EntityType.ARMOR_STAND.create(world);
            if (probe != null) {
                probe.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                CompatExtras.entityData(e, world, probe);
                boolean inVillageShop = dev.tcgshop.world.npcshop.NpcShopState.get(world).shopAt(pos) != null;
                check(inVillageShop == e.contains(CompatExtras.KEY), "entityData only inside a village card shop", e);
            }
        } finally {
            world.setBlock(pos, old.isAir() ? Blocks.AIR.defaultBlockState() : old, 3);
        }
    }

    private static void ftb(ServerLevel world, BlockPos base) {
        boolean loaded = Platform.INSTANCE.isModLoaded("ftbchunks");
        boolean present = FtbChunksCompat.present();
        check(present == loaded, "FTB Chunks linked iff loaded", "loaded=" + loaded + " present=" + present);
        check(FtbChunksCompat.canEdit(null, base), "canEdit(null) fails soft", base);
        check(FtbChunksCompat.canEditBox(null, new AABB(base)), "canEditBox(null) fails soft", base);
        if (!present) {
            check(FtbChunksCompat.claimOwner(world, base) == null, "no claim owner without FTB Chunks", base);
        } else {
            UUID owner = FtbChunksCompat.claimOwner(world, base); // 2.1.0: any value is fine, it just must not throw
            TcgShop.LOGGER.info("[selftest] compat_extras: FTB claim owner at base = {}", owner);
        }
    }

    private static void lang() {
        Set<String> en = new TreeSet<>(), es = new TreeSet<>();
        for (String k : EventSchema.langKeys("en_us")) if (k.startsWith("tcgshop.compat.")) en.add(k);
        for (String k : EventSchema.langKeys("es_es")) if (k.startsWith("tcgshop.compat.")) es.add(k);
        Set<String> onlyEn = new TreeSet<>(en), onlyEs = new TreeSet<>(es);
        onlyEn.removeAll(es);
        onlyEs.removeAll(en);
        check(onlyEn.isEmpty() && onlyEs.isEmpty(), "compat lang keys in both languages", "en only " + onlyEn + ", es only " + onlyEs);
        for (String k : KEYS) check(en.contains(k), "lang key", k);
    }
}
