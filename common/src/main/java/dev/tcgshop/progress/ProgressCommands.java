package dev.tcgshop.progress;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.progress.Objectives.Data;
import dev.tcgshop.progress.Objectives.Objective;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.2.0: /tcgshop progress — your chapter, objectives and next objective in chat; "pin &lt;id&gt;" / "unpin".
 * Operators: "/tcgshop progress &lt;player&gt;" (show), "reset &lt;player&gt;", "complete &lt;player&gt; &lt;id&gt;" and
 * "flag &lt;player&gt; &lt;flag&gt;" (testing: run the normal completion flow / record a producer flag).
 */
public final class ProgressCommands {
    private ProgressCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("progress")
                .executes(ctx -> show(ctx.getSource(), ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("pin").then(Commands.argument("id", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Objectives.get().byId().keySet(), b))
                        .executes(ctx -> pin(ctx, StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("unpin").executes(ctx -> pin(ctx, "")))
                .then(Commands.literal("reset").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
                            ProgressState.get(t.server).reset(t.getUUID());
                            ProgressTracker.onLeave(t);
                            ProgressTracker.evaluate(t, true);
                            ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.progress.cmd.reset", t.getDisplayName()), true);
                            return 1;
                        })))
                .then(Commands.literal("complete").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Objectives.get().byId().keySet(), b))
                                        .executes(ctx -> {
                                            ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
                                            String id = StringArgumentType.getString(ctx, "id");
                                            if (!ProgressTracker.forceComplete(t, id)) {
                                                ctx.getSource().sendFailure(Component.translatable("tcgshop.progress.cmd.complete_fail", id));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.progress.cmd.completed", id, t.getDisplayName()), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("flag").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("flag", StringArgumentType.greedyString()).executes(ctx -> {
                                    ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
                                    String flag = StringArgumentType.getString(ctx, "flag").trim();
                                    Progress.mark(t, flag);
                                    ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.progress.cmd.flagged", flag, t.getDisplayName()), true);
                                    return 1;
                                }))))
                .then(Commands.argument("player", EntityArgument.player()).requires(s -> s.hasPermission(2))
                        .executes(ctx -> show(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))));
    }

    private static int pin(CommandContext<CommandSourceStack> ctx, String id) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        boolean ok = ProgressTracker.pin(p, id);
        if (id.isEmpty()) ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.progress.cmd.unpinned").withStyle(ChatFormatting.GRAY), false);
        else if (ok) ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.progress.cmd.pinned", ProgressTracker.title(id)).withStyle(ChatFormatting.AQUA), false);
        else ctx.getSource().sendFailure(Component.translatable("tcgshop.progress.cmd.pin_fail", id));
        return ok || id.isEmpty() ? 1 : 0;
    }

    /** Chat summary of a player's progress. */
    static int show(CommandSourceStack src, ServerPlayer p) {
        Data data = Objectives.get();
        if (!ProgressConfig.INSTANCE.enabled || data.objectives().isEmpty()) {
            src.sendFailure(Component.translatable("tcgshop.progress.cmd.off"));
            return 0;
        }
        ProgressTracker.evaluate(p, false);
        Progress.Snapshot s = Progress.snapshot(p);
        ProgressState.P d = ProgressState.get(p.server).player(p.getUUID());
        Predicate<Objective> skipped = ProgressTracker.skipped(p);
        int n = data.chapterCount();
        boolean self = src.getEntity() == p;
        src.sendSystemMessage(Component.literal("━━ ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.translatable("tcgshop.progress.cmd.header", p.getDisplayName()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append(Component.literal(" ━━").withStyle(ChatFormatting.DARK_GRAY)));
        if (s.chapter() <= n) {
            src.sendSystemMessage(Component.translatable("tcgshop.progress.cmd.chapter", s.chapter(), n,
                    ProgressTracker.chapterName(s.chapter()).withStyle(ChatFormatting.WHITE)).withStyle(ChatFormatting.AQUA));
        } else {
            src.sendSystemMessage(Component.translatable("tcgshop.progress.end.title").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        }
        // 2.3.0: no pace letter grade any more, just the numbers
        src.sendSystemMessage(Component.translatable("tcgshop.progress.cmd.stats2", s.done(), s.total(), Math.round(s.completion() * 100))
                .withStyle(ChatFormatting.GRAY));
        int shown = s.chapter() <= n ? s.chapter() : -1;
        for (Objective o : data.objectives()) {
            boolean sk = skipped.test(o);
            if (shown > 0 ? o.chapter() != shown : !o.optional()) continue;
            if (o.optional() && sk) continue;
            boolean dn = d.done.contains(o.id());
            MutableComponent line = Component.literal(dn ? " ✔ " : sk ? " – " : " • ").withStyle(dn ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY);
            MutableComponent t = ProgressTracker.title(o.id()).withStyle(dn || sk ? ChatFormatting.DARK_GRAY : o.id().equals(s.next()) ? ChatFormatting.YELLOW : ChatFormatting.WHITE);
            line.append(t);
            if (o.optional()) line.append(Component.literal(" ").append(Component.translatable("tcgshop.progress.optional")).withStyle(ChatFormatting.DARK_AQUA));
            if (sk) line.append(Component.literal(" ").append(Component.translatable("tcgshop.progress.skipped." + skipKey(o))).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            else if (!dn) {
                long rew = ProgressConfig.INSTANCE.scaled(o.reward());
                if (rew > 0) line.append(Component.literal("  +" + PriceService.format(rew)).withStyle(ChatFormatting.GOLD));
                if (self && !o.id().equals(d.pinned)) line.append(ProgressTracker.pinButton(o.id()));
            }
            src.sendSystemMessage(line);
        }
        if (!s.next().isEmpty())
            src.sendSystemMessage(Component.translatable("tcgshop.progress.cmd.next", ProgressTracker.title(s.next()).withStyle(ChatFormatting.YELLOW),
                    Component.translatable("tcgshop.progress.obj." + s.next() + ".sub").withStyle(ChatFormatting.GRAY)).withStyle(ChatFormatting.AQUA));
        if (d.owed > 0)
            src.sendSystemMessage(Component.translatable("tcgshop.progress.cmd.owed", PriceService.format(d.owed)).withStyle(ChatFormatting.GOLD));
        return 1;
    }

    /** Lang suffix of the reason an objective is skipped: "rct" (Cobbleverse gyms missing), "mod", "feature". */
    public static String skipKey(Objective o) {
        String n = o.needs();
        if (n.equals("mod:rctmod")) return "rct";
        if (n.startsWith("mod:")) return "mod";
        return "feature";
    }

}
