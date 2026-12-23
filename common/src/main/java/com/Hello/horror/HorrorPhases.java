package com.Hello.horror;

import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;

public class HorrorPhases {
    private static final String START = "horror_start_";

    /** Текущая фаза игрока: 1, 2 или 3. Вызывать только на сервере. */
    public static int phaseOf(Player player) {
        HorrorConfig cfg = HorrorConfig.get();
        if (!cfg.phases) return 3;
        if (!player.getTags().contains(StalkerEntity.SEEN_TAG)) return 1;

        long today = player.level().getDayTime() / 24000L;
        Long start = null;
        for (String tag : new ArrayList<>(player.getTags())) {
            if (tag.startsWith(START)) {
                try {
                    start = Long.parseLong(tag.substring(START.length()));
                } catch (NumberFormatException ignored) {}
            }
        }
        if (start == null) {            // видел раньше, но отсчёта ещё нет: начинаем сегодня
            player.addTag(START + today);
            return 1;
        }
        long days = today - start;
        int len = Math.max(1, cfg.phaseDays);
        if (days < len) return 1;
        if (days < len * 2L) return 2;
        return 3;
    }

    public static void reset(Player player) {
        for (String tag : new ArrayList<>(player.getTags())) {
            if (tag.startsWith(START)) player.removeTag(tag);
        }
    }

    /** Для тестов: ставит игрока сразу в нужную фазу */
    public static void setPhase(Player player, int phase) {
        reset(player);
        long today = player.level().getDayTime() / 24000L;
        long start = today - (long) (phase - 1) * Math.max(1, HorrorConfig.get().phaseDays);
        player.addTag(StalkerEntity.SEEN_TAG);
        player.addTag(START + start);
    }
}