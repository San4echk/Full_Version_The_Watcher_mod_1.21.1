package com.Hello.horror;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class HorrorSleep {
    private static final Map<UUID, Long> NEXT_SLEEP = new HashMap<>();
    private static final Set<UUID> ROLLED = new HashSet<>();

    public static void reset(UUID id) {
        NEXT_SLEEP.remove(id);
        ROLLED.remove(id);
    }

    /** Вызывается раз в секунду для каждого игрока */
    public static void tick(ServerLevel level, Player player, long now) {
        HorrorConfig cfg = HorrorConfig.get();
        UUID id = player.getUUID();
        if (!player.isSleeping()) {
            ROLLED.remove(id);
            return;
        }

        // Со сталкером рядом уснуть не получится
        if (cfg.sleepDisturb && player instanceof ServerPlayer sp && player.getSleepTimer() >= 30
                && player.getTags().contains(StalkerEntity.SEEN_TAG)) {
            boolean other = !level.getEntitiesOfClass(StalkerEntity.class, player.getBoundingBox().inflate(48),
                    s -> !s.isMirage() && !s.isSleepScene()).isEmpty();
            if (other) {
                sp.stopSleepInBed(true, true);
                sp.displayClientMessage(Component.literal("You can't sleep. Something is out there."), true);
                return;
            }
        }

        if (!cfg.sleepScene || !ROLLED.add(id)) return;   // бросок кубика один раз за сон
        if (!player.getTags().contains(StalkerEntity.SEEN_TAG)) return;
        if (now < NEXT_SLEEP.getOrDefault(id, 0L)) return;

        int odds = Math.max(1, (int) (cfg.sleepChance / cfg.spawnMul()));
        if (level.random.nextInt(odds) != 0) return;

        if (trySpawn(level, player, false)) {
            NEXT_SLEEP.put(id, now + 20L * 60 * 12);
        }
    }

    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    public static boolean trySpawn(ServerLevel level, Player player, boolean force) {
        if (!force && !level.getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(96)).isEmpty()) {
            return false;
        }
        BlockPos bed = player.getSleepingPos().orElse(null);
        if (bed == null) return false;

        // Ближайшее свободное место у кровати: сначала вплотную, потом через блок
        BlockPos spot = null;
        for (int r = 1; r <= 2 && spot == null; r++) {
            List<BlockPos> found = new ArrayList<>();
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos p = bed.offset(dx, 0, dz);
                    if (level.getBlockState(p.below()).canOcclude()
                            && isOpen(level, p) && isOpen(level, p.above()) && isOpen(level, p.above(2))) {
                        found.add(p);
                    }
                }
            }
            if (!found.isEmpty()) spot = found.get(level.random.nextInt(found.size()));
        }
        if (spot == null) return false;

        StalkerEntity stalker = ModEntities.STALKER.get().create(level);
        if (stalker == null) return false;

        double sx = spot.getX() + 0.5, sz = spot.getZ() + 0.5;
        float yaw = (float) (Mth.atan2(bed.getZ() + 0.5 - sz, bed.getX() + 0.5 - sx) * (180.0 / Math.PI)) - 90.0F;
        stalker.moveTo(sx, spot.getY(), sz, yaw, 0F);
        stalker.setYBodyRot(yaw);
        stalker.setYHeadRot(yaw);
        stalker.setupSleep(player.getUUID());
        level.addFreshEntity(stalker);

        // Тихий низкий скрип дерева рядом с кроватью
        level.playSound(null, bed, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.7F, 0.6F);
        return true;
    }
}