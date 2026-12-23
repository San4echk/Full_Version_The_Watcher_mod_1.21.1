package com.Hello.horror;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public class HorrorWindow {

    public static boolean isNight(ServerLevel level) {
        long t = level.getDayTime() % 24000L;
        return t >= 13000 && t <= 23000;
    }

    /** Игрок под крышей и рядом есть искусственный свет */
    public static boolean playerIsInside(ServerLevel level, Player player) {
        BlockPos pos = player.blockPosition();
        return !level.canSeeSky(pos) && level.getBrightness(LightLayer.BLOCK, pos) >= 8;
    }

    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    private static boolean transparent(BlockState s, ServerLevel level, BlockPos pos) {
        return s.isAir()
                || s.is(BlockTags.IMPERMEABLE)           // блоки стекла
                || s.getBlock() instanceof IronBarsBlock // панели и решётки
                || s.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean canSee(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        int steps = (int) (d.length() / 0.25);
        BlockPos last = null;
        for (int i = 1; i < steps; i++) {
            BlockPos bp = BlockPos.containing(from.add(d.scale(i / (double) steps)));
            if (bp.equals(last)) continue;
            last = bp;
            if (!transparent(level.getBlockState(bp), level, bp)) return false;
        }
        return true;
    }

    /** force = true для команды: без проверок «ночь», «в доме» и «уже есть сталкер» */
    public static boolean trySpawn(ServerLevel level, Player player, boolean force) {
        if (!force) {
            if (!isNight(level) || !playerIsInside(level, player)) return false;
            if (!level.getEntitiesOfClass(StalkerEntity.class,
                    player.getBoundingBox().inflate(96)).isEmpty()) return false;
        }

        RandomSource rnd = level.random;
        Vec3 eye = player.getEyePosition();

        for (int attempt = 0; attempt < 40; attempt++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            double dist = 7 + rnd.nextInt(6);
            int x = Mth.floor(player.getX() + Math.cos(ang) * dist);
            int z = Mth.floor(player.getZ() + Math.sin(ang) * dist);

            BlockPos probe = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(probe)) continue;

            BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
            if (Math.abs(spot.getY() - player.getBlockY()) > 4) continue;
            if (!level.getBlockState(spot.below()).canOcclude()) continue;
            if (!isOpen(level, spot) || !isOpen(level, spot.above()) || !isOpen(level, spot.above(2))) continue;
            if (!level.canSeeSky(spot)) continue; // стоит снаружи, а не в соседней комнате

            Vec3 head = new Vec3(spot.getX() + 0.5, spot.getY() + 1.8, spot.getZ() + 0.5);
            if (!canSee(level, eye, head)) continue;

            StalkerEntity stalker = ModEntities.STALKER.get().create(level);
            if (stalker == null) return false;

            double sx = spot.getX() + 0.5, sz = spot.getZ() + 0.5;
            float yaw = (float) (Mth.atan2(player.getZ() - sz, player.getX() - sx) * (180.0 / Math.PI)) - 90.0F;
            stalker.moveTo(sx, spot.getY(), sz, yaw, 0F);
            stalker.setYBodyRot(yaw);
            stalker.setYHeadRot(yaw);
            stalker.setupWindow(HorrorPhases.phaseOf(player));
            level.addFreshEntity(stalker);
            return true;
        }
        return false;
    }
}