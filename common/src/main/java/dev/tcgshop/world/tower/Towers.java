package dev.tcgshop.world.tower;

import com.mojang.brigadier.context.CommandContext;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.entity.TowerMasterEntity;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.CardSales;
import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.anchor.StructureAnchors;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): the TCG Tower's server logic.
 * <ul>
 *   <li>Anchor handler (kind "tower", every 40 ticks while the anchor's chunk ticks): records the tower in
 *   {@link TowerState} (its box is protected as ProtectedBoxes kind TOWER from then on), hydrates the vault once (the
 *   prize pedestal + its seeded card) and keeps the receptionist and the five Floor Masters spawned while a player is
 *   within 96 blocks (they despawn by themselves when nobody is around; state is kept).</li>
 *   <li>Floor Masters: right-click = a chat choice of a TCG duel ({@code PtcgDuels.startAi}, Mode.CHALLENGE, levels
 *   hard/hard/hard + forced meta deck/champion/champion) or, with Cobblemon, a Pokemon battle ({@link TrainerBattle},
 *   teams 3/4/5/6/6 at best party level +0..+8). Floors go in order; a loss locks the tower for 10 minutes.</li>
 *   <li>Lift pads ({@link TowerLiftBlock}): up when the floor the pad stands on is cleared, down when sneaking.</li>
 *   <li>Vault ({@link TowerPrizeBlock}): the card is claimed only after all five floors (per_player / first_only).</li>
 * </ul>
 * Nothing here scans players or chunks per tick: the anchor block entity drives it, lookups are cached per tower.
 */
public final class Towers {
    private Towers() {}

    public static final String CMD = "tcgtower";
    /** Floor themes (index = floor; 0 = lobby). */
    public static final String[] THEMES = {"lobby", "fire", "water", "grass", "lightning", "psychic"};
    /** Original NPC names (index = floor; 0 = receptionist) and their sex. */
    public static final String[] NAMES = {"Ines", "Cindra", "Brook", "Rowan", "Zara", "Lumen"};
    private static final boolean[] FEMALE = {true, true, false, false, true, false};

    /** 1.9.0: Pokemon pools per floor theme (PokemonProperties without level, "|stat,stat" = 252 EVs; see TrainerBattle). */
    public static final List<List<String>> POOLS = List.of(List.of(),
            List.of("charizard nature=timid ability=solarpower held_item=cobblemon:choice_specs moves=flamethrower,airslash,focusblast,solarbeam|spa,spe",
                    "arcanine nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=flareblitz,extremespeed,wildcharge,closecombat|atk,spe",
                    "volcarona nature=timid ability=flamebody held_item=cobblemon:leftovers moves=quiverdance,fierydance,bugbuzz,gigadrain|spa,spe",
                    "infernape nature=naive ability=blaze held_item=cobblemon:life_orb moves=closecombat,flareblitz,machpunch,uturn|atk,spe",
                    "blaziken nature=adamant ability=speedboost held_item=cobblemon:life_orb moves=flareblitz,closecombat,swordsdance,protect|atk,spe",
                    "chandelure nature=timid ability=flashfire held_item=cobblemon:choice_scarf moves=shadowball,flamethrower,energyball,trick|spa,spe",
                    "talonflame nature=jolly ability=galewings held_item=cobblemon:sharp_beak moves=bravebird,flareblitz,uturn,roost|atk,spe",
                    "ninetales nature=timid ability=drought held_item=cobblemon:heat_rock moves=flamethrower,solarbeam,nastyplot,willowisp|spa,spe"),
            List.of("gyarados nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=dragondance,waterfall,earthquake,icefang|atk,spe",
                    "milotic nature=bold ability=marvelscale held_item=cobblemon:leftovers moves=scald,icebeam,recover,haze|hp,def",
                    "swampert nature=adamant ability=torrent held_item=cobblemon:leftovers moves=earthquake,waterfall,stealthrock,icepunch|hp,atk",
                    "greninja nature=timid ability=protean held_item=cobblemon:life_orb moves=hydropump,darkpulse,icebeam,uturn|spa,spe",
                    "starmie nature=timid ability=naturalcure held_item=cobblemon:life_orb moves=hydropump,psychic,icebeam,rapidspin|spa,spe",
                    "kingdra nature=modest ability=swiftswim held_item=cobblemon:life_orb moves=dracometeor,surf,icebeam,raindance|spa,spe",
                    "azumarill nature=adamant ability=hugepower held_item=cobblemon:choice_band moves=aquajet,playrough,waterfall,superpower|atk,hp",
                    "vaporeon nature=bold ability=waterabsorb held_item=cobblemon:leftovers moves=scald,wish,protect,icebeam|hp,def"),
            List.of("venusaur nature=modest ability=chlorophyll held_item=cobblemon:black_sludge moves=gigadrain,sludgebomb,earthpower,sleeppowder|spa,spe",
                    "sceptile nature=timid ability=overgrow held_item=cobblemon:life_orb moves=leafstorm,focusblast,earthquake,gigadrain|spa,spe",
                    "ferrothorn nature=relaxed ability=ironbarbs held_item=cobblemon:leftovers moves=gyroball,powerwhip,leechseed,stealthrock|hp,def",
                    "breloom nature=jolly ability=technician held_item=cobblemon:focus_sash moves=spore,bulletseed,machpunch,rocktomb|atk,spe",
                    "rillaboom nature=adamant ability=grassysurge held_item=cobblemon:choice_band moves=woodhammer,highhorsepower,uturn,knockoff|atk,spe",
                    "decidueye nature=adamant ability=longreach held_item=cobblemon:life_orb moves=spiritshackle,leafblade,uturn,roost|atk,spe",
                    "roserade nature=timid ability=naturalcure held_item=cobblemon:life_orb moves=gigadrain,sludgebomb,shadowball,spikes|spa,spe",
                    "tangrowth nature=relaxed ability=regenerator held_item=cobblemon:assault_vest moves=gigadrain,knockoff,earthquake,sleeppowder|hp,def"),
            List.of("jolteon nature=timid ability=voltabsorb held_item=cobblemon:life_orb moves=thunderbolt,shadowball,voltswitch,hypervoice|spa,spe",
                    "raichu nature=timid ability=lightningrod held_item=cobblemon:life_orb moves=thunderbolt,focusblast,grassknot,nastyplot|spa,spe",
                    "magnezone nature=modest ability=magnetpull held_item=cobblemon:assault_vest moves=thunderbolt,flashcannon,voltswitch,bodypress|hp,spa",
                    "electivire nature=jolly ability=motordrive held_item=cobblemon:life_orb moves=wildcharge,icepunch,earthquake,crosschop|atk,spe",
                    "ampharos nature=modest ability=static held_item=cobblemon:leftovers moves=thunderbolt,dragonpulse,focusblast,voltswitch|hp,spa",
                    "luxray nature=adamant ability=intimidate held_item=cobblemon:choice_band moves=wildcharge,crunch,icefang,superpower|atk,spe",
                    "zebstrika nature=timid ability=sapsipper held_item=cobblemon:choice_specs moves=thunderbolt,overheat,voltswitch,grassknot|spa,spe",
                    "toxtricity nature=modest ability=punkrock held_item=cobblemon:choice_specs moves=overdrive,boomburst,sludgebomb,voltswitch|spa,spe"),
            List.of("alakazam nature=timid ability=magicguard held_item=cobblemon:life_orb moves=psychic,focusblast,shadowball,nastyplot|spa,spe",
                    "gardevoir nature=timid ability=trace held_item=cobblemon:choice_scarf moves=moonblast,psychic,mysticalfire,calmmind|spa,spe",
                    "espeon nature=timid ability=magicbounce held_item=cobblemon:life_orb moves=psychic,dazzlinggleam,shadowball,morningsun|spa,spe",
                    "metagross nature=adamant ability=clearbody held_item=cobblemon:assault_vest moves=meteormash,zenheadbutt,earthquake,bulletpunch|atk,hp",
                    "gallade nature=jolly ability=justified held_item=cobblemon:life_orb moves=closecombat,psychocut,leafblade,swordsdance|atk,spe",
                    "slowbro nature=bold ability=regenerator held_item=cobblemon:leftovers moves=scald,psychic,slackoff,thunderwave|hp,def",
                    "reuniclus nature=modest ability=magicguard held_item=cobblemon:life_orb moves=psychic,focusblast,shadowball,recover|hp,spa",
                    "bronzong nature=relaxed ability=levitate held_item=cobblemon:leftovers moves=gyroball,earthquake,stealthrock,psychic|hp,def"));

    private enum Res { WIN, LOSS, DRAW, NO_START }

    /** A Floor Master's pending choice (chat buttons), valid for OFFER_TICKS. */
    private record Offer(String towerId, int floor, int entityId, ResourceKey<Level> dim, long at) {}

    /** Lift geometry of a tower (from the design markers): pads per floor 0..5, arrival spots 1..6, walk level 0..6. */
    private record Geo(BlockPos[] lift, BlockPos[] arrive, int[] walkY, @Nullable BlockPos prize, Direction prizeFacing) {}

    private static final long OFFER_TICKS = 60 * 20, LIFT_COOLDOWN = 40;
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    private static final Map<UUID, Long> LIFT_CD = new HashMap<>();
    /** Spawned NPCs per tower id (index = floor; noSave entities, so this is memory only). */
    private static final Map<String, UUID[]> NPCS = new HashMap<>();
    private static final Map<String, Geo> GEO = new HashMap<>();

    // ------------------------------------------------------------------ registration

    public static void register() {
        TowerBlocks.init();
        TowerConfig.load();
        StructureAnchors.register(TowerStructure.ANCHOR_KIND, Towers::anchorTick);
        ProtectedBoxes.register(ProtectedBoxes.Kind.TOWER, (level, area, out) -> {
            for (TowerState.Tower t : TowerState.get(level).all())
                if (t.box.intersects(area)) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.TOWER, t.id, t.box));
        });
        ServerEvents.STOPPED.register(s -> {
            OFFERS.clear();
            LIFT_CD.clear();
            NPCS.clear();
            GEO.clear();
            TowerRewards.clearCache();
        });
        PlayerEvents.LEAVE.register(pl -> { OFFERS.remove(pl.getUUID()); LIFT_CD.remove(pl.getUUID()); });
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal(CMD)
                .then(Commands.literal("tcg").executes(ctx -> choose(ctx, false)))
                .then(Commands.literal("pokemon").executes(ctx -> choose(ctx, true)))
                .then(Commands.literal("status").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    TowerState.Tower t = TowerState.get(p.serverLevel()).towerAt(p.blockPosition());
                    if (t == null) p.displayClientMessage(Component.translatable("tcgshop.tower.not_inside").withStyle(ChatFormatting.GRAY), false);
                    else status(p, t);
                    return 1;
                }))
                .then(Commands.literal("reset").requires(src -> src.hasPermission(2)).executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    TowerState st = TowerState.get(p.serverLevel());
                    TowerState.Tower t = st.towerAt(p.blockPosition());
                    if (t == null) { ctx.getSource().sendFailure(Component.translatable("tcgshop.tower.not_inside")); return 0; }
                    TowerState.Progress pr = t.of(p.getUUID());
                    pr.mask = 0;
                    pr.lossUntil = 0;
                    t.claimed.remove(p.getUUID());
                    st.setDirty();
                    ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.tower.reset_done"), false);
                    return 1;
                }))));
    }

    /** 1.9.0: Cosmetics.buildExtras entries (pure: no registry or config access). */
    public static List<Cosmetics.Extra> cosmetics() {
        return List.of(new Cosmetics.Extra("tower_conqueror", Cosmetics.Kind.PLAYMAT, Cosmetics.Rule.CHALLENGE, 0, 0xFF1B2A4A, 0xFFF2C14E));
    }

    // ------------------------------------------------------------------ anchor: record, hydrate, NPCs

    private static void anchorTick(ServerLevel level, BlockPos anchor, StructureAnchorBlockEntity be, @Nullable ServerPlayer nearest, double distSq) {
        StructureDesign d = be.design();
        if (d == null) return;
        TowerState st = TowerState.get(level);
        String id = be.structureId();
        TowerState.Tower t = st.byId(id);
        if (t == null) t = st.add(id, be.designId(), anchor, be.facing(), be.seed(), d.box(anchor, be.facing()));
        if (nearest == null) return;
        if (!t.hydrated) hydrate(level, st, t);
        ensureNpcs(level, t, d);
    }

    /** Places the prize pedestal with its seeded card (once; retried while no card could be rolled). */
    private static void hydrate(ServerLevel level, TowerState st, TowerState.Tower t) {
        Geo g = geo(t);
        if (g == null || g.prize() == null || !level.isLoaded(g.prize())) return;
        BlockPos pos = g.prize();
        if (!level.getBlockState(pos).is(TowerBlocks.PRIZE))
            level.setBlock(pos, TowerBlocks.PRIZE.defaultBlockState().setValue(TowerPrizeBlock.FACING, g.prizeFacing()), 3);
        if (!(level.getBlockEntity(pos) instanceof TowerPrizeBlockEntity be)) return;
        boolean firstOnly = TowerConfig.FIRST_ONLY.equals(TowerConfig.INSTANCE.towerPrizeMode);
        if (be.card().isEmpty() && !(firstOnly && t.prizeTaken)) {
            ItemStack card = TowerRewards.rollPrize(t.seed);
            if (card.isEmpty()) return; // no priced card yet: try again on the next visit
            be.setup(t.id, card);
        } else if (!t.id.equals(be.towerId())) be.setup(t.id, be.card());
        t.hydrated = true;
        st.setDirty();
    }

    private static void ensureNpcs(ServerLevel level, TowerState.Tower t, StructureDesign d) {
        UUID[] ids = NPCS.computeIfAbsent(t.id, k -> new UUID[THEMES.length]);
        for (int floor = 0; floor < THEMES.length; floor++) {
            UUID u = ids[floor];
            if (u != null) {
                Entity e = level.getEntity(u);
                if (e != null && e.isAlive()) continue;
            }
            StructureDesign.Marker m = marker(d, floor == 0 ? "receptionist" : "master", floor);
            if (m == null) continue;
            BlockPos pos = d.markerPos(t.anchor, t.facing, m);
            if (!level.isLoaded(pos)) continue;
            TowerMasterEntity e = TcgEntities.TOWER_MASTER.create(level);
            if (e == null) continue;
            float yaw = d.markerFacing(t.facing, m).toYRot();
            e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0);
            e.setYHeadRot(yaw);
            e.setYBodyRot(yaw);
            RandomSource r = RandomSource.create(t.seed * 31 + floor);
            Component name = floor == 0 ? Component.translatable("tcgshop.tower.receptionist.name", NAMES[0])
                    : Component.translatable("tcgshop.tower.master.name", NAMES[floor], floor);
            e.setup(t.id, floor, name, NpcIdentity.randomSkin(r, FEMALE[floor] ? NpcIdentity.Sex.FEMALE : NpcIdentity.Sex.MALE));
            if (level.addFreshEntity(e)) ids[floor] = e.getUUID();
        }
    }

    @Nullable
    private static StructureDesign.Marker marker(StructureDesign d, String type, int floor) {
        for (StructureDesign.Marker m : d.markers(type)) if (m.floor() == floor) return m;
        return null;
    }

    @Nullable
    private static Geo geo(TowerState.Tower t) {
        Geo g = GEO.get(t.id);
        if (g != null) return g;
        StructureDesign d = StructureDesign.get(TowerStructure.FOLDER, t.designId);
        if (d == null) return null;
        BlockPos[] lift = new BlockPos[6], arrive = new BlockPos[7];
        for (StructureDesign.Marker m : d.markers("lift")) if (m.floor() >= 0 && m.floor() <= 5) lift[m.floor()] = d.markerPos(t.anchor, t.facing, m);
        for (StructureDesign.Marker m : d.markers("arrive")) if (m.floor() >= 1 && m.floor() <= 6) arrive[m.floor()] = d.markerPos(t.anchor, t.facing, m);
        int[] walk = new int[7];
        for (int k = 0; k <= 6; k++) {
            if (k <= 5 && lift[k] != null) walk[k] = lift[k].getY() + 1;
            else if (arrive[k] != null) walk[k] = arrive[k].getY();
            else walk[k] = k == 0 ? t.anchor.getY() + 1 : walk[k - 1] + 8;
        }
        StructureDesign.Marker pm = d.markers("prize").isEmpty() ? null : d.markers("prize").get(0);
        g = new Geo(lift, arrive, walk, pm == null ? null : d.markerPos(t.anchor, t.facing, pm),
                pm == null ? Direction.NORTH : d.markerFacing(t.facing, pm));
        GEO.put(t.id, g);
        return g;
    }

    // ------------------------------------------------------------------ the lift

    /** The floor a y level belongs to (0..6) by the walk levels. Pure (selftest). */
    static int floorAt(int[] walkY, double y) {
        int cur = 0;
        for (int k = 0; k < walkY.length; k++) if (walkY[k] <= Math.floor(y + 0.5)) cur = k;
        return cur;
    }

    /**
     * A player stepped on (or clicked) a lift pad of floor {@code floor}. Up: needs that floor cleared (the lobby is
     * open); goes to the next floor's arrival spot. Down (sneaking): to the pad of the floor below.
     */
    static void onLift(ServerPlayer p, BlockPos pos, int floor, boolean down, boolean clicked) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Long until = LIFT_CD.get(p.getUUID());
        if (until != null && now < until) return;
        TowerState.Tower t = TowerState.get(level).towerAt(pos);
        if (t == null) return; // a lift outside any recorded tower does nothing
        Geo g = geo(t);
        if (g == null) return;
        BlockPos target;
        if (down) {
            int cur = floorAt(g.walkY(), p.getY());
            if (cur <= 0 || g.lift()[cur - 1] == null) return;
            target = g.lift()[cur - 1].above();
        } else {
            int to = Math.min(6, floor + 1);
            target = g.arrive()[to];
            if (target == null || target.getY() <= p.getY() + 1) {
                if (clicked) p.displayClientMessage(Component.translatable("tcgshop.tower.lift.down_hint").withStyle(ChatFormatting.GRAY), true);
                return; // the vault's exit pad: only goes down
            }
            if (!TowerState.has(t.mask(p.getUUID()), floor)) {
                LIFT_CD.put(p.getUUID(), now + LIFT_COOLDOWN);
                p.displayClientMessage(Component.translatable("tcgshop.tower.lift.locked", floor).withStyle(ChatFormatting.RED), true);
                return;
            }
        }
        LIFT_CD.put(p.getUUID(), now + LIFT_COOLDOWN);
        level.sendParticles(ParticleTypes.PORTAL, p.getX(), p.getY() + 1, p.getZ(), 20, 0.3, 0.6, 0.3, 0.2);
        p.teleportTo(level, target.getX() + 0.5, target.getY(), target.getZ() + 0.5, p.getYRot(), p.getXRot());
        level.playSound(null, target, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.6f, 1.6f);
        int arrived = floorAt(g.walkY(), target.getY());
        p.displayClientMessage(Component.translatable(arrived == 6 ? "tcgshop.tower.lift.vault" : arrived == 0 ? "tcgshop.tower.lift.lobby"
                : "tcgshop.tower.lift.floor", arrived, Component.translatable("tcgshop.tower.theme." + THEMES[Math.min(5, arrived)])).withStyle(ChatFormatting.AQUA), true);
    }

    // ------------------------------------------------------------------ Floor Masters

    public static void interact(ServerPlayer p, TowerMasterEntity master) {
        ServerLevel level = p.serverLevel();
        TowerState.Tower t = TowerState.get(level).byId(master.towerId());
        if (t == null) return;
        int floor = master.floor();
        if (floor == 0) { status(p, t); return; }
        String why = blocked(p, t, floor, level.getGameTime());
        if (why != null) {
            p.displayClientMessage(Component.translatable(why, floor - 1, minutesLeft(t, p.getUUID(), level.getGameTime())).withStyle(ChatFormatting.GOLD), false);
            return;
        }
        OFFERS.put(p.getUUID(), new Offer(t.id, floor, master.getId(), level.dimension(), level.getGameTime()));
        PtcgDuels.warmUp();
        MutableComponent line = Component.translatable("tcgshop.tower.offer", Component.literal(NAMES[floor]).withStyle(ChatFormatting.AQUA), floor,
                Component.translatable("tcgshop.tower.theme." + THEMES[floor])).withStyle(ChatFormatting.YELLOW);
        p.displayClientMessage(line, false);
        MutableComponent buttons = Component.literal("  ").append(button("tcgshop.tower.choice.tcg", "/" + CMD + " tcg", "tcgshop.tower.choice.tcg_hint",
                ChatFormatting.GREEN, Component.translatable("tcgshop.ptcg.ai_name." + PtcgDuels.LEVELS[TowerConfig.INSTANCE.tcgLevels[floor - 1]])));
        if (TrainerBattle.available())
            buttons.append("  ").append(button("tcgshop.tower.choice.pokemon", "/" + CMD + " pokemon", "tcgshop.tower.choice.pokemon_hint",
                    ChatFormatting.RED, TowerConfig.INSTANCE.pokemonTeamSizes[floor - 1]));
        p.displayClientMessage(buttons, false);
    }

    private static Component button(String key, String cmd, String hint, ChatFormatting color, Object hintArg) {
        return Component.literal("[").append(Component.translatable(key)).append("]").withStyle(s -> s.withColor(color).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable(hint, hintArg))));
    }

    /** Why that floor cannot be challenged now (a translation key taking (previous floor, minutes left)), or null. */
    @Nullable
    private static String blocked(ServerPlayer p, TowerState.Tower t, int floor, long now) {
        int mask = t.mask(p.getUUID());
        if (TowerState.has(mask, floor)) return "tcgshop.tower.why.beaten";
        if (!TowerState.has(mask, floor - 1)) return "tcgshop.tower.why.order";
        TowerState.Progress pr = t.peek(p.getUUID());
        if (pr != null && pr.lossUntil > now) return "tcgshop.tower.why.cooldown";
        if (PtcgDuels.busy(p.getUUID()) || TrainerBattle.active(p.getUUID())) return "tcgshop.tower.why.busy";
        return null;
    }

    private static long minutesLeft(TowerState.Tower t, UUID p, long now) {
        TowerState.Progress pr = t.peek(p);
        return pr == null || pr.lossUntil <= now ? 0 : (pr.lossUntil - now + 1199) / 1200;
    }

    private static int choose(CommandContext<CommandSourceStack> ctx, boolean pokemon) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        Offer o = OFFERS.remove(p.getUUID());
        if (o == null || !o.dim().equals(level.dimension()) || level.getGameTime() - o.at() > OFFER_TICKS) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.no_offer").withStyle(ChatFormatting.GRAY), true);
            return 0;
        }
        if (!(level.getEntity(o.entityId()) instanceof TowerMasterEntity master) || master.distanceToSqr(p) > 10 * 10) {
            p.displayClientMessage(Component.translatable("tcgshop.duelist.too_far").withStyle(ChatFormatting.GRAY), true);
            return 0;
        }
        TowerState.Tower t = TowerState.get(level).byId(o.towerId());
        if (t == null) return 0;
        String why = blocked(p, t, o.floor(), level.getGameTime());
        if (why != null) {
            p.displayClientMessage(Component.translatable(why, o.floor() - 1, minutesLeft(t, p.getUUID(), level.getGameTime())).withStyle(ChatFormatting.GOLD), false);
            return 0;
        }
        return pokemon ? startPokemon(p, master, t, o.floor()) : startTcg(p, t, o.floor());
    }

    private static int startTcg(ServerPlayer p, TowerState.Tower t, int floor) {
        TowerConfig c = TowerConfig.INSTANCE;
        MinecraftServer server = p.getServer();
        ResourceKey<Level> dim = p.serverLevel().dimension();
        UUID who = p.getUUID();
        String towerId = t.id;
        String forced = c.tcgForcedDecks[floor - 1].isBlank() ? null : c.tcgForcedDecks[floor - 1];
        p.displayClientMessage(Component.translatable("tcgshop.tower.start_tcg", floor, Component.literal(NAMES[floor]).withStyle(ChatFormatting.AQUA))
                .withStyle(ChatFormatting.YELLOW), false);
        try {
            PtcgDuels.startAi(p, null, PtcgDuels.Mode.CHALLENGE, c.tcgLevels[floor - 1], NAMES[floor], c.tcgFormat, forced, null,
                    (winner, outcome) -> onResult(server, dim, towerId, floor, who,
                            winner != null && winner.equals(who) ? Res.WIN : outcome == 1 ? Res.LOSS : outcome == -1 ? Res.DRAW : Res.NO_START));
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[tower] could not start a duel: {}", ex.toString());
            return 0;
        }
        return 1;
    }

    private static int startPokemon(ServerPlayer p, TowerMasterEntity master, TowerState.Tower t, int floor) {
        if (!TrainerBattle.available()) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.err.failed").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        TowerConfig c = TowerConfig.INSTANCE;
        int best = TrainerBattle.bestPartyLevel(p);
        if (best <= 0) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.err." + TrainerBattle.ERR_NO_POKEMON).withStyle(ChatFormatting.RED), false);
            return 0;
        }
        int lvl = teamLevel(best, floor);
        List<String> team = TrainerBattle.teamFromPool(POOLS.get(floor), p.getRandom(), c.pokemonTeamSizes[floor - 1], lvl);
        MinecraftServer server = p.getServer();
        ResourceKey<Level> dim = p.serverLevel().dimension();
        UUID who = p.getUUID();
        String towerId = t.id;
        String err = TrainerBattle.start(p, master, NAMES[floor], team, c.pokemonSkill[floor - 1],
                (srv, player, r, reason) -> onResult(srv, dim, towerId, floor, player, r == TrainerBattle.Result.WIN ? Res.WIN : Res.LOSS));
        if (err != null) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.err." + err).withStyle(ChatFormatting.RED), false);
            return 0;
        }
        p.displayClientMessage(Component.translatable("tcgshop.tower.start_pokemon", floor, Component.literal(NAMES[floor]).withStyle(ChatFormatting.AQUA),
                team.size(), lvl).withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    /** Team level for a floor: best party level + the floor's bonus, clamped. Pure (selftest). */
    static int teamLevel(int bestPartyLevel, int floor) {
        TowerConfig c = TowerConfig.INSTANCE;
        return Math.max(c.pokemonMinLevel, Math.min(c.pokemonMaxLevel, bestPartyLevel + c.pokemonLevelBonus[Math.max(0, Math.min(4, floor - 1))]));
    }

    private static void onResult(@Nullable MinecraftServer server, ResourceKey<Level> dim, String towerId, int floor, UUID who, Res res) {
        if (server == null) return;
        ServerLevel w = server.getLevel(dim);
        if (w == null) return;
        TowerState st = TowerState.get(w);
        TowerState.Tower t = st.byId(towerId);
        if (t == null) return;
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        switch (res) {
            case WIN -> {
                TowerState.Progress pr = t.of(who);
                boolean first = !TowerState.has(pr.mask, floor);
                pr.mask = TowerState.with(pr.mask, floor);
                pr.lossUntil = 0;
                st.setDirty();
                if (p != null && first) TowerRewards.floorCleared(p, floor, TowerState.all(pr.mask));
            }
            case LOSS -> {
                TowerState.Progress pr = t.of(who);
                pr.lossUntil = w.getGameTime() + TowerConfig.INSTANCE.cooldownTicks();
                st.setDirty();
                if (p != null) p.displayClientMessage(Component.translatable("tcgshop.tower.lost", floor, TowerConfig.INSTANCE.lossCooldownMinutes)
                        .withStyle(ChatFormatting.RED), false);
            }
            case DRAW -> {
                if (p != null) p.displayClientMessage(Component.translatable("tcgshop.tower.draw").withStyle(ChatFormatting.GRAY), false);
            }
            case NO_START -> { /* the duel told the player why */ }
        }
    }

    // ------------------------------------------------------------------ status and the vault

    static void status(ServerPlayer p, TowerState.Tower t) {
        int mask = t.mask(p.getUUID());
        long now = p.serverLevel().getGameTime();
        p.displayClientMessage(Component.translatable("tcgshop.tower.welcome").withStyle(ChatFormatting.GOLD), false);
        p.displayClientMessage(Component.translatable("tcgshop.tower.rules").withStyle(ChatFormatting.GRAY), false);
        p.displayClientMessage(Component.translatable("tcgshop.tower.status", TowerState.count(mask), TowerState.FLOORS).withStyle(ChatFormatting.YELLOW), false);
        long left = minutesLeft(t, p.getUUID(), now);
        if (left > 0) p.displayClientMessage(Component.translatable("tcgshop.tower.why.cooldown", 0, left).withStyle(ChatFormatting.RED), false);
        Geo g = geo(t);
        if (g != null && g.prize() != null && p.serverLevel().isLoaded(g.prize()) && p.serverLevel().getBlockEntity(g.prize()) instanceof TowerPrizeBlockEntity be
                && !be.card().isEmpty())
            p.displayClientMessage(Component.translatable("tcgshop.tower.prize_info", be.card().getHoverName().copy().withStyle(ChatFormatting.LIGHT_PURPLE),
                    Component.literal(PriceService.format(CardSales.unitValue(be.card()))).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GRAY), false);
    }

    public static void claimPrize(ServerPlayer p, TowerPrizeBlockEntity be) {
        ServerLevel level = p.serverLevel();
        TowerState st = TowerState.get(level);
        TowerState.Tower t = st.byId(be.towerId());
        if (t == null) t = st.towerAt(be.getBlockPos());
        if (t == null) return;
        boolean firstOnly = TowerConfig.FIRST_ONLY.equals(TowerConfig.INSTANCE.towerPrizeMode);
        int mask = t.mask(p.getUUID());
        ItemStack card = be.card();
        if (!TowerState.all(mask)) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.prize.locked", TowerState.count(mask), TowerState.FLOORS).withStyle(ChatFormatting.RED), true);
            return;
        }
        if (t.claimed.contains(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.prize.claimed").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (card.isEmpty() || !TowerState.mayClaim(firstOnly, true, false, t.prizeTaken)) {
            p.displayClientMessage(Component.translatable("tcgshop.tower.prize.empty").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ItemStack give = card.copyWithCount(1);
        t.claimed.add(p.getUUID());
        if (firstOnly) {
            t.prizeTaken = true;
            be.clearCard();
        }
        st.setDirty();
        if (!p.getInventory().add(give)) p.drop(give, false);
        CardAdvancements.grant(p, "tower_prize");
        p.displayClientMessage(Component.translatable("tcgshop.tower.prize.got", card.getHoverName().copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .withStyle(ChatFormatting.GOLD), false);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, be.getBlockPos().getX() + 0.5, be.getBlockPos().getY() + 1, be.getBlockPos().getZ() + 0.5,
                40, 0.4, 0.6, 0.4, 0.3);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
    }

    /** Selftest: the protected box of a tower id (null if unknown). */
    @Nullable
    static AABB boxOf(ServerLevel level, String id) {
        TowerState.Tower t = TowerState.get(level).byId(id);
        return t == null ? null : t.box;
    }
}
