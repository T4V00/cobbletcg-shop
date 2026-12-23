package dev.tcgshop.entity;

import dev.tcgshop.collection.Titles;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.ptcg.challenge.ChallengerLadder;
import dev.tcgshop.ptcg.challenge.Challenges;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.8.0 · The Challenger (ptcg/challenge): this week's challenger of the ladder (challengers.json), a top player who
 * appears rarely near players (ChallengerSpawns) and stands waiting. Right-click: the offer in chat (best-of-3 at AI
 * level 4, entry fee, rewards, your streak) with [Accept] / [Decline]; the games are played on the phone duel screen
 * (Challenges). Invulnerable; leaves after a Minecraft day, when nobody is around for a while, or when the week (and
 * so the challenger) changes. A hand-spawned one (no challenger id) vanishes.
 */
public class ChallengerEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(ChallengerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(ChallengerEntity.class, EntityDataSerializers.STRING);
    private static final int LIFE = 24_000, ABSENT_MAX = 4_800, LEAVE_DELAY = 80, OFFER_TICKS = 60 * 20;

    private String challengerId = "";
    private long week = -1;
    private int life = LIFE, absent, leaveTicks = -1, arriveIn = 20;
    private final Map<UUID, Long> offers = new HashMap<>();
    private final Set<UUID> greeted = new HashSet<>();

    public ChallengerEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.2);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0);
        builder.define(TITLE, "");
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    /** "challenger.trader": label tcgshop.role.challenger.trader with the trader's vest skin set (NpcSkins keys on the last part). */
    @Override public String roleKey() { return "tcgshop.role.challenger.trader"; }
    @Override public String npcTitle() { return entityData.get(TITLE); }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }
    @Override public boolean wantsAttention() { return leaveTicks < 0; }

    /** Called by ChallengerSpawns before adding him: this week's challenger (fixed name and skin per challenger). */
    public void setup(ChallengerLadder.Entry e, long week) {
        this.challengerId = e.id();
        this.week = week;
        setInvulnerable(true);
        setPersistenceRequired();
        setCustomName(Component.literal(e.name()));
        setCustomNameVisible(true);
        RandomSource r = RandomSource.create(e.id().hashCode() * 31L + 7);
        entityData.set(SKIN, NpcIdentity.randomSkin(r, e.female() ? NpcIdentity.Sex.FEMALE : NpcIdentity.Sex.MALE));
        entityData.set(TITLE, e.species().isEmpty() ? "" : e.species() + "|" + Titles.Tier.DEMENTED.key);
    }

    public String challengerId() { return challengerId; }

    public void say(String cat) {
        NpcLines.speak(this, Challenges.line(random, cat));
    }

    public void offer(UUID player) { offers.put(player, level().getGameTime()); }

    public void clearOffer(UUID player) { offers.remove(player); }

    public boolean offeredTo(UUID player) {
        Long at = offers.get(player);
        return at != null && leaveTicks < 0 && level().getGameTime() - at < OFFER_TICKS;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w)) return;
        if (challengerId.isEmpty()) { discard(); return; } // summoned by hand: nothing to offer
        if (NpcAttention.talking(this)) return; // 2.4.0: someone has its window open: (chat offer) he waits
        if (leaveTicks >= 0) {
            if (leaveTicks > 0) leaveTicks--;
            if (leaveTicks == 0) vanish(w);
            return;
        }
        if (tickCount % 5 != 0) return;
        if (arriveIn > 0 && (arriveIn -= 5) <= 0) say("arrive");
        if (week != Challenges.week()) { leave(); return; } // the rotation moved on
        if (w.getNearestPlayer(getX(), getY(), getZ(), 64, e -> !e.isSpectator()) == null) {
            if ((absent += 5) >= ABSENT_MAX) { vanish(w); return; }
        } else absent = 0;
        for (ServerPlayer p : w.getPlayers(p -> !p.isSpectator() && p.distanceToSqr(this) < 10 * 10)) {
            if (greeted.add(p.getUUID())) {
                say("greet");
                PtcgDuels.warmUp();
                break;
            }
        }
        if ((life -= 5) <= 0) leave();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && leaveTicks < 0) {
            if (sp.distanceToSqr(this) > 8 * 8) sp.displayClientMessage(Component.translatable("tcgshop.duelist.too_far").withStyle(ChatFormatting.GRAY), true);
            else if (PtcgDuels.busy(sp.getUUID()))
                sp.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED), true);
            else Challenges.offerChallenger(sp, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void leave() {
        if (leaveTicks >= 0) return;
        say("leave");
        leaveTicks = LEAVE_DELAY;
    }

    private void vanish(ServerLevel w) {
        w.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1, getZ(), 24, 0.4, 0.8, 0.4, 0.03);
        w.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.4, 0.6, 0.4, 0.04);
        w.playSound(null, blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.NEUTRAL, 0.8f, 1.3f);
        discard();
    }

    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override public boolean isPushable() { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        nbt.putString("Challenger", challengerId);
        nbt.putLong("Week", week);
        nbt.putInt("Life", life);
        nbt.putInt("Leave", leaveTicks);
        nbt.putInt("NpcSkin", npcSkin());
        nbt.putString("NpcTitle", npcTitle());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        challengerId = nbt.getString("Challenger");
        week = nbt.contains("Week") ? nbt.getLong("Week") : -1;
        if (nbt.contains("Life")) life = nbt.getInt("Life");
        leaveTicks = nbt.contains("Leave") ? nbt.getInt("Leave") : -1;
        arriveIn = -1;
        entityData.set(SKIN, nbt.getInt("NpcSkin"));
        entityData.set(TITLE, nbt.getString("NpcTitle"));
    }
}
