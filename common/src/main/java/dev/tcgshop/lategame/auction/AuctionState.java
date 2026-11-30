package dev.tcgshop.lategame.auction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3 item 6) save data of the Grail auction house (Overworld, data/tcgshop_auctions.dat), versioned with "v".
 * Global (one auction house per server): the lots of the current catalogue with their bids and NPC bidders, the last
 * results, and per player the money owed back (outbid holds), lots won but not delivered yet and small stats. A world
 * without the file starts with no lots; unknown keys of a newer version are ignored.
 */
public final class AuctionState extends SavedData {
    public static final int VERSION = 1;

    /** An NPC billionaire bidding on one lot (max = their secret highest bid). */
    static final class Npc {
        String name;
        long max;
        double eager;
    }

    /** One line of a lot's bid history. */
    record Bid(String name, long amount, boolean npc) {}

    static final class Lot {
        int id;
        ItemStack card = ItemStack.EMPTY;
        long market, start, bid, escrow, ends;
        boolean graded, done;
        /** Leading bidder: a player (leader != null) or an NPC (leaderName only); none while bid == 0. */
        @Nullable UUID leader;
        String leaderName = "";
        final List<Npc> npcs = new ArrayList<>();
        final List<Bid> history = new ArrayList<>();

        boolean open(long now) {
            return !done && now < ends;
        }

        CompoundTag write(HolderLookup.Provider lookup) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", id);
            if (!card.isEmpty()) c.put("card", card.save(lookup));
            c.putLong("market", market);
            c.putLong("start", start);
            c.putLong("bid", bid);
            c.putLong("escrow", escrow);
            c.putLong("ends", ends);
            c.putBoolean("graded", graded);
            c.putBoolean("done", done);
            if (leader != null) c.putUUID("leader", leader);
            c.putString("leaderName", leaderName);
            ListTag n = new ListTag();
            for (Npc x : npcs) {
                CompoundTag t = new CompoundTag();
                t.putString("name", x.name);
                t.putLong("max", x.max);
                t.putDouble("eager", x.eager);
                n.add(t);
            }
            c.put("npcs", n);
            ListTag h = new ListTag();
            for (Bid b : history) {
                CompoundTag t = new CompoundTag();
                t.putString("name", b.name());
                t.putLong("amount", b.amount());
                t.putBoolean("npc", b.npc());
                h.add(t);
            }
            c.put("history", h);
            return c;
        }

        static Lot read(CompoundTag c, HolderLookup.Provider lookup) {
            Lot l = new Lot();
            l.id = c.getInt("id");
            if (c.contains("card", Tag.TAG_COMPOUND)) l.card = ItemStack.parse(lookup, c.getCompound("card")).orElse(ItemStack.EMPTY);
            l.market = c.getLong("market");
            l.start = c.getLong("start");
            l.bid = c.getLong("bid");
            l.escrow = c.getLong("escrow");
            l.ends = c.getLong("ends");
            l.graded = c.getBoolean("graded");
            l.done = c.getBoolean("done");
            if (c.hasUUID("leader")) l.leader = c.getUUID("leader");
            l.leaderName = c.getString("leaderName");
            ListTag n = c.getList("npcs", Tag.TAG_COMPOUND);
            for (int i = 0; i < n.size(); i++) {
                Npc x = new Npc();
                x.name = n.getCompound(i).getString("name");
                x.max = n.getCompound(i).getLong("max");
                x.eager = n.getCompound(i).getDouble("eager");
                l.npcs.add(x);
            }
            ListTag h = c.getList("history", Tag.TAG_COMPOUND);
            for (int i = 0; i < h.size(); i++)
                l.history.add(new Bid(h.getCompound(i).getString("name"), h.getCompound(i).getLong("amount"), h.getCompound(i).getBoolean("npc")));
            return l;
        }
    }

    /** A finished lot (shown in «Results»). */
    record Result(String card, int grade, String winner, boolean npc, long price) {}

    static final class Player {
        /** Money owed back (held bids that were outbid, lots that failed to deliver), paid when online. */
        long credit;
        final List<ItemStack> prizes = new ArrayList<>();
        int won;
        long spent;
    }

    private static final Factory<AuctionState> TYPE = new Factory<>(AuctionState::new, AuctionState::load, null);

    int nextLot = 1;
    /** Game time at which the next catalogue is drawn (0 = draw one as soon as someone has the system). */
    long nextAt;
    final List<Lot> lots = new ArrayList<>();
    final List<Result> results = new ArrayList<>();
    final Map<UUID, Player> players = new HashMap<>();

    private AuctionState() {}

    public static AuctionState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_auctions");
    }

    Player of(UUID id) {
        return players.computeIfAbsent(id, k -> new Player());
    }

    @Nullable
    Player peek(UUID id) {
        return players.get(id);
    }

    @Nullable
    Lot lot(int id) {
        for (Lot l : lots) if (l.id == id) return l;
        return null;
    }

    private static AuctionState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        AuctionState s = new AuctionState();
        s.nextLot = Math.max(1, nbt.getInt("nextLot"));
        s.nextAt = nbt.getLong("nextAt");
        ListTag l = nbt.getList("lots", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            Lot lot = Lot.read(l.getCompound(i), lookup);
            if (!lot.card.isEmpty()) s.lots.add(lot);
        }
        ListTag r = nbt.getList("results", Tag.TAG_COMPOUND);
        for (int i = 0; i < r.size(); i++) {
            CompoundTag c = r.getCompound(i);
            s.results.add(new Result(c.getString("card"), c.getInt("grade"), c.getString("winner"), c.getBoolean("npc"), c.getLong("price")));
        }
        CompoundTag p = nbt.getCompound("players");
        for (String k : p.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException e) {
                continue;
            }
            CompoundTag c = p.getCompound(k);
            Player pl = new Player();
            pl.credit = Math.max(0, c.getLong("credit"));
            pl.won = c.getInt("won");
            pl.spent = c.getLong("spent");
            ListTag pr = c.getList("prizes", Tag.TAG_COMPOUND);
            for (int i = 0; i < pr.size(); i++) ItemStack.parse(lookup, pr.getCompound(i)).ifPresent(pl.prizes::add);
            s.players.put(id, pl);
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        nbt.putInt("nextLot", nextLot);
        nbt.putLong("nextAt", nextAt);
        ListTag l = new ListTag();
        for (Lot lot : lots) l.add(lot.write(lookup));
        nbt.put("lots", l);
        ListTag r = new ListTag();
        for (Result x : results) {
            CompoundTag c = new CompoundTag();
            c.putString("card", x.card());
            c.putInt("grade", x.grade());
            c.putString("winner", x.winner());
            c.putBoolean("npc", x.npc());
            c.putLong("price", x.price());
            r.add(c);
        }
        nbt.put("results", r);
        CompoundTag p = new CompoundTag();
        players.forEach((k, v) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("credit", v.credit);
            c.putInt("won", v.won);
            c.putLong("spent", v.spent);
            ListTag pr = new ListTag();
            for (ItemStack st : v.prizes) if (!st.isEmpty()) pr.add(st.save(lookup));
            c.put("prizes", pr);
            p.put(k.toString(), c);
        });
        nbt.put("players", p);
        return nbt;
    }
}
