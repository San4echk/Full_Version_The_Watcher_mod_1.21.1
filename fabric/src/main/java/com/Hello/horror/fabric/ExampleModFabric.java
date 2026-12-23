package com.Hello.horror.fabric;

import com.Hello.horror.HorrorMod;
import com.Hello.horror.ModEntities;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.world.entity.MobCategory;

public final class ExampleModFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        HorrorMod.init();

        BiomeModifications.addSpawn(
                BiomeSelectors.foundInOverworld(),
                MobCategory.MONSTER,
                ModEntities.STALKER.get(),
                3,   // вес (у зомби 100): чем меньше, тем реже
                1,   // минимум в группе
                1);  // максимум в группе
    }
}