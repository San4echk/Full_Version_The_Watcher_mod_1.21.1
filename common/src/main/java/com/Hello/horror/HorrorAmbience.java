package com.Hello.horror;

import dev.architectury.event.events.common.LifecycleEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** «Мир шепчет»: мелкие необъяснимые изменения рядом с игроком, пока сталкер поблизости */
public class HorrorAmbience {
    private static final Map<UUID, Long> NEXT = new HashMap<>();
    private static final Map<UUID, Long> NEXT_SIGN = new HashMap<>();
    private static final Map<BlockPos, Long> CLOSE_AT = new HashMap<>();    // сундуки, которые надо закрыть
    private static final Map<BlockPos, Long> RELIGHT_AT = new HashMap<>();  // огни, которые надо зажечь обратно

    private static final String[][] SIGNS = {
            {"", "behind", "you", ""},
            {"", "I SEE", "YOU", ""},
            {"", "don't", "look away", ""},
            {"", "NOT", "ALONE", ""},
            {"", "turn", "around", ""},
            {"", "%s", "", ""}                  // ник игрока
    };

    public static void init() {
        LifecycleEvent.SERVER_STOPPING.register(server -> {
            NEXT.clear();
            NEXT_SIGN.clear();
            CLOSE_AT.clear();
            RELIGHT_AT.clear();
        });
    }

    public static void reset(UUID id) {
        NEXT.remove(id);
        NEXT_SIGN.remove(id);
    }

    /** Раз в секунду для каждого игрока */
    public static void tick(ServerLevel level, Player player, long now) {
        processPending(level, now);

        HorrorConfig cfg = HorrorConfig.get();
        if (!player.getTags().contains(StalkerEntity.SEEN_TAG)) return;
        UUID id = player.getUUID();

        boolean near = !level.getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(60), s -> !s.isMirage()).isEmpty();
        if (cfg.ambience && near && now >= NEXT.getOrDefault(id, 0L) && level.random.nextInt(15) == 0) {
            if (run(level, player, null)) {
                NEXT.put(id, now + 20L * 10);
            }
        }

        if (cfg.signs && HorrorWindow.isNight(level)
                && now >= NEXT_SIGN.getOrDefault(id, 0L) && level.random.nextInt(1200) == 0) {
            if (placeSign(level, player)) {
                NEXT_SIGN.put(id, now + 20L * 60 * 20);
            }
        }
    }

    /** kind: "door", "chest", "flicker", "torch" или null для случайного действия */
    public static boolean run(ServerLevel level, Player player, String kind) {
        long now = level.getGameTime();
        if (kind == null) {
            return switch (level.random.nextInt(8)) {
                case 0, 1, 2 -> door(level, player);
                case 3, 4 -> chest(level, player, now);
                case 5, 6 -> flicker(level, player, now);
                default -> wrongTorch(level, player);
            };
        }
        return switch (kind) {
            case "door" -> door(level, player);
            case "chest" -> chest(level, player, now);
            case "flicker" -> flicker(level, player, now);
            default -> wrongTorch(level, player);
        };
    }

    // ---------- Отложенные действия: закрыть сундук, зажечь огонь ----------

    private static void processPending(ServerLevel level, long now) {
        Iterator<Map.Entry<BlockPos, Long>> it = CLOSE_AT.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> e = it.next();
            if (now < e.getValue()) continue;
            BlockState s = level.getBlockState(e.getKey());
            if (s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST)) {
                level.blockEvent(e.getKey(), s.getBlock(), 1, 0);
                level.playSound(null, e.getKey(), SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 0.9F);
            }
            it.remove();
        }

        it = RELIGHT_AT.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> e = it.next();
            if (now < e.getValue()) continue;
            BlockState s = level.getBlockState(e.getKey());
            if (isLightSource(s) && s.hasProperty(BlockStateProperties.LIT)
                    && !s.getValue(BlockStateProperties.LIT)) {
                level.setBlock(e.getKey(), s.setValue(BlockStateProperties.LIT, true), 3);
            }
            it.remove();
        }
    }

    // ---------- Действия ----------

    private static List<BlockPos> scan(ServerLevel level, BlockPos c, int r, int h, Predicate<BlockState> test) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -h, -r), c.offset(r, h, r))) {
            if (test.test(level.getBlockState(p))) out.add(p.immutable());
        }
        return out;
    }

    private static BlockPos pick(ServerLevel level, List<BlockPos> list) {
        return list.get(level.random.nextInt(list.size()));
    }

    private static boolean door(ServerLevel level, Player player) {
        List<BlockPos> doors = scan(level, player.blockPosition(), 12, 4, s ->
                s.is(BlockTags.WOODEN_DOORS) && s.hasProperty(DoorBlock.HALF)
                        && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER);
        if (doors.isEmpty()) return false;

        BlockPos pos = pick(level, doors);
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof DoorBlock door)) return false;
        door.setOpen(null, level, s, pos, !s.getValue(DoorBlock.OPEN));
        return true;
    }

    private static boolean chest(ServerLevel level, Player player, long now) {
        List<BlockPos> chests = scan(level, player.blockPosition(), 12, 4,
                s -> s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST));
        if (chests.isEmpty()) return false;

        BlockPos pos = pick(level, chests);
        BlockState s = level.getBlockState(pos);
        level.blockEvent(pos, s.getBlock(), 1, 1);       // открыть крышку
        level.playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 0.8F);
        CLOSE_AT.put(pos, now + 20L * (3 + level.random.nextInt(3)));
        return true;
    }

    private static boolean isLightSource(BlockState s) {
        return s.is(BlockTags.CAMPFIRES) || s.is(BlockTags.CANDLES)
                || s.is(BlockTags.CANDLE_CAKES) || s.is(Blocks.REDSTONE_LAMP);
    }

    private static boolean flicker(ServerLevel level, Player player, long now) {
        List<BlockPos> lights = scan(level, player.blockPosition(), 12, 5, s ->
                isLightSource(s) && s.hasProperty(BlockStateProperties.LIT)
                        && s.getValue(BlockStateProperties.LIT));
        if (lights.isEmpty()) {
            // Нет подходящих огней: просто моргает экран
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, false));
            return true;
        }
        BlockPos pos = pick(level, lights);
        BlockState s = level.getBlockState(pos);
        level.setBlock(pos, s.setValue(BlockStateProperties.LIT, false), 3);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3F, 0.8F);
        RELIGHT_AT.put(pos, now + 10);
        return true;
    }

    private static boolean wrongTorch(ServerLevel level, Player player) {
        List<BlockPos> torches = scan(level, player.blockPosition(), 14, 5,
                s -> s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH));
        if (torches.isEmpty()) return false;

        BlockPos pos = pick(level, torches);
        BlockState s = level.getBlockState(pos);
        BlockState replacement = s.is(Blocks.WALL_TORCH)
                ? Blocks.SOUL_WALL_TORCH.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
                s.getValue(BlockStateProperties.HORIZONTAL_FACING))
                : Blocks.SOUL_TORCH.defaultBlockState();
        level.setBlock(pos, replacement, 3);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3F, 0.7F);
        return true;
    }

    // ---------- Таблички ----------

    public static boolean placeSign(ServerLevel level, Player player) {
        RandomSource rnd = level.random;
        Vec3 look = player.getLookAngle();
        double base = Math.atan2(look.z, look.x);

        for (int attempt = 0; attempt < 30; attempt++) {
            double ang = base + Math.toRadians(rnd.nextInt(81) - 40);   // впереди, ±40°
            double dist = 7 + rnd.nextInt(6);
            int x = Mth.floor(player.getX() + Math.cos(ang) * dist);
            int z = Mth.floor(player.getZ() + Math.sin(ang) * dist);

            BlockPos probe = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(probe)) continue;

            BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
            if (Math.abs(spot.getY() - player.getBlockY()) > 4) continue;
            if (!level.getBlockState(spot).isAir()) continue;
            if (!level.getBlockState(spot.below()).isFaceSturdy(level, spot.below(), Direction.UP)) continue;
            if (!level.canSeeSky(spot)) continue;

            // Табличка смотрит лицом на игрока
            double dx = player.getX() - (x + 0.5);
            double dz = player.getZ() - (z + 0.5);
            float yaw = (float) (Mth.atan2(-dx, dz) * (180.0 / Math.PI));
            int rotation = Mth.floor(yaw * 16.0F / 360.0F + 0.5F) & 15;

            level.setBlock(spot, Blocks.OAK_SIGN.defaultBlockState()
                    .setValue(StandingSignBlock.ROTATION, rotation), 3);

            if (level.getBlockEntity(spot) instanceof SignBlockEntity sign) {
                String[] lines = SIGNS[rnd.nextInt(SIGNS.length)];
                SignText text = new SignText();
                for (int i = 0; i < 4; i++) {
                    String line = lines[i].replace("%s", HorrorConfig.nameFor(player));
                    text = text.setMessage(i, Component.literal(line));
                }
                sign.setText(text, true);
                sign.setChanged();
                BlockState st = level.getBlockState(spot);
                level.sendBlockUpdated(spot, st, st, 3);
            }
            return true;
        }
        return false;
    }
}