package dev.tcgshop.client.calls;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.Reader;
import java.util.Locale;
import java.util.Optional;

/**
 * 2.2.0: the client copy of the call dialogue (scripts.json + qa.json), read through the resource manager so resource
 * packs can rewrite the professors' lines; falls back to the jar copy. Also turns arg tokens and server args into
 * components.
 */
public final class ClientDialog {
    private ClientDialog() {}

    private static CallDialog.Data data = CallDialog.Data.EMPTY;

    public static CallDialog.Data data() {
        if (data == CallDialog.Data.EMPTY) {
            try {
                data = CallDialog.loadBuiltin();
            } catch (Exception e) {
                TcgShop.LOGGER.warn("[calls] dialogue files missing: {}", e.toString());
            }
        }
        return data;
    }

    /** Resource reload (startup, F3+T, language change). */
    public static void reload(ResourceManager rm) {
        try {
            JsonObject s = read(rm, "calls/scripts.json"), q = read(rm, "calls/qa.json");
            data = s != null && q != null ? CallDialog.parse(s, q) : CallDialog.loadBuiltin();
        } catch (Exception e) {
            TcgShop.LOGGER.warn("[calls] could not read the call dialogue (using the built-in copy): {}", e.toString());
            try {
                data = CallDialog.loadBuiltin();
            } catch (Exception ignored) {
                data = CallDialog.Data.EMPTY;
            }
        }
    }

    private static JsonObject read(ResourceManager rm, String path) throws Exception {
        Optional<Resource> r = rm.getResource(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path));
        if (r.isEmpty()) return null;
        try (Reader rd = r.get().openAsReader()) {
            return JsonParser.parseReader(rd).getAsJsonObject();
        }
    }

    // ------------------------------------------------------------------ args

    /** A server arg: a translation key is translated, a format id ("pocket") is named, anything else is shown as is. */
    public static Component serverArg(String a) {
        if (a == null || a.isEmpty()) return Component.empty();
        if (I18n.exists(a)) return Component.translatable(a);
        String fmt = "tcgshop.call.format." + a.toLowerCase(Locale.ROOT);
        if (I18n.exists(fmt)) return Component.translatable(fmt);
        return Component.literal(a);
    }

    public static Object[] serverArgs(String[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) out[i] = serverArg(args[i]);
        return out;
    }

    /** A dialogue token ({@link CallDialog#TOKENS}) filled from the call context. */
    public static Component token(String tok, CompoundTag ctx) {
        String next = ctx.getString("next");
        return switch (tok) {
            case "next_title" -> objective(next, "title");
            case "next_sub" -> objective(next, "sub");
            case "next_desc" -> objective(next, "desc");
            case "region" -> region(ctx.getString("region"));
            case "prof" -> Component.translatable("tcgshop.prof." + ctx.getString("prof"));
            case "name" -> Component.literal(ctx.getString("name"));
            case "pct" -> Component.translatable("tcgshop.call.pct", Math.round(ctx.getDouble("pct") * 100));
            case "money" -> Component.literal(ctx.getLong("money") < 0 ? "-" : PriceService.format(ctx.getLong("money")));
            case "shop" -> ctx.getString("shop").isEmpty() ? Component.translatable("tcgshop.call.none")
                    : Component.translatable("tcgshop.shop.tier." + ctx.getString("shop"));
            case "ch_name" -> {
                String k = "tcgshop.progress.ch." + Math.max(1, Math.min(6, ctx.getInt("ch")));
                yield I18n.exists(k) ? Component.translatable(k) : Component.literal(String.valueOf(ctx.getInt("ch")));
            }
            case "left" -> Component.literal(String.valueOf(Math.max(0, ctx.getInt("total") - ctx.getInt("done"))));
            default -> Component.literal(ctx.contains(tok) ? ctx.get(tok).getAsString() : "?");
        };
    }

    public static Object[] tokens(java.util.List<String> toks, CompoundTag ctx) {
        Object[] out = new Object[toks.size()];
        for (int i = 0; i < out.length; i++) out[i] = token(toks.get(i), ctx);
        return out;
    }

    public static Component region(String r) {
        if (r == null || r.isEmpty()) r = "kanto";
        String k = "tcgshop.call.region." + r;
        return I18n.exists(k) ? Component.translatable(k) : Component.literal(r);
    }

    /** The progress part's objective text (tcgshop.progress.obj.<id>.<part>); a readable id if the key is missing. */
    public static Component objective(String id, String part) {
        if (id == null || id.isEmpty()) return Component.translatable("tcgshop.call.none");
        String k = "tcgshop.progress.obj." + id + "." + part;
        if (I18n.exists(k)) return Component.translatable(k);
        if (!"title".equals(part)) return Component.empty();
        String s = id.replace('_', ' ');
        return Component.literal(s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1));
    }
}
