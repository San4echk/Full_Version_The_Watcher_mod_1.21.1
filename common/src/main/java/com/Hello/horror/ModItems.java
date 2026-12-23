package com.Hello.horror;

import dev.architectury.registry.CreativeTabRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(HorrorMod.MOD_ID, Registries.ITEM);

    public static final RegistrySupplier<Item> AMULET = ITEMS.register("amulet",
            () -> new AmuletItem(new Item.Properties().stacksTo(1).durability(3).rarity(Rarity.UNCOMMON)));

    public static final RegistrySupplier<Item> LANTERN = ITEMS.register("lantern",
            () -> new LanternItem(new Item.Properties().stacksTo(1).durability(150).rarity(Rarity.UNCOMMON)));

    public static void init() {
        ITEMS.register();
        CreativeTabRegistry.append(CreativeModeTabs.TOOLS_AND_UTILITIES, AMULET);
        CreativeTabRegistry.append(CreativeModeTabs.TOOLS_AND_UTILITIES, LANTERN);
    }
}