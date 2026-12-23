package com.Hello.horror;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** «Рассудок-лайт»: скрытая тревога игрока и галлюцинации без шкалы и интерфейса */
public class HorrorSanity {
    private static final Map<UUID, Integer> UNEASE = new HashMap<>();
    private static final Map<UUID, Long> NEXT = new HashMap<>();

    public static void reset(UUID id) {
        UNEASE.remove(id);
        NEXT.remove(id);
    }

    /** Раз в секунду для каждого игрока */
    public static void tick(ServerLevel level, Player player, long now) {
        HorrorConfig cfg = HorrorConfig.get();
        if (!cfg.hallucinations || !(player instanceof ServerPlayer sp)) return;
        if (!player.getTags().contains(StalkerEntity.SEEN_TAG)) return;

        UUID id = player.getUUID();
        boolean dark = level.getMaxLocalRawBrightness(player.blockPosition()) <= 5;
        boolean near = !level.getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(48), s -> !s.isMirage()).isEmpty();

        int u = UNEASE.getOrDefault(id, 0);
        u = Mth.clamp(u + ((dark && near) ? 1 : -2), 0, 120);
        UNEASE.put(id, u);

        if (u < 20 || now < NEXT.getOrDefault(id, 0L)) return;
        int odds = Math.max(2, 14 - u / 10);
        if (level.random.nextInt(odds) != 0) return;

        trigger(level, sp);
        UNEASE.put(id, Math.max(0, u - 15));
        NEXT.put(id, now + 20L * cfg.hallucinationCooldownSeconds);
    }

    /** Запускает одну случайную галлюцинацию (используется и командой для тестов) */
    public static void trigger(ServerLevel level, ServerPlayer p) {
        RandomSource rnd = level.random;
        Vec3 look = p.getLookAngle();
        double bx = -look.x, bz = -look.z;
        double len = Math.sqrt(bx * bx + bz * bz);
        if (len < 0.01) { bx = 0; bz = 1; len = 1; }
        bx /= len;
        bz /= len;

        switch (rnd.nextInt(5)) {
            case 0 -> soundAt(p, ModSounds.STALKER_STEP.get(),
                    p.getX() + bx * 3, p.getY(), p.getZ() + bz * 3, 0.9F, 0.9F);
            case 1 -> soundAt(p, ModSounds.STALKER_AMBIENT.get(),
                    p.getX() + bx * 1.5, p.getY() + 1, p.getZ() + bz * 1.5, 0.8F, 0.9F);
            case 2 -> soundAt(p, rnd.nextBoolean() ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.CHEST_OPEN,
                    p.getX() + (rnd.nextDouble() - 0.5) * 14, p.getY(),
                    p.getZ() + (rnd.nextDouble() - 0.5) * 14, 1.0F, 0.8F);
            case 3 -> p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false, false));
            default -> spawnMirage(level, p);
        }
    }

    private static void soundAt(ServerPlayer p, SoundEvent ev, double x, double y, double z, float vol, float pitch) {
        p.connection.send(new ClientboundSoundPacket(
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(ev), SoundSource.HOSTILE,
                x, y, z, vol, pitch, p.level().random.nextLong()));
    }

    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    private static void spawnMirage(ServerLevel level, Player player) {
        RandomSource rnd = level.random;
        for (int i = 0; i < 25; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            double dist = 24 + rnd.nextInt(17);
            int x = Mth.floor(player.getX() + Math.cos(ang) * dist);
            int z = Mth.floor(player.getZ() + Math.sin(ang) * dist);

            BlockPos probe = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(probe)) continue;

            BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
            if (Math.abs(spot.getY() - player.getBlockY()) > 6) continue;
            if (!level.getBlockState(spot.below()).canOcclude()) continue;
            if (!isOpen(level, spot) || !isOpen(level, spot.above()) || !isOpen(level, spot.above(2))) continue;
            if (level.getMaxLocalRawBrightness(spot) > 7) continue;

            StalkerEntity s = ModEntities.STALKER.get().create(level);
            if (s == null) return;
            double sx = spot.getX() + 0.5, sz = spot.getZ() + 0.5;
            float yaw = (float) (Mth.atan2(player.getZ() - sz, player.getX() - sx) * (180.0 / Math.PI)) - 90.0F;
            s.moveTo(sx, spot.getY(), sz, yaw, 0F);
            s.setYBodyRot(yaw);
            s.setYHeadRot(yaw);
            s.setupMirage();
            level.addFreshEntity(s);
            return;
        }
    }
}