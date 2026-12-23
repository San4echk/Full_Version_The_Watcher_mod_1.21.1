package com.Hello.horror;

import dev.architectury.registry.level.entity.EntityAttributeRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public class ModEntities {
    public static final String MOD_ID = "horror";

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(MOD_ID, Registries.ENTITY_TYPE);

    public static final RegistrySupplier<EntityType<StalkerEntity>> STALKER =
            ENTITIES.register("stalker", () ->
                    EntityType.Builder.of(StalkerEntity::new, MobCategory.MONSTER)
                            .sized(0.6F, 2.4F)
                            .build("stalker"));

    public static void init() {
        ENTITIES.register();
        EntityAttributeRegistry.register(STALKER, StalkerEntity::createAttributes);
    }
}