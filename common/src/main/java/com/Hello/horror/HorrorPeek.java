package com.Hello.horror;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public class HorrorPeek {
    /** Если в игре он наклоняется внутрь укрытия, а не наружу, поменяй на true */
    private static final boolean SWAP_SIDES = true;
    private static final int COVER_HEIGHT = 3;

    private static boolean isCover(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return !s.isAir() && s.canOcclude() && s.getFluidState().isEmpty();
    }

    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    /** Ставит сталкера за подходящим укрытием перед игроком. force = true для команды (без проверки "уже есть сталкер"). */
    public static boolean trySpawn(ServerLevel level, Player player, boolean force) {
        if (!force && !level.getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(96)).isEmpty()) {
            return false;
        }

        RandomSource rnd = level.random;
        Vec3 look = player.getLookAngle();
        double base = Math.atan2(look.z, look.x);

        for (int attempt = 0; attempt < 40; attempt++) {
            double ang = base + Math.toRadians(rnd.nextInt(101) - 50); // впереди, ±50°
            double dist = 20 + rnd.nextInt(21);
            int x = Mth.floor(player.getX() + Math.cos(ang) * dist);
            int z = Mth.floor(player.getZ() + Math.sin(ang) * dist);

            BlockPos probe = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(probe)) continue;

            BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
            if (Math.abs(spot.getY() - player.getBlockY()) > 8) continue;
            if (!level.getBlockState(spot.below()).canOcclude()) continue;
            if (!isOpen(level, spot) || !isOpen(level, spot.above()) || !isOpen(level, spot.above(2))) continue;

            // Направление на игрока, привязанное к одной из четырёх сторон света
            double dx = player.getX() - (spot.getX() + 0.5);
            double dz = player.getZ() - (spot.getZ() + 0.5);
            int cx = 0, cz = 0;
            if (Math.abs(dx) > Math.abs(dz)) cx = dx > 0 ? 1 : -1;
            else cz = dz > 0 ? 1 : -1;

            // Укрытие: столб блоков между сталкером и игроком
            BlockPos cover = spot.offset(cx, 0, cz);
            boolean ok = true;
            for (int h = 0; h < COVER_HEIGHT && ok; h++) {
                ok = isCover(level, cover.above(h));
            }
            if (!ok) continue;

            // Свободная сторона, откуда можно выглянуть
            int[][] sides = {{-cz, cx}, {cz, -cx}};
            int[] free = new int[2];
            int count = 0;
            for (int i = 0; i < 2; i++) {
                int px = sides[i][0], pz = sides[i][1];
                BlockPos beside = cover.offset(px, 0, pz);
                BlockPos room = spot.offset(px, 0, pz);
                if (isOpen(level, beside.above()) && isOpen(level, beside.above(2))
                        && isOpen(level, room) && isOpen(level, room.above()) && isOpen(level, room.above(2))) {
                    free[count++] = i;
                }
            }
            if (count == 0) continue;
            int[] leanDir = sides[free[rnd.nextInt(count)]];

            StalkerEntity stalker = ModEntities.STALKER.get().create(level);
            if (stalker == null) return false;

            double sx = spot.getX() + 0.5, sz = spot.getZ() + 0.5;
            float yaw = (float) (Mth.atan2(player.getZ() - sz, player.getX() - sx) * (180.0 / Math.PI)) - 90.0F;
            stalker.moveTo(sx, spot.getY(), sz, yaw, 0F);
            stalker.setYBodyRot(yaw);
            stalker.setYHeadRot(yaw);

            // Левая сторона сущности в мире: (cos yaw, sin yaw)
            double yawRad = Math.toRadians(yaw);
            double leftDot = leanDir[0] * Math.cos(yawRad) + leanDir[1] * Math.sin(yawRad);
            int side = leftDot > 0 ? 1 : 2;           // 1 = peek_left, 2 = peek_right
            if (SWAP_SIDES) side = 3 - side;

            stalker.setupPeek(30 + rnd.nextInt(50), side, HorrorPhases.phaseOf(player));
            level.addFreshEntity(stalker);
            return true;
        }
        return false;
    }
}