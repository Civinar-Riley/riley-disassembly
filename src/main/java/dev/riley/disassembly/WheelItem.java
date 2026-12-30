package dev.riley.disassembly;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public final class WheelItem extends Item {
    final Wheel wheel;

    WheelItem(Wheel wheel) {
        super(properties(wheel));
        this.wheel = wheel;
    }

    private static Properties properties(Wheel wheel) {
        Properties properties = new Properties().durability(wheel.durability);
        return wheel == Wheel.NETHERITE ? properties.fireResistant() : properties;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.riley_disassembly.wheel", Wheel.seconds(wheel.ticks),
                stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.riley_disassembly.cost").withStyle(ChatFormatting.GRAY));
    }
}
