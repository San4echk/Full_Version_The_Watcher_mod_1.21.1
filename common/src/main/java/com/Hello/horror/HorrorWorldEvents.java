package com.Hello.horror;

import dev.architectury.event.events.common.LifecycleEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Редкие ночные ивенты: на пару минут мир ведёт себя странно */
public class HorrorWorldEvents {

    public enum Type {
        BLACKOUT(120, "Blackout"),
        WHISPERS(180, "Whispers"),
        HUNT(300, "The Great Hunt"),
        CALM(120, "Dead Calm");

        public final int seconds;
        public final String title;

        Type(int seconds, String title) {
            this.seconds = seconds;
            this.title = title;
        }
    }

    private static final Map<UUID, Type> ACTIVE = new HashMap<>();
    private static final Map<UUID, Long> ENDS = new HashMap<>();
    private static final Map<UUID, Long> NEXT = new HashMap<>();
    private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();

    public static void init() {
        // Состояние живёт только в памяти: при остановке мира чистим, чтобы оно не перетекало в другой мир
        LifecycleEvent.SERVER_STOPPING.register(server -> {
            ACTIVE.clear();
            ENDS.clear();
            NEXT.clear();
            BARS.values().forEach(ServerBossEvent::removeAllPlayers);
            BARS.clear();
        });
    }

    public static void reset(UUID id) {
        ACTIVE.remove(id);
        ENDS.remove(id);
        NEXT.remove(id);
        removeBar(id);
    }

    public static void start(ServerLevel level, Player player, Type type) {
        UUID id = player.getUUID();
        ACTIVE.put(id, type);
        ENDS.put(id, level.getGameTime() + 20L * type.seconds);

        removeBar(id);
        if (HorrorConfig.get().eventBar && player instanceof ServerPlayer sp) {
            ServerBossEvent bar = new ServerBossEvent(Component.literal(type.title),
                    type == Type.HUNT ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.PURPLE,
                    BossEvent.BossBarOverlay.PROGRESS);
            bar.setDarkenScreen(false);
            bar.setPlayBossMusic(false);
            bar.setCreateWorldFog(false);
            bar.addPlayer(sp);
            BARS.put(id, bar);
        }
    }

    public static void stop(UUID id) {
        ACTIVE.remove(id);
        ENDS.remove(id);
        removeBar(id);
    }

    private static void removeBar(UUID id) {
        ServerBossEvent bar = BARS.remove(id);
        if (bar != null) bar.removeAllPlayers();
    }

    private static void updateBar(Player player, Type type, long now) {
        ServerBossEvent bar = BARS.get(player.getUUID());
        if (bar == null || !(player instanceof ServerPlayer sp)) return;
        if (!bar.getPlayers().contains(sp)) bar.addPlayer(sp);   // игрок мог перезайти или возродиться

        long left = Math.max(0, ENDS.getOrDefault(player.getUUID(), 0L) - now);
        int secs = (int) (left / 20);
        bar.setProgress(Mth.clamp(left / (20f * type.seconds), 0f, 1f));
        bar.setName(Component.literal(type.title + "  " + secs / 60 + ":" + String.format("%02d", secs % 60)));
    }

    /** Раз в секунду для каждого игрока */
    public static void tick(ServerLevel level, Player player, long now) {
        HorrorConfig cfg = HorrorConfig.get();
        UUID id = player.getUUID();

        Type active = ACTIVE.get(id);
        if (active != null) {
            if (now >= ENDS.getOrDefault(id, 0L)) {
                // Достижение только тем, кто всё это время был жив (после смерти tickCount обнуляется)
                if (player.tickCount >= 20L * active.seconds) {
                    HorrorAdvancements.award(player, active.name().toLowerCase());
                }
                stop(id);
                return;
            }
            updateBar(player, active, now);
            run(level, player, active);
            return;
        }

        if (!cfg.worldEvents) return;
        if (!player.getTags().contains(StalkerEntity.SEEN_TAG)) return;
        if (!HorrorWindow.isNight(level)) return;

        // Первый ивент не раньше чем через 5 минут после того, как условия впервые выполнились
        if (!NEXT.containsKey(id)) {
            NEXT.put(id, now + 20L * 60 * 5);
            return;
        }
        if (now < NEXT.get(id)) return;
        if (level.random.nextInt(300) != 0) return;

        Type[] all = Type.values();
        start(level, player, all[level.random.nextInt(all.length)]);
        int base = Math.max(1, cfg.eventCooldownMinutes);
        NEXT.put(id, now + 20L * 60 * (base + level.random.nextInt(Math.max(1, base / 2))));
    }

    private static void run(ServerLevel level, Player player, Type type) {
        switch (type) {
            case BLACKOUT -> blackout(level, player);
            case WHISPERS -> {
                if (player instanceof ServerPlayer sp && level.random.nextInt(12) == 0) {
                    HorrorSanity.trigger(level, sp);
                }
            }
            case HUNT -> {
                if (level.random.nextInt(30) == 0 && level.getEntitiesOfClass(StalkerEntity.class,
                        player.getBoundingBox().inflate(96)).isEmpty()) {
                    HorrorEvents.spawnBehind(level, player, true);
                }
            }
            case CALM -> calm(level, player);
        }
    }

    // ---------- Блэкаут ----------

    private static boolean isTorch(BlockState s) {
        return s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH)
                || s.is(Blocks.SOUL_TORCH) || s.is(Blocks.SOUL_WALL_TORCH);
    }

    private static boolean isFlame(BlockState s) {
        if (isTorch(s)) return true;
        return (s.is(BlockTags.CAMPFIRES) || s.is(BlockTags.CANDLES) || s.is(BlockTags.CANDLE_CAKES))
                && s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT);
    }

    private static void blackout(ServerLevel level, Player player) {
        BlockPos c = player.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-14, -5, -14), c.offset(14, 5, 14))) {
            if (isFlame(level.getBlockState(pos))) {
                found.add(pos.immutable());
            }
        }
        // Не больше трёх источников за секунду: гаснут по очереди, а не все сразу
        for (int i = 0; i < 3 && !found.isEmpty(); i++) {
            BlockPos pos = found.remove(level.random.nextInt(found.size()));
            BlockState s = level.getBlockState(pos);
            if (isTorch(s)) {
                level.removeBlock(pos, false);
            } else {
                level.setBlock(pos, s.setValue(BlockStateProperties.LIT, false), 3);
            }
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 1.0F);
        }
    }

    // ---------- Затишье ----------

    private static void calm(ServerLevel level, Player player) {
        Vec3 look = player.getLookAngle();
        // Все смотрят в одну точку у игрока за спиной
        double tx = player.getX() - look.x * 24;
        double tz = player.getZ() - look.z * 24;

        for (Animal a : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(24, 8, 24))) {
            if (a.isVehicle() || (a instanceof TamableAnimal t && t.isTame())) continue;
            a.getNavigation().stop();
            float yaw = (float) (Math.atan2(tz - a.getZ(), tx - a.getX()) * (180.0 / Math.PI)) - 90.0F;
            a.setYRot(yaw);
            a.setYHeadRot(yaw);
            a.setYBodyRot(yaw);
            a.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 6, false, false, false));
        }

        // Жителей загоняем по домам раз в 5 секунд
        long gt = level.getGameTime();
        if (gt % 100 < 20) {
            for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(40, 12, 40))) {
                v.getBrain().setMemory(MemoryModuleType.HEARD_BELL_TIME, gt);
            }
        }
    }
}