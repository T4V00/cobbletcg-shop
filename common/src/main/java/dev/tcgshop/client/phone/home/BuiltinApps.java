package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.TcgBlocks;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 2.0.0: the phone's own apps, registered first and in the pre-2.0 order (that order builds a fresh home layout). They
 * have no panel / tap (2.4.0: except the Calls and Info hubs): PhoneScreen opens them itself. Their icons, glyphs and badges are the ones the old fixed list
 * drew.
 */
public final class BuiltinApps {
    private BuiltinApps() {}

    public static final List<String> KEYS = List.of("market", "prices", "shop", "collection", "messages", "stats", "loans", "ranking",
            "tourney", "empire", "park", "gyms", "titles", "grade", "league", "advancements", "sell", "displays", "friends",
            "calls", "info", "upgrades", "settings"); // 2.4.0: + calls and info (hubs), - furniture and furncall
    private static final Set<String> SET = Set.copyOf(KEYS);
    private static boolean done;

    public static boolean isBuiltin(String key) { return SET.contains(key); }

    /** Idempotent (PhoneHome.init, and PhoneScreen as a safety net). */
    public static synchronized void register() {
        if (done) return;
        done = true;
        reg(AppDef.builder("market", 0xFFD39B1A).icon(() -> {
            List<Catalog.CardSet> s = Catalog.sets();
            return BoosterBox.of(s.isEmpty() ? "mew151" : s.get(0).id());
        }));
        reg(AppDef.builder("prices", 0xFF2E9C5A).glyph("chart"));
        reg(AppDef.builder("shop", 0xFF2F6FB0).icon(() -> new ItemStack(TcgBlocks.CASH_REGISTER_ITEM)));
        reg(AppDef.builder("collection", 0xFFB3262E).icon(() -> new ItemStack(TcgItems.GENERAL_BINDER)));
        reg(AppDef.builder("messages", 0xFF2E8BE8).glyph("messages").badge(PhoneAppsClient::unread));
        reg(AppDef.builder("stats", 0xFF7C4DFF).glyph("stats"));
        reg(AppDef.builder("loans", 0xFFB8860B).glyph("loans").badge(() -> PhoneAppsClient.pendingOffer() || loanDue() ? 1 : 0));
        reg(AppDef.builder("ranking", 0xFFD4A017).glyph("ranking"));
        reg(AppDef.builder("tourney", 0xFFE0A030).icon(() -> new ItemStack(Items.GOLDEN_SWORD)));
        reg(AppDef.builder("empire", dev.tcgshop.lategame.empire.client.EmpireApp.COLOR).glyph("empire"));
        reg(AppDef.builder("park", dev.tcgshop.lategame.park.client.ParkApp.COLOR)
                .icon(() -> new ItemStack(dev.tcgshop.lategame.park.ParkBlocks.ITEMS.get(dev.tcgshop.lategame.park.ParkKind.WHEEL))));
        reg(AppDef.builder("gyms", dev.tcgshop.world.gym.client.GymsApp.COLOR).icon(() -> new ItemStack(dev.tcgshop.world.gym.GymItems.BADGE_CASE)));
        reg(AppDef.builder("titles", 0xFF8E44AD).icon(() -> new ItemStack(Items.NAME_TAG)));
        reg(AppDef.builder("grade", 0xFF1E8FA8).glyph("grade").badge(dev.tcgshop.client.ClientGrading::readyCount));
        reg(AppDef.builder("league", 0xFFC62828).icon(() -> new ItemStack(TcgBlocks.PLAY_TABLE_ITEM)));
        reg(AppDef.builder("advancements", 0xFFE07A1F).icon(() -> new ItemStack(Items.NETHER_STAR)));
        reg(AppDef.builder("sell", 0xFFD9472B).icon(() -> new ItemStack(Items.GOLD_INGOT)));
        reg(AppDef.builder("displays", 0xFF5C6BC0).icon(() -> new ItemStack(TcgBlocks.DISPLAY_CASE_ITEM)));
        reg(AppDef.builder("friends", 0xFF26A69A).icon(() -> new ItemStack(Items.PLAYER_HEAD)));
        // 2.4.0: hubs: every call in one app (contacts, recents, silent mode), every information app as a tile
        reg(AppDef.builder("calls", 0xFF2FA85A).glyph("phone").badge(dev.tcgshop.client.calls.ClientCallLog::unseen)
                .panel(dev.tcgshop.client.calls.CallsApp::new));
        reg(AppDef.builder("info", 0xFF2D7DD2).glyph("info").panel(InfoApp::new));
        reg(AppDef.builder("upgrades", 0xFFB3262E).icon(() -> new ItemStack(TcgItems.TCG_PHONE)));
        reg(AppDef.builder("settings", 0xFF607D8B).icon(() -> new ItemStack(Items.COMPARATOR)));
        // art: the official art settings (MasterBall Traders API, opt-in per set download). Not a built-in key (PhoneScreen
        // does not handle it): a registered app whose tap opens the API's screen, returning to the phone.
        reg(AppDef.builder("art", 0xFF3F7FBF).icon(() -> new ItemStack(Items.PAINTING)).tap(() -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            mc.setScreen(dev.masterball.api.client.images.OfficialArt.settingsScreen(mc.screen));
        }));
    }

    private static void reg(AppDef.Builder b) {
        PhoneAppRegistry.register(b.build());
    }

    /** 1.0: is the active loan due today or late? (badge on the Loans app). */
    private static boolean loanDue() {
        if (!PhoneAppsClient.hasLoan()) return false;
        return PhoneAppsClient.loan().getLong("due") <= PhoneAppsClient.loans.getLong("day");
    }
}
