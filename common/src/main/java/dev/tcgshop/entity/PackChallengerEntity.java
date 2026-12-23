package dev.tcgshop.entity;

import dev.masterball.api.platform.Net;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.packduel.PackChallengerConfig;
import dev.tcgshop.packduel.PackChallengerState;
import dev.tcgshop.packduel.PackChallengers;
import dev.tcgshop.packduel.PackDuelRules;
import dev.tcgshop.packduel.PackTrainers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 2.4.0 · Pack Challenger: walks up to a player with a booster pack in hand and offers a Cobblemon battle for it
 * (packduel.PackChallengers brings it, PackDuelRules / PackTrainers decide the team). Right-click: the window with the
 * pack, its value and what you would face. Win = the pack is yours; lose = nothing happens; no = it leaves politely.
 * Anyone nearby may take the offer, one battle per visit. Not saved with the world: it is gone after a restart or when
 * its chunk unloads. Invulnerable.
 */
public class PackChallengerEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(PackChallengerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(PackChallengerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> WHO = SynchedEntityData.defineId(PackChallengerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> WANTS = SynchedEntityData.defineId(PackChallengerEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> EMOTE = SynchedEntityData.defineId(PackChallengerEntity.class, EntityDataSerializers.INT);
    /** Walks away this long, then it is gone; nobody around for this long: gone too. */
    private static final int LEAVE = 140, ABSENT_MAX = 600, APPROACH_MAX = 900;

    private PackTrainers.Archetype who = PackTrainers.Archetype.ROOKIE;
    @Nullable private ResourceLocation pack;
    /** Market value when it appeared: the price of the pack does not change during the visit. */
    private long value;
    @Nullable private UUID target, fighter;
    private boolean forced, greeted;
    private int life = 3600, absent, walked, leaveTicks = -1, lostHook;
    /** The numbers each player saw in the window: {level, size}. */
    private final Map<UUID, int[]> shown = new HashMap<>();

    public PackChallengerEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 1);
        builder.define(TITLE, "");
        builder.define(WHO, "rookie");
        builder.define(WANTS, false);
        builder.define(EMOTE, EMOTE_NONE);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override
    public String roleKey() {
        PackTrainers.Archetype a = PackTrainers.Archetype.of(entityData.get(WHO));
        return (a == null ? PackTrainers.Archetype.ROOKIE : a).roleKey();
    }
    @Override public String npcTitle() { return entityData.get(TITLE); }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(EMOTE); }
    @Override public boolean wantsAttention() { return entityData.get(WANTS); }

    /** Called by PackChallengers before adding it to the world. */
    public void setup(ServerPlayer p, PackTrainers.Archetype who, ResourceLocation pack, boolean forced) {
        this.who = who;
        this.pack = pack;
        this.value = PackChallengers.value(pack);
        this.target = p.getUUID();
        this.forced = forced;
        this.life = PackChallengerConfig.INSTANCE.stayTicks;
        setInvulnerable(true);
        setPersistenceRequired();
        setCustomName(Component.literal(NpcIdentity.randomName(random)));
        setCustomNameVisible(true);
        entityData.set(SKIN, NpcIdentity.randomSkin(random));
        entityData.set(TITLE, NpcIdentity.randomTitle(random, 0.4f));
        entityData.set(WHO, who.key);
        setItemSlot(EquipmentSlot.MAINHAND, packStack());
        setDropChance(EquipmentSlot.MAINHAND, 0f);
    }

    private ItemStack packStack() { return pack == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(pack)); }

    /** In the middle of a battle (the Closing Bell waits). */
    public boolean inBattle() { return fighter != null; }

    private void line(String cat) { NpcLines.speak(this, PackChallengers.line(random, cat, who)); }

    // ------------------------------------------------------------------ tick

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w)) return;
        if (ClosingBell.tick(this)) return;
        if (pack == null || target == null) { discard(); return; } // summoned by hand: nothing to offer
        if (fighter != null) {
            getNavigation().stop();
            Player f = w.getPlayerByUUID(fighter);
            if (f != null) getLookControl().setLookAt(f, 30f, 30f);
            // the result arrives through TrainerBattle; this only covers a lost one (it never happens in a normal battle)
            lostHook = TrainerBattle.active(fighter) ? 0 : lostHook + 1;
            if (lostHook > 100) { fighter = null; leave(null); }
            return;
        }
        if (NpcAttention.talking(this)) return; // someone has its window open: the stay does not run out
        if (leaveTicks >= 0) {
            if (leaveTicks % 40 == 0 || getNavigation().isDone()) walkAway(w);
            if (--leaveTicks <= 0) vanish(w);
            return;
        }
        ServerPlayer p = w.getPlayerByUUID(target) instanceof ServerPlayer sp && !sp.isSpectator() ? sp : null;
        double d2 = p == null ? Double.MAX_VALUE : distanceToSqr(p);
        if (d2 > 64 * 64) {
            if (++absent > ABSENT_MAX) vanish(w); // they left: no hard feelings, no cooldown
            return;
        }
        absent = 0;
        if (--life <= 0) {
            line("bored");
            cooldown(w.getServer(), target, false);
            leave(p);
            return;
        }
        if (!greeted) {
            walked++;
            if (d2 < 3.5 * 3.5 || walked > APPROACH_MAX && d2 < 12 * 12) {
                greeted = true;
                getNavigation().stop();
                line("greet");
                entityData.set(WANTS, true);
                entityData.set(EMOTE, EMOTE_DEAL);
                playSound(SoundEvents.VILLAGER_AMBIENT, 0.8f, 1.1f);
                p.displayClientMessage(Component.translatable("tcgshop.packch.hint", getDisplayName(), packStack().getHoverName()).withStyle(ChatFormatting.GOLD), true);
            } else if (walked > APPROACH_MAX * 2) vanish(w); // can't reach them
            else if (tickCount % 10 == 0) getNavigation().moveTo(p, 1.1);
        } else if (d2 > 7 * 7 && tickCount % 20 == 0) getNavigation().moveTo(p, 0.9);
        else if (d2 < 3 * 3) getNavigation().stop();
    }

    private void walkAway(ServerLevel w) {
        Player near = w.getNearestPlayer(this, 32);
        Vec3 away = near == null ? new Vec3(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5) : position().subtract(near.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
        Vec3 to = position().add(away.normalize().scale(12));
        getNavigation().moveTo(to.x, to.y, to.z, 0.9);
    }

    private void leave(@Nullable Player from) {
        if (leaveTicks >= 0) return;
        leaveTicks = LEAVE;
        entityData.set(WANTS, false);
        shown.clear();
        if (from != null) getLookControl().setLookAt(from);
    }

    private void vanish(ServerLevel w) {
        w.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.3, 0.6, 0.3, 0.02);
        discard();
    }

    /** Time until the next one may come: for that player and, if it came for somebody else, for them too. */
    private void cooldown(MinecraftServer server, UUID player, boolean won) {
        if (forced || server == null) return;
        PackChallengerConfig c = PackChallengerConfig.INSTANCE;
        PackChallengerState.get(server).cooldown(player, won ? c.winCooldownSeconds : c.otherCooldownSeconds);
        if (target != null && !target.equals(player)) PackChallengerState.get(server).cooldown(target, c.otherCooldownSeconds);
    }

    // ------------------------------------------------------------------ the offer

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && !sp.isSpectator()) clicked(sp);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void clicked(ServerPlayer p) {
        if (pack == null || leaveTicks >= 0 || ClosingBell.isLeaving(this)) return;
        if (fighter != null) { line("busy"); return; }
        if (!forced && !PackChallengers.ready(p)) { line("already"); return; }
        if (!TrainerBattle.available()) { cannotStart(p); return; }
        greeted = true;
        open(p);
    }

    private void open(ServerPlayer p) {
        PackDuelRules.Plan plan = PackChallengers.plan(p, who, value);
        shown.put(p.getUUID(), new int[]{plan.level(), plan.size()});
        CompoundTag d = new CompoundTag();
        d.putInt("id", getId());
        d.putString("name", getName().getString());
        d.putString("who", who.key);
        d.putString("role", who.roleKey());
        d.putString("pack", String.valueOf(pack));
        d.putLong("value", value);
        d.putInt("stars", PackDuelRules.stars(plan.difficulty()));
        d.putInt("level", plan.level());
        d.putInt("best", TrainerBattle.bestPartyLevel(p));
        d.putInt("size", plan.size());
        d.putBoolean("items", plan.items() > 0);
        d.putBoolean("pro", plan.tier() == 2);
        dev.tcgshop.shop.ShopServer.flushZones(p);
        UiPayloads.Open payload = new UiPayloads.Open("pack_challenge", d);
        if (Net.INSTANCE.canSend(p, payload.type())) Net.INSTANCE.send(p, payload);
    }

    /** The window's answer (UiPayloads.Act "pack_challenge"). */
    public void answer(ServerPlayer p, String action) {
        int[] terms = shown.get(p.getUUID());
        if (pack == null || terms == null || leaveTicks >= 0 || !isAlive() || !p.isAlive() || p.isSpectator() || p.distanceToSqr(this) > 12 * 12
                || ClosingBell.isLeaving(this)) return;
        if (fighter != null) { line("busy"); return; } // someone else was faster
        if (action.equals("decline")) {
            line("decline");
            entityData.set(EMOTE, EMOTE_NONE);
            cooldown(p.getServer(), p.getUUID(), false);
            leave(p);
            return;
        }
        if (!action.equals("accept")) return;
        if (!forced && !PackChallengers.ready(p)) { line("already"); return; }
        if (dev.tcgshop.ptcg.PtcgDuels.busy(p.getUUID())) { tell(p, "tcgshop.packch.err.busy"); return; }
        PackDuelRules.Plan plan = PackChallengers.plan(p, who, value);
        if (!PackDuelRules.sameTerms(terms[0], terms[1], plan)) { // a stronger party than when the window opened
            tell(p, "tcgshop.packch.err.changed");
            open(p);
            return;
        }
        UUID player = p.getUUID();
        Vec3 spot = position();
        String err = TrainerBattle.start(p, this, getName().getString(), PackTrainers.team(who, plan, random), plan.ai(),
                PackChallengerConfig.INSTANCE.walkAwayBlocks, (server, u, r, why) -> over(server, u, r == TrainerBattle.Result.WIN, why, spot));
        if (err == null) {
            fighter = player;
            lostHook = 0;
            shown.clear();
            entityData.set(WANTS, false);
            entityData.set(EMOTE, EMOTE_NONE);
            line("accept");
        } else if (err.equals(TrainerBattle.ERR_NO_POKEMON)) tell(p, "tcgshop.packch.err.no_pokemon"); // it waits: heal and come back
        else if (err.equals(TrainerBattle.ERR_BUSY)) tell(p, "tcgshop.packch.err.busy");
        else cannotStart(p);
    }

    private static void tell(ServerPlayer p, String key) { p.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.YELLOW), false); }

    /** The battle can't start: an excuse and off it goes, and the next one may come at any time. */
    private void cannotStart(ServerPlayer p) {
        line("excuse");
        leave(p);
    }

    /** The battle is over. Also called when this NPC no longer exists: the winner gets the pack anyway. */
    private void over(MinecraftServer server, UUID player, boolean won, String why, Vec3 spot) {
        fighter = null;
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        boolean here = isAlive() && !isRemoved();
        if (won) {
            PackChallengers.award(server, player, pack);
            cooldown(server, player, true);
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            if (here) {
                entityData.set(EMOTE, EMOTE_LOVE);
                line("win");
            }
        } else {
            int reach = PackChallengerConfig.INSTANCE.walkAwayBlocks;
            if (!here && p != null && p.level() == level() && p.position().distanceToSqr(spot) <= reach * reach) {
                tell(p, "tcgshop.packch.void"); // the NPC was removed, the player did nothing wrong: as if it never happened
                return;
            }
            cooldown(server, player, false);
            if (here) line(switch (why) { case "lost" -> "lose"; case "timeout" -> "bored"; default -> "runaway"; });
            if (p != null) p.displayClientMessage(Component.translatable("tcgshop.packch.lost").withStyle(ChatFormatting.GRAY), false);
        }
        if (here) leave(p);
    }

    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override public boolean canBeLeashed() { return false; }
}
