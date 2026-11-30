package dev.tcgshop.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.shop.CleaningRobot;
import dev.tcgshop.shop.CleaningRobotBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.5 (F2) client side of the cleaning robot: with the Manager Goggles on, a floating label above the robot shows its
 * countdown to the next cleaning (or why it is idle), and the goggles panel of the shop shows the same line
 * ({@link #hudLine}, called from ShopClient). The countdown runs locally from the time left the server last sent.
 */
public final class CleaningRobotClient {
    private CleaningRobotClient() {}

    /** From ShopClient.init. */
    public static void init() {
        ClientPlatform.INSTANCE.blockEntityRenderer(CleaningRobot.BE, Renderer::new);
        ClientPlatform.INSTANCE.blockRenderType(RenderType.cutout(), CleaningRobot.BLOCK);
        ClientEvents.DISCONNECT.register(client -> client.execute(CleaningRobot::clearClient));
    }

    /** The status line of a robot (countdown, working, or why it is idle). */
    public static Component line(CleaningRobotBlock.RobotEntity be) {
        return switch (be.clientState()) {
            case CleaningRobot.STATE_WORKING -> Component.translatable("tcgshop.robot.label_working").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
            case CleaningRobot.STATE_NO_SHOP -> Component.translatable("tcgshop.robot.label_no_shop").withStyle(ChatFormatting.RED);
            case CleaningRobot.STATE_SPARE -> Component.translatable("tcgshop.robot.label_spare").withStyle(ChatFormatting.YELLOW);
            case CleaningRobot.STATE_DORMANT -> Component.translatable("tcgshop.robot.label_dormant").withStyle(ChatFormatting.YELLOW);
            default -> Component.translatable("tcgshop.robot.label_next", CleaningRobot.clock(be.clientLeft())).withStyle(ChatFormatting.AQUA);
        };
    }

    /** Goggles panel: the line of the working robot loaded inside that shop box (a working one first), or null. */
    @Nullable
    public static Component hudLine(AABB shop) {
        Minecraft mc = Minecraft.getInstance();
        CleaningRobotBlock.RobotEntity best = null;
        for (CleaningRobotBlock.RobotEntity be : CleaningRobot.clientRobots(mc.level)) {
            if (be.getLevel() != mc.level || !shop.contains(be.getBlockPos().getCenter())) continue;
            int s = be.clientState();
            if (best == null || rank(s) < rank(best.clientState())) best = be;
        }
        return best == null ? null : Component.translatable("tcgshop.robot.hud", line(best));
    }

    private static int rank(int state) {
        return switch (state) {
            case CleaningRobot.STATE_WORKING -> 0;
            case CleaningRobot.STATE_READY -> 1;
            default -> 2;
        };
    }

    /** The floating label (goggles only, within 16 blocks). */
    public static class Renderer implements BlockEntityRenderer<CleaningRobotBlock.RobotEntity> {
        public Renderer(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(CleaningRobotBlock.RobotEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || !dev.tcgshop.client.ShopClient.goggles()) return; // 1.4.0 (O): checked once per tick
            if (mc.player.distanceToSqr(be.getBlockPos().getCenter()) > 16 * 16) return;
            if (!ClientCull.visible(be, Renderer::cullBox)) return; // 1.4.0 (O): label off screen
            Font font = mc.font;
            Component title = Component.translatable("block.tcgshop.cleaning_robot").withStyle(ChatFormatting.WHITE);
            Component status = line(be);
            m.pushPose();
            m.translate(0.5, 1.45, 0.5);
            m.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            m.scale(0.022f, -0.022f, 0.022f);
            int bg = (int) (mc.options.getBackgroundOpacity(0.25f) * 255f) << 24;
            font.drawInBatch(title, -font.width(title) / 2f, -11, 0xFFFFFFFF, false, m.last().pose(), vcp, Font.DisplayMode.NORMAL, bg, 0xF000F0);
            font.drawInBatch(status, -font.width(status) / 2f, 0, 0xFFFFFFFF, false, m.last().pose(), vcp, Font.DisplayMode.NORMAL, bg, 0xF000F0);
            m.popPose();
        }

        @Override
        public boolean shouldRenderOffScreen(CleaningRobotBlock.RobotEntity be) { return true; }

        /** NeoForge per-renderer frustum box (IBlockEntityRendererExtension#getRenderBoundingBox); unused on Fabric. */
        public AABB getRenderBoundingBox(CleaningRobotBlock.RobotEntity be) {
            return cullBox(be);
        }

        /** The robot and its two-line label (1.45 above it, up to a block wide). */
        private static AABB cullBox(CleaningRobotBlock.RobotEntity be) {
            return new AABB(be.getBlockPos()).expandTowards(0, 2, 0).inflate(1);
        }
    }
}
