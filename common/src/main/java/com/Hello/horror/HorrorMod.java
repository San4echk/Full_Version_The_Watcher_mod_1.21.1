package com.Hello.horror;

import dev.architectury.platform.Platform;
import dev.architectury.registry.level.entity.SpawnPlacementsRegistry;
import dev.architectury.utils.Env;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.levelgen.Heightmap;


public class HorrorMod {
    public static final String MOD_ID = "horror";

    public static void init() {
        HorrorConfig.load();
        ModSounds.init();
        ModEntities.init();
        HorrorEvents.init();
        HorrorWorldEvents.init();
        HorrorAmbience.init();
        ModItems.init();
        HorrorSafety.init();
        HorrorScare.init();
        HorrorCommands.init();

        SpawnPlacementsRegistry.register(
                ModEntities.STALKER,
                SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                StalkerEntity::checkStalkerSpawnRules);

        if (Platform.getEnvironment() == Env.CLIENT) {
            HorrorClient.init();
        }
    }
}