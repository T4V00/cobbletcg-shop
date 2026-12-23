package dev.tcgshop.lategame.halloffame.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.halloffame.HofStatueBlock;
import dev.tcgshop.lategame.halloffame.HofStatueBlockEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/**
 * 1.3 (C4a item 18) draws the owner of a Hall of Fame statue standing on its plinth: a player model (wide or slim
 * arms, as the skin says) in one of three poses, with the owner's skin in natural colours, tinted gold or bronze, or in
 * plain carved marble (textures/entity/hof_marble.png from tools/gen_peak_14_assets.py), and the owner's name on the
 * plinth's front plaque. The skin comes from the tab list when the owner is there; otherwise the profile is looked up
 * once by UUID (the vanilla skull lookup) and the default skin is used until it arrives.
 */
public class HofStatueRenderer implements BlockEntityRenderer<HofStatueBlockEntity> {
    private static final ResourceLocation MARBLE = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/entity/hof_marble.png");
    /** ARGB tint of each finish (marble uses its own texture untinted). */
    private static final int[] TINT = {0xFFFFFFFF, 0xFFF2C24E, 0xFFC0804A, 0xFFFFFFFF};
    private static final float SCALE = 1.1f, PLINTH = 12f / 16f;
    private static final Map<UUID, GameProfile> PROFILES = new HashMap<>();
    private static final java.util.Set<UUID> ASKED = new java.util.HashSet<>();

    private final PlayerModel<LivingEntity> wide, slim;
    private final Font font;

    public HofStatueRenderer(BlockEntityRendererProvider.Context ctx) {
        wide = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        font = ctx.getFont();
    }

    @Override
    public boolean shouldRenderOffScreen(HofStatueBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    static PlayerSkin skin(UUID id) {
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        PlayerInfo info = conn == null ? null : conn.getPlayerInfo(id);
        if (info != null) return info.getSkin();
        GameProfile gp = PROFILES.get(id);
        if (gp == null && ASKED.add(id)) {
            try {
                SkullBlockEntity.fetchGameProfile(id).thenAccept((Optional<GameProfile> o) -> o.ifPresent(p -> Minecraft.getInstance().execute(() -> PROFILES.put(id, p))));
            } catch (Exception ignored) { // no profile service (offline dev run): the default skin stays
            }
        }
        return gp != null ? Minecraft.getInstance().getSkinManager().getInsecureSkin(gp) : DefaultPlayerSkin.get(id);
    }

    @Override
    public void render(HofStatueBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        UUID owner = be.owner();
        if (owner == null) return;
        Direction facing = be.getBlockState().hasProperty(HofStatueBlock.FACING) ? be.getBlockState().getValue(HofStatueBlock.FACING) : Direction.NORTH;
        float rot = switch (facing) {
            case SOUTH -> 180;
            case WEST -> 90;
            case EAST -> -90;
            default -> 0;
        };
        PlayerSkin skin = skin(owner); // (asks for the profile once even off screen, as before)
        if (!dev.tcgshop.client.render.ClientCull.visible(be, HofStatueRenderer::cullBox)) return; // 1.4.0 (O): off screen
        int finish = be.finish();
        PlayerModel<LivingEntity> model = finish != 3 && skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        pose(model, be.pose());
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), 6), LightTexture.sky(light));
        m.pushPose();
        m.translate(0.5, PLINTH, 0.5);
        m.mulPose(Axis.YP.rotationDegrees(rot));
        m.pushPose();
        m.scale(-SCALE, -SCALE, SCALE);
        m.translate(0, -1.501, 0);
        ResourceLocation tex = finish == 3 ? MARBLE : skin.texture();
        model.renderToBuffer(m, vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(tex)), lit, overlay, TINT[Math.floorMod(finish, TINT.length)]);
        m.popPose();
        // name on the plaque of the plinth's front (north before rotation)
        String name = be.ownerName();
        if (!name.isEmpty()) {
            m.pushPose();
            m.translate(0, 5.5f / 16f - PLINTH, -7.55f / 16f); // the plaque's centre (5.5 px above the ground), just in front of its face
            float s = 0.0115f;
            m.scale(-s, -s, s); // font x to the viewer's right, y down, facing north (the plinth's front)
            int w = font.width(name);
            float fit = Math.min(1f, 70f / Math.max(1, w));
            m.scale(fit, fit, 1);
            font.drawInBatch(name, -w / 2f, -4, 0xFF3A2808, false, m.last().pose(), vcp, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
            m.popPose();
        }
        m.popPose();
    }

    /** NeoForge per-renderer frustum box (IBlockEntityRendererExtension#getRenderBoundingBox); unused on Fabric. */
    public net.minecraft.world.phys.AABB getRenderBoundingBox(HofStatueBlockEntity be) {
        return cullBox(be);
    }

    /** 1.4.0 (O): the plinth, the statue (about 2 blocks tall above it, arms raised) and the plaque. */
    private static net.minecraft.world.phys.AABB cullBox(HofStatueBlockEntity be) {
        return new net.minecraft.world.phys.AABB(be.getBlockPos()).expandTowards(0, 3, 0).inflate(1);
    }

    /** 0 victory (right fist up), 1 proud (hands on the hips), 2 presenting (right hand forward). */
    private static void pose(PlayerModel<LivingEntity> md, int pose) {
        md.setAllVisible(true);
        md.head.setRotation(0, 0, 0);
        md.hat.setRotation(0, 0, 0);
        md.body.setRotation(0, 0, 0);
        md.rightLeg.setRotation(0, 0, 0);
        md.leftLeg.setRotation(0, 0, 0);
        md.rightArm.setRotation(0, 0, 0);
        md.leftArm.setRotation(0, 0, 0);
        switch (pose) {
            case 0 -> {
                md.rightArm.setRotation((float) Math.toRadians(-170), 0, (float) Math.toRadians(-12));
                md.leftArm.setRotation((float) Math.toRadians(8), 0, (float) Math.toRadians(-8));
                md.head.setRotation((float) Math.toRadians(-14), 0, 0);
                md.rightLeg.setRotation((float) Math.toRadians(-4), 0, (float) Math.toRadians(4));
                md.leftLeg.setRotation((float) Math.toRadians(4), 0, (float) Math.toRadians(-4));
            }
            case 1 -> {
                md.rightArm.setRotation((float) Math.toRadians(-18), (float) Math.toRadians(-30), (float) Math.toRadians(38));
                md.leftArm.setRotation((float) Math.toRadians(-18), (float) Math.toRadians(30), (float) Math.toRadians(-38));
                md.head.setRotation((float) Math.toRadians(-8), (float) Math.toRadians(12), 0);
                md.rightLeg.setRotation(0, 0, (float) Math.toRadians(5));
                md.leftLeg.setRotation(0, 0, (float) Math.toRadians(-5));
            }
            default -> {
                md.rightArm.setRotation((float) Math.toRadians(-80), (float) Math.toRadians(-14), 0);
                md.leftArm.setRotation((float) Math.toRadians(-6), 0, (float) Math.toRadians(-6));
                md.head.setRotation((float) Math.toRadians(6), (float) Math.toRadians(-10), 0);
                md.rightLeg.setRotation((float) Math.toRadians(-10), 0, 0);
                md.leftLeg.setRotation((float) Math.toRadians(8), 0, 0);
            }
        }
        md.hat.copyFrom(md.head);
        md.jacket.copyFrom(md.body);
        md.rightSleeve.copyFrom(md.rightArm);
        md.leftSleeve.copyFrom(md.leftArm);
        md.rightPants.copyFrom(md.rightLeg);
        md.leftPants.copyFrom(md.leftLeg);
    }
}
