package com.Hello.horror;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.block.state.BlockState;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;

public class StalkerEntity extends Monster implements GeoEntity {

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.stalker.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.stalker.walk");
    public static final String SEEN_TAG = "horror_seen_stalker";
    private static final RawAnimation WAVE = RawAnimation.begin().thenLoop("animation.stalker.wave");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private boolean hunting = false;
    private int phase = 1;
    private boolean retreating = false;
    private int observeTicks;
    private boolean jumpscared = false;
    private UUID scareTarget;
    private boolean windowMode = false;
    private boolean mirageMode = false;
    private int ignoredTicks = 0;
    private boolean nameReacted = false;
    private boolean waveMode = false;

    public StalkerEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.observeTicks = (int) ((300 + this.random.nextInt(500)) * HorrorConfig.get().observeMul());
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.setPathfindingMalus(PathType.WATER_BORDER, 0.0F);
    }

    public boolean isHunting() {
        return hunting;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40.0)
                .add(Attributes.MOVEMENT_SPEED, 0.38)
                .add(Attributes.ATTACK_DAMAGE, 6.0)
                .add(Attributes.WATER_MOVEMENT_EFFICIENCY, 1.0)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    public static boolean checkStalkerSpawnRules(EntityType<StalkerEntity> type, ServerLevelAccessor level,
                                                 MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        if (spawnType == MobSpawnType.NATURAL) {
            var biome = level.getBiome(pos);
            int chance;
            if (!level.canSeeSky(pos)) {
                chance = 12;   // пещеры и закрытые места: реже всего
            } else if (biome.is(Biomes.DARK_FOREST)) {
                chance = 2;    // тёмный лес: чаще всего
            } else if (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA)) {
                chance = 4;
            } else {
                chance = 8;    // открытая местность
            }

            int scaled = Math.max(1, (int) Math.round(chance / HorrorConfig.get().spawnMul()));
            if (random.nextInt(scaled) != 0) return false;

            // Не больше одного сталкера в округе
            if (!level.getEntitiesOfClass(StalkerEntity.class, new AABB(pos).inflate(96)).isEmpty()) {
                return false;
            }
        }
        return Monster.checkMonsterSpawnRules(type, level, spawnType, pos, random);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(-1, new FleeLanternGoal(this));
        this.goalSelector.addGoal(0, new PeekHoldGoal(this));
        this.goalSelector.addGoal(0, new FreezeWhenWatchedGoal(this));
        this.goalSelector.addGoal(1, new FloatGoal(this));
        this.goalSelector.addGoal(2, new ObserveFromAfarGoal(this));
        this.goalSelector.addGoal(3, new HuntingMeleeGoal(this));
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.8));
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }


    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (peekMode) {
            if (peekPhase >= 3) {
                peekMode = false;
                hunting = true;
                this.entityData.set(PEEK_SIDE, 0);
            } else {
                retreating = true;
            }
            return super.hurt(source, amount);
        }
        if (this.phase >= 3) {
            this.hunting = true;
            this.firstMeeting = false;
        } else {
            this.retreating = true;
        }
        return super.hurt(source, amount);
    }

    // ---------- Пасхалки ----------

    private void tickEggs() {
        if (!HorrorConfig.get().easterEggs) return;

        // «Null»: редкий молчаливый сталкер. Бросок один раз на существо, метка хранится в NBT
        if (this.tickCount == 1 && !this.getTags().contains("horror_rolled")) {
            this.addTag("horror_rolled");
            if (this.random.nextInt(5000) == 0) {
                this.setCustomName(Component.literal("null"));
                this.setCustomNameVisible(true);
                this.setSilent(true);
            }
        }

        // «Не то имя»: ответ на определённое имя бирки
        if (!nameReacted && this.tickCount % 20 == 7 && this.hasCustomName()) {
            String n = this.getCustomName().getString().trim();
            if ("verity".equalsIgnoreCase(n)) {
                nameReacted = true;
                Player p = this.level().getNearestPlayer(this, 16);
                if (p != null) {
                    p.sendSystemMessage(Component.literal("That's not my name.")
                            .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
                }
            }
        }
    }

    /** «Ignore it»: он подбирается на несколько блоков ближе, пока на него долго не смотрят */
    private void creepCloser(LivingEntity target, double blocks) {
        if (!(this.level() instanceof ServerLevel sl)) return;
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < blocks + 8) return;

        int x = Mth.floor(this.getX() + dx / len * blocks);
        int z = Mth.floor(this.getZ() + dz / len * blocks);
        BlockPos probe = new BlockPos(x, this.getBlockY(), z);
        if (!sl.hasChunkAt(probe)) return;

        BlockPos ground = sl.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
        if (Math.abs(ground.getY() - this.getBlockY()) > 4) return;
        this.moveTo(x + 0.5, ground.getY(), z + 0.5, this.getYRot(), 0F);
    }

    // ---------- Следы присутствия ----------

    @Override
    public void remove(RemovalReason reason) {
        if (reason == RemovalReason.DISCARDED && !this.level().isClientSide
                && HorrorConfig.get().traces) {
            leaveTraces();
        }
        super.remove(reason);
    }

    private void leaveTraces() {
        if (mirageMode || this.tickCount < 100) return;      // мираж и мгновенные исчезновения следов не оставляют
        if (!(this.level() instanceof ServerLevel sl)) return;
        BlockPos at = this.blockPosition();
        RandomSource r = this.random;

        if (sl.canSeeSky(at)) {
            // 1. Вытоптанная земля
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos g = at.offset(dx, -1, dz);
                    if (sl.getBlockState(g).is(Blocks.GRASS_BLOCK) && r.nextInt(3) != 0) {
                        sl.setBlock(g, Blocks.COARSE_DIRT.defaultBlockState(), 3);
                    }
                }
            }
            // 2. Потухшая чёрная свеча рядом
            if (r.nextInt(4) == 0) {
                BlockPos c = at.offset(r.nextInt(5) - 2, 0, r.nextInt(5) - 2);
                if (sl.getBlockState(c).isAir()
                        && sl.getBlockState(c.below()).isFaceSturdy(sl, c.below(), Direction.UP)) {
                    sl.setBlock(c, Blocks.BLACK_CANDLE.defaultBlockState(), 3);
                }
            }
        }

        // 3. Ободранный ствол, если он выглядывал из-за дерева
        int side = getPeekSide();
        if (side == 1 || side == 2) {
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 3, 3))) {
                if (!sl.getBlockState(p).is(BlockTags.LOGS)) continue;
                double d = p.distSqr(at);
                if (d < bestDist) {
                    bestDist = d;
                    best = p.immutable();
                }
            }
            if (best != null) {
                while (sl.getBlockState(best.below()).is(BlockTags.LOGS)) {
                    best = best.below();            // идём к основанию ствола
                }
                for (int i = 0; i < 5; i++) {
                    BlockPos q = best.above(i);
                    BlockState stripped = strippedVersion(sl.getBlockState(q));
                    if (stripped == null) break;
                    sl.setBlock(q, stripped, 3);
                }
            }
        }
    }

    /** Ободранная версия бревна или null, если это не бревно или оно уже ободрано */
    private static BlockState strippedVersion(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id.getPath().startsWith("stripped_")) return null;

        ResourceLocation strippedId = ResourceLocation.fromNamespaceAndPath(
                id.getNamespace(), "stripped_" + id.getPath());
        var block = BuiltInRegistries.BLOCK.getOptional(strippedId);
        if (block.isEmpty()) return null;

        BlockState result = block.get().defaultBlockState();
        if (state.hasProperty(RotatedPillarBlock.AXIS)) {
            result = result.setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
        }
        return result;
    }

    // ---------- Подглядывание ----------

    public int getPeekSide() {
        return this.entityData.get(PEEK_SIDE);
    }

    public void setupPeek(int leanAt, int side, int phase) {
        this.peekMode = true;
        this.peekLeanAt = leanAt;
        this.peekSideTarget = side;
        this.peekPhase = phase;
    }

    public void setupWindow(int phase) {
        this.peekMode = true;      // переиспользуем механику подглядывания: стоит на месте, остальные цели молчат
        this.windowMode = true;
        this.peekLeanAt = -1;      // наклона нет, он просто стоит
        this.peekPhase = phase;
    }

    public void setupWave(int phase) {
        this.peekMode = true;
        this.waveMode = true;
        this.peekPhase = phase;
        this.entityData.set(PEEK_SIDE, 3);   // 3 = машет рукой
    }

    private void tickWave(Player p) {
        peekWatched = isWatchedBy(p) ? peekWatched + 1 : Math.max(0, peekWatched - 1);
        if (this.distanceToSqr(p) < 14 * 14) {
            endPeek(p);                       // подошли: в третьей фазе охота, иначе исчезает
        } else if (peekWatched > 20 * 7 || peekAge > 20 * 40) {
            this.discard();
        }
    }

    public boolean isMirage() {
        return mirageMode;
    }

    public boolean isSleepScene() {
        return sleepMode;
    }

    public void setupMirage() {
        this.peekMode = true;      // стоит на месте, остальные цели молчат
        this.mirageMode = true;
        this.peekPhase = 1;        // удар прогоняет его
    }

    private void tickMirage(Player p) {
        peekWatched = isWatchedBy(p) ? peekWatched + 1 : Math.max(0, peekWatched - 1);
        if (peekWatched > 12 || this.distanceToSqr(p) < 14 * 14 || peekAge > 20 * 25) {
            this.discard();
        }
    }

    public void setupSleep(UUID playerId) {
        this.peekMode = true;      // стоит на месте, остальные цели молчат
        this.sleepMode = true;
        this.sleeperId = playerId;
        this.peekPhase = 1;        // удар прогоняет его, а не включает охоту
        this.entityData.set(LOOMING, true);
    }

    private void tickSleep() {
        Player sleeper = sleeperId == null ? null : this.level().getPlayerByUUID(sleeperId);
        if (sleeper == null || peekAge > 20 * 60 * 3) {
            this.discard();
            return;
        }
        this.getLookControl().setLookAt(sleeper, 30.0F, 30.0F);
        if (sleeper.isSleeping()) return;

        // Игрок проснулся: он исчезает почти сразу
        wokeTicks++;
        if (wokeTicks == 1) HorrorAdvancements.award(sleeper, "sleep");
        if (wokeTicks > HorrorConfig.get().sleepLingerSeconds * 20) {
            this.discard();
        }
    }

    private void tickWindow(Player p) {
        if (isWatchedBy(p)) HorrorAdvancements.award(p, "window");
        peekWatched = isWatchedBy(p) ? peekWatched + 1 : Math.max(0, peekWatched - 1);
        boolean night = HorrorWindow.isNight((ServerLevel) this.level());

        if (this.distanceToSqr(p) < 6 * 6) {
            endPeek(p);            // подошли: в третьей фазе охота, иначе исчезает
        } else if (!night || peekAge > 20 * 45 || peekWatched > 20 * 8) {
            this.discard();
        }
    }


    private void tickPeek() {
        if (!peekMode) return;
        peekAge++;
        this.getNavigation().stop();
        this.setDeltaMovement(0, this.getDeltaMovement().y, 0);

        Player p = this.level().getNearestPlayer(this, 80);
        if (p == null) {
            if (peekAge > 100) this.discard();
            return;
        }
        this.getLookControl().setLookAt(p, 30.0F, 30.0F);

        if (waveMode) {
            tickWave(p);
            return;
        }

        if (mirageMode) {
            tickMirage(p);
            return;
        }

        if (sleepMode) {
            tickSleep();
            return;
        }

        if (windowMode) {
            tickWindow(p);
            return;
        }

        if (peekAge == peekLeanAt) {
            this.entityData.set(PEEK_SIDE, peekSideTarget);
        }
        if (getPeekSide() == 0) return;

        if (isWatchedBy(p)) HorrorAdvancements.award(p, "peek");
        peekLean++;
        peekWatched = isWatchedBy(p) ? peekWatched + 1 : Math.max(0, peekWatched - 1);

        double minDist = peekPhase <= 1 ? 8 : 5;
        HorrorConfig cfg = HorrorConfig.get();
        if (this.distanceToSqr(p) < minDist * minDist
                || peekWatched > cfg.peekWatchSeconds * 20
                || peekLean > cfg.peekMaxSeconds * 20) {
            endPeek(p);
        }
    }

    private void endPeek(Player p) {
        if (peekPhase >= 3) {          // в третьей фазе подглядывание кончается охотой
            peekMode = false;
            hunting = true;
            this.entityData.set(PEEK_SIDE, 0);
            this.setTarget(p);
            return;
        }
        this.discard();
    }

    // ---------- Реакция животных и жителей ----------

    private void makeMobsReact(boolean alsoVillagers) {
        for (Animal a : this.level().getEntitiesOfClass(Animal.class,
                this.getBoundingBox().inflate(24, 8, 24))) {
            if (a.isVehicle() || (a instanceof TamableAnimal t && t.isTame())) continue;
            a.getNavigation().stop();
            a.getLookControl().setLookAt(this, 30.0F, 30.0F);
            a.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 6, false, false, false));
        }
        if (alsoVillagers) {
            long now = this.level().getGameTime();
            for (Villager v : this.level().getEntitiesOfClass(Villager.class,
                    this.getBoundingBox().inflate(40, 12, 40))) {
                v.getBrain().setMemory(MemoryModuleType.HEARD_BELL_TIME, now);
            }
        }
    }

    // ---------- Реакция на свет и шум ----------

    private static final ResourceLocation LIGHT_MOD =
            ResourceLocation.fromNamespaceAndPath(HorrorMod.MOD_ID, "light_speed");
    private int lightState = 0;

    private void updateLightSpeed() {
        int light = this.level().getMaxLocalRawBrightness(this.blockPosition());
        int state = light <= 4 ? 1 : (light >= 12 ? -1 : 0);
        if (state == lightState) return;
        lightState = state;

        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(LIGHT_MOD);
        if (state != 0) {
            speed.addTransientModifier(new AttributeModifier(LIGHT_MOD,
                    state == 1 ? 0.2 : -0.25, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    /** Вызывается извне, когда рядом шумит игрок (например, ломает блок) */
    public void hearNoise(Player noisyPlayer) {
        if (!HorrorConfig.get().reactToNoise) return;
        if (hunting || firstMeeting) return;
        if (this.getTarget() == noisyPlayer) {
            observeTicks -= 60;
        }
    }

    public void startHunting() {
        this.hunting = true;
        this.firstMeeting = false;
    }



    // ---------- Эффекты присутствия ----------

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) return;
        if (retreating) {
            this.discard();
            return;
        }

        // Оберег и маяк: рядом с защищённым игроком сталкер растворяется
        if (this.tickCount % 20 == 3 && this.level() instanceof ServerLevel safeLevel) {
            Player nearP = safeLevel.getNearestPlayer(this, 40);
            if (nearP != null && HorrorSafety.isSafe(safeLevel, nearP)) {
                this.discard();
                return;
            }
        }

        if (this.tickCount % 20 == 1 && this.getTarget() instanceof Player phaseTarget) {
            this.phase = HorrorPhases.phaseOf(phaseTarget);
        }
        tickPeek();
        tickEggs();
        if (HorrorConfig.get().animalsReact && this.tickCount % 5 == 0) {
            makeMobsReact(this.tickCount % 100 == 0);
        }
        this.setAirSupply(this.getMaxAirSupply());

        if (screamTicks > 0 && --screamTicks == 0) {
            this.entityData.set(SCREAMING, false);
            vanishAfterScare();
            return;
        }
        if (this.tickCount % 10 == 0) {
            markPlayersWhoSawMe();
        }
        tickFirstMeeting();
        HorrorConfig cfg = HorrorConfig.get();
        if (cfg.reactToLight && this.tickCount % 20 == 0) {
            updateLightSpeed();
        }
        if (cfg.darknessEffect && this.tickCount % 40 == 0) {
            applyDarknessToNearbyPlayers();
        }
        if (this.tickCount % 100 == 0) {
            if (cfg.torchSnuffing && this.random.nextInt(3) == 0) snuffOutNearbyTorch();
            if (cfg.falseEvents && this.random.nextInt(4) == 0) playFalseEvent();
        }
        checkJumpscare();
    }

    private void applyDarknessToNearbyPlayers() {
        for (Player player : this.level().players()) {
            if (player.isCreative() || player.isSpectator()) continue;
            if (this.distanceToSqr(player) > 16 * 16) continue;
            if (HorrorSafety.lanternRadius(player) > 0) continue;       // с горящим фонарём тьма не действует
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0, false, false, false));
        }
    }

    private void snuffOutNearbyTorch() {
        BlockPos origin = this.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-8, -3, -8), origin.offset(8, 3, 8))) {
            var state = this.level().getBlockState(pos);
            if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)) {
                this.level().removeBlock(pos, false);
                this.level().playSound(null, pos, SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.BLOCKS, 0.6F, 1.0F);
                return; // один факел за раз
            }
        }
    }

    /** Если игрок хоть раз посмотрел на моба, запоминаем это */
    private void markPlayersWhoSawMe() {
        for (Player player : this.level().players()) {
            if (player.isCreative() || player.isSpectator()) continue;
            if (player.getTags().contains(SEEN_TAG)) continue;
            if (isWatchedBy(player)) {
                player.addTag(SEEN_TAG);
                HorrorAdvancements.award(player, "seen");
                if (HorrorConfig.get().firstMeeting) startFirstMeeting();
            }
        }
    }

    /** Ложные события: звуки рядом с игроком, пока самого моба не видно */
    private void playFalseEvent() {
        for (Player player : this.level().players()) {
            if (player.isCreative() || player.isSpectator()) continue;

            double distSqr = this.distanceToSqr(player);
            if (distSqr > 40 * 40 || distSqr < 8 * 8) continue;
            if (isWatchedBy(player)) continue;

            Vec3 look = player.getLookAngle();
            double bx = -look.x, bz = -look.z;
            double len = Math.sqrt(bx * bx + bz * bz);
            if (len < 0.01) continue;
            bx /= len;
            bz /= len;

            Vec3 p = player.position();
            switch (this.random.nextInt(3)) {
                case 0 -> // шаги за спиной
                        this.level().playSound(null, p.x + bx * 4, p.y, p.z + bz * 4,
                                ModSounds.STALKER_STEP.get(), SoundSource.HOSTILE, 0.9F, 0.9F);
                case 1 -> // дверь где-то рядом, хотя дверей нет
                        this.level().playSound(null,
                                p.x + (this.random.nextDouble() - 0.5) * 14, p.y,
                                p.z + (this.random.nextDouble() - 0.5) * 14,
                                this.random.nextBoolean() ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE,
                                SoundSource.BLOCKS, 1.0F, 0.8F);
                default -> // дыхание прямо за плечом
                        this.level().playSound(null, p.x + bx * 2, p.y + 1, p.z + bz * 2,
                                ModSounds.STALKER_AMBIENT.get(), SoundSource.HOSTILE, 0.8F, 1.0F);
            }
            return; // одно событие за раз
        }
    }

    /** Сталкер отступает от игрока с горящим фонарём, пока тот в радиусе света */
    static class FleeLanternGoal extends Goal {
        private final StalkerEntity mob;
        private Player light;

        FleeLanternGoal(StalkerEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (mob.peekMode) return false;                 // подглядывание, окно, сон и мираж не трогаем
            Player p = mob.level().getNearestPlayer(mob, 24);
            if (p == null) return false;
            double r = HorrorSafety.lanternRadius(p);
            if (r <= 0 || mob.distanceToSqr(p) > r * r) return false;
            light = p;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (light == null || !light.isAlive()) return false;
            double r = HorrorSafety.lanternRadius(light);
            return r > 0 && mob.distanceToSqr(light) <= (r + 3) * (r + 3);
        }

        @Override
        public void start() {
            if (mob.hunting) HorrorAdvancements.award(light, "lantern");   // «Light at the End»
            flee();
        }

        @Override
        public void tick() {
            if (mob.getNavigation().isDone()) flee();
            mob.getLookControl().setLookAt(light, 30.0F, 30.0F);   // отступает лицом к свету
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }

        private void flee() {
            Vec3 away = DefaultRandomPos.getPosAway(mob, 10, 4, light.position());
            if (away != null) mob.getNavigation().moveTo(away.x, away.y, away.z, 1.1);
        }
    }

    // ---------- Звуки (заглушки на ванильных) ----------

    @Override
    protected SoundEvent getAmbientSound() {
        if (this.isBeingWatched()) {
            return null;
        }
        return ModSounds.STALKER_AMBIENT.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.STALKER_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.STALKER_DEATH.get();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        this.playSound(ModSounds.STALKER_STEP.get(), 0.5F, 1.0F);
    }

    @Override
    protected float getSoundVolume() {
        return 0.6F;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 160; // примерно раз в 8 секунд, а не раз в 4
    }

    // ---------- GeckoLib ----------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 5, this::animate));
    }

    private PlayState animate(AnimationState<StalkerEntity> state) {
        if (this.entityData.get(LOOMING)) return state.setAndContinue(LOOM);
        int side = getPeekSide();
        if (side == 3) return state.setAndContinue(WAVE);
        if (side == 1) return state.setAndContinue(PEEK_LEFT);
        if (side == 2) return state.setAndContinue(PEEK_RIGHT);
        if (state.isMoving()) {
            return state.setAndContinue(WALK);
        }
        return state.setAndContinue(IDLE);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    // ---------- Механика «замираю, когда смотрят» ----------

    private boolean isWatchedBy(Player player) {
        if (this.distanceToSqr(player) > 64 * 64) return false;

        Vec3 look = player.getViewVector(1.0F).normalize();
        Vec3 toMob = new Vec3(
                this.getX() - player.getX(),
                this.getEyeY() - player.getEyeY(),
                this.getZ() - player.getZ()).normalize();

        return look.dot(toMob) > 0.6 && player.hasLineOfSight(this);
    }

    public boolean isBeingWatched() {
        if (!HorrorConfig.get().freezeForAnyViewer
                && this.getTarget() instanceof Player target) {
            return !target.isCreative() && !target.isSpectator() && isWatchedBy(target);
        }
        for (Player player : this.level().players()) {
            if (player.isCreative() || player.isSpectator()) continue;
            if (isWatchedBy(player)) return true;
        }
        return false;
    }

    // ---------- Первая встреча ----------

    private boolean firstMeeting = false;
    private int firstMeetingTicks = 0;

    private void startFirstMeeting() {
        if (peekMode) return;
        if (firstMeeting || hunting) return;
        firstMeeting = true;
        firstMeetingTicks = 80 + this.random.nextInt(80); // 4-8 секунд
    }

    private void tickFirstMeeting() {
        if (!firstMeeting) return;
        firstMeetingTicks--;
        if (firstMeetingTicks > 0) return;
        // Пропадает без звука, когда на него не смотрят (или если смотрят слишком долго)
        if (!isBeingWatched() || firstMeetingTicks < -600) {
            this.discard();
        }
    }

    static class FreezeWhenWatchedGoal extends Goal {
        private final StalkerEntity mob;

        FreezeWhenWatchedGoal(StalkerEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return !mob.peekMode && mob.isBeingWatched();
        }

        @Override
        public void start() {
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            mob.getNavigation().stop();
            mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
        }
    }

    /** Пока не охотится: стоит на расстоянии и смотрит на игрока */
    static class ObserveFromAfarGoal extends Goal {
        private final StalkerEntity mob;

        ObserveFromAfarGoal(StalkerEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = mob.getTarget();
            return !mob.peekMode && !mob.hunting && target != null && target.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public void tick() {
            LivingEntity target = mob.getTarget();
            if (target == null) return;

            double distSqr = mob.distanceToSqr(target);

            // Фаза 2: подкрадывается, пока на него не смотрят
            if (mob.phase == 2 && distSqr > 10 * 10) {
                mob.getNavigation().moveTo(target, 0.9);
            } else {
                mob.getNavigation().stop();
            }
            mob.getLookControl().setLookAt(target, 30.0F, 30.0F);

            // Первая встреча: не нападаем на того, кто его ещё не видел, и пока идёт сцена
            if (HorrorConfig.get().firstMeeting
                    && (mob.firstMeeting
                    || (target instanceof Player first && !first.getTags().contains(SEEN_TAG)))) {
                return;
            }

            // «Ignore it»: если на него долго не смотрят, он подбирается ближе
            if (HorrorConfig.get().easterEggs) {
                if (mob.isBeingWatched()) {
                    mob.ignoredTicks = 0;
                } else if (++mob.ignoredTicks > 20 * 60 && distSqr > 22 * 22) {
                    mob.ignoredTicks = 0;
                    mob.creepCloser(target, 6);
                }
            }

            // Фазы 1 и 2: никогда не нападает, а растворяется
            if (mob.phase < 3) {
                double giveUp = mob.phase == 1 ? 14 : 7;
                if (distSqr < giveUp * giveUp || --mob.observeTicks <= 0) {
                    mob.discard();
                }
                return;
            }

            // Фаза 3: прежнее поведение
            if (distSqr < 14 * 14) {
                mob.hunting = true;
                return;
            }

            int step = 1;
            if (HorrorConfig.get().reactToNoise && target instanceof Player p) {
                if (p.isCrouching()) {
                    if (mob.tickCount % 2 == 0) step = 0;
                } else if (p.isSprinting()) {
                    step = 2;
                }
            }
            mob.observeTicks -= step;
            if (mob.observeTicks <= 0) {
                mob.hunting = true;
            }
        }
    }

    /** Атака только в режиме охоты */
    static class HuntingMeleeGoal extends MeleeAttackGoal {
        private final StalkerEntity stalker;

        HuntingMeleeGoal(StalkerEntity mob) {
            super(mob, 1.2, false);
            this.stalker = mob;
        }

        @Override
        public boolean canUse() {
            return !stalker.peekMode && stalker.hunting && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return stalker.hunting && super.canContinueToUse();
        }
    }

    private static final EntityDataAccessor<Boolean> SCREAMING =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.BOOLEAN);
    private int screamTicks = 0;

    private static final EntityDataAccessor<Boolean> LOOMING =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation LOOM = RawAnimation.begin().thenPlayAndHold("animation.stalker.loom");
    private boolean sleepMode = false;
    private UUID sleeperId;
    private int wokeTicks, wokeWatched;

    private static final EntityDataAccessor<Integer> PEEK_SIDE =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.INT);
    private boolean peekMode = false;
    private int peekAge, peekLeanAt, peekLean, peekWatched, peekSideTarget, peekPhase;
    private static final RawAnimation PEEK_LEFT = RawAnimation.begin().thenPlayAndHold("animation.stalker.peek_left");
    private static final RawAnimation PEEK_RIGHT = RawAnimation.begin().thenPlayAndHold("animation.stalker.peek_right");

    public boolean isScreaming() {
        return this.entityData.get(SCREAMING);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LOOMING, false);
        builder.define(SCREAMING, false);
        builder.define(PEEK_SIDE, 0);
    }

    private void checkJumpscare() {
        if (jumpscared || !hunting) return;
        if (!(this.getTarget() instanceof Player player)) return;
        if (player.isCreative() || player.isSpectator()) return;
        double reach = HorrorConfig.get().jumpscareDistance;
        if (this.distanceToSqr(player) > reach * reach) return;
        if (!this.hasLineOfSight(player)) return;
        if (!(this.level() instanceof ServerLevel sl)) return;

        jumpscared = true;
        scareTarget = player.getUUID();

        // Ложный скример или лимит: он просто замирает рядом в тишине и растворяется
        if (HorrorScare.decide(sl, player) == HorrorScare.Result.FAKE) {
            this.peekMode = true;          // стоит на месте, остальные цели молчат
            this.hunting = false;
            this.peekPhase = 1;
            this.getNavigation().stop();
            this.screamTicks = 40;         // через 2 секунды растворится, как после обычного скримера
            return;
        }

        HorrorAdvancements.award(player, "caught");
        float volume = HorrorConfig.get().streamerMode ? 1.0F : 2.0F;
        sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                ModSounds.STALKER_SCREAM.get(), SoundSource.HOSTILE, volume, 1.0F);

        this.entityData.set(SCREAMING, true);
        this.screamTicks = 18;
    }

    private void vanishAfterScare() {
        if (!(this.level() instanceof ServerLevel serverLevel)) return;

        serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE,
                this.getX(), this.getY() + 1.0, this.getZ(),
                30, 0.3, 0.9, 0.3, 0.02);

        if (scareTarget != null) {
            HorrorEvents.scheduleReturn(serverLevel, scareTarget);
        }
        this.discard();
    }

    static class PeekHoldGoal extends Goal {
        private final StalkerEntity mob;

        PeekHoldGoal(StalkerEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return mob.peekMode;
        }

        @Override
        public boolean canContinueToUse() {
            return mob.peekMode;
        }

        @Override
        public void tick() {
            mob.getNavigation().stop();
        }
    }

}