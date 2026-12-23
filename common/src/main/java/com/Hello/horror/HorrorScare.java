package com.Hello.horror;

import dev.architectury.event.events.common.LifecycleEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Решает, будет ли скример настоящим или ложным (тишина) */
public class HorrorScare {
    public enum Result { REAL, FAKE }

    private static final Map<UUID, Long> LAST = new HashMap<>();
    private static final Map<UUID, int[]> DAY = new HashMap<>();    // {номер суток, число скримеров}

    public static void init() {
        // Время игры у каждого мира своё, поэтому при остановке сервера всё забываем
        LifecycleEvent.SERVER_STOPPING.register(server -> {
            LAST.clear();
            DAY.clear();
        });
    }

    public static void reset(UUID id) {
        LAST.remove(id);
        DAY.remove(id);
    }

    public static Result decide(ServerLevel level, Player player) {
        HorrorConfig cfg = HorrorConfig.get();
        UUID id = player.getUUID();
        long now = level.getGameTime();
        int day = (int) (level.getDayTime() / 24000L);

        boolean tooSoon = LAST.containsKey(id)
                && now - LAST.get(id) < 20L * 60 * cfg.scareCooldownMinutes;

        int[] d = DAY.computeIfAbsent(id, k -> new int[]{day, 0});
        if (d[0] != day) {
            d[0] = day;
            d[1] = 0;
        }
        boolean limitReached = d[1] >= cfg.maxScaresPerDay;

        boolean lucky = level.random.nextInt(100) >= cfg.fakeScareChance;
        if (!tooSoon && !limitReached && lucky) {
            LAST.put(id, now);
            d[1]++;
            return Result.REAL;
        }
        return Result.FAKE;
    }
}