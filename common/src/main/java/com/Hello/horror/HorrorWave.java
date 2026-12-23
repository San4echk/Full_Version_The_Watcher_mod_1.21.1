package com.Hello.horror;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class HorrorWave {

    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    /** force = true для команды: без проверки «рядом уже есть сталкер» */
    public static boolean trySpawn(ServerLevel level, Player player, boolean force) {
        if (!force && !level.getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(96)).isEmpty()) {
            return false;
        }

        RandomSource rnd = level.random;
        Vec3 look = player.getLookAngle();
        double base = Math.atan2(look.z, look.x);
        Vec3 eye = player.getEyePosition();

        for (int attempt = 0; attempt < 40; attempt++) {
            double ang = base + Math.toRadians(rnd.nextInt(81) - 40);   // впереди, ±40°
            double dist = 26 + rnd.nextInt(13);
            int x = Mth.floor(player.getX() + Math.cos(ang) * dist);
            int z = Mth.floor(player.getZ() + Math.sin(ang) * dist);

            BlockPos probe = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(probe)) continue;

            BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
            if (Math.abs(spot.getY() - player.getBlockY()) > 6) continue;
            if (!level.getBlockState(spot.below()).canOcclude()) continue;
            if (!isOpen(level, spot) || !isOpen(level, spot.above()) || !isOpen(level, spot.above(2))) continue;

            // Его должно быть видно: между головой сталкера и глазами игрока нет блоков
            Vec3 head = new Vec3(spot.getX() + 0.5, spot.getY() + 1.8, spot.getZ() + 0.5);
            if (level.clip(new ClipContext(eye, head, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) continue;

            StalkerEntity stalker = ModEntities.STALKER.get().create(level);
            if (stalker == null) return false;

            double sx = spot.getX() + 0.5, sz = spot.getZ() + 0.5;
            float yaw = (float) (Mth.atan2(player.getZ() - sz, player.getX() - sx) * (180.0 / Math.PI)) - 90.0F;
            stalker.moveTo(sx, spot.getY(), sz, yaw, 0F);
            stalker.setYBodyRot(yaw);
            stalker.setYHeadRot(yaw);
            stalker.setupWave(HorrorPhases.phaseOf(player));
            level.addFreshEntity(stalker);
            return true;
        }
        return false;
    }
}