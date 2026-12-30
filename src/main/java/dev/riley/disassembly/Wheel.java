package dev.riley.disassembly;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

public enum Wheel implements StringRepresentable {
    EMPTY(0, 0), STONE(64, 80), IRON(128, 40), DIAMOND(768, 20), NETHERITE(1024, 10);

    public final int durability;
    public final int ticks;

    Wheel(int durability, int ticks) {
        this.durability = durability;
        this.ticks = ticks;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Wheel of(ItemStack stack) {
        return stack.getItem() instanceof WheelItem item && stack.getDamageValue() < stack.getMaxDamage()
                ? item.wheel : EMPTY;
    }

    public static String seconds(int ticks) {
        return ticks % 20 == 0 ? Integer.toString(ticks / 20) : Float.toString(ticks / 20.0F);
    }
}
