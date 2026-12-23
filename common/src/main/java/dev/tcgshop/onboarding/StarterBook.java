package dev.tcgshop.onboarding;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

/**
 * 2.1.1: the "Getting Started" signed book. Given once to new players at first join, together with the starter General
 * Binder ({@link Onboarding#onJoin}); anyone can get a fresh copy with {@code /tcgshop guide}. The text is English for
 * every player on purpose (literal components, never translated), as the user asked. Pages are kept short so each fits
 * a vanilla book page (114 px wide, 14 lines): checked by the "starter_book" selftest with a vanilla font width estimate.
 */
public final class StarterBook {
    public static final String TITLE = "Getting Started";
    public static final String AUTHOR = "MasterBall Traders Co.";
    /** Vanilla book page: text area width in pixels and visible lines. */
    public static final int PAGE_WIDTH_PX = 114;
    public static final int PAGE_LINES = 14;

    /** {heading, body}: heading is drawn bold, then a blank line, then the body ("\n" = line break). */
    static final String[][] PAGES = {
            {"Getting Started", "MasterBall Traders Co.\n\nCollect, open, sell and duel with Pokémon TCG cards, run your own card shop and explore the world.\n\nTurn the page!"},
            {"Your Binder", "You start with a General Binder registered to you. It has no card limit and cards from your packs go into it by themselves.\n\nPress G (or right-click it) to open it."},
            {"Opening Packs", "Right-click a sealed pack to open it. You start with a few packs, and your first opening pays your starting money.\n\nBoxes, tins and ETBs open the same way."},
            {"CobbleDollars", "CD is the money. Sell cards to the Wholesaler, with the phone's Quick sell, or in your own shop.\n\nPrices follow the real card market."},
            {"The Phone", "The TCG Phone is your hub. Craft a basic one or buy one. A Wholesaler brings what you order in its Market.\n\nUpgrade the phone to unlock more apps."},
            {"Your First Shop", "Craft a Paper Stall or buy a bigger shop block from the Mysterious Wholesaler or the Market. Place it to claim the area. The Furniture Seller has the displays."},
            {"Running a Shop", "Customers buy what you display; fair prices sell faster.\n\nKeep it clean, add decor, hire staff and upgrade the shop block.\n\nAfter your first shop, Meowth has tips."},
            {"Grading", "Send your best cards to CobbleGrade (a phone app on higher tiers). A high grade multiplies a card's value.\n\nShow slabs off in your shop."},
            {"Duels", "Build a deck in the League app's deck builder. Right-click a Play Table to duel the AI or a friend.\n\nFormats: Standard, Expanded, Unlimited, GLC, Retro and Pocket (beta)."},
            {"The League", "Climb ranked seasons, finish daily and weekly quests, level the Duel Pass and win cosmetics like sleeves and playmats."},
            {"Village Shops", "Card shops spawn near villages: buy singles, boxes and chase cards.\n\nYou can steal (sneak + right-click), but the alarm rings and guards chase you. At your own risk!"},
            {"Tower and Gyms", "The TCG Tower has 5 floors of duels and a vault prize.\n\n15 TCG Gyms give badges. Buy a Tower Map or Gym Map to find them."},
            {"People", "Wholesaler (visits now and then): bulk boxes and shop blocks; buys cards.\nFurniture Seller: displays, registers, decor (call by phone).\nWandering Collector: trades, and pays well for one card.\nVisitors drop by with offers."},
            {"Official Art", "Want real card pictures? Open the phone's Art app or Mod options > Official art.\n\nNothing downloads until you say yes."},
            {"Tips", "Keep your binder on you.\nCheck prices before you sell.\nTrade and gift cards with friends.\n\n/tcgshop tutorial: shop tips.\n/tcgshop guide: a new copy of this book."},
    };

    private StarterBook() {}

    /** A fresh signed copy (original, resolved: no selectors/scores to resolve). */
    public static ItemStack create() {
        List<Filterable<Component>> pages = new ArrayList<>(PAGES.length);
        for (String[] p : PAGES) {
            MutableComponent page = Component.literal(p[0]).withStyle(ChatFormatting.BOLD);
            page.append(Component.literal("\n\n" + p[1]).withStyle(s -> s.withBold(false)));
            pages.add(Filterable.passThrough(page));
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(TITLE), AUTHOR, 0, pages, true));
        return book;
    }

    /** Puts a copy in the player's inventory (dropped at their feet if it is full). */
    public static void give(ServerPlayer player) {
        player.getInventory().placeItemBackInInventory(create());
    }

    /** /tcgshop guide: a new copy, any time (it is only a book). */
    public static int giveCommand(ServerPlayer player) {
        give(player);
        player.displayClientMessage(Component.literal("You received \"" + TITLE + "\".").withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    // ------------------------------------------------------------------ selftest

    /** "starter_book" selftest: builds the book, checks title/author/generation/page count and that each page fits. */
    public static String selfTest() {
        ItemStack book = create();
        WrittenBookContent c = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (c == null) throw new IllegalStateException("no written_book_content");
        if (!TITLE.equals(c.title().raw()) || !AUTHOR.equals(c.author())) throw new IllegalStateException("title/author " + c.title().raw() + " / " + c.author());
        if (TITLE.length() > WrittenBookContent.TITLE_MAX_LENGTH) throw new IllegalStateException("title too long");
        if (c.generation() != 0 || !c.resolved()) throw new IllegalStateException("generation " + c.generation() + " resolved " + c.resolved());
        if (c.pages().size() != PAGES.length || PAGES.length < 10 || PAGES.length > 100) // vanilla written book page cap
            throw new IllegalStateException("pages " + c.pages().size());
        int maxLines = 0;
        for (int i = 0; i < PAGES.length; i++) {
            String text = c.pages().get(i).raw().getString();
            if (!text.startsWith(PAGES[i][0]) || text.length() > WrittenBookContent.PAGE_LENGTH) throw new IllegalStateException("page " + (i + 1) + " text");
            int lines = estimateLines(PAGES[i][0], PAGES[i][1]);
            if (lines > PAGE_LINES) throw new IllegalStateException("page " + (i + 1) + " (" + PAGES[i][0] + ") needs " + lines + " lines > " + PAGE_LINES);
            maxLines = Math.max(maxLines, lines);
        }
        return PAGES.length + " pages, max " + maxLines + "/" + PAGE_LINES + " lines";
    }

    /** Lines the page needs: bold heading, blank line, body; greedy word wrap at {@link #PAGE_WIDTH_PX}. */
    static int estimateLines(String heading, String body) {
        return wrap(heading, true) + 1 + wrap(body, false);
    }

    private static int wrap(String text, boolean bold) {
        int lines = 0;
        for (String para : text.split("\n", -1)) {
            if (para.isEmpty()) {
                lines++;
                continue;
            }
            int cur = 0;
            int space = charWidth(' ', bold);
            for (String word : para.split(" ")) {
                int w = 0;
                for (int k = 0; k < word.length(); k++) w += charWidth(word.charAt(k), bold);
                if (cur == 0) cur = w;
                else if (cur + space + w <= PAGE_WIDTH_PX) cur += space + w;
                else {
                    lines++;
                    cur = w;
                }
                while (cur > PAGE_WIDTH_PX) { // a single word wider than the page breaks mid-word
                    lines++;
                    cur -= PAGE_WIDTH_PX;
                }
            }
            lines++;
        }
        return lines;
    }

    /** Vanilla default font advance (glyph + 1 px spacing), bold adds 1 px. */
    private static int charWidth(char ch, boolean bold) {
        int w;
        if ("i.,:;!|'".indexOf(ch) >= 0) w = 2;
        else if ("l`".indexOf(ch) >= 0) w = 3;
        else if ("It[] ".indexOf(ch) >= 0) w = 4;
        else if ("fk<>\"(){}*".indexOf(ch) >= 0) w = 5;
        else if ("@~".indexOf(ch) >= 0) w = 7;
        else w = 6;
        return bold ? w + 1 : w;
    }
}
