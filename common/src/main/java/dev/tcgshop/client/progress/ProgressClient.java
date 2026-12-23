package dev.tcgshop.client.progress;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.progress.Objectives;
import dev.tcgshop.progress.ProgressConfig;
import dev.tcgshop.progress.ProgressPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 2.2.0: client wiring of the progression: the Sync receiver (HUD data + completion toasts), the objectives HUD, the
 * details key (unbound by default) and the first sync request after joining.
 */
public final class ProgressClient {
    private ProgressClient() {}

    /** Ticks until the next sync request while no data arrived yet (-1 = none pending) and requests left. */
    private static int requestIn = -1, requestsLeft;

    public static void init() {
        ProgressKeys.init();
        ProgressConfig.load(); // the HUD fields (each side reads its own copy of the file)
        ClientPlatform.INSTANCE.receive(ProgressPayloads.Sync.ID, p -> Minecraft.getInstance().execute(() -> onSync(p.data())));
        ClientEvents.HUD.register(ProgressHud::render);
        ClientEvents.TICK_END.register(ProgressClient::tick);
        ClientEvents.JOIN.register(mc -> {
            ClientProgress.reset();
            ProgressHud.reset();
            requestIn = 40;
            requestsLeft = 5;
        });
        ClientEvents.DISCONNECT.register(mc -> {
            ClientProgress.reset();
            ProgressHud.reset();
            requestIn = -1;
        });
    }

    private static void tick(Minecraft mc) {
        while (ProgressKeys.DETAILS.consumeClick()) {
            if (mc.screen == null && ClientProgress.current().known()) ProgressHud.toggleDetails();
        }
        while (ProgressKeys.MOVE.consumeClick()) { // 2.2.1
            if (mc.screen == null && mc.player != null) mc.setScreen(new HudEditScreen(null));
        }
        ProgressHud.tickDetails();
        if (requestIn >= 0 && mc.player != null) {
            if (ClientProgress.current().known()) {
                requestIn = -1;
            } else if (requestIn-- == 0) {
                requestSync();
                requestIn = --requestsLeft > 0 ? 100 : -1;
            }
        }
    }

    /** Asks the server for a fresh Sync. */
    public static void requestSync() {
        if (!ClientPlatform.INSTANCE.canSend(ProgressPayloads.Act.ID)) return;
        CompoundTag t = new CompoundTag();
        t.putString("a", "sync");
        ClientPlatform.INSTANCE.send(new ProgressPayloads.Act(t));
    }

    /** Pins an objective ("" = back to automatic). */
    public static void pin(String id) {
        if (!ClientPlatform.INSTANCE.canSend(ProgressPayloads.Act.ID)) return;
        CompoundTag t = new CompoundTag();
        t.putString("a", "pin");
        t.putString("id", id == null ? "" : id);
        ClientPlatform.INSTANCE.send(new ProgressPayloads.Act(t));
    }

    private static void onSync(CompoundTag t) {
        ClientProgress.View v = ClientProgress.apply(t);
        ProgressHud.invalidate();
        if (v.off()) return;
        Objectives.Data data = Objectives.get();
        Minecraft mc = Minecraft.getInstance();
        // 2.2.0: objective toasts first (in completion order)
        net.minecraft.nbt.ListTag more = t.getList("toastMore", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < more.size(); i++) objectiveToast(mc, data, more.getCompound(i).getString("id"), more.getCompound(i).getLong("rew"));
        objectiveToast(mc, data, t.getString("toast"), t.getLong("toastRew"));
        // then the chapter / end goal toast
        int ch = t.getInt("toastCh");
        if (ch > 0) {
            boolean end = ch > data.chapterCount();
            Objectives.Chapter c = end ? null : data.chapter(ch);
            Component title = end ? Component.translatable("tcgshop.progress.end.title")
                    : Component.translatable("tcgshop.progress.toast.chapter_title", ch, Component.translatable(ClientProgress.chapterKey(ch)));
            mc.getToasts().addToast(new ProgressToast(end ? ProgressToast.Kind.END : ProgressToast.Kind.CHAPTER,
                    stack(end ? data.endGoal().icon() : c == null ? "" : c.icon()), title, end ? v.endReward() : 0, c == null ? 0xFFFFD34D : c.color()));
        }
    }

    private static void objectiveToast(Minecraft mc, Objectives.Data data, String id, long reward) {
        Objectives.Objective o = data.find(id);
        if (o == null) return;
        Objectives.Chapter c = data.chapter(o.chapter());
        mc.getToasts().addToast(new ProgressToast(ProgressToast.Kind.OBJECTIVE, stack(o.icon()),
                Component.translatable(ClientProgress.titleKey(id)), reward, c == null ? 0xFFFFD34D : c.color()));
    }

    private static ItemStack stack(String id) {
        ResourceLocation rl = id == null || id.isEmpty() ? null : ResourceLocation.tryParse(id);
        Item it = rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
        return new ItemStack(it == Items.AIR ? Items.PAPER : it);
    }
}
