package com.Hello.horror;

import dev.architectury.event.events.common.TickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import net.minecraft.world.phys.AABB;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public class HorrorEvents {
    private static final long COOLDOWN_TICKS = 20L * 60 * 5; // случайное появление не чаще раза в 5 минут
    private static final Map<UUID, Long> NEXT_ALLOWED = new HashMap<>();
    private static final Map<UUID, Long> NEXT_PEEK = new HashMap<>();
    private static final Map<UUID, Long> NEXT_WINDOW = new HashMap<>();
    private static final Map<UUID, Long> NEXT_WAVE = new HashMap<>();
    private static final java.util.Set<UUID> IN_VOID = new java.util.HashSet<>();
    private static final Map<UUID, Long> RETURN_AT = new HashMap<>();
    private static final Map<UUID, Long> NEXT_WHISPER = new HashMap<>();
    private static final String[] WHISPERS = {
            "%s.",
            "Don't turn around, %s.",
            "%s... I can see you.",
            "Still awake, %s?",
            "Where are you going, %s?",
            "It's so dark out there, %s.",
            "You can't ignore me, %s.",
            "Just ignore it, %s.",
            "Go on. Ignore me. See what happens."
    };

    public static void init() {
        TickEvent.PLAYER_POST.register(HorrorEvents::onPlayerTick);
        BlockEvent.BREAK.register((level, pos, state, player, xp) -> {
            if (level instanceof ServerLevel serverLevel) {
                for (StalkerEntity s : serverLevel.getEntitiesOfClass(StalkerEntity.class,
                        new AABB(pos).inflate(40))) {
                    s.hearNoise(player);
                }
            }
            return EventResult.pass();
        });
    }

    /** Вызывается, когда моб исчез после скримера: назначаем время возвращения */
    public static void scheduleReturn(ServerLevel level, UUID playerId) {
        long delay = (long) (20L * (90 + level.random.nextInt(120)) * HorrorConfig.get().returnMul()); // от 1.5 до 3.5 минут
        RETURN_AT.put(playerId, level.getGameTime() + delay);
    }

    public static void resetPlayer(UUID playerId) {
        NEXT_PEEK.remove(playerId);
        RETURN_AT.remove(playerId);
        NEXT_ALLOWED.remove(playerId);
        NEXT_WINDOW.remove(playerId);
        HorrorSleep.reset(playerId);
        NEXT_WHISPER.remove(playerId);
        NEXT_WAVE.remove(playerId);
        HorrorWorldEvents.reset(playerId);
        HorrorAmbience.reset(playerId);
        HorrorAdvancements.resetNight(playerId);
        HorrorScare.reset(playerId);
    }

    public static void whisper(Player player, ServerLevel level) {
        String line;
        if (HorrorConfig.get().easterEggs && level.random.nextInt(67) == 0) {
            line = "six... seven.";
        } else {
            line = String.format(WHISPERS[level.random.nextInt(WHISPERS.length)],
                    HorrorConfig.nameFor(player));
        }
        player.sendSystemMessage(Component.literal(line)
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    private static void onPlayerTick(Player player) {
        if (!(player.level() instanceof ServerLevel level)) return;
        if (player.tickCount % 20 != 0) return;
        if (player.isCreative() || player.isSpectator()) return;
        if (level.dimension() != Level.OVERWORLD) return;

        long now = level.getGameTime();
        HorrorSleep.tick(level, player, now);
        HorrorSanity.tick(level, player, now);
        HorrorWorldEvents.tick(level, player, now);
        HorrorAmbience.tick(level, player, now);
        HorrorAdvancements.tickNight(level, player);

        // Пасхалка: упал за край мира
        if (HorrorConfig.get().easterEggs) {
            boolean below = player.getY() < level.getMinBuildHeight() - 10;
            if (below && IN_VOID.add(player.getUUID())) {
                level.playSound(null, player.blockPosition(), SoundEvents.BEACON_AMBIENT,
                        SoundSource.AMBIENT, 2.0F, 1.9F);
                player.sendSystemMessage(Component.literal("noclip.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            } else if (!below) {
                IN_VOID.remove(player.getUUID());
            }
        }

        // 1. Возвращение после скримера
        Long returnAt = RETURN_AT.get(player.getUUID());
        if (returnAt != null) {
            if (now >= returnAt && spawnBehind(level, player, true)) {
                RETURN_AT.remove(player.getUUID());
            }
            return; // пока он «ушёл», случайных появлений нет
        }

        // Обращение по нику
        if (HorrorConfig.get().nameWhispers
                && player.getTags().contains(StalkerEntity.SEEN_TAG)
                && now >= NEXT_WHISPER.getOrDefault(player.getUUID(), 0L)
                && level.random.nextInt(300) == 0
                && !level.getEntitiesOfClass(StalkerEntity.class, player.getBoundingBox().inflate(60)).isEmpty()) {
            whisper(player, level);
            NEXT_WHISPER.put(player.getUUID(), now + 20L * 60 * 25);
        }

        // Подглядывание из-за укрытия
        if (HorrorConfig.get().peeking
                && player.getTags().contains(StalkerEntity.SEEN_TAG)
                && now >= NEXT_PEEK.getOrDefault(player.getUUID(), 0L)
                && level.getMaxLocalRawBrightness(player.blockPosition()) <= 9) {
            int ph = HorrorPhases.phaseOf(player);
            int peekOdds = Math.max(1, (int) ((ph >= 3 ? 900 : 300) / HorrorConfig.get().spawnMul()));
            if (level.random.nextInt(peekOdds) == 0 && HorrorPeek.trySpawn(level, player, false)) {
                NEXT_PEEK.put(player.getUUID(), now + 20L * 60 * 4);
            }
        }

        // Наблюдатель в окне
        if (HorrorConfig.get().windowWatcher
                && player.getTags().contains(StalkerEntity.SEEN_TAG)
                && now >= NEXT_WINDOW.getOrDefault(player.getUUID(), 0L)
                && HorrorWindow.isNight(level)
                && HorrorWindow.playerIsInside(level, player)) {
            int windowOdds = Math.max(1, (int) (400 / HorrorConfig.get().spawnMul()));
            if (level.random.nextInt(windowOdds) == 0 && HorrorWindow.trySpawn(level, player, false)) {
                NEXT_WINDOW.put(player.getUUID(), now + 20L * 60 * 6);
            }
        }

        // Дружелюбный сталкер машет рукой издалека
        if (HorrorConfig.get().easterEggs
                && player.getTags().contains(StalkerEntity.SEEN_TAG)
                && now >= NEXT_WAVE.getOrDefault(player.getUUID(), 0L)) {
            int waveOdds = Math.max(1, (int) (900 / HorrorConfig.get().spawnMul()));
            if (level.random.nextInt(waveOdds) == 0 && HorrorWave.trySpawn(level, player, false)) {
                NEXT_WAVE.put(player.getUUID(), now + 20L * 60 * 15);
            }
        }

        // 2. Случайное появление за спиной (только тем, кто его видел)
        if (!HorrorConfig.get().appearBehind) return;
        if (!player.getTags().contains(StalkerEntity.SEEN_TAG)) return;
        if (now < NEXT_ALLOWED.getOrDefault(player.getUUID(), 0L)) return;
        int odds = Math.max(1, (int) (600 / HorrorConfig.get().spawnMul()));
        if (level.random.nextInt(odds) != 0) return;
        if (level.getMaxLocalRawBrightness(player.blockPosition()) > 7) return;
        if (!level.getEntitiesOfClass(StalkerEntity.class, player.getBoundingBox().inflate(96)).isEmpty()) return;

        if (spawnBehind(level, player, false)) {
            NEXT_ALLOWED.put(player.getUUID(), now + COOLDOWN_TICKS);
        }
    }

    public static boolean spawnBehind(ServerLevel level, Player player, boolean hunting) {
        Vec3 look = player.getLookAngle();
        double dx = -look.x, dz = -look.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.01) return false;
        dx /= len;
        dz /= len;

        double dist = 22 + level.random.nextInt(10);
        int x = Mth.floor(player.getX() + dx * dist);
        int z = Mth.floor(player.getZ() + dz * dist);

        BlockPos probe = new BlockPos(x, player.getBlockY(), z);
        if (!level.hasChunkAt(probe)) return false;

        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
        if (Math.abs(ground.getY() - player.getBlockY()) > 6) return false;

        StalkerEntity stalker = ModEntities.STALKER.get().create(level);
        if (stalker == null) return false;

        stalker.moveTo(x + 0.5, ground.getY(), z + 0.5, level.random.nextFloat() * 360F, 0F);
        stalker.setTarget(player);
        if (hunting) {
            stalker.startHunting();
        }
        level.addFreshEntity(stalker);
        return true;
    }
}