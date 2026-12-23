package com.Hello.horror;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class LanternItem extends Item {
    public LanternItem(Properties properties) {
        super(properties);
    }

    /** Заряд = прочность: полоска всегда видна, как у батареи, и янтарного цвета */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xFFB23D;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                                List<Component> tooltip, TooltipFlag flag) {
        int max = stack.getMaxDamage();
        int percent = max <= 0 ? 0 : 100 - stack.getDamageValue() * 100 / max;
        tooltip.add(Component.literal("Charge: " + percent + "%").withStyle(ChatFormatting.GRAY));
    }

    /** Пока фонарь в руке: тратим заряд и рисуем искры. При нуле он остаётся в инвентаре и гаснет */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        super.inventoryTick(stack, level, entity, slotId, isSelected);
        if (!(level instanceof ServerLevel serverLevel) || !(entity instanceof Player player)) return;

        boolean inMain = player.getMainHandItem() == stack;
        if (!inMain && player.getOffhandItem() != stack) return;

        int max = stack.getMaxDamage();
        int dmg = stack.getDamageValue();
        boolean lit = dmg < max;

        // Расход заряда (в творческом режиме не тратится)
        if (lit && !player.isCreative()) {
            int period = 20 * Math.max(1, HorrorConfig.get().lanternDrainSeconds);
            if (player.tickCount % period == 0) {
                stack.setDamageValue(dmg + 1);
            }
        }

        // Искры рядом с рукой
        if (lit && HorrorConfig.get().lanternGlow && player.tickCount % 4 == 0) {
            glow(serverLevel, player, inMain, dmg, max);
        }
    }

    private static void glow(ServerLevel level, Player player, boolean mainHand, int dmg, int max) {
        double charge = 1.0 - (double) dmg / max;

        // Слабый заряд: свет мерцает, часть вспышек пропускается
        if (charge < 0.15 && level.random.nextInt(3) != 0) return;
        if (charge < 0.5 && level.random.nextBoolean()) return;

        Vec3 look = player.getLookAngle();
        double side = mainHand ? 1.0 : -1.0;
        Vec3 right = new Vec3(-look.z, 0, look.x).normalize().scale(0.4 * side);
        Vec3 pos = player.getEyePosition().add(look.scale(0.5)).add(right).add(0, -0.55, 0);

        level.sendParticles(ParticleTypes.SMALL_FLAME, pos.x, pos.y, pos.z, 1, 0.12, 0.08, 0.12, 0.003);
        if (charge >= 0.5 && level.random.nextInt(3) == 0) {
            level.sendParticles(ParticleTypes.WAX_ON, pos.x, pos.y + 0.1, pos.z, 1, 0.25, 0.2, 0.25, 0.01);
        }
    }

    /** Подзарядка на наковальне светящейся пылью */
    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repairCandidate) {
        return repairCandidate.is(Items.GLOWSTONE_DUST);
    }

}