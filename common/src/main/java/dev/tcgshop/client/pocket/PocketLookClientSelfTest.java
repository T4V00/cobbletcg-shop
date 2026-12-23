package dev.tcgshop.client.pocket;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.client.PackDrawers;
import dev.masterball.api.client.PocketLook;
import dev.masterball.api.client.art.EnergyGlyphs;
import dev.masterball.api.client.art.EnergyPackArt;
import dev.masterball.api.client.art.PocketPackArt;
import dev.masterball.api.client.images.ImageResourcePack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 2.2.0 (pocketlook): the client half of selftest "pocket_look" (called reflectively by {@link PocketLookSelfTest} on a
 * client or integrated server only). Pure checks on generated images and helpers; nothing is drawn on screen.
 */
public final class PocketLookClientSelfTest {
    private PocketLookClientSelfTest() {}

    public static String run() {
        StringBuilder out = new StringBuilder();
        // PocketLook = catalog, for every set (and the texture-path helper)
        int n = 0;
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            if (PocketLook.isPocketSet(s.id()) != s.pocket()) throw new IllegalStateException("pocket_look: PocketLook.isPocketSet(" + s.id() + ")");
            net.minecraft.resources.ResourceLocation pack = CardInfo.sealedOf(s.id());
            if (pack != null && PocketLook.isPocketTexture(CardInfo.packTexture(pack)) != s.pocket())
                throw new IllegalStateException("pocket_look: isPocketTexture(" + s.id() + ")");
            n++;
        }
        if (PocketLook.isPocketSet("no_such_set") || PocketLook.isPocketTexture(CardInfo.packTexture(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("minecraft", "stone"))))
            throw new IllegalStateException("pocket_look: unknown ids must not be Pocket");
        out.append("look=").append(n);

        // Energy sets + routing
        if (!EnergyPackArt.isEnergySet("sve") || !EnergyPackArt.isEnergySet("mee")) throw new IllegalStateException("pocket_look: sve/mee not energy sets");
        CardCatalog.SetInfo plain = null;
        for (CardCatalog.SetInfo s : CardCatalog.sets())
            if (!s.pocket() && !EnergyPackArt.isEnergySet(s.id()) && s.products().contains("booster_pack")) { plain = s; break; }
        if (plain == null) throw new IllegalStateException("pocket_look: no ordinary set");
        if (ImageResourcePack.generatedKind("sve/sealed_sve.png") != ImageResourcePack.GEN_ENERGY
                || ImageResourcePack.generatedKind("mee/riped_mee.png") != ImageResourcePack.GEN_ENERGY
                || ImageResourcePack.generatedKind(plain.id() + "/sealed_" + plain.pack() + ".png") != ImageResourcePack.GEN_NONE
                || ImageResourcePack.generatedKind("sve/whatever.png") != ImageResourcePack.GEN_NONE)
            throw new IllegalStateException("pocket_look: image pack routing of generated packs");
        out.append(" routing=ok");

        // the Energy pack picture: size, no hole inside the pack, the 8 emblem colours
        try (NativeImage img = EnergyPackArt.render("sve")) {
            if (img.getWidth() != 288 || img.getHeight() != 512) throw new IllegalStateException("pocket_look: energy pack is " + img.getWidth() + "x" + img.getHeight());
            for (int y = EnergyPackArt.TOOTH; y < img.getHeight() - EnergyPackArt.TOOTH; y++)
                for (int x = 0; x < img.getWidth(); x++)
                    if ((img.getPixelRGBA(x, y) >>> 24) != 0xFF) throw new IllegalStateException("pocket_look: energy pack hole at " + x + "," + y);
            for (int i = 0; i < EnergyGlyphs.BASIC.length; i++) {
                char type = EnergyGlyphs.BASIC[i];
                float[] c = EnergyPackArt.emblemCenter(i);
                float[] p = EnergyGlyphs.probe(c[0], c[1], EnergyPackArt.EMBLEM_R);
                int abgr = img.getPixelRGBA(Math.round(p[0]), Math.round(p[1]));
                int r = abgr & 0xFF, g = (abgr >> 8) & 0xFF, b = (abgr >> 16) & 0xFF;
                int want = EnergyGlyphs.color(type);
                float[] got = hsv(r, g, b), exp = hsv((want >> 16) & 0xFF, (want >> 8) & 0xFF, want & 0xFF);
                boolean ok;
                if (type == 'D') ok = got[2] < 0.45f && got[1] < 0.35f;          // dark grey
                else if (type == 'M') ok = got[1] < 0.3f && got[2] > 0.3f;       // silver
                else ok = hueDist(got[0], exp[0]) < 30f && got[1] > 0.3f;
                if (!ok) throw new IllegalStateException(String.format("pocket_look: emblem %c colour #%02X%02X%02X", type, r, g, b));
            }
        }
        if (EnergyPackArt.png("mee", true).length < 100) throw new IllegalStateException("pocket_look: mee torn PNG empty");
        out.append(" energy=8/8");

        // the Pocket wrapper: transparent sides, opaque body
        String pocketSet = null;
        for (CardCatalog.SetInfo s : CardCatalog.sets()) if (s.pocket()) { pocketSet = s.id(); break; }
        if (pocketSet != null) {
            try (NativeImage img = PocketPackArt.render(pocketSet)) {
                if ((img.getPixelRGBA(4, 256) >>> 24) != 0 || (img.getPixelRGBA(144, 256) >>> 24) != 0xFF)
                    throw new IllegalStateException("pocket_look: Pocket wrapper body/sides wrong");
            }
            out.append(" pocketPack=ok");
        }

        // PackDrawers: a throwing drawer is caught, reported as "not drawn" and disabled
        String key = "tcgshop:selftest_throwing";
        try {
            PackDrawers.register(key, (stack, packId, set, tier, ctx, pose, buffers, light, overlay) -> {
                throw new IllegalStateException("selftest drawer");
            });
            net.minecraft.resources.ResourceLocation packId = CardInfo.sealedOf(plain.id());
            boolean drawn = PackDrawers.tryDraw(ItemStack.EMPTY, packId, plain.id(), 0, ItemDisplayContext.GUI, new PoseStack(), rt -> null, 0xF000F0, 0);
            if (drawn || !PackDrawers.isDisabled(key)) throw new IllegalStateException("pocket_look: throwing drawer not contained");
        } finally {
            PackDrawers.unregister(key);
        }
        out.append(" drawers=ok");
        return out.toString();
    }

    /** {hue 0..360, saturation 0..1, value 0..1}. */
    static float[] hsv(int r, int g, int b) {
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min, h;
        if (d == 0) h = 0;
        else if (max == r) h = 60f * (((g - b) / d) % 6f);
        else if (max == g) h = 60f * ((b - r) / d + 2f);
        else h = 60f * ((r - g) / d + 4f);
        if (h < 0) h += 360f;
        return new float[]{h, max == 0 ? 0 : d / max, max / 255f};
    }

    private static float hueDist(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180 ? 360 - d : d;
    }
}
