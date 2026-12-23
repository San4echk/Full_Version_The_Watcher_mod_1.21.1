package com.Hello.horror;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(HorrorMod.MOD_ID, Registries.SOUND_EVENT);

    public static final RegistrySupplier<SoundEvent> STALKER_AMBIENT = register("entity.stalker.ambient");
    public static final RegistrySupplier<SoundEvent> STALKER_HURT = register("entity.stalker.hurt");
    public static final RegistrySupplier<SoundEvent> STALKER_DEATH = register("entity.stalker.death");
    public static final RegistrySupplier<SoundEvent> STALKER_STEP = register("entity.stalker.step");
    public static final RegistrySupplier<SoundEvent> STALKER_SCREAM = register("entity.stalker.scream");
    public static final RegistrySupplier<SoundEvent> STALKER_HEARTBEAT = register("entity.stalker.heartbeat");

    private static RegistrySupplier<SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(HorrorMod.MOD_ID, name)));
    }

    public static void init() {
        SOUNDS.register();
    }
}