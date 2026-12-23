package dev.tcgshop.lategame.staff.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.staff.DroneEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 1.3 (C4b item 50) the delivery drone: an original quadcopter model built here (body with a glass dome and gold trim,
 * four arms with motor pods and spinning two-blade rotors, landing skids, front lights and, on the way out, a parcel
 * hanging under it). Texture: textures/entity/delivery_drone.png, painted by tools/gen_staff_14_assets.py with the UV
 * layout of the boxes below (64 x 32).
 */
public class DroneRenderer extends EntityRenderer<DroneEntity> {
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/entity/delivery_drone.png");
    private final ModelPart root, parcel;
    private final ModelPart[] rotors = new ModelPart[4];

    public DroneRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.3f;
        shadowStrength = 0.5f;
        root = layer().bakeRoot();
        parcel = root.getChild("parcel");
        for (int i = 0; i < 4; i++) rotors[i] = root.getChild("rotor" + i);
    }

    /** Model in pixels, y down (as vanilla models): body at the origin, rotors above, parcel below. */
    static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition r = mesh.getRoot();
        r.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3, -1.5f, -3, 6, 3, 6)            // hull
                .texOffs(0, 9).addBox(-2, -3, -2, 4, 2, 4)               // glass dome
                .texOffs(56, 0).addBox(-1.5f, -0.5f, -3.6f, 1, 1, 1)     // left front light
                .texOffs(56, 0).addBox(0.5f, -0.5f, -3.6f, 1, 1, 1)      // right front light
                .texOffs(24, 10).addBox(-3.2f, 1.5f, -3.5f, 1, 1, 7)     // left skid
                .texOffs(24, 10).addBox(2.2f, 1.5f, -3.5f, 1, 1, 7),     // right skid
                PartPose.ZERO);
        for (int i = 0; i < 4; i++) {
            float a = (float) (Math.PI / 4 + i * Math.PI / 2);
            r.addOrReplaceChild("arm" + i, CubeListBuilder.create()
                    .texOffs(24, 0).addBox(-0.5f, -0.5f, 2.5f, 1, 1, 6), PartPose.rotation(0, a, 0));
            float px = Mth.sin(a) * 8.5f, pz = Mth.cos(a) * 8.5f;
            r.addOrReplaceChild("pod" + i, CubeListBuilder.create()
                    .texOffs(40, 0).addBox(-1, -1.5f, -1, 2, 2, 2), PartPose.offset(px, 0, pz));
            r.addOrReplaceChild("rotor" + i, CubeListBuilder.create()
                    .texOffs(40, 8).addBox(-3.5f, -0.1f, -0.5f, 7, 0.2f, 1)
                    .texOffs(40, 12).addBox(-0.5f, -0.1f, -3.5f, 1, 0.2f, 7), PartPose.offset(px, -1.8f, pz));
        }
        r.addOrReplaceChild("parcel", CubeListBuilder.create()
                .texOffs(0, 20).addBox(-2, 3.2f, -2, 4, 4, 4)            // parcel
                .texOffs(16, 20).addBox(-0.25f, 1.5f, -0.25f, 0.5f, 1.7f, 0.5f), PartPose.ZERO); // hook
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void render(DroneEntity e, float yaw, float pt, PoseStack m, MultiBufferSource buf, int light) {
        float t = e.tickCount + pt;
        for (int i = 0; i < 4; i++) rotors[i].yRot = t * 1.6f * (i % 2 == 0 ? 1 : -1);
        parcel.visible = e.carrying();
        m.pushPose();
        m.translate(0, 0.32, 0);
        m.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        m.mulPose(Axis.XP.rotationDegrees(-8)); // leans into the flight
        m.scale(-1, -1, 1);
        VertexConsumer vc = buf.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(TEX));
        root.render(m, vc, light, OverlayTexture.NO_OVERLAY);
        m.popPose();
        super.render(e, yaw, pt, m, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(DroneEntity e) {
        return TEX;
    }
}
