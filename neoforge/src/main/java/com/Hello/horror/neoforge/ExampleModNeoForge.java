package com.Hello.horror.neoforge;

import net.neoforged.fml.common.Mod;

import com.Hello.horror.HorrorMod;

@Mod(HorrorMod.MOD_ID)
public final class ExampleModNeoForge {
    public ExampleModNeoForge() {
        // Run our common setup.
        HorrorMod.init();
    }
}
