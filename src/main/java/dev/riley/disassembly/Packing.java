package dev.riley.disassembly;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;

/** A copy-on-write image of the ten output slots. Failed simulations are discarded. */
final class Packing {
    static final int SIZE = 10;
    static final int SPARE = SIZE - 1;
    private final ItemStack[] items;

    Packing() {
        items = new ItemStack[SIZE];
        Arrays.fill(items, ItemStack.EMPTY);
    }

    Packing(Container inventory) {
        this();
        for (int i = 0; i < SIZE; i++) items[i] = inventory.getItem(TableInventory.OUTPUT + i);
    }

    ItemStack get(int index) { return items[index]; }

    boolean add(RecoveryPlan plan) {
        for (ItemStack stack : plan.materials()) if (!insert(stack, false)) return false;
        return insert(plan.extra(), true);
    }

    boolean insert(ItemStack source, boolean preferSpare) {
        if (source.isEmpty()) return true;
        int left = source.getCount();
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < SIZE; i++) {
                int slot = preferSpare ? (i + SPARE) % SIZE : i;
                ItemStack current = items[slot];
                if (pass == 0 && (current.isEmpty() || !ItemStack.isSameItemSameComponents(current, source))) continue;
                if (pass == 1 && !current.isEmpty()) continue;
                int count = current.getCount();
                int taking = Math.min(left, source.getMaxStackSize() - count);
                if (taking <= 0) continue;
                items[slot] = source.copyWithCount(count + taking);
                left -= taking;
                if (left == 0) return true;
            }
        }
        return false;
    }

    void apply(Container inventory) {
        for (int i = 0; i < SIZE; i++) {
            int slot = TableInventory.OUTPUT + i;
            if (items[i] != inventory.getItem(slot)) inventory.setItem(slot, items[i]);
        }
    }
}
