package com.Hello.horror;

import dev.architectury.event.events.common.LifecycleEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Защита от сталкера: оберег и действующий маяк */
public class HorrorSafety {
    private static final Map<UUID, Long> AMULET_UNTIL = new HashMap<>();
    private static final Map<UUID, long[]> BEACON_CACHE = new HashMap<>();   // {время проверки, результат}

    public static void init() {
        LifecycleEvent.SERVER_STOPPING.register(server -> {
            AMULET_UNTIL.clear();
            BEACON_CACHE.clear();
        });
    }

    public static void activateAmulet(ServerLevel level, Player player) {
        AMULET_UNTIL.put(player.getUUID(),
                level.getGameTime() + 20L * HorrorConfig.get().amuletSeconds);
    }

    /** Защищён ли игрок: действует оберег или рядом действующий маяк */
    public static boolean isSafe(ServerLevel level, Player player) {
        long now = level.getGameTime();
        UUID id = player.getUUID();
        if (AMULET_UNTIL.getOrDefault(id, 0L) > now) return true;

        HorrorConfig cfg = HorrorConfig.get();
        if (!cfg.beaconSafeZone) return false;

        long[] cached = BEACON_CACHE.get(id);
        if (cached != null && now - cached[0] < 60) return cached[1] == 1;

        boolean safe = nearActiveBeacon(level, player.blockPosition(), Math.max(1, cfg.safeZoneRadius));
        BEACON_CACHE.put(id, new long[]{now, safe ? 1 : 0});
        return safe;
    }

    private static boolean nearActiveBeacon(ServerLevel level, BlockPos c, int r) {
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (level.getBlockState(p).is(Blocks.BEACON) && hasBase(level, p)) {
                return true;
            }
        }
        return false;
    }

    /** Маяк действует, если под ним основание хотя бы 3×3 из блоков-«ресурсов» */
    private static boolean hasBase(ServerLevel level, BlockPos beacon) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!level.getBlockState(beacon.offset(dx, -1, dz)).is(BlockTags.BEACON_BASE_BLOCKS)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Радиус, в котором горящий фонарь в руке игрока отпугивает сталкера (0, если не горит) */
    public static double lanternRadius(Player player) {
        HorrorConfig cfg = HorrorConfig.get();
        if (!cfg.lantern) return 0;

        ItemStack stack = player.getMainHandItem();
        if (!stack.is(ModItems.LANTERN.get())) {
            stack = player.getOffhandItem();
            if (!stack.is(ModItems.LANTERN.get())) return 0;
        }
        int max = stack.getMaxDamage();
        int dmg = stack.getDamageValue();
        if (dmg >= max) return 0;                                   // разряжен
        return dmg * 2 < max ? cfg.lanternRadiusFull : cfg.lanternRadiusDim;
    }

}