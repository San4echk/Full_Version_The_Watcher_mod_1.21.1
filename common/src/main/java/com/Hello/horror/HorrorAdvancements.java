package com.Hello.horror;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class HorrorAdvancements {
    private static final Map<UUID, Integer> NIGHT_MARK = new HashMap<>();

    public static void award(Player player, String name) {
        if (!(player instanceof ServerPlayer sp) || sp.getServer() == null) return;

        AdvancementHolder holder = sp.getServer().getAdvancements()
                .get(ResourceLocation.fromNamespaceAndPath(HorrorMod.MOD_ID, name));
        if (holder == null) return;

        AdvancementProgress progress = sp.getAdvancements().getOrStartProgress(holder);
        if (progress.isDone()) return;
        for (String criterion : progress.getRemainingCriteria()) {
            sp.getAdvancements().award(holder, criterion);
        }
    }

    /** Раз в секунду: «Survived the Night». tickCount обнуляется после смерти, поэтому погибший не получит */
    public static void tickNight(ServerLevel level, Player player) {
        UUID id = player.getUUID();
        if (HorrorWindow.isNight(level)) {
            if (!NIGHT_MARK.containsKey(id)
                    && player.getTags().contains(StalkerEntity.SEEN_TAG)
                    && !level.getEntitiesOfClass(StalkerEntity.class, player.getBoundingBox().inflate(48),
                    s -> !s.isMirage()).isEmpty()) {
                NIGHT_MARK.put(id, player.tickCount);
            }
        } else {
            Integer mark = NIGHT_MARK.remove(id);
            if (mark != null && player.tickCount >= mark) {
                award(player, "night");
            }
        }
    }

    public static void resetNight(UUID id) {
        NIGHT_MARK.remove(id);
    }
}