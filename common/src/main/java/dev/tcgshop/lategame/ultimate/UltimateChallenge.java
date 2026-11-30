package dev.tcgshop.lategame.ultimate;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.grading.Grading;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.cards.CardExtras;
import dev.tcgshop.lategame.cards.CardItems;
import dev.tcgshop.lategame.cards.CardsKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 72) the Ultimate collection challenge (Empire system "ultimate"): own a Grade 10 slab of the top card
 * of every set (CardsKit.topCard: the set's most valuable card at its standard print; sets with fewer than
 * ultimateMinSetCards cards are left out). Any print and any grading brand count, in your own General Binder, Personal
 * Binder or inventory, except slabs that already carry the ultimate seal. Once per player, «Claim» pays ultimateReward
 * and gives a unique, numbered Ultimate Collector's Crown (the number = how many players of the server completed it
 * before, plus one); announced with announceUltimate. The claim is bound to the slabs: one Grade 10 slab of each top
 * card gets the ultimate seal (CardExtras.CLAIM_SEAL, CollectionService.markOwnedCopy). The slabs are not taken and
 * keep their value, but a sealed slab never counts for the challenge again, for anyone, so the same slabs can't be
 * lent from player to player to claim the reward again.
 * <p>
 * Save: Empire.data(player, "ultimate") = {done, n, day}.
 */
public final class UltimateChallenge implements EmpireSystem {
    public static final String ID = "ultimate";

    private static CollectingConfig c() {
        return CollectingConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 41; }
    @Override public long defaultUnlockPrice() { return 100_000_000L; }
    @Override public String icon() { return "tcgshop:ultimate_crown"; }
    @Override public boolean enabled() { return c().ultimateEnabled; }

    /** A Grade 10 slab that can still count for the challenge (no ultimate seal yet). */
    static boolean usable(ItemStack st) {
        return Grading.grade(st) >= 100 && !CardExtras.sealed(st, CardExtras.SEAL_ULTIMATE);
    }

    /** Ids of the cards the player owns a usable Grade 10 slab of. */
    static Set<String> tens(ServerPlayer p) {
        Set<String> out = new java.util.HashSet<>();
        CollectionService.forEachOwned(p, st -> {
            if (usable(st)) out.add(CardInfo.id(st).toString());
        });
        return out;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        Set<String> tens = tens(p);
        ListTag l = new ListTag();
        int have = 0;
        for (String set : CardsKit.sets(c().ultimateMinSetCards)) {
            String top = CardsKit.topCard(set);
            if (top == null || top.isEmpty()) continue;
            ItemStack st = CardsKit.stack(top);
            if (st.isEmpty()) continue;
            CompoundTag t = new CompoundTag();
            t.putString("set", CardsKit.setName(set));
            t.putString("card", top);
            t.putString("name", st.getHoverName().getString());
            boolean ok = tens.contains(top);
            t.putBoolean("ok", ok);
            if (ok) have++;
            l.add(t);
        }
        // missing first
        java.util.List<CompoundTag> rows = new java.util.ArrayList<>();
        for (int i = 0; i < l.size(); i++) rows.add(l.getCompound(i));
        rows.sort((a, b) -> Boolean.compare(a.getBoolean("ok"), b.getBoolean("ok")));
        ListTag sorted = new ListTag();
        sorted.addAll(rows);
        out.put("sets", sorted);
        out.putInt("have", have);
        out.putInt("need", rows.size());
        out.putBoolean("done", d.getBoolean("done"));
        out.putInt("n", d.getInt("n"));
        out.putLong("reward", c().ultimateReward);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"claim".equals(a.getString("op"))) {
            if ("check".equals(a.getString("op"))) Empire.send(p);
            return;
        }
        String title = "tcgshop.empire.sys.ultimate.name";
        if (!c().ultimateEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            return;
        }
        var server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        if (d.getBoolean("done")) return;
        Set<String> tens = tens(p);
        int missing = 0, sets = 0;
        java.util.List<String> tops = new java.util.ArrayList<>();
        for (String set : CardsKit.sets(c().ultimateMinSetCards)) {
            String top = CardsKit.topCard(set);
            if (top == null || top.isEmpty() || CardsKit.stack(top).isEmpty()) continue;
            sets++;
            if (!tens.contains(top)) missing++;
            else if (!tops.contains(top)) tops.add(top);
        }
        if (missing > 0 || sets == 0) {
            PhoneApps.notice(p, "error", title, "tcgshop.ultimate.missing", missing);
            Empire.send(p);
            return;
        }
        long reward = c().ultimateReward;
        if (!dev.tcgshop.economy.CobbleDollarsBridge.isAvailable()) { // checked before the slabs are sealed
            EmpireKit.pay(p, reward); // shows the "no CobbleDollars" notice
            return;
        }
        // bind the claim to the slabs: seal one usable Grade 10 slab of every top card (all present, checked just above)
        String who = p.getGameProfile().getName();
        int sealedN = 0;
        for (String top : tops)
            if (CollectionService.markOwnedCopy(p, st -> usable(st) && CardInfo.id(st).toString().equals(top),
                    st -> CardExtras.seal(st, CardExtras.SEAL_ULTIMATE, who))) sealedN++;
        CollectionService.sync(p);
        if (sealedN < tops.size()) { // should not happen: the slabs were all there a moment ago
            TcgShop.LOGGER.warn("[ultimate] {}: only {}/{} slabs could be sealed, no reward", who, sealedN, tops.size());
            PhoneApps.notice(p, "error", title, "tcgshop.ultimate.missing", tops.size() - sealedN);
            Empire.send(p);
            return;
        }
        if (!EmpireKit.pay(p, reward)) return;
        AtomicInteger before = new AtomicInteger();
        Empire.forEachUnlocked(server, ID, (u, o) -> { if (o.getBoolean("done")) before.incrementAndGet(); });
        int n = before.get() + 1;
        long day = EmpireKit.today(server);
        d.putBoolean("done", true);
        d.putInt("n", n);
        d.putLong("day", day);
        Empire.dirty(server);
        ItemStack crown = new ItemStack(CardItems.ULTIMATE_CROWN);
        crown.set(CardItems.CROWN_INFO, p.getGameProfile().getName() + "|" + n + "|" + day);
        p.getInventory().placeItemBackInInventory(crown);
        PhoneApps.notice(p, "success", title, "tcgshop.ultimate.claimed", PriceService.format(reward), String.valueOf(n));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
        p.playNotifySound(SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 0.4f, 1.5f);
        p.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 120, 0.8, 1, 0.8, 0.5);
        if (c().announceUltimate)
            EmpireKit.broadcast(server, Component.translatable("tcgshop.ultimate.announce", p.getDisplayName(), sets, String.valueOf(n))
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        TcgShop.LOGGER.info("[ultimate] {} completed the ultimate collection challenge ({} sets, #{})", p.getGameProfile().getName(), sets, n);
        Empire.send(p);
    }
}
